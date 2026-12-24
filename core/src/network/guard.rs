//! Hard enforcement that this crate never talks to anything outside the
//! local/private network. Every socket connect in this codebase MUST pass
//! its target through `assert_local_target` first. This is the single
//! choke point that makes "100% offline, zero cloud traffic" a property of
//! the code rather than a promise in a README.

use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

use crate::error::{CoreError, Result};

/// Returns true if `ip` is within RFC1918 private space, loopback, or
/// link-local — i.e. it can only be reached without leaving the LAN.
pub fn is_private_or_link_local(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_v4(v4),
        IpAddr::V6(v6) => is_private_v6(v6),
    }
}

fn is_private_v4(ip: Ipv4Addr) -> bool {
    ip.is_private() // 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
        || ip.is_loopback() // 127.0.0.0/8
        || ip.is_link_local() // 169.254.0.0/16
        || ip.is_broadcast()
        || (ip.octets()[0] == 224) // multicast (mDNS/SSDP discovery range)
}

fn is_private_v6(ip: Ipv6Addr) -> bool {
    ip.is_loopback()
        || is_unique_local_v6(ip)
        || (ip.segments()[0] & 0xffc0 == 0xfe80) // link-local fe80::/10
        || ip.is_multicast()
}

fn is_unique_local_v6(ip: Ipv6Addr) -> bool {
    (ip.segments()[0] & 0xfe00) == 0xfc00 // fc00::/7
}

/// Call this before opening ANY socket in the application. Rejects the
/// connection attempt at the type level if the destination is not on the
/// local network, so a misconfigured device entry (or a bug) can never
/// cause an outbound call to a public / China-cloud endpoint.
pub fn assert_local_target(ip: IpAddr) -> Result<()> {
    if is_private_or_link_local(ip) {
        Ok(())
    } else {
        Err(CoreError::NonLocalAddressRejected(ip.to_string()))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn accepts_private_ranges() {
        assert!(assert_local_target("192.168.1.50".parse().unwrap()).is_ok());
        assert!(assert_local_target("10.0.0.5".parse().unwrap()).is_ok());
        assert!(assert_local_target("172.20.3.3".parse().unwrap()).is_ok());
        assert!(assert_local_target("169.254.1.1".parse().unwrap()).is_ok());
        assert!(assert_local_target("224.0.0.251".parse().unwrap()).is_ok()); // mDNS
    }

    #[test]
    fn rejects_public_ranges() {
        // A Xiaomi / Tuya cloud endpoint would resolve to something like this.
        assert!(assert_local_target("8.8.8.8".parse().unwrap()).is_err());
        assert!(assert_local_target("203.0.113.9".parse().unwrap()).is_err());
    }
}
