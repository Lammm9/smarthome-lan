//! Xiaomi "miIO" local LAN protocol.
//!
//! Wire format (all big-endian):
//! ```text
//! offset  size  field
//! 0       2     magic = 0x2131
//! 2       2     packet length (including header)
//! 4       4     unknown / reserved (0xFFFFFFFF on hello packets)
//! 8       4     device id
//! 12      4     stamp (seconds-since-epoch-like counter the device echoes)
//! 16      16    md5 checksum (also doubles as the AES-CBC IV on the wire)
//! 32      N     AES-128-CBC encrypted JSON payload (0 length on hello)
//! ```
//! The AES key and IV are both derived from the 16-byte device *token*
//! (obtained locally from the device, e.g. via its physical reset+pairing
//! flow or extracted from local backup — never from Xiaomi's cloud):
//!   key = MD5(token)
//!   iv  = MD5(key || token)
//!
//! This module only ever sends UDP datagrams to the IP address the caller
//! supplies, which must already have passed `network::guard::assert_local_target`.

use std::net::{IpAddr, SocketAddr};
use std::time::Duration;

use byteorder::{BigEndian, ByteOrder};
use cbc::cipher::{block_padding::Pkcs7, BlockDecryptMut, BlockEncryptMut, KeyIvInit};
use md5::{Digest, Md5};
use tokio::net::UdpSocket;
use tokio::time::timeout;

use crate::error::{CoreError, Result};
use crate::network::guard::assert_local_target;

const MIIO_PORT: u16 = 54321;
const MAGIC: u16 = 0x2131;

type Aes128CbcEnc = cbc::Encryptor<aes::Aes128>;
type Aes128CbcDec = cbc::Decryptor<aes::Aes128>;

#[derive(Clone)]
pub struct MiioToken {
    pub bytes: [u8; 16],
}

impl MiioToken {
    pub fn from_hex(s: &str) -> Result<Self> {
        let v = hex::decode(s).map_err(|e| CoreError::InvalidInput(format!("bad token hex: {e}")))?;
        if v.len() != 16 {
            return Err(CoreError::InvalidInput("miIO token must be 16 bytes".into()));
        }
        let mut bytes = [0u8; 16];
        bytes.copy_from_slice(&v);
        Ok(Self { bytes })
    }

    fn key(&self) -> [u8; 16] {
        let mut h = Md5::new();
        h.update(self.bytes);
        h.finalize().into()
    }

    fn iv(&self) -> [u8; 16] {
        let key = self.key();
        let mut h = Md5::new();
        h.update(key);
        h.update(self.bytes);
        h.finalize().into()
    }
}

/// A connected session to one miIO device. Holds the device id + stamp
/// learned from the handshake so subsequent requests are accepted.
pub struct MiioSession {
    ip: IpAddr,
    token: MiioToken,
    device_id: [u8; 4],
    stamp_base: u32,
    stamp_at: std::time::Instant,
    request_id: u32,
}

impl MiioSession {
    /// Performs the UDP "hello" handshake to learn the device id + stamp.
    pub async fn handshake(ip: IpAddr, token: MiioToken, probe_timeout: Duration) -> Result<Self> {
        assert_local_target(ip)?;
        let sock = UdpSocket::bind("0.0.0.0:0").await?;
        let mut hello = [0xffu8; 32];
        BigEndian::write_u16(&mut hello[0..2], MAGIC);
        BigEndian::write_u16(&mut hello[2..4], 32);
        sock.send_to(&hello, SocketAddr::new(ip, MIIO_PORT)).await?;

        let mut buf = [0u8; 64];
        let n = timeout(probe_timeout, sock.recv(&mut buf))
            .await
            .map_err(|_| CoreError::Timeout(ip.to_string()))??;
        if n < 32 {
            return Err(CoreError::Protocol("handshake reply too short".into()));
        }
        let mut device_id = [0u8; 4];
        device_id.copy_from_slice(&buf[8..12]);
        let stamp_base = BigEndian::read_u32(&buf[12..16]);

        Ok(Self {
            ip,
            token,
            device_id,
            stamp_base,
            stamp_at: std::time::Instant::now(),
            request_id: 0,
        })
    }

    fn current_stamp(&self) -> u32 {
        self.stamp_base.wrapping_add(self.stamp_at.elapsed().as_secs() as u32)
    }

    /// Sends a miIO JSON-RPC method call (e.g. `{"method":"set_power","params":["on"]}`)
    /// and returns the decrypted JSON response.
    pub async fn call(&mut self, method: &str, params: serde_json::Value, probe_timeout: Duration) -> Result<serde_json::Value> {
        assert_local_target(self.ip)?;
        self.request_id = self.request_id.wrapping_add(1);
        let body = serde_json::json!({
            "id": self.request_id,
            "method": method,
            "params": params,
        });
        let plaintext = serde_json::to_vec(&body)?;

        let key = self.token.key();
        let iv = self.token.iv();
        let encryptor = Aes128CbcEnc::new(&key.into(), &iv.into());
        let ciphertext = encryptor.encrypt_padded_vec_mut::<Pkcs7>(&plaintext);

        let total_len = 32 + ciphertext.len();
        let mut packet = vec![0u8; total_len];
        BigEndian::write_u16(&mut packet[0..2], MAGIC);
        BigEndian::write_u16(&mut packet[2..4], total_len as u16);
        packet[4..8].copy_from_slice(&[0, 0, 0, 0]);
        packet[8..12].copy_from_slice(&self.device_id);
        BigEndian::write_u32(&mut packet[12..16], self.current_stamp());

        // checksum field is computed over the whole packet with the
        // checksum bytes themselves zeroed, then MD5'd together with the
        // token per the miIO spec.
        packet[32..].copy_from_slice(&ciphertext);
        let mut h = Md5::new();
        h.update(&packet[0..16]);
        h.update(self.token.bytes);
        h.update(&packet[32..]);
        let checksum: [u8; 16] = h.finalize().into();
        packet[16..32].copy_from_slice(&checksum);

        let sock = UdpSocket::bind("0.0.0.0:0").await?;
        sock.send_to(&packet, SocketAddr::new(self.ip, MIIO_PORT)).await?;

        let mut buf = [0u8; 2048];
        let n = timeout(probe_timeout, sock.recv(&mut buf))
            .await
            .map_err(|_| CoreError::Timeout(self.ip.to_string()))??;
        self.decrypt_response(&buf[..n])
    }

    fn decrypt_response(&self, raw: &[u8]) -> Result<serde_json::Value> {
        if raw.len() < 32 {
            return Err(CoreError::Protocol("response too short".into()));
        }
        let ciphertext = &raw[32..];
        if ciphertext.is_empty() {
            return Ok(serde_json::Value::Null);
        }
        let key = self.token.key();
        let iv = self.token.iv();
        let decryptor = Aes128CbcDec::new(&key.into(), &iv.into());
        let plaintext = decryptor
            .decrypt_padded_vec_mut::<Pkcs7>(ciphertext)
            .map_err(|_| CoreError::CryptoFailure(self.ip.to_string()))?;
        let value: serde_json::Value = serde_json::from_slice(&plaintext)?;
        Ok(value)
    }
}
