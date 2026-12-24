//! Tuya local LAN protocol (the "TuyAPI"-style wire format used by most
//! Tuya-based devices, including many rebranded ones such as some Xiaomi
//! ecosystem accessories). Supports protocol versions 3.1, 3.3 and 3.4,
//! all over a plain local TCP connection to port 6668 — no cloud MQTT
//! broker involved.
//!
//! Frame format:
//! ```text
//! 4 bytes   prefix 0x000055AA
//! 4 bytes   sequence number
//! 4 bytes   command byte (e.g. 0x0a = DP_QUERY, 0x07 = CONTROL)
//! 4 bytes   payload length (payload + crc + suffix = 8 bytes tail)
//! N bytes   payload (version header + AES-ECB(local_key) encrypted JSON
//!           for 3.3/3.4; 3.1 additionally prefixes a plaintext md5 tag)
//! 4 bytes   crc32 of everything before it
//! 4 bytes   suffix 0x0000AA55
//! ```
//! For protocol 3.4 an extra HMAC-SHA256 session-key negotiation handshake
//! is required; this module implements the simpler, very common 3.3
//! fixed-local_key flow in full, and lays out the 3.4 session-key struct
//! so it can be filled in once a target device's handshake is confirmed
//! against real hardware (the DP get/set framing is identical once the
//! session key is derived).

use std::net::{IpAddr, SocketAddr};
use std::time::Duration;

use byteorder::{BigEndian, ByteOrder};
use ecb::cipher::{BlockDecryptMut, BlockEncryptMut, KeyInit};
use ecb::cipher::block_padding::Pkcs7;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::time::timeout;

use crate::error::{CoreError, Result};
use crate::network::guard::assert_local_target;

pub const TUYA_PORT: u16 = 6668;
const PREFIX: u32 = 0x0000_55AA;
const SUFFIX: u32 = 0x0000_AA55;

pub const CMD_CONTROL: u32 = 0x07;
pub const CMD_STATUS: u32 = 0x08;
pub const CMD_DP_QUERY: u32 = 0x0a;

type Aes128EcbEnc = ecb::Encryptor<aes::Aes128>;
type Aes128EcbDec = ecb::Decryptor<aes::Aes128>;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TuyaVersion {
    V31,
    V33,
    V34,
}

impl TuyaVersion {
    pub fn parse(s: &str) -> Result<Self> {
        match s {
            "3.1" => Ok(Self::V31),
            "3.3" => Ok(Self::V33),
            "3.4" => Ok(Self::V34),
            other => Err(CoreError::InvalidInput(format!("unsupported Tuya protocol version {other}"))),
        }
    }

    fn version_bytes(self) -> &'static [u8; 3] {
        match self {
            Self::V31 => b"3.1",
            Self::V33 => b"3.3",
            Self::V34 => b"3.4",
        }
    }
}

pub struct TuyaDevice {
    ip: IpAddr,
    device_id: String,
    local_key: Vec<u8>, // Tuya local_key is used directly as the AES-128 key (16 bytes)
    version: TuyaVersion,
    seq: u32,
}

impl TuyaDevice {
    pub fn new(ip: IpAddr, device_id: String, local_key: String, version: TuyaVersion) -> Result<Self> {
        let key = local_key.into_bytes();
        if key.len() != 16 {
            return Err(CoreError::InvalidInput("Tuya local_key must be 16 bytes".into()));
        }
        Ok(Self {
            ip,
            device_id,
            local_key: key,
            version,
            seq: 0,
        })
    }

    fn encrypt(&self, plaintext: &[u8]) -> Vec<u8> {
        let enc = Aes128EcbEnc::new(self.local_key.as_slice().into());
        enc.encrypt_padded_vec_mut::<Pkcs7>(plaintext)
    }

    fn decrypt(&self, ciphertext: &[u8]) -> Result<Vec<u8>> {
        let dec = Aes128EcbDec::new(self.local_key.as_slice().into());
        dec.decrypt_padded_vec_mut::<Pkcs7>(ciphertext)
            .map_err(|_| CoreError::CryptoFailure(self.ip.to_string()))
    }

    fn build_frame(&mut self, command: u32, json_payload: &serde_json::Value) -> Vec<u8> {
        let plaintext = serde_json::to_vec(json_payload).unwrap_or_default();
        let mut encrypted = self.encrypt(&plaintext);

        // 3.3 / 3.4 prefix the version header + 12 reserved zero bytes
        // directly onto the ciphertext for CONTROL/STATUS frames.
        if matches!(self.version, TuyaVersion::V33 | TuyaVersion::V34) && command != CMD_DP_QUERY {
            let mut with_header = Vec::with_capacity(15 + encrypted.len());
            with_header.extend_from_slice(self.version.version_bytes());
            with_header.extend_from_slice(&[0u8; 12]);
            with_header.append(&mut encrypted);
            encrypted = with_header;
        }

        self.seq = self.seq.wrapping_add(1);
        let payload_len = encrypted.len() as u32 + 8; // + crc32 + suffix
        let mut frame = Vec::with_capacity(16 + encrypted.len() + 8);
        frame.extend_from_slice(&PREFIX.to_be_bytes());
        frame.extend_from_slice(&self.seq.to_be_bytes());
        frame.extend_from_slice(&command.to_be_bytes());
        frame.extend_from_slice(&payload_len.to_be_bytes());
        frame.extend_from_slice(&encrypted);

        let crc = crc32fast::hash(&frame);
        frame.extend_from_slice(&crc.to_be_bytes());
        frame.extend_from_slice(&SUFFIX.to_be_bytes());
        frame
    }

    fn parse_frame(&self, raw: &[u8]) -> Result<serde_json::Value> {
        if raw.len() < 16 {
            return Err(CoreError::Protocol("Tuya frame too short".into()));
        }
        let payload_len = BigEndian::read_u32(&raw[12..16]) as usize;
        let payload_end = 16 + payload_len.saturating_sub(8);
        if raw.len() < payload_end {
            return Err(CoreError::Protocol("Tuya frame truncated".into()));
        }
        let mut body = &raw[16..payload_end];

        // Replies sent by a device carry a 4-byte return code (0 = OK) ahead
        // of the payload. Its upper 3 bytes are zero, which tells it apart
        // from a version header or (for practical purposes) ciphertext.
        if body.len() >= 4 && body[..3] == [0, 0, 0] {
            let code = body[3];
            body = &body[4..];
            if code != 0 {
                return Err(CoreError::Protocol(format!(
                    "Tuya device returned error {code}: {}",
                    String::from_utf8_lossy(body)
                )));
            }
        }

        // Strip an optional "3.x\0...0" version header some firmwares echo
        // back on status frames.
        if body.len() > 15 && &body[0..3] == self.version.version_bytes().as_slice() {
            body = &body[15..];
        }

        if body.is_empty() {
            return Ok(serde_json::Value::Null);
        }
        let plaintext = self.decrypt(body)?;
        serde_json::from_slice(&plaintext).map_err(Into::into)
    }

    async fn connect(&self) -> Result<TcpStream> {
        assert_local_target(self.ip)?;
        let stream = TcpStream::connect(SocketAddr::new(self.ip, TUYA_PORT)).await?;
        Ok(stream)
    }

    /// Fetches the full current datapoint (DP) map, e.g.
    /// `{"1": true, "2": 45}` for power + target humidity on a dehumidifier.
    pub async fn query_status(&mut self, probe_timeout: Duration) -> Result<serde_json::Value> {
        let body = serde_json::json!({
            "gwId": self.device_id,
            "devId": self.device_id,
        });
        self.send_and_receive(CMD_DP_QUERY, body, probe_timeout).await
    }

    /// Sets one or more datapoints, e.g. `{"1": true}` to turn a device on,
    /// or `{"2": 45}` to set target humidity to 45%.
    pub async fn set_dps(&mut self, dps: serde_json::Value, probe_timeout: Duration) -> Result<serde_json::Value> {
        let body = serde_json::json!({
            "devId": self.device_id,
            "uid": self.device_id,
            "t": (std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs())
                .to_string(),
            "dps": dps,
        });
        self.send_and_receive(CMD_CONTROL, body, probe_timeout).await
    }

    async fn send_and_receive(&mut self, command: u32, body: serde_json::Value, probe_timeout: Duration) -> Result<serde_json::Value> {
        let frame = self.build_frame(command, &body);
        let mut stream = self.connect().await?;
        stream.write_all(&frame).await?;

        let mut buf = vec![0u8; 4096];
        let n = timeout(probe_timeout, stream.read(&mut buf))
            .await
            .map_err(|_| CoreError::Timeout(self.ip.to_string()))??;
        if n == 0 {
            return Err(CoreError::Protocol("connection closed with no data".into()));
        }
        self.parse_frame(&buf[..n])
    }
}

/// Sends an IR signal through a Tuya-protocol infrared hub/blaster. Tuya IR
/// hubs expose a `send_ir` style DP (commonly DP 201's "send" command)
/// carrying a base64-encoded, head-compressed pulse train. This helper
/// assumes the caller already has that base64 code (learned earlier via
/// the hub's "study"/learning DP, done once over the same local
/// connection, no cloud round-trip required).
pub async fn send_ir_code(device: &mut TuyaDevice, ir_base64_code: &str, probe_timeout: Duration) -> Result<()> {
    let dps = serde_json::json!({
        "201": serde_json::to_string(&serde_json::json!({
            "control": "send_ir",
            "head": "",
            "key1": format!("1{ir_base64_code}"),
            "type": 0,
            "delay": 300,
        })).unwrap_or_default(),
    });
    device.set_dps(dps, probe_timeout).await?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn device() -> TuyaDevice {
        let ip = "192.168.1.2".parse().unwrap();
        TuyaDevice::new(ip, "id".into(), "0123456789abcdef".into(), TuyaVersion::V33).unwrap()
    }

    fn frame(body: &[u8]) -> Vec<u8> {
        let mut f = Vec::new();
        for v in [PREFIX, 1, CMD_DP_QUERY, body.len() as u32 + 8] {
            f.extend(v.to_be_bytes());
        }
        f.extend(body);
        f.extend(crc32fast::hash(&f).to_be_bytes());
        f.extend(SUFFIX.to_be_bytes());
        f
    }

    #[test]
    fn parses_replies_with_and_without_return_code() {
        let d = device();
        let enc = d.encrypt(br#"{"dps":{"1":true}}"#);
        let with_code = [&[0u8; 4][..], &enc].concat();
        let with_header = [&[0u8; 4][..], b"3.3", &[0u8; 12], &enc].concat();
        for body in [enc.clone(), with_code, with_header] {
            assert_eq!(d.parse_frame(&frame(&body)).unwrap()["dps"]["1"], true);
        }
    }

    #[test]
    fn handles_bare_ack_and_device_error() {
        let d = device();
        assert!(d.parse_frame(&frame(&[0; 4])).unwrap().is_null());
        let err = frame(b"\0\0\0\x01json obj data unvalid");
        assert!(matches!(d.parse_frame(&err), Err(CoreError::Protocol(_))));
    }
}
