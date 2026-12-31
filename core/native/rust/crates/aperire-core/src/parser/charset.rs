use encoding_rs::Encoding;
use std::sync::LazyLock;

const SCORE_WINDOW_BYTES: usize = 8192;
const MIN_PLAUSIBLE_SCORE_PER_BYTE: f64 = 1.2;

static XML_ENCODING_DECL_REGEX: LazyLock<regex::bytes::Regex> = LazyLock::new(|| {
    regex::bytes::Regex::new(r#"(?i)<\?xml[^>]*?encoding\s*=\s*["']([^"']+)["']"#)
        .expect("valid XML encoding regex")
});

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CharsetKind {
    Utf8,
    Utf16Le,
    Utf16Be,
    Gb18030,
    ShiftJis,
    Big5,
    EucJp,
    EucKr,
    Windows1251,
    Koi8R,
    Windows1252,
}

impl CharsetKind {
    pub fn canonical_name(self) -> &'static str {
        match self {
            Self::Utf8 => "UTF-8",
            Self::Utf16Le => "UTF-16LE",
            Self::Utf16Be => "UTF-16BE",
            Self::Gb18030 => "GB18030",
            Self::ShiftJis => "Shift_JIS",
            Self::Big5 => "Big5",
            Self::EucJp => "EUC-JP",
            Self::EucKr => "EUC-KR",
            Self::Windows1251 => "windows-1251",
            Self::Koi8R => "KOI8-R",
            Self::Windows1252 => "windows-1252",
        }
    }

    pub fn encoding(self) -> &'static Encoding {
        match self {
            Self::Utf8 => encoding_rs::UTF_8,
            Self::Utf16Le => encoding_rs::UTF_16LE,
            Self::Utf16Be => encoding_rs::UTF_16BE,
            Self::Gb18030 => encoding_rs::GB18030,
            Self::ShiftJis => encoding_rs::SHIFT_JIS,
            Self::Big5 => encoding_rs::BIG5,
            Self::EucJp => encoding_rs::EUC_JP,
            Self::EucKr => encoding_rs::EUC_KR,
            Self::Windows1251 => encoding_rs::WINDOWS_1251,
            Self::Koi8R => encoding_rs::KOI8_R,
            Self::Windows1252 => encoding_rs::WINDOWS_1252,
        }
    }
}

pub fn resolve_encoding(name: &str) -> &'static Encoding {
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return encoding_rs::UTF_8;
    }
    Encoding::for_label(trimmed.as_bytes()).unwrap_or(encoding_rs::UTF_8)
}

pub fn canonical_charset_name(enc: &'static Encoding) -> &'static str {
    if enc == encoding_rs::UTF_8 {
        "UTF-8"
    } else if enc == encoding_rs::UTF_16LE {
        "UTF-16LE"
    } else if enc == encoding_rs::UTF_16BE {
        "UTF-16BE"
    } else if enc == encoding_rs::GB18030 || enc == encoding_rs::GBK {
        "GB18030"
    } else if enc == encoding_rs::SHIFT_JIS {
        "Shift_JIS"
    } else if enc == encoding_rs::BIG5 {
        "Big5"
    } else if enc == encoding_rs::EUC_JP {
        "EUC-JP"
    } else if enc == encoding_rs::EUC_KR {
        "EUC-KR"
    } else if enc == encoding_rs::WINDOWS_1251 {
        "windows-1251"
    } else if enc == encoding_rs::KOI8_R {
        "KOI8-R"
    } else if enc == encoding_rs::WINDOWS_1252 {
        "windows-1252"
    } else {
        enc.name()
    }
}

pub fn trim_incomplete_utf8_trailing_bytes(bytes: &[u8]) -> usize {
    let size = bytes.len();
    if size == 0 {
        return 0;
    }
    let mut i = size;
    let mut continuation_count = 0usize;
    while i > 0 && continuation_count < 3 && (bytes[i - 1] & 0xC0) == 0x80 {
        continuation_count += 1;
        i -= 1;
    }
    if i > 0 {
        let lead_idx = i - 1;
        let lead = bytes[lead_idx];
        let needed = if (lead & 0xE0) == 0xC0 {
            1
        } else if (lead & 0xF0) == 0xE0 {
            2
        } else if (lead & 0xF8) == 0xF0 {
            3
        } else {
            0
        };
        if needed > 0 && continuation_count < needed {
            return lead_idx;
        }
    }
    size
}

pub fn is_valid_utf8(bytes: &[u8]) -> bool {
    std::str::from_utf8(bytes).is_ok()
}

pub fn has_utf8_bom(bytes: &[u8]) -> bool {
    bytes.len() >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF
}

pub fn detect_xml_declared_encoding(bytes: &[u8], sample_len: usize) -> Option<&'static Encoding> {
    let sample = bytes.get(..bytes.len().min(sample_len))?;
    if sample.is_empty() {
        return None;
    }
    let caps = XML_ENCODING_DECL_REGEX.captures(sample)?;
    let label = std::str::from_utf8(caps.get(1)?.as_bytes()).ok()?.trim();
    Encoding::for_label(label.as_bytes())
}

pub fn decode_strict(bytes: &[u8], enc: &'static Encoding, trim_trailing: bool) -> Option<String> {
    if bytes.is_empty() {
        return Some(String::new());
    }
    let max_trim = if trim_trailing {
        3.min(bytes.len().saturating_sub(1))
    } else {
        0
    };
    for trim in 0..=max_trim {
        let slice = &bytes[..bytes.len() - trim];
        if enc == encoding_rs::UTF_8 {
            if let Ok(s) = std::str::from_utf8(slice) {
                return Some(s.to_owned());
            }
            continue;
        }
        if let Some(decoded) = enc.decode_without_bom_handling_and_without_replacement(slice) {
            return Some(decoded.into_owned());
        }
    }
    None
}

pub fn decode_lenient(bytes: &[u8], enc: &'static Encoding) -> String {
    let (decoded, _) = enc.decode_without_bom_handling(bytes);
    decoded.into_owned()
}

pub fn detect_legacy_charset(
    bytes: &[u8],
    trim_trailing: bool,
    require_full_strict_decode: bool,
) -> Option<CharsetKind> {
    if bytes.is_empty() {
        return None;
    }
    let first_non_ascii = bytes.iter().position(|&b| (b & 0x80) != 0);
    let Some(first_non_ascii) = first_non_ascii else {
        return Some(CharsetKind::Utf8);
    };

    let win_start = first_non_ascii.saturating_sub(64);
    let win_end = bytes.len().min(win_start + SCORE_WINDOW_BYTES);
    let window = &bytes[win_start..win_end];
    let non_ascii_bytes = window.iter().filter(|&&b| (b & 0x80) != 0).count();
    if non_ascii_bytes == 0 {
        return Some(CharsetKind::Utf8);
    }

    let allow_window_trim = trim_trailing || win_end < bytes.len();
    let needs_full_check = require_full_strict_decode && (win_start > 0 || win_end < bytes.len());

    const CANDIDATES: [CharsetKind; 8] = [
        CharsetKind::Gb18030,
        CharsetKind::ShiftJis,
        CharsetKind::Big5,
        CharsetKind::EucJp,
        CharsetKind::EucKr,
        CharsetKind::Windows1251,
        CharsetKind::Koi8R,
        CharsetKind::Windows1252,
    ];

    let mut best_kind: Option<CharsetKind> = None;
    let mut best_score = MIN_PLAUSIBLE_SCORE_PER_BYTE;

    for kind in CANDIDATES {
        let enc = kind.encoding();
        let Some(decoded_sample) = decode_strict(window, enc, allow_window_trim) else {
            continue;
        };
        if needs_full_check && decode_strict(bytes, enc, trim_trailing).is_none() {
            continue;
        }
        let score = score_candidate(kind, window, &decoded_sample, non_ascii_bytes);
        if score > best_score {
            best_score = score;
            best_kind = Some(kind);
        }
    }

    best_kind
}

pub fn detect_txt_charset(sample_bytes: &[u8]) -> CharsetKind {
    if sample_bytes.is_empty() || has_utf8_bom(sample_bytes) {
        return CharsetKind::Utf8;
    }
    if sample_bytes.len() >= 2 {
        if sample_bytes[0] == 0xFF && sample_bytes[1] == 0xFE {
            return CharsetKind::Utf16Le;
        }
        if sample_bytes[0] == 0xFE && sample_bytes[1] == 0xFF {
            return CharsetKind::Utf16Be;
        }
    }
    let valid_len = trim_incomplete_utf8_trailing_bytes(sample_bytes);
    if is_valid_utf8(&sample_bytes[..valid_len]) {
        return CharsetKind::Utf8;
    }
    detect_legacy_charset(sample_bytes, true, false).unwrap_or(CharsetKind::Gb18030)
}

fn score_candidate(kind: CharsetKind, window: &[u8], decoded: &str, non_ascii_bytes: usize) -> f64 {
    match kind {
        CharsetKind::Gb18030 => score_gb18030(window, non_ascii_bytes),
        CharsetKind::Big5 => score_big5(window, non_ascii_bytes),
        CharsetKind::ShiftJis | CharsetKind::EucJp => score_japanese(decoded, non_ascii_bytes),
        CharsetKind::EucKr => score_korean(decoded, non_ascii_bytes),
        CharsetKind::Windows1251 | CharsetKind::Koi8R => score_cyrillic(decoded, non_ascii_bytes),
        CharsetKind::Windows1252 => score_windows1252(decoded, non_ascii_bytes),
        _ => f64::NEG_INFINITY,
    }
}

fn score_gb18030(bytes: &[u8], non_ascii_bytes: usize) -> f64 {
    let mut points = 0.0;
    let mut i = 0;
    let end = bytes.len();
    while i < end {
        let b0 = bytes[i];
        if b0 < 0x80 {
            i += 1;
        } else if i + 1 >= end {
            break;
        } else {
            let b1 = bytes[i + 1];
            if (0x30..=0x39).contains(&b1) && i + 3 < end {
                points += 2.0;
                i += 4;
            } else {
                points += if (0xB0..=0xD7).contains(&b0) && (0xA1..=0xFE).contains(&b1) {
                    9.2
                } else if (0xA1..=0xA3).contains(&b0) && (0xA1..=0xFE).contains(&b1) {
                    9.0
                } else if (0xD8..=0xF7).contains(&b0) && (0xA1..=0xFE).contains(&b1) {
                    2.0
                } else {
                    1.0
                };
                i += 2;
            }
        }
    }
    points / non_ascii_bytes as f64
}

fn score_big5(bytes: &[u8], non_ascii_bytes: usize) -> f64 {
    let mut points = 0.0;
    let mut has_big5_distinct_trail = false;
    let mut i = 0;
    let end = bytes.len();
    while i < end {
        let b0 = bytes[i];
        if b0 < 0x80 {
            i += 1;
        } else if i + 1 >= end {
            break;
        } else {
            let b1 = bytes[i + 1];
            let is_low_trail = (0x40..=0x7E).contains(&b1);
            if is_low_trail || (0xA4..=0xAF).contains(&b0) {
                has_big5_distinct_trail = true;
            }
            let valid_trail = is_low_trail || (0xA1..=0xFE).contains(&b1);
            points += if (0xA4..=0xC6).contains(&b0) && valid_trail {
                9.0
            } else if (0xA1..=0xA3).contains(&b0) && valid_trail {
                8.8
            } else if (0xC9..=0xF9).contains(&b0) && valid_trail {
                2.0
            } else {
                0.5
            };
            i += 2;
        }
    }
    if has_big5_distinct_trail {
        points += 0.3 * non_ascii_bytes as f64;
    }
    points / non_ascii_bytes as f64
}

fn score_japanese(decoded: &str, non_ascii_bytes: usize) -> f64 {
    let mut points = 0.0;
    let mut kana_count = 0usize;
    for ch in decoded.chars() {
        let cp = ch as u32;
        if cp < 0x80 {
            continue;
        }
        points += match cp {
            0x3040..=0x30FF => {
                kana_count += 1;
                11.0
            }
            0x3000..=0x303F | 0xFF01..=0xFF60 => 9.0,
            0x4E00..=0x9FFF => 7.0,
            0xFF61..=0xFF9F => {
                kana_count += 1;
                2.5
            }
            _ => -4.0,
        };
    }
    if kana_count > 0 {
        points += kana_count as f64 * 0.5;
    }
    points / non_ascii_bytes as f64
}

fn score_korean(decoded: &str, non_ascii_bytes: usize) -> f64 {
    let mut points = 0.0;
    let mut hangul_count = 0usize;
    for ch in decoded.chars() {
        let cp = ch as u32;
        if cp < 0x80 {
            continue;
        }
        points += match cp {
            0xAC00..=0xD7AF => {
                hangul_count += 1;
                11.0
            }
            0x3000..=0x303F | 0xFF01..=0xFF60 => 8.0,
            0x4E00..=0x9FFF => 5.0,
            _ => -4.0,
        };
    }
    if hangul_count == 0 {
        return -1.0;
    }
    points / non_ascii_bytes as f64
}

const COMMON_RUSSIAN_LOWER: &str = "оеаинтсрвлкм";
const RUSSIAN_PUNCTUATION: &str = "«»—–…№\u{00A0}“”„";
const CP1252_TYPOGRAPHIC_PUNCT: &str = "‘’“”–—…«»\u{00A0}°€£¥©®±·";
const CP1252_COMMON_LETTERS: &str = "éèêëàâäáãåçíìîïñóòôöõúùûüýÿßœæÉÈÊËÀÂÄÁÃÅÇÍÌÎÏÑÓÒÔÖÕÚÙÛÜÝŸŒÆ";

fn score_cyrillic(decoded: &str, non_ascii_bytes: usize) -> f64 {
    let mut prev: Option<char> = None;
    let mut next_iter = decoded.chars();
    let mut cur = next_iter.next();
    let mut points = 0.0;
    let mut cyrillic_letter_count = 0usize;
    while let Some(c) = cur {
        let next = next_iter.next();
        let cp = c as u32;
        if cp >= 0x80 {
            let is_lower = ('\u{0430}'..='\u{045F}').contains(&c) || c == '\u{0491}';
            let is_upper = ('\u{0400}'..='\u{042F}').contains(&c) || c == '\u{0490}';
            if is_lower || is_upper {
                cyrillic_letter_count += 1;
            }
            let adj_ascii = prev.is_some_and(|p| p.is_ascii_alphabetic())
                || next.is_some_and(|n| n.is_ascii_alphabetic());
            points += if (is_lower || is_upper) && adj_ascii {
                -5.0
            } else if COMMON_RUSSIAN_LOWER.contains(c) {
                5.2
            } else if is_lower {
                4.2
            } else if is_upper {
                1.0
            } else if RUSSIAN_PUNCTUATION.contains(c) {
                2.5
            } else if (0x2500..=0x259F).contains(&cp) {
                -8.0
            } else {
                -6.0
            };
        }
        prev = cur;
        cur = next;
    }
    if cyrillic_letter_count == 0 || (non_ascii_bytes >= 2 && cyrillic_letter_count < 2) {
        return -1.0;
    }
    points / non_ascii_bytes as f64
}

fn score_windows1252(decoded: &str, non_ascii_bytes: usize) -> f64 {
    let mut prev: Option<char> = None;
    let mut next_iter = decoded.chars();
    let mut cur = next_iter.next();
    let mut points = 0.0;
    let mut non_ascii_letter_run = 0usize;
    while let Some(c) = cur {
        let next = next_iter.next();
        let cp = c as u32;
        if cp < 0x80 {
            if cp < 0x20 && c != '\t' && c != '\n' && c != '\r' {
                points -= 10.0;
            }
            non_ascii_letter_run = 0;
        } else if CP1252_TYPOGRAPHIC_PUNCT.contains(c) {
            points += 4.2;
            non_ascii_letter_run = 0;
        } else if CP1252_COMMON_LETTERS.contains(c) {
            non_ascii_letter_run += 1;
            let adj_ascii = prev.is_some_and(|p| p.is_ascii_alphabetic())
                || next.is_some_and(|n| n.is_ascii_alphabetic());
            points += if non_ascii_letter_run >= 3 {
                -4.0
            } else if adj_ascii {
                4.8
            } else {
                3.4
            };
        } else if c.is_alphabetic() {
            non_ascii_letter_run += 1;
            points += if non_ascii_letter_run >= 2 {
                -4.0
            } else {
                -0.5
            };
        } else {
            non_ascii_letter_run = 0;
            points -= 3.0;
        }
        prev = cur;
        cur = next;
    }
    points / non_ascii_bytes as f64
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_utf8_trims_incomplete_tail_and_detects_xml_encoding() {
        assert!(is_valid_utf8("你好".as_bytes()));
        assert!(!is_valid_utf8(&[0xED, 0xA0, 0x80]));

        let partial = "a你".as_bytes();
        assert_eq!(
            trim_incomplete_utf8_trailing_bytes(&partial[..partial.len() - 1]),
            1
        );

        let xml_gb = br#"<?xml version="1.0" encoding="GBK"?><FictionBook/>"#;
        assert_eq!(
            detect_xml_declared_encoding(xml_gb, 128),
            Some(encoding_rs::GBK)
        );

        let (gb_text, _, _) = encoding_rs::GB18030.encode("第一章 初见星海，微风拂过书页。");
        assert_eq!(detect_txt_charset(gb_text.as_ref()), CharsetKind::Gb18030);
    }
}
