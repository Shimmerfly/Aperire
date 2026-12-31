use std::collections::HashSet;

pub fn normalize_path(path: &str) -> String {
    let trimmed = path.trim();
    if trimmed.is_empty() || trimmed == "." || trimmed == ".." {
        return String::new();
    }
    if is_already_normalized(trimmed) {
        return trimmed.to_owned();
    }
    let clean = trimmed.replace('\\', "/");
    let mut stack: Vec<&str> = Vec::with_capacity(8);
    for part in clean.split('/') {
        if part.is_empty() || part == "." {
            continue;
        }
        if part == ".." {
            stack.pop();
        } else {
            stack.push(part);
        }
    }
    stack.join("/")
}

fn is_already_normalized(s: &str) -> bool {
    if s.starts_with('/') || s.ends_with('/') || s.starts_with("./") || s.starts_with("../") {
        return false;
    }
    let bytes = s.as_bytes();
    for (i, &b) in bytes.iter().enumerate() {
        if b == b'\\' {
            return false;
        }
        if b == b'/' && i + 1 < bytes.len() && (bytes[i + 1] == b'/' || bytes[i + 1] == b'.') {
            return false;
        }
    }
    true
}

pub fn resolve_relative(base_dir: &str, relative_path: &str) -> String {
    let trimmed_rel = relative_path.trim();
    if trimmed_rel.is_empty() {
        return normalize_path(base_dir);
    }
    let trimmed_base = base_dir.trim();
    if trimmed_base.is_empty() {
        return normalize_path(trimmed_rel);
    }
    normalize_path(&format!("{trimmed_base}/{trimmed_rel}"))
}

pub fn safe_decode_url(path: &str) -> String {
    if !path.contains('%') {
        return path.to_owned();
    }
    let bytes = path.as_bytes();
    let len = bytes.len();
    let mut out = String::with_capacity(len);
    let mut buf = Vec::with_capacity(len.min(64));
    let mut i = 0;
    while i < len {
        if bytes[i] == b'%'
            && i + 2 < len
            && let (Some(h1), Some(h2)) = (hex_digit(bytes[i + 1]), hex_digit(bytes[i + 2]))
        {
            buf.clear();
            buf.push((h1 << 4) | h2);
            i += 3;
            while i + 2 < len
                && bytes[i] == b'%'
                && let (Some(d1), Some(d2)) = (hex_digit(bytes[i + 1]), hex_digit(bytes[i + 2]))
            {
                buf.push((d1 << 4) | d2);
                i += 3;
            }
            out.push_str(&String::from_utf8_lossy(&buf));
            continue;
        }
        let Some(ch) = path[i..].chars().next() else {
            break;
        };
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

pub fn encode_path_segments(path: &str) -> String {
    let normalized = normalize_path(path);
    if normalized.is_empty() {
        return String::new();
    }
    const HEX: &[u8; 16] = b"0123456789ABCDEF";
    let mut out = String::with_capacity(normalized.len() + 16);
    let mut utf8_buf = [0u8; 4];
    for ch in normalized.chars() {
        if is_safe_uri_path_char(ch) {
            out.push(ch);
        } else {
            let encoded = ch.encode_utf8(&mut utf8_buf);
            for &b in encoded.as_bytes() {
                out.push('%');
                out.push(char::from(HEX[(b >> 4) as usize]));
                out.push(char::from(HEX[(b & 0x0F) as usize]));
            }
        }
    }
    out
}

fn hex_digit(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn is_safe_uri_path_char(ch: char) -> bool {
    ch.is_ascii_alphanumeric()
        || matches!(
            ch,
            '/' | '-'
                | '_'
                | '.'
                | '~'
                | '!'
                | '$'
                | '&'
                | '('
                | ')'
                | '*'
                | '+'
                | ','
                | ';'
                | '='
                | ':'
                | '@'
        )
}

pub fn normalize_language_tag(raw: Option<&str>) -> Option<String> {
    let raw = raw?;
    let cleaned = raw
        .replace(['\r', '\n'], " ")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");
    if cleaned.is_empty() {
        return None;
    }
    let first_token = cleaned
        .split(|c: char| matches!(c, ',' | '，' | ';' | '；' | '/') || c.is_whitespace())
        .find(|s| !s.is_empty())?;
    let parts: Vec<&str> = first_token
        .split(['-', '_'])
        .filter(|s| !s.is_empty())
        .collect();
    if parts.is_empty() {
        return None;
    }
    let raw_primary = parts[0].to_ascii_lowercase();
    let primary = map_iso3_to_iso1(&raw_primary).unwrap_or(raw_primary.as_str());
    if matches!(primary, "und" | "zxx" | "mis" | "mul")
        || !primary.bytes().all(|b| b.is_ascii_alphabetic())
        || !(2..=3).contains(&primary.len())
    {
        return None;
    }
    if parts.len() == 1 {
        return Some(primary.to_owned());
    }
    let mut normalized = Vec::with_capacity(parts.len());
    normalized.push(primary.to_owned());
    let mut in_extension = false;
    for &sub in &parts[1..] {
        if !(1..=8).contains(&sub.len()) || !sub.bytes().all(|b| b.is_ascii_alphanumeric()) {
            return None;
        }
        if in_extension {
            normalized.push(sub.to_ascii_lowercase());
        } else if sub.len() == 1 {
            in_extension = true;
            normalized.push(sub.to_ascii_lowercase());
        } else if sub.len() == 2 && sub.bytes().all(|b| b.is_ascii_alphabetic()) {
            normalized.push(sub.to_ascii_uppercase());
        } else if sub.len() == 4 && sub.bytes().all(|b| b.is_ascii_alphabetic()) {
            let mut s = sub.to_ascii_lowercase();
            if let Some(first) = s.get_mut(0..1) {
                first.make_ascii_uppercase();
            }
            normalized.push(s);
        } else {
            normalized.push(sub.to_ascii_lowercase());
        }
    }
    Some(normalized.join("-"))
}

fn map_iso3_to_iso1(code: &str) -> Option<&'static str> {
    Some(match code {
        "alb" | "sqi" => "sq",
        "ara" => "ar",
        "arm" | "hye" => "hy",
        "aze" => "az",
        "baq" | "eus" => "eu",
        "bel" => "be",
        "ben" => "bn",
        "bos" => "bs",
        "bul" => "bg",
        "bur" | "mya" => "my",
        "cat" => "ca",
        "chi" | "zho" => "zh",
        "cze" | "ces" => "cs",
        "dan" => "da",
        "dut" | "nld" => "nl",
        "eng" => "en",
        "est" => "et",
        "fin" => "fi",
        "fre" | "fra" => "fr",
        "geo" | "kat" => "ka",
        "ger" | "deu" => "de",
        "gre" | "ell" => "el",
        "heb" | "iw" => "he",
        "hin" => "hi",
        "hrv" => "hr",
        "hun" => "hu",
        "ice" | "isl" => "is",
        "ind" | "in" => "id",
        "ita" => "it",
        "jpn" | "jp" => "ja",
        "kor" => "ko",
        "lat" => "la",
        "lav" => "lv",
        "lit" => "lt",
        "mac" | "mkd" => "mk",
        "mao" | "mri" => "mi",
        "may" | "msa" => "ms",
        "mo" | "ron" | "rum" => "ro",
        "nob" => "nb",
        "nno" => "nn",
        "nor" => "no",
        "per" | "fas" => "fa",
        "pol" => "pl",
        "por" => "pt",
        "rus" => "ru",
        "slo" | "slk" => "sk",
        "slv" => "sl",
        "spa" => "es",
        "srp" => "sr",
        "swe" => "sv",
        "tha" => "th",
        "tib" | "bod" => "bo",
        "tur" => "tr",
        "ukr" => "uk",
        "urd" => "ur",
        "vie" => "vi",
        "wel" | "cym" => "cy",
        "yid" | "ji" => "yi",
        _ => return None,
    })
}

pub fn normalize_name_list(names: impl IntoIterator<Item = String>) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for raw in names {
        let cleaned = clean_single_line(&raw);
        if let Some(c) = cleaned
            && seen.insert(c.clone())
        {
            out.push(c);
        }
    }
    out
}

pub fn clean_single_line(raw: &str) -> Option<String> {
    let cleaned = raw
        .replace(['\r', '\n'], " ")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");
    (!cleaned.is_empty()).then_some(cleaned)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_and_resolves_archive_paths_safely() {
        assert_eq!(
            normalize_path("OEBPS\\Text/../Images//cover.png"),
            "OEBPS/Images/cover.png"
        );
        assert_eq!(normalize_path("../../etc/passwd"), "etc/passwd");
        assert_eq!(
            resolve_relative("OEBPS/Text", "../Styles/main.css"),
            "OEBPS/Styles/main.css"
        );
        assert_eq!(
            safe_decode_url("OEBPS/%E4%B8%AD%E6%96%87%201.xhtml"),
            "OEBPS/中文 1.xhtml"
        );
        assert_eq!(
            encode_path_segments("OEBPS/中文 1.xhtml"),
            "OEBPS/%E4%B8%AD%E6%96%87%201.xhtml"
        );
        assert_eq!(
            normalize_language_tag(Some("zh_hant_tw")).as_deref(),
            Some("zh-Hant-TW")
        );
        assert_eq!(normalize_language_tag(Some("eng")).as_deref(), Some("en"));
        assert_eq!(normalize_language_tag(Some("und")), None);
    }
}
