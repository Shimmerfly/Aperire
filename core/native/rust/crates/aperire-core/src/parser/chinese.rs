use crate::parser::chinese_tables::{MAP_BASE, MAP_LEN, S2T_TABLE, T2S_TABLE};
use std::sync::LazyLock;

static T2S_DIRECT: LazyLock<Box<[u16]>> = LazyLock::new(|| build_direct_map(T2S_TABLE));
static S2T_DIRECT: LazyLock<Box<[u16]>> = LazyLock::new(|| build_direct_map(S2T_TABLE));

fn build_direct_map(table: &[(u16, u16)]) -> Box<[u16]> {
    let mut map = vec![0u16; MAP_LEN].into_boxed_slice();
    for &(k, v) in table {
        if let Some(slot) = map.get_mut(k.wrapping_sub(MAP_BASE) as usize)
            && k >= MAP_BASE
        {
            *slot = v;
        }
    }
    map
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ChineseConversionMode {
    None,
    ToSimplified,
    ToTraditional,
}

pub fn contains_cjk_ideograph(text: &str) -> bool {
    text.chars().any(is_cjk_ideograph)
}

#[inline]
fn is_cjk_ideograph(ch: char) -> bool {
    let cp = ch as u32;
    (0x4E00..=0x9FFF).contains(&cp)
        || (0x3400..=0x4DBF).contains(&cp)
        || (0xF900..=0xFAFF).contains(&cp)
}

#[inline]
fn lookup_direct(map: &[u16], cp: u32) -> Option<char> {
    if !(0x3400..0xA000).contains(&cp) {
        return None;
    }
    let v = map[(cp - 0x3400) as usize];
    if v == 0 {
        None
    } else {
        char::from_u32(u32::from(v))
    }
}

fn convert_chinese_into(out: &mut String, text: &str, map: &[u16]) {
    if text.is_ascii() {
        out.push_str(text);
        return;
    }
    let mut copy_from = 0usize;
    for (byte_idx, ch) in text.char_indices() {
        if let Some(mapped) = lookup_direct(map, ch as u32) {
            if byte_idx > copy_from {
                out.push_str(&text[copy_from..byte_idx]);
            }
            out.push(mapped);
            copy_from = byte_idx + ch.len_utf8();
        }
    }
    if copy_from < text.len() {
        out.push_str(&text[copy_from..]);
    }
}

pub fn convert_chinese_text(text: &str, mode: ChineseConversionMode) -> String {
    if mode == ChineseConversionMode::None || text.is_empty() {
        return text.to_owned();
    }
    let map = match mode {
        ChineseConversionMode::None => return text.to_owned(),
        ChineseConversionMode::ToSimplified => &*T2S_DIRECT,
        ChineseConversionMode::ToTraditional => &*S2T_DIRECT,
    };
    let mut out = String::with_capacity(text.len());
    convert_chinese_into(&mut out, text, map);
    out
}

pub fn convert_chinese_html(html: &str, mode: ChineseConversionMode) -> String {
    if mode == ChineseConversionMode::None || html.is_empty() {
        return html.to_owned();
    }
    let map = match mode {
        ChineseConversionMode::None => return html.to_owned(),
        ChineseConversionMode::ToSimplified => &*T2S_DIRECT,
        ChineseConversionMode::ToTraditional => &*S2T_DIRECT,
    };
    convert_html_text_nodes_into(html, |out, segment| convert_chinese_into(out, segment, map))
}

fn convert_html_text_nodes_into<F>(html: &str, mut transform: F) -> String
where
    F: FnMut(&mut String, &str),
{
    if html.is_empty() {
        return String::new();
    }
    let bytes = html.as_bytes();
    let len = bytes.len();
    let mut out = String::with_capacity(len);
    let mut i = 0usize;
    let mut text_start = 0usize;
    let mut raw_text_end_tag: Option<&'static str> = None;

    while i < len {
        if let Some(end_tag) = raw_text_end_tag {
            let Some(close_rel) = find_ascii_case_insensitive(&bytes[i..], end_tag.as_bytes())
            else {
                out.push_str(&html[i..]);
                return out;
            };
            let close_idx = i + close_rel;
            let search_gt_from = close_idx + end_tag.len();
            let next_idx = memchr::memchr(b'>', &bytes[search_gt_from..])
                .map_or(len, |rel| search_gt_from + rel + 1);
            out.push_str(&html[i..next_idx]);
            i = next_idx;
            text_start = next_idx;
            raw_text_end_tag = None;
            continue;
        }

        let Some(rel) = memchr::memchr2(b'<', b'&', &bytes[i..]) else {
            break;
        };
        i += rel;
        let b = bytes[i];
        if b == b'<' {
            if i > text_start {
                transform(&mut out, &html[text_start..i]);
            }
            if bytes[i..].starts_with(b"<!--") {
                let next_idx =
                    find_bytes(&bytes[i + 4..], b"-->").map_or(len, |rel_end| i + 4 + rel_end + 3);
                out.push_str(&html[i..next_idx]);
                i = next_idx;
                text_start = next_idx;
            } else if bytes[i..].starts_with(b"<![CDATA[") {
                let next_idx =
                    find_bytes(&bytes[i + 9..], b"]]>").map_or(len, |rel_end| i + 9 + rel_end + 3);
                out.push_str(&html[i..next_idx]);
                i = next_idx;
                text_start = next_idx;
            } else {
                let next_idx = find_tag_end(bytes, i).map_or(len, |end| end + 1);
                out.push_str(&html[i..next_idx]);
                raw_text_end_tag = detect_raw_text_end_tag(bytes, i, next_idx);
                i = next_idx;
                text_start = next_idx;
            }
            continue;
        }

        if let Some(entity_end) = find_html_entity_end(bytes, i) {
            if i > text_start {
                transform(&mut out, &html[text_start..i]);
            }
            out.push_str(&html[i..=entity_end]);
            i = entity_end + 1;
            text_start = i;
            continue;
        }

        i += 1;
    }

    if len > text_start {
        transform(&mut out, &html[text_start..len]);
    }
    out
}

fn find_bytes(haystack: &[u8], needle: &[u8]) -> Option<usize> {
    if needle.len() <= 2 {
        return haystack.windows(needle.len()).position(|w| w == needle);
    }
    let mut offset = 0usize;
    let last = haystack.len().checked_sub(needle.len())?;
    while offset <= last {
        let rel = memchr::memchr(needle[0], &haystack[offset..=last])?;
        let idx = offset + rel;
        if haystack[idx + 1..idx + needle.len()] == needle[1..] {
            return Some(idx);
        }
        offset = idx + 1;
    }
    None
}

fn find_ascii_case_insensitive(haystack: &[u8], needle: &[u8]) -> Option<usize> {
    if needle.len() <= 1 {
        return None;
    }
    let mut offset = 0usize;
    let last = haystack.len().checked_sub(needle.len())?;
    let b0 = needle[0];
    while offset <= last {
        let rel = if b0.is_ascii_alphabetic() {
            memchr::memchr2(
                b0.to_ascii_lowercase(),
                b0.to_ascii_uppercase(),
                &haystack[offset..=last],
            )
        } else {
            memchr::memchr(b0, &haystack[offset..=last])
        }?;
        let idx = offset + rel;
        if haystack[idx + 1..idx + needle.len()].eq_ignore_ascii_case(&needle[1..]) {
            return Some(idx);
        }
        offset = idx + 1;
    }
    None
}

fn find_tag_end(bytes: &[u8], start: usize) -> Option<usize> {
    let mut i = start + 1;
    let mut quote = 0u8;
    while i < bytes.len() {
        let b = bytes[i];
        if quote != 0 {
            if b == quote {
                quote = 0;
            }
        } else if b == b'"' || b == b'\'' {
            quote = b;
        } else if b == b'>' {
            return Some(i);
        }
        i += 1;
    }
    None
}

fn detect_raw_text_end_tag(
    bytes: &[u8],
    tag_start: usize,
    tag_end_exclusive: usize,
) -> Option<&'static str> {
    if tag_end_exclusive - tag_start < 7 || bytes[tag_start + 1] == b'/' {
        return None;
    }
    let mut last_before_close = tag_end_exclusive - 2;
    while last_before_close > tag_start && bytes[last_before_close].is_ascii_whitespace() {
        last_before_close -= 1;
    }
    if last_before_close > tag_start && bytes[last_before_close] == b'/' {
        return None;
    }
    let mut name_end = tag_start + 1;
    while name_end < tag_end_exclusive - 1 && bytes[name_end].is_ascii_alphabetic() {
        name_end += 1;
    }
    let tag_name = &bytes[tag_start + 1..name_end];
    if tag_name.eq_ignore_ascii_case(b"script") {
        Some("</script")
    } else if tag_name.eq_ignore_ascii_case(b"style") {
        Some("</style")
    } else {
        None
    }
}

fn find_html_entity_end(bytes: &[u8], amp_index: usize) -> Option<usize> {
    let max_end = (bytes.len() - 1).min(amp_index + 12);
    let mut i = amp_index + 1;
    if i <= max_end && bytes[i] == b'#' {
        i += 1;
        if i <= max_end && (bytes[i] == b'x' || bytes[i] == b'X') {
            i += 1;
        }
    }
    let body_start = i;
    while i <= max_end {
        let b = bytes[i];
        if b == b';' {
            return (i > body_start).then_some(i);
        }
        if !b.is_ascii_alphanumeric() {
            return None;
        }
        i += 1;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn converts_only_html_text_nodes_preserving_1_to_1_char_length() {
        let html = r#"<section class="mr-chapter" data-title="繁體屬性"><style>.正文 { content: "繁體樣式"; }</style><p id="段落">&nbsp;這是&amp;測試<span>內容</span><!-- 註釋繁體 --></p><script>const msg = "繁體腳本";</script><p>Plain English 123</p></section>"#;
        let simplified = convert_chinese_html(html, ChineseConversionMode::ToSimplified);
        assert_eq!(simplified.chars().count(), html.chars().count());
        assert!(simplified.contains(r#"data-title="繁體屬性""#));
        assert!(simplified.contains(r#"<style>.正文 { content: "繁體樣式"; }</style>"#));
        assert!(simplified.contains(r#"id="段落""#));
        assert!(simplified.contains(r#"&nbsp;这是&amp;测试<span>内容</span>"#));
        assert!(simplified.contains("<!-- 註釋繁體 -->"));
        assert!(simplified.contains(r#"<script>const msg = "繁體腳本";</script>"#));
    }
}
