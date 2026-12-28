use aperire_parser::xml_tree::parse_xml;
use hmac::{Hmac, Mac};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, HashSet};

type HmacSha256 = Hmac<Sha256>;

const AWS_ALGORITHM: &str = "AWS4-HMAC-SHA256";
const AWS_SERVICE: &str = "s3";
const AWS_TERMINATOR: &str = "aws4_request";
const HEX_UPPER: &[u8; 16] = b"0123456789ABCDEF";
const HEX_LOWER: &[u8; 16] = b"0123456789abcdef";

pub fn aws_uri_encode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = String::with_capacity(bytes.len());
    for &b in bytes {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push('%');
            out.push(HEX_UPPER[(b >> 4) as usize] as char);
            out.push(HEX_UPPER[(b & 0x0F) as usize] as char);
        }
    }
    out
}

pub fn sha256_hex_lower(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    bytes_to_hex_lower(&digest)
}

fn bytes_to_hex_lower(bytes: &[u8]) -> String {
    let mut out = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX_LOWER[(b >> 4) as usize] as char);
        out.push(HEX_LOWER[(b & 0x0F) as usize] as char);
    }
    out
}

fn hmac_sha256(key: &[u8], data: &[u8]) -> Vec<u8> {
    let mut mac = HmacSha256::new_from_slice(key).expect("HMAC accepts any key size");
    mac.update(data);
    mac.finalize().into_bytes().to_vec()
}

/// Computes AWS SigV4 `Authorization` header value using pure Rust HMAC-SHA256.
#[allow(clippy::too_many_arguments)]
pub fn compute_s3_sigv4_authorization(
    access_key_id: &str,
    secret_access_key: &str,
    region: &str,
    method: &str,
    canonical_uri: &str,
    canonical_query: &str,
    host_header: &str,
    payload_hash: &str,
    amz_date: &str,
    date_stamp: &str,
    extra_headers: &[(String, String)],
) -> String {
    let mut headers_to_sign: BTreeMap<String, String> = BTreeMap::new();
    headers_to_sign.insert("host".to_owned(), host_header.to_owned());
    headers_to_sign.insert("x-amz-content-sha256".to_owned(), payload_hash.to_owned());
    headers_to_sign.insert("x-amz-date".to_owned(), amz_date.to_owned());

    for (name, value) in extra_headers {
        let k = name.trim().to_ascii_lowercase();
        let v = collapse_spaces(value.trim());
        headers_to_sign.insert(k, v);
    }

    let mut canonical_headers = String::with_capacity(256);
    let mut signed_headers = String::with_capacity(128);
    for (i, (k, v)) in headers_to_sign.iter().enumerate() {
        canonical_headers.push_str(k);
        canonical_headers.push(':');
        canonical_headers.push_str(v);
        canonical_headers.push('\n');
        if i > 0 {
            signed_headers.push(';');
        }
        signed_headers.push_str(k);
    }

    let method_upper = method.to_ascii_uppercase();
    let canonical_request = format!(
        "{method_upper}\n{canonical_uri}\n{canonical_query}\n{canonical_headers}\n{signed_headers}\n{payload_hash}"
    );
    let credential_scope = format!("{date_stamp}/{region}/{AWS_SERVICE}/{AWS_TERMINATOR}");
    let req_hash = sha256_hex_lower(canonical_request.as_bytes());
    let string_to_sign = format!("{AWS_ALGORITHM}\n{amz_date}\n{credential_scope}\n{req_hash}");

    let k_secret = format!("AWS4{secret_access_key}");
    let k_date = hmac_sha256(k_secret.as_bytes(), date_stamp.as_bytes());
    let k_region = hmac_sha256(&k_date, region.as_bytes());
    let k_service = hmac_sha256(&k_region, AWS_SERVICE.as_bytes());
    let signing_key = hmac_sha256(&k_service, AWS_TERMINATOR.as_bytes());
    let signature = bytes_to_hex_lower(&hmac_sha256(&signing_key, string_to_sign.as_bytes()));

    format!(
        "{AWS_ALGORITHM} Credential={}/{credential_scope}, SignedHeaders={signed_headers}, Signature={signature}",
        access_key_id.trim()
    )
}

fn collapse_spaces(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut prev_ws = false;
    for ch in s.chars() {
        if ch.is_whitespace() {
            if !prev_ws {
                out.push(' ');
                prev_ws = true;
            }
        } else {
            out.push(ch);
            prev_ws = false;
        }
    }
    out
}

// ---------------------------------------------------------------------------
// S3 ListObjectsV2 XML parser (quick-xml, zero W3C DOM)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct S3ObjectSummary {
    pub key: String,
    pub size: i64,
    pub last_modified_millis: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct S3ListObjectsV2Page {
    pub objects: Vec<S3ObjectSummary>,
    pub common_prefixes: Vec<String>,
    pub is_truncated: bool,
    pub next_continuation_token: Option<String>,
}

pub fn parse_s3_list_objects_v2_xml(xml: &str) -> S3ListObjectsV2Page {
    if xml.trim().is_empty() {
        return S3ListObjectsV2Page {
            objects: Vec::new(),
            common_prefixes: Vec::new(),
            is_truncated: false,
            next_continuation_token: None,
        };
    }

    let doc = parse_xml(xml);
    let root = doc
        .find_first_local("ListBucketResult")
        .or_else(|| doc.element_children().next())
        .unwrap_or(&doc);

    let is_truncated = root
        .first_child_local("IsTruncated")
        .is_some_and(|n| n.text().trim().eq_ignore_ascii_case("true"));
    let next_continuation_token = root
        .first_child_local("NextContinuationToken")
        .map(|n| n.text())
        .filter(|s| !s.trim().is_empty());

    let mut objects = Vec::new();
    let mut contents = Vec::new();
    root.find_all_local("Contents", &mut contents);
    for elem in contents {
        let key = elem
            .first_child_local("Key")
            .map(|n| n.text())
            .unwrap_or_default();
        if key.is_empty() {
            continue;
        }
        let size = elem
            .first_child_local("Size")
            .and_then(|n| n.text().trim().parse::<i64>().ok())
            .unwrap_or(0);
        let last_modified_millis = elem
            .first_child_local("LastModified")
            .and_then(|n| parse_iso8601_utc_millis(n.text().trim()))
            .unwrap_or(0);
        objects.push(S3ObjectSummary {
            key,
            size,
            last_modified_millis,
        });
    }

    let mut common_prefixes = Vec::new();
    let mut cp_nodes = Vec::new();
    root.find_all_local("CommonPrefixes", &mut cp_nodes);
    for elem in cp_nodes {
        if let Some(p) = elem
            .first_child_local("Prefix")
            .map(|n| n.text())
            .filter(|s| !s.is_empty())
        {
            common_prefixes.push(p);
        }
    }

    S3ListObjectsV2Page {
        objects,
        common_prefixes,
        is_truncated,
        next_continuation_token,
    }
}

// ---------------------------------------------------------------------------
// WebDAV PROPFIND XML parser (quick-xml, zero W3C DOM)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct WebDavFileEntry {
    pub id_or_path: String,
    pub name: String,
    pub is_directory: bool,
    pub size: i64,
    pub last_modified_millis: i64,
    pub display_path: String,
}

pub fn parse_webdav_propfind_xml(
    xml: &str,
    base_url_encoded_path: &str,
    requested_path_from_base: &str,
) -> Vec<WebDavFileEntry> {
    if xml.trim().is_empty() {
        return Vec::new();
    }
    let doc = parse_xml(xml);

    let decoded_base = percent_decode_path(base_url_encoded_path)
        .trim_end_matches('/')
        .to_owned();
    let norm_req = requested_path_from_base.trim().trim_matches('/');
    let requested_full = match (decoded_base.is_empty(), norm_req.is_empty()) {
        (true, true) => String::new(),
        (true, false) => format!("/{norm_req}"),
        (false, true) => decoded_base.clone(),
        (false, false) => format!("{decoded_base}/{norm_req}"),
    };
    let requested_full = requested_full.trim_end_matches('/');

    let mut response_nodes = Vec::new();
    doc.find_all_local("response", &mut response_nodes);
    let mut entries = Vec::new();
    let mut seen_paths = HashSet::new();

    for resp in response_nodes {
        let Some(raw_href) = resp
            .find_first_local("href")
            .map(|n| n.text().trim().to_owned())
            .filter(|s| !s.is_empty())
        else {
            continue;
        };

        let path_only = extract_url_path(&raw_href);
        let is_trailing_slash = path_only.ends_with('/');
        let decoded_href = percent_decode_path(path_only)
            .trim_end_matches('/')
            .to_owned();

        if decoded_href.eq_ignore_ascii_case(requested_full) {
            continue;
        }

        let relative_to_base = if decoded_base.is_empty() {
            decoded_href.clone()
        } else if decoded_href.eq_ignore_ascii_case(&decoded_base) {
            continue;
        } else if decoded_href.len() > decoded_base.len()
            && decoded_href[..decoded_base.len()].eq_ignore_ascii_case(&decoded_base)
            && decoded_href.as_bytes()[decoded_base.len()] == b'/'
        {
            decoded_href[decoded_base.len()..].to_owned()
        } else {
            decoded_href.clone()
        };

        let rel_with_slash = if relative_to_base.starts_with('/') {
            relative_to_base
        } else {
            format!("/{relative_to_base}")
        };
        let clean_rel = rel_with_slash.trim_end_matches('/').to_owned();
        if clean_rel.is_empty() || !seen_paths.insert(clean_rel.clone()) {
            continue;
        }

        let is_collection = resp.find_first_local("collection").is_some() || is_trailing_slash;
        let size = resp
            .find_first_local("getcontentlength")
            .and_then(|n| n.text().trim().parse::<i64>().ok())
            .unwrap_or(0);
        let last_modified_millis = resp
            .find_first_local("getlastmodified")
            .map(|n| n.text().trim().to_owned())
            .and_then(|s| parse_rfc1123_or_iso_millis(&s))
            .unwrap_or(0);

        let fallback_name = clean_rel.rsplit('/').next().unwrap_or("");
        let display_name = resp
            .find_first_local("displayname")
            .map(|n| n.text().trim().to_owned())
            .filter(|s| !s.is_empty() && !s.contains('/'))
            .unwrap_or_else(|| fallback_name.to_owned());
        if display_name.trim().is_empty() {
            continue;
        }

        entries.push(WebDavFileEntry {
            id_or_path: clean_rel.clone(),
            name: display_name,
            is_directory: is_collection,
            size: if is_collection { 0 } else { size },
            last_modified_millis,
            display_path: clean_rel,
        });
    }

    entries.sort_by(|a, b| {
        b.is_directory
            .cmp(&a.is_directory)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });
    entries
}

fn extract_url_path(raw_href: &str) -> &str {
    let after_scheme = if let Some(idx) = raw_href.find("://") {
        let rest = &raw_href[idx + 3..];
        match rest.find('/') {
            Some(slash) => &rest[slash..],
            None => "/",
        }
    } else {
        raw_href
    };
    after_scheme
        .split('?')
        .next()
        .unwrap_or(after_scheme)
        .split('#')
        .next()
        .unwrap_or(after_scheme)
}

fn percent_decode_path(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%'
            && i + 2 < bytes.len()
            && let (Some(hi), Some(lo)) = (hex_val(bytes[i + 1]), hex_val(bytes[i + 2]))
        {
            out.push((hi << 4) | lo);
            i += 3;
            continue;
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8(out).unwrap_or_else(|_| input.to_owned())
}

#[inline]
fn hex_val(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

/// Zero-dependency UTC civil date -> epoch milliseconds (Howard Hinnant algorithm).
fn civil_to_epoch_millis(y: i64, m: u32, d: u32, hh: u32, mm: u32, ss: u32, ms: u32) -> Option<i64> {
    if !(1..=12).contains(&m) || !(1..=31).contains(&d) || hh > 23 || mm > 59 || ss > 60 {
        return None;
    }
    let y_adj = y - i64::from(m <= 2);
    let era = if y_adj >= 0 { y_adj } else { y_adj - 399 } / 400;
    let yoe = (y_adj - era * 400) as u64;
    let m_u = u64::from(m);
    let doy = (153 * (if m_u > 2 { m_u - 3 } else { m_u + 9 }) + 2) / 5 + u64::from(d) - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    let days = era * 146_097 + doe as i64 - 719_468;
    let secs = days * 86_400 + i64::from(hh) * 3600 + i64::from(mm) * 60 + i64::from(ss);
    Some(secs * 1000 + i64::from(ms))
}

fn parse_iso8601_utc_millis(s: &str) -> Option<i64> {
    // Expected: YYYY-MM-DDTHH:MM:SS(.sss)?Z
    let b = s.as_bytes();
    if b.len() < 20 || b[4] != b'-' || b[7] != b'-' || (b[10] != b'T' && b[10] != b't') {
        return None;
    }
    let y: i64 = s[0..4].parse().ok()?;
    let m: u32 = s[5..7].parse().ok()?;
    let d: u32 = s[8..10].parse().ok()?;
    let hh: u32 = s[11..13].parse().ok()?;
    let mm: u32 = s[14..16].parse().ok()?;
    let ss: u32 = s[17..19].parse().ok()?;
    let mut ms = 0u32;
    let rest = &s[19..];
    if let Some(after_dot) = rest.strip_prefix('.') {
        let digits: String = after_dot.chars().take_while(|c| c.is_ascii_digit()).collect();
        if !digits.is_empty() {
            let mut padded = digits;
            while padded.len() < 3 {
                padded.push('0');
            }
            ms = padded[..3].parse().unwrap_or(0);
        }
    }
    civil_to_epoch_millis(y, m, d, hh, mm, ss, ms)
}

fn parse_rfc1123_or_iso_millis(s: &str) -> Option<i64> {
    if let Some(ts) = parse_iso8601_utc_millis(s) {
        return Some(ts);
    }
    // RFC 1123: "Sun, 06 Nov 1994 08:49:37 GMT"
    let after_comma = s.split_once(',').map_or(s, |(_, r)| r).trim();
    let parts: Vec<&str> = after_comma.split_whitespace().collect();
    if parts.len() < 4 {
        return None;
    }
    let d: u32 = parts[0].parse().ok()?;
    let m: u32 = match parts[1].to_ascii_lowercase().as_str() {
        "jan" => 1,
        "feb" => 2,
        "mar" => 3,
        "apr" => 4,
        "may" => 5,
        "jun" => 6,
        "jul" => 7,
        "aug" => 8,
        "sep" => 9,
        "oct" => 10,
        "nov" => 11,
        "dec" => 12,
        _ => return None,
    };
    let y: i64 = parts[2].parse().ok()?;
    let t: Vec<&str> = parts[3].split(':').collect();
    if t.len() != 3 {
        return None;
    }
    let hh: u32 = t[0].parse().ok()?;
    let mm: u32 = t[1].parse().ok()?;
    let ss: u32 = t[2].parse().ok()?;
    civil_to_epoch_millis(y, m, d, hh, mm, ss, 0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sigv4_matches_aws_official_vector() {
        let auth = compute_s3_sigv4_authorization(
            "AKIAIOSFODNN7EXAMPLE",
            "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            "us-east-1",
            "GET",
            "/test.txt",
            "",
            "examplebucket.s3.amazonaws.com",
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            "20130524T000000Z",
            "20130524",
            &[("Range".to_owned(), "bytes=0-9".to_owned())],
        );
        assert_eq!(
            auth,
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41"
        );
    }

    #[test]
    fn s3_list_objects_v2_and_webdav_propfind_parse_accurately() {
        let s3_xml = r#"<?xml version="1.0" encoding="UTF-8"?>
        <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
          <IsTruncated>true</IsTruncated>
          <NextContinuationToken>token-page-2</NextContinuationToken>
          <Contents>
            <Key>Library/Dune.epub</Key>
            <LastModified>2026-03-15T12:30:00.000Z</LastModified>
            <Size>2048576</Size>
          </Contents>
          <CommonPrefixes><Prefix>Library/SciFi/</Prefix></CommonPrefixes>
        </ListBucketResult>"#;
        let page = parse_s3_list_objects_v2_xml(s3_xml);
        assert!(page.is_truncated);
        assert_eq!(page.next_continuation_token.as_deref(), Some("token-page-2"));
        assert_eq!(page.common_prefixes, vec!["Library/SciFi/"]);
        assert_eq!(page.objects.len(), 1);
        assert_eq!(page.objects[0].key, "Library/Dune.epub");
        assert_eq!(page.objects[0].size, 2048576);
        assert_eq!(page.objects[0].last_modified_millis, 1_773_577_800_000);

        let dav_xml = r#"<?xml version="1.0" encoding="utf-8"?>
        <d:multistatus xmlns:d="DAV:">
          <d:response><d:href>/dav/Books/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
          <d:response><d:href>/dav/Books/Dune%201.epub</d:href><d:propstat><d:prop><d:getcontentlength>4096</d:getcontentlength><d:getlastmodified>Sun, 06 Nov 1994 08:49:37 GMT</d:getlastmodified></d:prop></d:propstat></d:response>
        </d:multistatus>"#;
        let dav = parse_webdav_propfind_xml(dav_xml, "/dav", "Books");
        assert_eq!(dav.len(), 1);
        assert_eq!(dav[0].id_or_path, "/Books/Dune 1.epub");
        assert_eq!(dav[0].size, 4096);
        assert_eq!(dav[0].last_modified_millis, 784_111_777_000);
    }
}
