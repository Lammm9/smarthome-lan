pub mod guard;
pub mod scanner;

use std::net::Ipv4Addr;

use crate::error::Result;
use crate::network::scanner::SubnetRange;

/// Enumerates this device's own local network interfaces and derives the
/// /24 (or interface-reported prefix) subnet(s) to offer as default scan
/// targets. Loopback and non-IPv4 interfaces are skipped.
pub fn local_subnets() -> Result<Vec<SubnetRange>> {
    let mut out = Vec::new();
    for iface in if_addrs::get_if_addrs()? {
        if iface.is_loopback() {
            continue;
        }
        if let std::net::IpAddr::V4(ip) = iface.ip() {
            if ip.is_private() {
                out.push(SubnetRange {
                    base: ip,
                    prefix_len: 24,
                });
            }
        }
    }
    out.dedup_by_key(|r| r.base.octets()[0..3].to_vec());
    Ok(out)
}

/// Parses a user-supplied CIDR string like "192.168.1.0/24" into a
/// `SubnetRange`, rejecting anything that isn't private space.
pub fn parse_cidr(input: &str) -> Result<SubnetRange> {
    let (ip_part, prefix_part) = input
        .split_once('/')
        .ok_or_else(|| crate::error::CoreError::InvalidInput(format!("expected CIDR, got {input}")))?;
    let ip: Ipv4Addr = ip_part
        .parse()
        .map_err(|_| crate::error::CoreError::InvalidInput(format!("bad IPv4: {ip_part}")))?;
    let prefix: u8 = prefix_part
        .parse()
        .map_err(|_| crate::error::CoreError::InvalidInput(format!("bad prefix: {prefix_part}")))?;
    // Anything wider than /22 means thousands of probes; above /30 there is
    // nothing to sweep.
    if !(22..=30).contains(&prefix) {
        return Err(crate::error::CoreError::InvalidInput(format!(
            "prefix phải từ /22 đến /30, nhận /{prefix}"
        )));
    }
    guard::assert_local_target(std::net::IpAddr::V4(ip))?;
    Ok(SubnetRange { base: ip, prefix_len: prefix })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn limits_cidr_prefix() {
        assert!(parse_cidr("192.168.1.0/24").is_ok());
        for bad in ["192.168.1.0/0", "10.0.0.0/8", "192.168.1.0/32", "192.168.1.0/40"] {
            assert!(parse_cidr(bad).is_err(), "{bad}");
        }
    }
}
