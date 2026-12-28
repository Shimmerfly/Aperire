use sha2::{Digest, Sha256};

pub fn is_host_allowed(host: &str, allowed_domains: &[String]) -> bool {
    let normalized = host.trim().to_ascii_lowercase();
    if normalized.is_empty() {
        return false;
    }
    allowed_domains.iter().any(|allowed| {
        let domain = allowed.trim().to_ascii_lowercase();
        let domain = domain.trim_start_matches('.');
        !domain.is_empty()
            && (normalized == domain
                || (normalized.len() > domain.len()
                    && normalized.ends_with(domain)
                    && normalized.as_bytes()[normalized.len() - domain.len() - 1] == b'.'))
    })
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
