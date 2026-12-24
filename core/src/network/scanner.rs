//! LAN discovery: a plain subnet sweep (TCP connect probes on known
//! device ports) plus mDNS/SSDP listening. No cloud lookups, ever —
//! every candidate address is validated through `guard::assert_local_target`
//! before it is touched.

use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::time::Duration;

use tokio::net::{TcpStream, UdpSocket};
use tokio::time::timeout;

use crate::error::Result;
use crate::network::guard::assert_local_target;

/// Ports we probe when sweeping a subnet. 54321 = Xiaomi miIO UDP,
/// 6667/6668 = Tuya local TCP (version dependent).
pub const MIIO_PORT: u16 = 54321;
pub const TUYA_PORT_LEGACY: u16 = 6667;
pub const TUYA_PORT: u16 = 6668;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DeviceKind {
    XiaomiMiio,
    TuyaLocal,
    Unknown,
}

#[derive(Debug, Clone)]
pub struct DiscoveredDevice {
    pub ip: IpAddr,
    pub kind: DeviceKind,
    /// Raw bytes received during the discovery probe, if any — used later
    /// to pull the device id out of a miIO hello packet.
    pub hello_payload: Option<Vec<u8>>,
    /// Tuya `gwId` or miIO device id (hex), when the device told us.
    pub device_id: Option<String>,
    /// Tuya protocol version (e.g. "3.3"), when announced.
    pub version: Option<String>,
}

/// Describes the subnet to sweep, e.g. 192.168.1.0/24. Only ever
/// constructed from a user-supplied local range or from this device's own
/// interface address — see `network::local_subnets()`.
#[derive(Debug, Clone, Copy)]
pub struct SubnetRange {
    pub base: Ipv4Addr,
    pub prefix_len: u8, // e.g. 24
}

impl SubnetRange {
    pub fn hosts(&self) -> Vec<Ipv4Addr> {
        let base_u32 = u32::from(self.base);
        let host_bits = 32 - self.prefix_len as u32;
        let count = if host_bits >= 32 { 0 } else { 1u32 << host_bits };
        let network = base_u32 & (!0u32 << host_bits);
        (1..count.saturating_sub(1))
            .map(|i| Ipv4Addr::from(network + i))
            .collect()
    }
}

/// Sweeps every host in `range`, probing the miIO and Tuya local ports with
/// a short timeout. Runs probes concurrently but bounded, so it's fast on
/// a /24 without hammering the network.
pub async fn sweep_subnet(range: SubnetRange, probe_timeout: Duration) -> Vec<DiscoveredDevice> {
    use futures_lite_probe::join_bounded;

    let hosts = range.hosts();
    let tasks = hosts.into_iter().map(|h| async move {
        let ip = IpAddr::V4(h);
        if assert_local_target(ip).is_err() {
            return None;
        }
        probe_host(ip, probe_timeout).await
    });

    join_bounded(tasks, 64).await.into_iter().flatten().collect()
}

async fn probe_host(ip: IpAddr, probe_timeout: Duration) -> Option<DiscoveredDevice> {
    // Tuya: a plain TCP connect on 6668 (or legacy 6667) succeeding is a
    // strong signal of a Tuya local-mode device.
    for port in [TUYA_PORT, TUYA_PORT_LEGACY] {
        let addr = SocketAddr::new(ip, port);
        // NOTE: `timeout(..).await` is Ok(Err(_)) on "connection refused";
        // only Ok(Ok(_)) means the port is really open.
        if matches!(timeout(probe_timeout, TcpStream::connect(addr)).await, Ok(Ok(_))) {
            return Some(DiscoveredDevice {
                ip,
                kind: DeviceKind::TuyaLocal,
                hello_payload: None,
                device_id: None,
                version: None,
            });
        }
    }

    // Xiaomi miIO: send a "hello" UDP probe and see if anything answers
    // with the expected 32-byte header.
    if let Some(payload) = miio_hello_probe(ip, probe_timeout).await {
        let device_id = Some(hex::encode(&payload[8..12]));
        return Some(DiscoveredDevice {
            ip,
            kind: DeviceKind::XiaomiMiio,
            hello_payload: Some(payload),
            device_id,
            version: None,
        });
    }

    None
}

/// The miIO discovery "hello" packet: a fixed 32-byte magic header full of
/// 0xFF. A real device replies with its device id + an 8-byte stamp, which
/// `protocols::miio` later uses to derive the session key from the token.
pub async fn miio_hello_probe(ip: IpAddr, probe_timeout: Duration) -> Option<Vec<u8>> {
    assert_local_target(ip).ok()?;
    let sock = UdpSocket::bind("0.0.0.0:0").await.ok()?;
    let hello: [u8; 32] = {
        let mut buf = [0xffu8; 32];
        buf[0] = 0x21;
        buf[1] = 0x31;
        buf[2] = 0x00;
        buf[3] = 0x20; // packet length = 32
        buf
    };
    sock.send_to(&hello, SocketAddr::new(ip, MIIO_PORT)).await.ok()?;
    let mut buf = [0u8; 512];
    match timeout(probe_timeout, sock.recv(&mut buf)).await {
        Ok(Ok(n)) if n >= 32 && buf[0] == 0x21 && buf[1] == 0x31 => Some(buf[..n].to_vec()),
        _ => None,
    }
}

/// Passive Tuya discovery: devices broadcast a small JSON blob
/// (`ip`, `gwId`, `version`, ...) every few seconds on UDP 6666 (plain,
/// v3.1) and 6667 (AES-128-ECB, key = MD5("yGAdlopoPVldABfn"), v3.3+).
/// This is the reliable way to tell a real Tuya device from any other host.
pub async fn tuya_udp_listen(window: Duration) -> Vec<DiscoveredDevice> {
    use ecb::cipher::{block_padding::Pkcs7, BlockDecryptMut, KeyInit};
    use md5::{Digest, Md5};

    let mut sockets = Vec::new();
    for port in [6666u16, 6667u16] {
        if let Ok(sock) = bind_reuse_udp(port) {
            sockets.push((port, sock));
        }
    }
    if sockets.is_empty() {
        return Vec::new();
    }
    let key: [u8; 16] = Md5::digest(b"yGAdlopoPVldABfn").into();

    let mut found: Vec<DiscoveredDevice> = Vec::new();
    let deadline = tokio::time::Instant::now() + window;
    let mut tasks = Vec::new();
    for (port, sock) in sockets {
        tasks.push(tokio::spawn(async move {
            let mut out = Vec::new();
            let mut buf = [0u8; 1024];
            loop {
                let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
                if remaining.is_zero() {
                    break;
                }
                let Ok(Ok((n, from))) = timeout(remaining, sock.recv_from(&mut buf)).await else { break };
                out.push((port, from.ip(), buf[..n].to_vec()));
            }
            out
        }));
    }
    for t in tasks {
        let Ok(packets) = t.await else { continue };
        for (port, from, data) in packets {
            // frame: 55aa | seq | cmd | len | retcode(4) | payload | crc(4) | 0000aa55
            if data.len() < 28 || data[..4] != [0x00, 0x00, 0x55, 0xaa] {
                continue;
            }
            let payload = &data[20..data.len() - 8];
            let json_bytes: Vec<u8> = if port == 6666 {
                payload.to_vec()
            } else {
                match ecb::Decryptor::<aes::Aes128>::new((&key).into())
                    .decrypt_padded_vec_mut::<Pkcs7>(payload)
                {
                    Ok(v) => v,
                    Err(_) => continue,
                }
            };
            let Ok(v) = serde_json::from_slice::<serde_json::Value>(&json_bytes) else { continue };
            let Some(gw) = v.get("gwId").and_then(|x| x.as_str()) else { continue };
            let ip = v.get("ip").and_then(|x| x.as_str()).and_then(|x| x.parse().ok()).unwrap_or(from);
            if assert_local_target(ip).is_err() || found.iter().any(|d| d.device_id.as_deref() == Some(gw)) {
                continue;
            }
            found.push(DiscoveredDevice {
                ip,
                kind: DeviceKind::TuyaLocal,
                hello_payload: None,
                device_id: Some(gw.to_string()),
                version: v.get("version").and_then(|x| x.as_str()).map(str::to_string),
            });
        }
    }
    found
}

fn bind_reuse_udp(port: u16) -> std::io::Result<UdpSocket> {
    use socket2::{Domain, Protocol, Socket, Type};
    let s = Socket::new(Domain::IPV4, Type::DGRAM, Some(Protocol::UDP))?;
    s.set_reuse_address(true)?;
    s.set_nonblocking(true)?;
    s.bind(&SocketAddr::from(([0, 0, 0, 0], port)).into())?;
    UdpSocket::from_std(s.into())
}

/// Best-effort mDNS listen for `_miio._udp` / Tuya-style announcements on
/// 224.0.0.251:5353. Purely passive — never resolves a hostname out to the
/// public internet.
pub async fn mdns_listen(window: Duration) -> Result<Vec<IpAddr>> {
    let socket = UdpSocket::bind("0.0.0.0:5353").await?;
    socket.join_multicast_v4(Ipv4Addr::new(224, 0, 0, 251), Ipv4Addr::UNSPECIFIED)?;
    let mut found = Vec::new();
    let mut buf = [0u8; 2048];
    let deadline = tokio::time::Instant::now() + window;
    loop {
        let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
        if remaining.is_zero() {
            break;
        }
        match timeout(remaining, socket.recv_from(&mut buf)).await {
            Ok(Ok((_n, from))) => {
                if assert_local_target(from.ip()).is_ok() {
                    found.push(from.ip());
                }
            }
            _ => break,
        }
    }
    found.dedup();
    Ok(found)
}

/// Small inline replacement for a bounded concurrent join so we don't pull
/// in a whole extra crate just for this.
mod futures_lite_probe {
    use std::future::Future;

    pub async fn join_bounded<T, F>(tasks: impl IntoIterator<Item = F>, bound: usize) -> Vec<T>
    where
        F: Future<Output = T> + Send + 'static,
        T: Send + 'static,
    {
        use tokio::sync::Semaphore;
        use std::sync::Arc;

        let sem = Arc::new(Semaphore::new(bound));
        let mut handles = Vec::new();
        for task in tasks {
            let permit = sem.clone().acquire_owned().await.unwrap();
            handles.push(tokio::spawn(async move {
                let r = task.await;
                drop(permit);
                r
            }));
        }
        let mut out = Vec::with_capacity(handles.len());
        for h in handles {
            if let Ok(v) = h.await {
                out.push(v);
            }
        }
        out
    }
}
