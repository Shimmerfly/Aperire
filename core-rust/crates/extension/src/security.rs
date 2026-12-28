use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::net::{Ipv4Addr, Ipv6Addr};

pub fn is_host_allowed(host: &str, allowed_domains: &[String]) -> bool {
    let normalized = host.trim().trim_start_matches('.').to_ascii_lowercase();
    if normalized.is_empty() {
        return false;
    }
    allowed_domains.iter().any(|allowed| {
        let domain = allowed.trim().trim_start_matches('.').to_ascii_lowercase();
        !domain.is_empty()
            && (normalized == domain
                || (normalized.len() > domain.len()
                    && normalized.ends_with(&domain)
                    && normalized.as_bytes()[normalized.len() - domain.len() - 1] == b'.'))
    })
}

pub fn compute_added_domains(previous: &[String], next: &[String]) -> Vec<String> {
    let prev_set: HashSet<String> = previous
        .iter()
        .map(|s| s.trim().to_ascii_lowercase().trim_start_matches('.').to_owned())
        .collect();
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for raw in next {
        let norm = raw
            .trim()
            .to_ascii_lowercase()
            .trim_start_matches('.')
            .to_owned();
        if !norm.is_empty() && !prev_set.contains(&norm) && seen.insert(norm.clone()) {
            out.push(norm);
        }
    }
    out
}

/// Returns `true` iff `ip_bytes` (4 bytes IPv4 or 16 bytes IPv6) represents a globally routable public IP.
pub fn is_public_ip_bytes(ip_bytes: &[u8]) -> bool {
    match ip_bytes.len() {
        4 => {
            let octets = [ip_bytes[0], ip_bytes[1], ip_bytes[2], ip_bytes[3]];
            let ip = Ipv4Addr::from(octets);
            let is_cgnat = octets[0] == 100 && (64..=127).contains(&octets[1]);
            let is_benchmark = octets[0] == 198 && (octets[1] == 18 || octets[1] == 19);
            !(ip.is_unspecified()
                || ip.is_loopback()
                || ip.is_private()
                || ip.is_link_local()
                || ip.is_multicast()
                || ip.is_broadcast()
                || octets[0] == 0
                || is_cgnat
                || is_benchmark)
        }
        16 => {
            let mut octets = [0u8; 16];
            octets.copy_from_slice(ip_bytes);
            let ip = Ipv6Addr::from(octets);
            if let Some(mapped) = ip.to_ipv4_mapped() {
                return is_public_ip_bytes(&mapped.octets());
            }
            let is_ula = (octets[0] & 0xFE) == 0xFC;
            let is_link_local = octets[0] == 0xFE && (octets[1] & 0xC0) == 0x80;
            let is_site_local = octets[0] == 0xFE && (octets[1] & 0xC0) == 0xC0;
            !(ip.is_unspecified()
                || ip.is_loopback()
                || ip.is_multicast()
                || is_ula
                || is_link_local
                || is_site_local)
        }
        _ => false,
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SessionCookieCheckItem {
    pub name: String,
    pub value: String,
    pub domain: String,
    pub expires_at: i64,
}

pub fn has_satisfied_session_cookies(
    cookies: &[SessionCookieCheckItem],
    cookie_domains: &[String],
    required_cookie_names: &[String],
    now_ms: i64,
) -> bool {
    if cookie_domains.is_empty() {
        return true;
    }
    let valid: Vec<&SessionCookieCheckItem> = cookies
        .iter()
        .filter(|c| {
            c.expires_at > now_ms
                && !c.value.trim().is_empty()
                && is_host_allowed(&c.domain, cookie_domains)
        })
        .collect();
    if valid.is_empty() {
        return false;
    }
    let required: HashSet<&str> = required_cookie_names
        .iter()
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .collect();
    if required.is_empty() {
        return true;
    }
    valid.iter().any(|c| required.contains(c.name.as_str()))
}

pub fn is_public_external_asset_host(host: &str) -> bool {
    let lower = host.trim().trim_end_matches('.').to_ascii_lowercase();
    if lower.is_empty() || !lower.contains('.') || lower.contains(':') {
        return false;
    }
    if lower == "localhost"
        || lower.ends_with(".localhost")
        || lower.ends_with(".local")
        || lower.ends_with(".internal")
    {
        return false;
    }
    if is_ipv4_literal(&lower) {
        return false;
    }
    true
}

fn is_ipv4_literal(s: &str) -> bool {
    let mut parts = 0usize;
    for part in s.split('.') {
        if part.is_empty() || part.len() > 3 || !part.bytes().all(|b| b.is_ascii_digit()) {
            return false;
        }
        parts += 1;
    }
    parts == 4
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut out = String::with_capacity(64);
    for b in digest {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    out
}

pub fn compare_extension_versions(a: &str, b: &str) -> i32 {
    let pa: Vec<u64> = a
        .split('.')
        .map(|s| {
            s.chars()
                .take_while(|c| c.is_ascii_digit())
                .collect::<String>()
                .parse::<u64>()
                .unwrap_or(0)
        })
        .collect();
    let pb: Vec<u64> = b
        .split('.')
        .map(|s| {
            s.chars()
                .take_while(|c| c.is_ascii_digit())
                .collect::<String>()
                .parse::<u64>()
                .unwrap_or(0)
        })
        .collect();
    let len = pa.len().max(pb.len());
    for i in 0..len {
        let va = pa.get(i).copied().unwrap_or(0);
        let vb = pb.get(i).copied().unwrap_or(0);
        if va != vb {
            return if va > vb { 1 } else { -1 };
        }
    }
    0
}
