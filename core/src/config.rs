//! Local-only device registry: IPs, local keys/tokens, and per-device
//! metadata. Persisted as a single JSON file inside whatever path the host
//! app gives us (on Android: app-private storage, ideally backed by
//! `EncryptedFile`/Jetpack Security on the Kotlin side — this crate just
//! reads/writes bytes at a path it's handed, it never phones home with
//! them).

use std::collections::HashMap;
use std::net::IpAddr;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};

use crate::error::{CoreError, Result};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum Protocol {
    XiaomiMiio,
    TuyaLocal,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceEntry {
    pub id: String,
    pub name: String,
    pub room: String,
    pub protocol: Protocol,
    pub ip: IpAddr,
    /// Xiaomi miIO 16-byte token, hex-encoded. Required for miIO devices.
    pub miio_token_hex: Option<String>,
    /// Tuya device id (`devId`), required for Tuya local devices.
    pub tuya_device_id: Option<String>,
    /// Tuya local_key, required for Tuya local devices.
    pub tuya_local_key: Option<String>,
    /// Tuya protocol version string, e.g. "3.3" or "3.4".
    pub tuya_version: Option<String>,
    pub category: DeviceCategory,
    /// Optional per-device datapoint-id overrides, since Tuya DP numbering
    /// varies by product/manufacturer (e.g. some dehumidifiers use DP "1"
    /// for power and "2" for target humidity, others differ). Keys are
    /// logical names: "power", "target_humidity", "mode", "current_humidity",
    /// "current_temperature", "tank_full".
    #[serde(default)]
    pub dp_overrides: HashMap<String, String>,
    /// Model string reported by `miIO.info` or cloud (e.g. `xiaomi.derh.lite`).
    #[serde(default)]
    pub model: Option<String>,
    /// Discovered MIoT-Spec `siid:piid` mapping per logical property
    /// (e.g. `"plasma" -> "6:1"`, `"auto_dry" -> "2:6"`, `"turn_off_delay" -> "2:7"`).
    #[serde(default)]
    pub miot_profile: HashMap<String, String>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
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

#[derive(Debug, Default, Serialize, Deserialize)]
pub struct DeviceRegistry {
    pub devices: HashMap<String, DeviceEntry>,
}

pub struct ConfigStore {
    path: PathBuf,
}

impl ConfigStore {
    pub fn new(path: impl Into<PathBuf>) -> Self {
        Self { path: path.into() }
    }

    pub fn load(&self) -> Result<DeviceRegistry> {
        if !Path::new(&self.path).exists() {
            return Ok(DeviceRegistry::default());
        }
        let bytes = std::fs::read(&self.path)?;
        if bytes.is_empty() {
            return Ok(DeviceRegistry::default());
        }
        let registry: DeviceRegistry = serde_json::from_slice(&bytes)
            .map_err(|e| CoreError::Config(format!("corrupt device registry: {e}")))?;
        Ok(registry)
    }

    pub fn save(&self, registry: &DeviceRegistry) -> Result<()> {
        let bytes = serde_json::to_vec_pretty(registry)?;
        if let Some(parent) = self.path.parent() {
            std::fs::create_dir_all(parent)?;
        }
        std::fs::write(&self.path, bytes)?;
        Ok(())
    }

    pub fn upsert(&self, entry: DeviceEntry) -> Result<()> {
        let mut reg = self.load()?;
        reg.devices.insert(entry.id.clone(), entry);
        self.save(&reg)
    }

    pub fn remove(&self, id_or_ip: &str) -> Result<()> {
        let mut reg = self.load()?;
        let removed_direct = reg.devices.remove(id_or_ip).is_some();
        if !removed_direct {
            reg.devices.retain(|_, e| {
                e.ip.to_string() != id_or_ip && e.tuya_device_id.as_deref() != Some(id_or_ip)
            });
        }
        self.save(&reg)
    }
}
