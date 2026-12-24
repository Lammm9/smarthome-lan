//! smarthome-core: platform-agnostic Rust core for local-only control of
//! Xiaomi (miIO) and Tuya-protocol smart home devices.
//!
//! Hard invariant enforced throughout this crate: every socket this code
//! opens is checked against `network::guard::assert_local_target` first.
//! There is no code path, anywhere in this crate, that resolves or dials a
//! public internet host. No telemetry, no analytics, no update pings.
//!
//! This crate has no knowledge of Android, iOS, or any UI toolkit — it is
//! consumed through the `ffi-android` crate (today) and can be wrapped by
//! equivalent thin FFI/UI layers for macOS/desktop later without touching
//! any of this code.

pub mod config;
pub mod device;
pub mod error;
pub mod network;
pub mod protocols;
pub mod tuya_cloud;

pub use config::{ConfigStore, DeviceCategory, DeviceEntry, DeviceRegistry, Protocol};
pub use device::{DeviceManager, DeviceSnapshot, DeviceState};
pub use error::{CoreError, Result};
pub use network::scanner::{DeviceKind, DiscoveredDevice, SubnetRange};
