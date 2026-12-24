use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum DehumidifierMode {
    Auto,
    Continuous,
    DryClothes,
    Sleep,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DehumidifierState {
    pub power_on: bool,
    pub target_humidity_pct: u8,
    pub current_humidity_pct: Option<u8>,
    pub current_temperature_c: Option<f32>,
    pub mode: DehumidifierMode,
    pub tank_full: Option<bool>,
    pub plasma_on: Option<bool>,
    pub auto_dry_on: Option<bool>,
    pub turn_off_delay_min: Option<u32>,
    pub fault_code: Option<u32>,
    pub plasma_mapping: Option<String>,
    pub mode_mapping: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WifiRepeaterState {
    pub connected_clients: Option<u32>,
    pub uplink_connected: Option<bool>,
    pub ssid: Option<String>,
    pub signal_strength_dbm: Option<i32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct IrBlasterState {
    /// Human-friendly name -> base64 learned IR code, built up locally as
    /// the user "teaches" buttons via the hub's learning mode.
    pub learned_codes: std::collections::HashMap<String, String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SensorReading {
    pub temperature_c: Option<f32>,
    pub humidity_pct: Option<f32>,
    pub last_updated_unix: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub enum DeviceState {
    Dehumidifier(DehumidifierState),
    WifiRepeater(WifiRepeaterState),
    IrBlaster(IrBlasterState),
    Sensor(SensorReading),
    Unknown,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeviceSnapshot {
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
    pub state: DeviceState,
}
