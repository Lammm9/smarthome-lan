//! Thin UniFFI boundary exposing `smarthome-core` to Kotlin. Every call
//! here is a direct, synchronous-looking wrapper that blocks the calling
//! thread on a shared background Tokio runtime — callers on the Kotlin
//! side MUST invoke these from a coroutine on `Dispatchers.IO`, never from
//! the main/UI thread. No business logic lives in this crate: it only
//! translates core types to UniFFI-friendly records and bubbles up errors.

use std::net::IpAddr;
use std::sync::OnceLock;

use smarthome_core::device::models::{DehumidifierMode as CoreMode, DeviceState as CoreDeviceState};
use smarthome_core::{DeviceCategory as CoreCategory, DeviceEntry, DeviceManager, Protocol as CoreProtocol};

uniffi::setup_scaffolding!();

fn runtime() -> &'static tokio::runtime::Runtime {
    static RT: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
    RT.get_or_init(|| tokio::runtime::Builder::new_multi_thread().enable_all().build().expect("tokio runtime"))
}

#[derive(uniffi::Error, Debug, thiserror::Error)]
pub enum FfiError {
    #[error("{reason}")]
    Failed { reason: String },
}

impl From<smarthome_core::CoreError> for FfiError {
    fn from(e: smarthome_core::CoreError) -> Self {
        FfiError::Failed { reason: e.to_string() }
    }
}

#[derive(uniffi::Enum, Clone, Copy, PartialEq, Eq)]
pub enum Protocol {
    XiaomiMiio,
    TuyaLocal,
}

#[derive(uniffi::Enum, Clone, Copy, PartialEq, Eq)]
pub enum DeviceCategory {
    Dehumidifier,
    WifiRepeater,
    IrBlaster,
    SensorOnly,
    AirPurifier,
    Fan,
    Plug,
    Light,
    Other,
}

#[derive(uniffi::Enum, Clone, Copy, PartialEq, Eq)]
pub enum DehumidifierMode {
    Auto,
    Continuous,
    DryClothes,
    Sleep,
}

#[derive(uniffi::Record, Clone)]
pub struct DeviceConfigInput {
    pub id: String,
    pub name: String,
    pub room: String,
    pub protocol: Protocol,
    pub ip: String,
    pub miio_token_hex: Option<String>,
    pub tuya_device_id: Option<String>,
    pub tuya_local_key: Option<String>,
    pub tuya_version: Option<String>,
    pub category: DeviceCategory,
}

#[derive(uniffi::Record, Clone)]
pub struct DiscoveredDeviceFfi {
    pub ip: String,
    pub kind: String,
    pub device_id: Option<String>,
    pub version: Option<String>,
}

#[derive(uniffi::Record, Clone, Default)]
pub struct DehumidifierSnapshot {
    pub power_on: bool,
    pub target_humidity_pct: u8,
    pub current_humidity_pct: Option<u8>,
    pub current_temperature_c: Option<f32>,
    pub mode: Option<DehumidifierMode>,
    pub tank_full: Option<bool>,
    pub plasma_on: Option<bool>,
    pub auto_dry_on: Option<bool>,
    pub turn_off_delay_min: Option<u32>,
    pub fault_code: Option<u32>,
    pub plasma_mapping: Option<String>,
    pub mode_mapping: Option<String>,
}

#[derive(uniffi::Record, Clone, Default)]
pub struct WifiRepeaterSnapshot {
    pub connected_clients: Option<u32>,
    pub uplink_connected: Option<bool>,
    pub ssid: Option<String>,
    pub signal_strength_dbm: Option<i32>,
}

#[derive(uniffi::Record, Clone)]
pub struct DeviceSnapshotFfi {
    pub device_id: String,
    pub name: String,
    pub room: String,
    pub ip: String,
    pub protocol: String,
    pub category: String,
    pub model: Option<String>,
    pub miio_token_hex: Option<String>,
    pub raw_debug_json: Option<String>,
    pub online: bool,
    pub kind: String, // "dehumidifier" | "wifi_repeater" | "ir_blaster" | "sensor" | "unknown"
    pub dehumidifier: Option<DehumidifierSnapshot>,
    pub wifi_repeater: Option<WifiRepeaterSnapshot>,
}

#[derive(uniffi::Object)]
pub struct SmartHomeClient {
    manager: DeviceManager,
}

fn to_core_category(c: DeviceCategory) -> CoreCategory {
    match c {
        DeviceCategory::Dehumidifier => CoreCategory::Dehumidifier,
        DeviceCategory::WifiRepeater => CoreCategory::WifiRepeater,
        DeviceCategory::IrBlaster => CoreCategory::IrBlaster,
        DeviceCategory::SensorOnly => CoreCategory::SensorOnly,
        DeviceCategory::AirPurifier => CoreCategory::AirPurifier,
        DeviceCategory::Fan => CoreCategory::Fan,
        DeviceCategory::Plug => CoreCategory::Plug,
        DeviceCategory::Light => CoreCategory::Light,
        DeviceCategory::Other => CoreCategory::Other,
    }
}

fn to_ffi_category(c: CoreCategory) -> DeviceCategory {
    match c {
        CoreCategory::Dehumidifier => DeviceCategory::Dehumidifier,
        CoreCategory::WifiRepeater => DeviceCategory::WifiRepeater,
        CoreCategory::IrBlaster => DeviceCategory::IrBlaster,
        CoreCategory::SensorOnly => DeviceCategory::SensorOnly,
        CoreCategory::AirPurifier => DeviceCategory::AirPurifier,
        CoreCategory::Fan => DeviceCategory::Fan,
        CoreCategory::Plug => DeviceCategory::Plug,
        CoreCategory::Light => DeviceCategory::Light,
        CoreCategory::Other => DeviceCategory::Other,
    }
}

#[uniffi::export]
impl SmartHomeClient {
    #[uniffi::constructor]
    pub fn new(config_dir: String) -> std::sync::Arc<Self> {
        let path = std::path::Path::new(&config_dir).join("devices.json");
        std::sync::Arc::new(Self { manager: DeviceManager::new(path) })
    }

    pub fn discover(&self, cidr: String) -> Result<Vec<DiscoveredDeviceFfi>, FfiError> {
        let range = smarthome_core::network::parse_cidr(&cidr)?;
        let found = runtime().block_on(self.manager.discover(range));
        Ok(found
            .into_iter()
            .map(|d| DiscoveredDeviceFfi {
                ip: d.ip.to_string(),
                kind: format!("{:?}", d.kind),
                device_id: d.device_id,
                version: d.version,
            })
            .collect())
    }

    pub fn local_subnets(&self) -> Result<Vec<String>, FfiError> {
        let ranges = smarthome_core::network::local_subnets()?;
        Ok(ranges.into_iter().map(|r| format!("{}/{}", r.base, r.prefix_len)).collect())
    }

    pub fn add_or_update_device(&self, device: DeviceConfigInput) -> Result<(), FfiError> {
        let ip: IpAddr = device.ip.parse().map_err(|_| FfiError::Failed { reason: "invalid IP".into() })?;
        let entry = DeviceEntry {
            id: device.id,
            name: device.name,
            room: device.room,
            protocol: match device.protocol {
                Protocol::XiaomiMiio => CoreProtocol::XiaomiMiio,
                Protocol::TuyaLocal => CoreProtocol::TuyaLocal,
            },
            ip,
            miio_token_hex: device.miio_token_hex,
            tuya_device_id: device.tuya_device_id,
            tuya_local_key: device.tuya_local_key,
            tuya_version: device.tuya_version,
            category: to_core_category(device.category),
            dp_overrides: Default::default(),
            model: None,
            miot_profile: Default::default(),
        };
        self.manager.add_or_update_device(entry)?;
        Ok(())
    }

    pub fn get_device_config(&self, device_id: String) -> Result<Option<DeviceConfigInput>, FfiError> {
        let opt = self.manager.get_device_config(&device_id)?;
        Ok(opt.map(|e| DeviceConfigInput {
            id: e.id,
            name: e.name,
            room: e.room,
            protocol: match e.protocol {
                CoreProtocol::XiaomiMiio => Protocol::XiaomiMiio,
                CoreProtocol::TuyaLocal => Protocol::TuyaLocal,
            },
            ip: e.ip.to_string(),
            miio_token_hex: e.miio_token_hex,
            tuya_device_id: e.tuya_device_id,
            tuya_local_key: e.tuya_local_key,
            tuya_version: e.tuya_version,
            category: to_ffi_category(e.category),
        }))
    }

    pub fn remove_device(&self, device_id: String) -> Result<(), FfiError> {
        runtime().block_on(self.manager.remove_device(&device_id))?;
        Ok(())
    }

    pub fn test_device_lan(&self, device_id: String) -> Result<String, FfiError> {
        let msg = runtime().block_on(self.manager.test_device_lan(&device_id))?;
        Ok(msg)
    }

    pub fn list_devices(&self) -> Result<Vec<String>, FfiError> {
        Ok(self.manager.registry()?.into_iter().map(|e| e.id).collect())
    }

    pub fn refresh_all(&self) -> Result<(), FfiError> {
        runtime().block_on(self.manager.refresh_all())?;
        Ok(())
    }

    pub fn snapshots(&self) -> Vec<DeviceSnapshotFfi> {
        runtime()
            .block_on(self.manager.snapshots())
            .into_iter()
            .map(to_ffi_snapshot)
            .collect()
    }

    pub fn snapshot(&self, device_id: String) -> Option<DeviceSnapshotFfi> {
        runtime().block_on(self.manager.snapshot(&device_id)).map(to_ffi_snapshot)
    }

    #[allow(clippy::too_many_arguments)]
    pub fn set_dehumidifier(
        &self,
        device_id: String,
        power_on: Option<bool>,
        target_humidity_pct: Option<u8>,
        mode: Option<DehumidifierMode>,
        plasma_on: Option<bool>,
        auto_dry_on: Option<bool>,
        turn_off_delay_min: Option<u32>,
    ) -> Result<(), FfiError> {
        let core_mode = mode.map(|m| match m {
            DehumidifierMode::Auto => CoreMode::Auto,
            DehumidifierMode::Continuous => CoreMode::Continuous,
            DehumidifierMode::DryClothes => CoreMode::DryClothes,
            DehumidifierMode::Sleep => CoreMode::Sleep,
        });
        runtime().block_on(self.manager.set_dehumidifier(
            &device_id,
            power_on,
            target_humidity_pct,
            core_mode,
            plasma_on,
            auto_dry_on,
            turn_off_delay_min,
        ))?;
        Ok(())
    }

    pub fn send_ir_command(&self, hub_device_id: String, code_name: String) -> Result<(), FfiError> {
        runtime().block_on(self.manager.send_ir_command(&hub_device_id, &code_name))?;
        Ok(())
    }

    pub fn fetch_tuya_local_key(
        &self,
        access_id: String,
        access_secret: String,
        region: String,
        device_id: String,
    ) -> Result<String, FfiError> {
        runtime()
            .block_on(smarthome_core::tuya_cloud::fetch_tuya_local_key(
                access_id,
                access_secret,
                region,
                device_id,
            ))
            .map_err(|reason| FfiError::Failed { reason })
    }
}

fn to_ffi_snapshot(s: smarthome_core::DeviceSnapshot) -> DeviceSnapshotFfi {
    let (kind, dehumidifier, wifi_repeater) = match s.state {
        CoreDeviceState::Dehumidifier(d) => (
            "dehumidifier".to_string(),
            Some(DehumidifierSnapshot {
                power_on: d.power_on,
                target_humidity_pct: d.target_humidity_pct,
                current_humidity_pct: d.current_humidity_pct,
                current_temperature_c: d.current_temperature_c,
                mode: Some(match d.mode {
                    CoreMode::Auto => DehumidifierMode::Auto,
                    CoreMode::Continuous => DehumidifierMode::Continuous,
                    CoreMode::DryClothes => DehumidifierMode::DryClothes,
                    CoreMode::Sleep => DehumidifierMode::Sleep,
                }),
                tank_full: d.tank_full,
                plasma_on: d.plasma_on,
                auto_dry_on: d.auto_dry_on,
                turn_off_delay_min: d.turn_off_delay_min,
                fault_code: d.fault_code,
                plasma_mapping: d.plasma_mapping,
                mode_mapping: d.mode_mapping,
            }),
            None,
        ),
        CoreDeviceState::WifiRepeater(w) => (
            "wifi_repeater".to_string(),
            None,
            Some(WifiRepeaterSnapshot {
                connected_clients: w.connected_clients,
                uplink_connected: w.uplink_connected,
                ssid: w.ssid,
                signal_strength_dbm: w.signal_strength_dbm,
            }),
        ),
        CoreDeviceState::IrBlaster(_) => ("ir_blaster".to_string(), None, None),
        CoreDeviceState::Sensor(_) => ("sensor".to_string(), None, None),
        CoreDeviceState::Unknown => ("unknown".to_string(), None, None),
    };
    DeviceSnapshotFfi {
        device_id: s.device_id,
        name: s.name,
        room: s.room,
        ip: s.ip,
        protocol: s.protocol,
        category: s.category,
        model: s.model,
        miio_token_hex: s.miio_token_hex,
        raw_debug_json: s.raw_debug_json,
        online: s.online,
        kind,
        dehumidifier,
        wifi_repeater,
    }
}
