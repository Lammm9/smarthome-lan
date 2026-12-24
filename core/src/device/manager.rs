//! Ties the device registry (config.rs) to the protocol drivers
//! (protocols::miio / protocols::tuya) and keeps an in-memory, periodically
//! refreshed snapshot of every device's state for the UI layer to read.
//! This is the single entry point the FFI layer calls into — nothing
//! above this module needs to know about miIO/Tuya wire formats.

use std::collections::HashMap;
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use tokio::net::TcpStream;
use tokio::sync::RwLock;
use tokio::time::timeout;

use crate::config::{ConfigStore, DeviceCategory, DeviceEntry, Protocol};
use crate::device::models::*;
use crate::error::{CoreError, Result};
use crate::network::scanner::{self, DiscoveredDevice, SubnetRange};
use crate::protocols::miio::{MiioSession, MiioToken};
use crate::protocols::tuya::{TuyaDevice, TuyaVersion};

const DEFAULT_TIMEOUT: Duration = Duration::from_secs(3);

/// Default Tuya DP numbering for a dehumidifier, overridable per device via
/// `DeviceEntry::dp_overrides`.
struct DehumidifierDpMap {
    power: String,
    target_humidity: String,
    mode: String,
    current_humidity: String,
    current_temperature: String,
    tank_full: String,
}

impl DehumidifierDpMap {
    fn for_entry(entry: &DeviceEntry) -> Self {
        let get = |k: &str, default: &str| {
            entry.dp_overrides.get(k).cloned().unwrap_or_else(|| default.to_string())
        };
        Self {
            power: get("power", "1"),
            target_humidity: get("target_humidity", "2"),
            mode: get("mode", "3"),
            current_humidity: get("current_humidity", "4"),
            current_temperature: get("current_temperature", "5"),
            tank_full: get("tank_full", "6"),
        }
    }
}

pub fn category_to_str(cat: DeviceCategory) -> &'static str {
    match cat {
        DeviceCategory::Dehumidifier => "dehumidifier",
        DeviceCategory::WifiRepeater => "wifi_repeater",
        DeviceCategory::IrBlaster => "ir_blaster",
        DeviceCategory::SensorOnly => "sensor",
        DeviceCategory::AirPurifier => "air_purifier",
        DeviceCategory::Fan => "fan",
        DeviceCategory::Plug => "plug",
        DeviceCategory::Light => "light",
        DeviceCategory::Other => "other",
    }
}

pub fn protocol_to_str(p: Protocol) -> &'static str {
    match p {
        Protocol::XiaomiMiio => "xiaomi",
        Protocol::TuyaLocal => "tuya",
    }
}

pub fn classify_model(model: &str, name: &str) -> DeviceCategory {
    let m = model.to_lowercase();
    let n = name.to_lowercase();
    if m.contains(".derh.")
        || m.contains(".humidifier.")
        || m.contains("dehumid")
        || m.contains("csj")
        || n.contains("độ ẩm")
        || n.contains("hút ẩm")
    {
        DeviceCategory::Dehumidifier
    } else if m.contains(".sensor_ht.") || m.starts_with("miaomiaoce.") || m.starts_with("cgllc.") {
        DeviceCategory::SensorOnly
    } else if m.contains(".airpurifier.") {
        DeviceCategory::AirPurifier
    } else if m.contains(".fan.") {
        DeviceCategory::Fan
    } else if m.contains(".plug.") || m.contains(".switch.") {
        DeviceCategory::Plug
    } else if m.contains(".light.") || m.starts_with("yeelink.") || m.starts_with("philips.") {
        DeviceCategory::Light
    } else if m.starts_with("xiaomi.repeater.")
        || m.starts_with("xiaomi.router.")
        || m.contains("repeater")
        || m.contains("router")
    {
        DeviceCategory::WifiRepeater
    } else if m.starts_with("chuangmi.ir.") || m.contains(".ir.") {
        DeviceCategory::IrBlaster
    } else {
        DeviceCategory::Other
    }
}

fn parse_siid_piid(s: &str) -> Option<(u64, u64)> {
    let (a, b) = s.split_once(':')?;
    Some((a.trim().parse().ok()?, b.trim().parse().ok()?))
}

pub struct DeviceManager {
    store: ConfigStore,
    snapshots: Arc<RwLock<HashMap<String, DeviceSnapshot>>>,
}

impl DeviceManager {
    pub fn new(config_path: impl Into<std::path::PathBuf>) -> Self {
        Self {
            store: ConfigStore::new(config_path),
            snapshots: Arc::new(RwLock::new(HashMap::new())),
        }
    }

    pub fn registry(&self) -> Result<Vec<DeviceEntry>> {
        Ok(self.store.load()?.devices.into_values().collect())
    }

    pub fn get_device_config(&self, id: &str) -> Result<Option<DeviceEntry>> {
        Ok(self.store.load()?.devices.get(id).cloned())
    }

    pub fn add_or_update_device(&self, mut entry: DeviceEntry) -> Result<()> {
        let reg = self.store.load()?;
        if let Some(existing) = reg.devices.get(&entry.id) {
            if entry.model.is_none() {
                entry.model = existing.model.clone();
            }
            if entry.miot_profile.is_empty() && !existing.miot_profile.is_empty() {
                entry.miot_profile = existing.miot_profile.clone();
            }
            if entry.dp_overrides.is_empty() && !existing.dp_overrides.is_empty() {
                entry.dp_overrides = existing.dp_overrides.clone();
            }
            if entry.miio_token_hex.is_none() {
                entry.miio_token_hex = existing.miio_token_hex.clone();
            }
        }
        self.store.upsert(entry)
    }

    pub async fn remove_device(&self, id_or_ip: &str) -> Result<()> {
        self.store.remove(id_or_ip)?;
        let mut snaps = self.snapshots.write().await;
        if snaps.remove(id_or_ip).is_none() {
            snaps.retain(|_, s| s.ip != id_or_ip && s.device_id != id_or_ip);
        }
        Ok(())
    }

    /// Sweeps the given subnet for candidate devices. Does NOT auto-add
    /// them — the caller/UI should present results and let the user supply
    /// the local token/key (Xiaomi) or confirm the local_key (Tuya) before
    /// anything is written to the registry.
    pub async fn discover(&self, range: SubnetRange) -> Vec<DiscoveredDevice> {
        let (swept, announced) = tokio::join!(
            scanner::sweep_subnet(range, DEFAULT_TIMEOUT),
            scanner::tuya_udp_listen(Duration::from_secs(6)),
        );
        let mut out = announced;
        for d in swept {
            match out.iter_mut().find(|a| a.ip == d.ip) {
                Some(a) if d.kind == a.kind => {}
                Some(_) => out.push(d),
                None => out.push(d),
            }
        }
        out.retain(|d| match d.ip {
            std::net::IpAddr::V4(v4) => {
                let (b, p) = (u32::from(range.base), range.prefix_len as u32);
                let mask = if p == 0 { 0 } else { !0u32 << (32 - p) };
                u32::from(v4) & mask == b & mask
            }
            _ => false,
        });
        out.sort_by_key(|d| d.ip);
        out
    }

    /// Runs a live LAN diagnostic (`miIO.info` for Xiaomi, TCP check for Tuya)
    /// and returns a human-readable summary containing model, fw_ver, hw_ver, rssi.
    pub async fn test_device_lan(&self, device_id: &str) -> Result<String> {
        let reg = self.store.load()?;
        let entry = reg
            .devices
            .get(device_id)
            .ok_or_else(|| CoreError::InvalidInput(format!("Không tìm thấy thiết bị {device_id}")))?
            .clone();
        match entry.protocol {
            Protocol::XiaomiMiio => {
                let token_hex = entry
                    .miio_token_hex
                    .as_ref()
                    .ok_or_else(|| CoreError::MissingCredentials(entry.id.clone()))?;
                let token = MiioToken::from_hex(token_hex)?;
                let mut session = MiioSession::handshake(entry.ip, token, DEFAULT_TIMEOUT).await?;
                let info = session.call("miIO.info", serde_json::json!([]), DEFAULT_TIMEOUT).await?;
                if let Some(res) = info.get("result") {
                    let model = res.get("model").and_then(|v| v.as_str()).unwrap_or("unknown");
                    let fw = res.get("fw_ver").and_then(|v| v.as_str()).unwrap_or("?");
                    let hw = res.get("hw_ver").and_then(|v| v.as_str()).unwrap_or("?");
                    let rssi = res
                        .get("ap")
                        .and_then(|ap| ap.get("rssi"))
                        .and_then(|v| v.as_i64())
                        .map(|r| format!("{r} dBm"))
                        .unwrap_or_else(|| "?".to_string());
                    // Persist model if learned
                    if entry.model.as_deref() != Some(model) {
                        let mut updated = entry.clone();
                        updated.model = Some(model.to_string());
                        if updated.category == DeviceCategory::Other {
                            updated.category = classify_model(model, &updated.name);
                        }
                        let _ = self.store.upsert(updated);
                    }
                    Ok(format!("OK · model: {model} · fw: {fw} · hw: {hw} · RSSI: {rssi}"))
                } else {
                    Ok(format!("OK · raw: {info}"))
                }
            }
            Protocol::TuyaLocal => {
                let mut ok_port = None;
                for port in [6668u16, 6667u16] {
                    let addr = SocketAddr::new(entry.ip, port);
                    if matches!(timeout(DEFAULT_TIMEOUT, TcpStream::connect(addr)).await, Ok(Ok(_))) {
                        ok_port = Some(port);
                        break;
                    }
                }
                match ok_port {
                    Some(p) => Ok(format!("OK · Tuya TCP {p} reachable ({})", entry.ip)),
                    None => Err(CoreError::InvalidInput(format!("Timeout Tuya TCP 6668/6667 ({})", entry.ip))),
                }
            }
        }
    }

    /// Refreshes every configured device's state by talking to it locally,
    /// updating the in-memory snapshot cache and pruning deleted entries.
    pub async fn refresh_all(&self) -> Result<()> {
        let registry = self.store.load()?;
        let active_ids: std::collections::HashSet<String> = registry.devices.keys().cloned().collect();
        {
            let mut snaps = self.snapshots.write().await;
            snaps.retain(|id, _| active_ids.contains(id));
        }

        for entry in registry.devices.values() {
            let snapshot = self.refresh_one(entry).await.unwrap_or_else(|e| {
                tracing::warn!(device = %entry.id, error = %e, "refresh failed");
                DeviceSnapshot {
                    device_id: entry.id.clone(),
                    name: entry.name.clone(),
                    room: entry.room.clone(),
                    ip: entry.ip.to_string(),
                    protocol: protocol_to_str(entry.protocol).to_string(),
                    category: category_to_str(entry.category).to_string(),
                    model: entry.model.clone(),
                    miio_token_hex: entry.miio_token_hex.clone(),
                    raw_debug_json: Some(format!("Error: {e}")),
                    online: false,
                    state: DeviceState::Unknown,
                }
            });
            self.snapshots.write().await.insert(entry.id.clone(), snapshot);
        }
        Ok(())
    }

    pub async fn snapshots(&self) -> Vec<DeviceSnapshot> {
        let mut list: Vec<DeviceSnapshot> = self.snapshots.read().await.values().cloned().collect();
        list.sort_by(|a, b| a.name.cmp(&b.name).then_with(|| a.device_id.cmp(&b.device_id)));
        list
    }

    pub async fn snapshot(&self, device_id: &str) -> Option<DeviceSnapshot> {
        self.snapshots.read().await.get(device_id).cloned()
    }

    async fn refresh_one(&self, entry: &DeviceEntry) -> Result<DeviceSnapshot> {
        let (state, updated_entry, debug_json) = match entry.protocol {
            Protocol::XiaomiMiio => self.refresh_miio(entry).await?,
            Protocol::TuyaLocal => {
                let st = self.refresh_tuya(entry).await?;
                (st, entry.clone(), None)
            }
        };
        Ok(DeviceSnapshot {
            device_id: updated_entry.id.clone(),
            name: updated_entry.name.clone(),
            room: updated_entry.room.clone(),
            ip: updated_entry.ip.to_string(),
            protocol: protocol_to_str(updated_entry.protocol).to_string(),
            category: category_to_str(updated_entry.category).to_string(),
            model: updated_entry.model.clone(),
            miio_token_hex: updated_entry.miio_token_hex.clone(),
            raw_debug_json: debug_json,
            online: true,
            state,
        })
    }

    async fn refresh_miio(&self, orig_entry: &DeviceEntry) -> Result<(DeviceState, DeviceEntry, Option<String>)> {
        let mut entry = orig_entry.clone();
        let token_hex = entry
            .miio_token_hex
            .as_ref()
            .ok_or_else(|| CoreError::MissingCredentials(entry.id.clone()))?;
        let token = MiioToken::from_hex(token_hex)?;
        let mut session = MiioSession::handshake(entry.ip, token, DEFAULT_TIMEOUT).await?;

        let mut debug_parts: Vec<String> = Vec::new();
        let mut entry_changed = false;

        // Best-effort miIO.info to get exact model & firmware
        if let Ok(info) = session.call("miIO.info", serde_json::json!([]), DEFAULT_TIMEOUT).await {
            tracing::info!(device = %entry.id, ip = %entry.ip, miio_info = %info, "miIO.info response");
            if let Some(res) = info.get("result") {
                if let Some(m) = res.get("model").and_then(|v| v.as_str()) {
                    let fw = res.get("fw_ver").and_then(|v| v.as_str()).unwrap_or("?");
                    debug_parts.push(format!("model={m} fw={fw}"));
                    if entry.model.as_deref() != Some(m) {
                        entry.model = Some(m.to_string());
                        entry_changed = true;
                    }
                    // Auto-classify only if currently Other
                    if entry.category == DeviceCategory::Other {
                        let detected = classify_model(m, &entry.name);
                        if detected != DeviceCategory::Other {
                            entry.category = detected;
                            entry_changed = true;
                        }
                    }
                }
            }
        }

        if entry.category != DeviceCategory::Dehumidifier {
            if entry_changed {
                let _ = self.store.upsert(entry.clone());
            }
            let dbg = if debug_parts.is_empty() { None } else { Some(debug_parts.join(" | ")) };
            return Ok((DeviceState::Unknown, entry, dbg));
        }

        // Known or default mappings for MIoT dehumidifiers
        let mut power_on = false;
        let mut mode = DehumidifierMode::Auto;
        let mut target_humidity: u8 = 50;
        let mut current_humidity: Option<u8> = None;
        let mut current_temperature: Option<f32> = None;
        let mut plasma_on: Option<bool> = None;
        let mut auto_dry_on: Option<bool> = None;
        let mut turn_off_delay_min: Option<u32> = None;
        let mut fault_code: Option<u32> = None;
        let mut got_any = false;

        let saved_plasma = entry.miot_profile.get("plasma").and_then(|s| parse_siid_piid(s));
        let saved_auto_dry = entry.miot_profile.get("auto_dry").and_then(|s| parse_siid_piid(s));
        let saved_delay = entry.miot_profile.get("turn_off_delay").and_then(|s| parse_siid_piid(s));
        let saved_temp = entry.miot_profile.get("temperature").and_then(|s| parse_siid_piid(s));
        let mode_pair = entry.miot_profile.get("mode").and_then(|s| parse_siid_piid(s)).unwrap_or((2, 3));

        // Batch 1: core dehumidifier properties
        let mut core_props = vec![
            serde_json::json!({"did": entry.id, "siid": 2, "piid": 1}),
            serde_json::json!({"did": entry.id, "siid": 2, "piid": 2}),
            serde_json::json!({"did": entry.id, "siid": mode_pair.0, "piid": mode_pair.1}),
            serde_json::json!({"did": entry.id, "siid": 2, "piid": 5}),
            serde_json::json!({"did": entry.id, "siid": 3, "piid": 1}),
        ];
        if let Some((s, p)) = saved_temp {
            core_props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p}));
        } else {
            core_props.push(serde_json::json!({"did": entry.id, "siid": 3, "piid": 2}));
            core_props.push(serde_json::json!({"did": entry.id, "siid": 3, "piid": 7}));
            core_props.push(serde_json::json!({"did": entry.id, "siid": 3, "piid": 8}));
        }
        if let Some((s, p)) = saved_plasma {
            core_props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p}));
        }
        if let Some((s, p)) = saved_auto_dry {
            core_props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p}));
        }
        if let Some((s, p)) = saved_delay {
            core_props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p}));
        }

        let mut raw_items_ok: Vec<String> = Vec::new();
        if let Ok(resp) = session.call("get_properties", serde_json::Value::Array(core_props), DEFAULT_TIMEOUT).await {
            tracing::info!(device = %entry.id, raw_json = %resp, "miIO core get_properties");
            debug_parts.push(format!("core={resp}"));
            if let Some(arr) = resp.get("result").and_then(|r| r.as_array()) {
                for item in arr {
                    let code = item.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
                    if code != 0 {
                        continue;
                    }
                    let siid = item.get("siid").and_then(|s| s.as_u64()).unwrap_or(0);
                    let piid = item.get("piid").and_then(|p| p.as_u64()).unwrap_or(0);
                    let val = item.get("value");
                    raw_items_ok.push(format!("{siid}:{piid}={}", val.map(|v| v.to_string()).unwrap_or_default()));

                    if (siid, piid) == (2, 1) {
                        if let Some(b) = val.and_then(|v| v.as_bool()) {
                            power_on = b;
                            got_any = true;
                        }
                    } else if (siid, piid) == (2, 2) {
                        if let Some(fc) = val.and_then(|v| v.as_u64()) {
                            fault_code = Some(fc as u32);
                            got_any = true;
                        }
                    } else if (siid, piid) == mode_pair {
                        if let Some(m) = val.and_then(|v| v.as_u64()) {
                            mode = match m {
                                1 => DehumidifierMode::Sleep,
                                2 => DehumidifierMode::DryClothes,
                                3 => DehumidifierMode::Continuous,
                                _ => DehumidifierMode::Auto,
                            };
                            got_any = true;
                        }
                    } else if (siid, piid) == (2, 5) {
                        if let Some(h) = val.and_then(|v| v.as_u64()) {
                            target_humidity = (h as u8).clamp(40, 80);
                            got_any = true;
                        }
                    } else if (siid, piid) == (3, 1) {
                        if let Some(h) = val.and_then(|v| v.as_u64()) {
                            if h <= 100 {
                                current_humidity = Some(h as u8);
                                got_any = true;
                            }
                        }
                    } else if (siid, piid) == (3, 2) || (siid, piid) == (3, 7) || (siid, piid) == (3, 8) {
                        if current_temperature.is_none() {
                            if let Some(t) = val.and_then(|v| v.as_f64()) {
                                if (-30.0..=70.0).contains(&t) {
                                    current_temperature = Some(t as f32);
                                    if saved_temp.is_none() {
                                        entry.miot_profile.insert("temperature".into(), format!("{siid}:{piid}"));
                                        entry_changed = true;
                                    }
                                    got_any = true;
                                }
                            }
                        }
                    } else if saved_plasma == Some((siid, piid)) {
                        if let Some(b) = val.and_then(|v| v.as_bool()) {
                            plasma_on = Some(b);
                            got_any = true;
                        }
                    } else if saved_auto_dry == Some((siid, piid)) {
                        if let Some(b) = val.and_then(|v| v.as_bool()) {
                            auto_dry_on = Some(b);
                            got_any = true;
                        }
                    } else if saved_delay == Some((siid, piid)) {
                        if let Some(v) = val.and_then(|v| v.as_u64()) {
                            turn_off_delay_min = Some(v as u32);
                            got_any = true;
                        }
                    }
                }
            }
        }

        // Batch 2: probe candidate bools/ints for plasma_on / auto_dry / turn_off_delay if not yet mapped
        if saved_plasma.is_none() {
            let candidates = [
                (2u64, 6u64), (2, 7), (2, 8), (4, 1), (4, 2), (5, 1),
                (6, 1), (6, 2), (7, 1), (7, 2), (8, 1),
            ];
            let probe_props: Vec<serde_json::Value> = candidates
                .iter()
                .map(|(s, p)| serde_json::json!({"did": entry.id, "siid": s, "piid": p}))
                .collect();
            if let Ok(resp) = session.call("get_properties", serde_json::Value::Array(probe_props), DEFAULT_TIMEOUT).await {
                debug_parts.push(format!("probe={resp}"));
                if let Some(arr) = resp.get("result").and_then(|r| r.as_array()) {
                    for item in arr {
                        let code = item.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
                        if code != 0 {
                            continue;
                        }
                        let siid = item.get("siid").and_then(|s| s.as_u64()).unwrap_or(0);
                        let piid = item.get("piid").and_then(|p| p.as_u64()).unwrap_or(0);
                        let Some(val) = item.get("value") else { continue };
                        if let Some(b) = val.as_bool() {
                            // First discovered bool in (6,1),(7,1),(8,1),(5,1),(2,6) is treated as plasma ion
                            if plasma_on.is_none() && matches!((siid, piid), (6, 1) | (7, 1) | (8, 1) | (5, 1) | (4, 1) | (2, 6) | (2, 7) | (2, 8)) {
                                plasma_on = Some(b);
                                entry.miot_profile.insert("plasma".into(), format!("{siid}:{piid}"));
                                entry_changed = true;
                                raw_items_ok.push(format!("plasma={siid}:{piid}({b})"));
                            } else if auto_dry_on.is_none() && saved_auto_dry.is_none() {
                                auto_dry_on = Some(b);
                                entry.miot_profile.insert("auto_dry".into(), format!("{siid}:{piid}"));
                                entry_changed = true;
                                raw_items_ok.push(format!("auto_dry={siid}:{piid}({b})"));
                            }
                        } else if let Some(n) = val.as_u64() {
                            if turn_off_delay_min.is_none() && saved_delay.is_none() && n <= 1440 && matches!((siid, piid), (2, 7) | (2, 8) | (4, 1) | (4, 2) | (5, 1)) {
                                turn_off_delay_min = Some(n as u32);
                                entry.miot_profile.insert("turn_off_delay".into(), format!("{siid}:{piid}"));
                                entry_changed = true;
                                raw_items_ok.push(format!("delay={siid}:{piid}({n})"));
                            }
                        }
                    }
                }
            }
        }

        if entry_changed {
            let _ = self.store.upsert(entry.clone());
        }

        let plasma_mapping = entry.miot_profile.get("plasma").cloned();
        let mode_mapping = Some(format!("{}:{}", mode_pair.0, mode_pair.1));
        let dbg_summary = Some(if !debug_parts.is_empty() {
            debug_parts.join("\n")
        } else {
            raw_items_ok.join(", ")
        });

        if got_any {
            return Ok((
                DeviceState::Dehumidifier(DehumidifierState {
                    power_on,
                    target_humidity_pct: target_humidity,
                    current_humidity_pct: current_humidity,
                    current_temperature_c: current_temperature,
                    mode,
                    tank_full: fault_code.map(|fc| fc == 1),
                    plasma_on,
                    auto_dry_on,
                    turn_off_delay_min,
                    fault_code,
                    plasma_mapping,
                    mode_mapping,
                }),
                entry,
                dbg_summary,
            ));
        }

        // Fallback to legacy get_prop for older miIO models
        let resp = session
            .call("get_prop", serde_json::json!(["power", "humidity", "temperature", "mode"]), DEFAULT_TIMEOUT)
            .await?;
        tracing::info!(device = %entry.id, raw_json = %resp, "miIO legacy get_prop response");
        let arr = resp.get("result").and_then(|r| r.as_array()).cloned().unwrap_or_default();
        let power_on = arr.first().map(|v| v == "on").unwrap_or(false);
        let current_humidity = arr.get(1).and_then(|v| v.as_u64()).map(|v| v as u8);
        let current_temperature = arr.get(2).and_then(|v| v.as_f64()).map(|v| v as f32);
        Ok((
            DeviceState::Dehumidifier(DehumidifierState {
                power_on,
                target_humidity_pct: 50,
                current_humidity_pct: current_humidity,
                current_temperature_c: current_temperature,
                mode: DehumidifierMode::Auto,
                tank_full: None,
                plasma_on: None,
                auto_dry_on: None,
                turn_off_delay_min: None,
                fault_code: None,
                plasma_mapping: None,
                mode_mapping: None,
            }),
            entry,
            Some(format!("legacy={resp}")),
        ))
    }

    async fn refresh_tuya(&self, entry: &DeviceEntry) -> Result<DeviceState> {
        let device_id = entry.tuya_device_id.clone().ok_or_else(|| CoreError::MissingCredentials(entry.id.clone()))?;
        let local_key = entry.tuya_local_key.clone().ok_or_else(|| CoreError::MissingCredentials(entry.id.clone()))?;
        let version = TuyaVersion::parse(entry.tuya_version.as_deref().unwrap_or("3.3"))?;
        let mut device = TuyaDevice::new(entry.ip, device_id, local_key, version)?;
        let resp = device.query_status(DEFAULT_TIMEOUT).await?;
        let dps = resp.get("dps").cloned().unwrap_or(serde_json::Value::Null);

        match entry.category {
            DeviceCategory::Dehumidifier => {
                let map = DehumidifierDpMap::for_entry(entry);
                let get_bool = |k: &str| dps.get(k).and_then(|v| v.as_bool());
                let get_u8 = |k: &str| dps.get(k).and_then(|v| v.as_u64()).map(|v| v as u8);
                Ok(DeviceState::Dehumidifier(DehumidifierState {
                    power_on: get_bool(&map.power).unwrap_or(false),
                    target_humidity_pct: get_u8(&map.target_humidity).unwrap_or(50),
                    current_humidity_pct: get_u8(&map.current_humidity),
                    current_temperature_c: dps.get(&map.current_temperature).and_then(|v| v.as_f64()).map(|v| v as f32),
                    mode: DehumidifierMode::Auto,
                    tank_full: get_bool(&map.tank_full),
                    plasma_on: None,
                    auto_dry_on: None,
                    turn_off_delay_min: None,
                    fault_code: None,
                    plasma_mapping: None,
                    mode_mapping: None,
                }))
            }
            DeviceCategory::WifiRepeater => Ok(DeviceState::WifiRepeater(WifiRepeaterState {
                connected_clients: dps.get("clients").and_then(|v| v.as_u64()).map(|v| v as u32),
                uplink_connected: dps.get("uplink").and_then(|v| v.as_bool()),
                ssid: dps.get("ssid").and_then(|v| v.as_str()).map(String::from),
                signal_strength_dbm: dps.get("rssi").and_then(|v| v.as_i64()).map(|v| v as i32),
            })),
            DeviceCategory::IrBlaster => Ok(DeviceState::IrBlaster(IrBlasterState {
                learned_codes: HashMap::new(),
            })),
            _ => Ok(DeviceState::Unknown),
        }
    }

    /// Full control surface for a dehumidifier. Checks `item["code"] == 0`
    /// strictly on every `set_properties` result so failures bubble up to the UI
    /// instead of silently faking state changes.
    #[allow(clippy::too_many_arguments)]
    pub async fn set_dehumidifier(
        &self,
        device_id: &str,
        power_on: Option<bool>,
        target_humidity_pct: Option<u8>,
        mode: Option<DehumidifierMode>,
        plasma_on: Option<bool>,
        auto_dry_on: Option<bool>,
        turn_off_delay_min: Option<u32>,
    ) -> Result<()> {
        let registry = self.store.load()?;
        let entry = registry
            .devices
            .get(device_id)
            .ok_or_else(|| CoreError::InvalidInput(format!("Không tìm thấy thiết bị {device_id}")))?
            .clone();

        match entry.protocol {
            Protocol::XiaomiMiio => {
                let token = MiioToken::from_hex(
                    entry
                        .miio_token_hex
                        .as_ref()
                        .ok_or_else(|| CoreError::MissingCredentials(device_id.into()))?,
                )?;
                let mut session = MiioSession::handshake(entry.ip, token, DEFAULT_TIMEOUT).await?;
                let mut props = Vec::new();
                if let Some(on) = power_on {
                    props.push(serde_json::json!({"did": entry.id, "siid": 2, "piid": 1, "value": on}));
                }
                if let Some(h) = target_humidity_pct {
                    props.push(serde_json::json!({"did": entry.id, "siid": 2, "piid": 5, "value": h.clamp(40, 80)}));
                }
                if let Some(m) = mode {
                    let (s, p) = entry.miot_profile.get("mode").and_then(|v| parse_siid_piid(v)).unwrap_or((2, 3));
                    let mode_val = match m {
                        DehumidifierMode::Auto => 0,
                        DehumidifierMode::Sleep => 1,
                        DehumidifierMode::DryClothes => 2,
                        DehumidifierMode::Continuous => 3,
                    };
                    props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p, "value": mode_val}));
                }
                if let Some(pl) = plasma_on {
                    let (s, p) = entry
                        .miot_profile
                        .get("plasma")
                        .and_then(|v| parse_siid_piid(v))
                        .ok_or_else(|| CoreError::InvalidInput("Thiết bị chưa map được siid/piid cho Plasma ion".into()))?;
                    props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p, "value": pl}));
                }
                if let Some(ad) = auto_dry_on {
                    let (s, p) = entry
                        .miot_profile
                        .get("auto_dry")
                        .and_then(|v| parse_siid_piid(v))
                        .ok_or_else(|| CoreError::InvalidInput("Thiết bị chưa map được siid/piid cho Tự làm khô".into()))?;
                    props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p, "value": ad}));
                }
                if let Some(delay) = turn_off_delay_min {
                    let (s, p) = entry
                        .miot_profile
                        .get("turn_off_delay")
                        .and_then(|v| parse_siid_piid(v))
                        .ok_or_else(|| CoreError::InvalidInput("Thiết bị chưa map được siid/piid cho Hẹn giờ tắt".into()))?;
                    props.push(serde_json::json!({"did": entry.id, "siid": s, "piid": p, "value": delay}));
                }

                if !props.is_empty() {
                    let resp = session
                        .call("set_properties", serde_json::Value::Array(props), DEFAULT_TIMEOUT)
                        .await?;
                    tracing::info!(device = %entry.id, resp = %resp, "miIO set_properties response");
                    if let Some(arr) = resp.get("result").and_then(|r| r.as_array()) {
                        for item in arr {
                            let code = item.get("code").and_then(|c| c.as_i64()).unwrap_or(-1);
                            if code != 0 {
                                let siid = item.get("siid").and_then(|s| s.as_u64()).unwrap_or(0);
                                let piid = item.get("piid").and_then(|p| p.as_u64()).unwrap_or(0);
                                return Err(CoreError::InvalidInput(format!(
                                    "miIO set_properties lỗi (siid={siid}, piid={piid}, code={code})"
                                )));
                            }
                        }
                    } else if let Some(err) = resp.get("error") {
                        return Err(CoreError::InvalidInput(format!("miIO lỗi: {err}")));
                    }
                }
            }
            Protocol::TuyaLocal => {
                let map = DehumidifierDpMap::for_entry(&entry);
                let device_id_str = entry.tuya_device_id.clone().ok_or_else(|| CoreError::MissingCredentials(device_id.into()))?;
                let local_key = entry.tuya_local_key.clone().ok_or_else(|| CoreError::MissingCredentials(device_id.into()))?;
                let version = TuyaVersion::parse(entry.tuya_version.as_deref().unwrap_or("3.3"))?;
                let mut device = TuyaDevice::new(entry.ip, device_id_str, local_key, version)?;

                let mut dps = serde_json::Map::new();
                if let Some(on) = power_on {
                    dps.insert(map.power.clone(), serde_json::json!(on));
                }
                if let Some(h) = target_humidity_pct {
                    dps.insert(map.target_humidity.clone(), serde_json::json!(h));
                }
                if let Some(m) = mode {
                    dps.insert(map.mode.clone(), serde_json::json!(mode_to_str(m)));
                }
                device.set_dps(serde_json::Value::Object(dps), DEFAULT_TIMEOUT).await?;
            }
        }

        // Refresh just this device immediately so UI reflects real hardware state
        if let Ok(snap) = self.refresh_one(&entry).await {
            self.snapshots.write().await.insert(entry.id.clone(), snap);
        }
        Ok(())
    }

    /// Sends a previously-learned IR code through a Tuya IR blaster hub.
    pub async fn send_ir_command(&self, hub_device_id: &str, code_name: &str) -> Result<()> {
        let registry = self.store.load()?;
        let entry = registry
            .devices
            .get(hub_device_id)
            .ok_or_else(|| CoreError::InvalidInput(format!("unknown device {hub_device_id}")))?;
        let device_id_str = entry.tuya_device_id.clone().ok_or_else(|| CoreError::MissingCredentials(hub_device_id.into()))?;
        let local_key = entry.tuya_local_key.clone().ok_or_else(|| CoreError::MissingCredentials(hub_device_id.into()))?;
        let version = TuyaVersion::parse(entry.tuya_version.as_deref().unwrap_or("3.3"))?;
        let mut device = TuyaDevice::new(entry.ip, device_id_str, local_key, version)?;

        let code = entry
            .dp_overrides
            .get(&format!("ir:{code_name}"))
            .cloned()
            .ok_or_else(|| CoreError::InvalidInput(format!("no learned IR code named '{code_name}' for {hub_device_id}")))?;

        crate::protocols::tuya::send_ir_code(&mut device, &code, DEFAULT_TIMEOUT).await
    }
}

fn mode_to_str(mode: DehumidifierMode) -> &'static str {
    match mode {
        DehumidifierMode::Auto => "auto",
        DehumidifierMode::Continuous => "continuous",
        DehumidifierMode::DryClothes => "dry_clothes",
        DehumidifierMode::Sleep => "sleep",
    }
}
