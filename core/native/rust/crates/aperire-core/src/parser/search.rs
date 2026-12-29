use crate::model::{AperireError, Chapter};
use crate::parser::RandomAccessSource;
use crate::parser::archive::BookArchive;
use crate::parser::charset::{decode_lenient, resolve_encoding};
use crate::parser::chinese::{ChineseConversionMode, convert_chinese_text};
use crate::parser::pipeline::extract_blocks_from_raw_html_parts;
use crate::parser::xml_tree::decode_html_entities;
use memchr::memmem;
use rayon::prelude::*;
use std::borrow::Cow;
use unicode_normalization::UnicodeNormalization;

const SOFT_HYPHEN: char = '\u{00AD}';
const COMBINING_ACUTE: char = '\u{0301}';
const LEADING_CONTEXT_CHARS: usize = 14;
const TRAILING_CONTEXT_CHARS: usize = 48;
const MAX_START_SNAP_ADVANCE: usize = 6;
const MAX_CHAPTER_READ_BYTES: usize = 16 * 1024 * 1024;

#[derive(Debug, Clone, Copy)]
pub struct SearchOptions {
    pub match_case: bool,
    pub whole_word: bool,
    pub conversion_mode: ChineseConversionMode,
}

#[derive(Debug, Clone, PartialEq)]
pub struct SearchMatch {
    pub chapter_index: i32,
    pub chapter_title: String,
    pub block_index: i32,
    pub chapter_progress: f32,
    pub snippet: String,
    pub match_start_in_snippet: i32,
    pub match_end_in_snippet: i32,
    pub occurrence_index_in_block: i32,
    pub occurrence_index_in_chapter: i32,
}

#[derive(Debug, Clone, PartialEq)]
pub struct ChapterSearchResult {
    pub chapter_index: i32,
    pub chapter_title: String,
    pub match_count: i32,
    pub matches: Option<Vec<SearchMatch>>,
}

#[inline]
pub fn is_search_whitespace(c: char) -> bool {
    c.is_whitespace() || c == '\u{00A0}' || c == '\u{2007}' || c == '\u{202F}' || c == '\u{3000}'
}

#[inline]
fn is_cjk_or_ideograph(c: char) -> bool {
    let code = c as u32;
    (0x3040..=0x30FF).contains(&code)
        || (0x3400..=0x4DBF).contains(&code)
        || (0x4E00..=0x9FFF).contains(&code)
        || (0xAC00..=0xD7AF).contains(&code)
        || (0xF900..=0xFAFF).contains(&code)
        || (0xFF66..=0xFF9F).contains(&code)
}

#[inline]
fn is_combining_mark(c: char) -> bool {
    let code = c as u32;
    if code < 0x0300 {
        return false;
    }
    (0x0300..=0x036F).contains(&code)
        || (0x1AB0..=0x1AFF).contains(&code)
        || (0x1DC0..=0x1DFF).contains(&code)
        || (0x20D0..=0x20FF).contains(&code)
        || (0xFE20..=0xFE2F).contains(&code)
        || (0x0483..=0x0489).contains(&code)
        || (0x0591..=0x05BD).contains(&code)
        || (0x0610..=0x061A).contains(&code)
        || (0x064B..=0x065F).contains(&code)
        || (0x0900..=0x0903).contains(&code)
        || (0x093A..=0x094F).contains(&code)
        || (0x0951..=0x0957).contains(&code)
        || (0x0E31..=0x0E3A).contains(&code)
        || (0x0E47..=0x0E4E).contains(&code)
        || (0x302A..=0x302F).contains(&code)
        || (0x3099..=0x309A).contains(&code)
}

#[inline]
pub fn is_word_char(c: char) -> bool {
    if c == '_' || c.is_numeric() || is_combining_mark(c) {
        return true;
    }
    if !c.is_alphabetic() {
        return false;
    }
    !is_cjk_or_ideograph(c)
}

#[inline]
fn is_special_search_char(c: char) -> bool {
    matches!(c, SOFT_HYPHEN | COMBINING_ACUTE | 'ё' | 'Ё' | '\u{0130}')
}

#[inline]
fn fold_yo(c: char) -> char {
    match c {
        'ё' => 'е',
        'Ё' => 'Е',
        _ => c,
    }
}

struct ProjectedText<'a> {
    folded: Cow<'a, str>,
    char_orig_start: Option<Vec<usize>>,
    char_orig_end: Option<Vec<usize>>,
}

impl<'a> ProjectedText<'a> {
    fn project(source: &'a str, match_case: bool) -> Self {
        if source.is_empty() {
            return Self {
                folded: Cow::Borrowed(""),
                char_orig_start: None,
                char_orig_end: None,
            };
        }
        if let Some(has_upper) = check_identity_fast_path(source) {
            if match_case || !has_upper {
                return Self {
                    folded: Cow::Borrowed(source),
                    char_orig_start: None,
                    char_orig_end: None,
                };
            }
            if source.is_ascii() {
                return Self {
                    folded: Cow::Owned(source.to_ascii_lowercase()),
                    char_orig_start: None,
                    char_orig_end: None,
                };
            }
            let lowered = source.to_lowercase();
            if lowered.len() == source.len() && lowered.chars().count() == source.chars().count() {
                return Self {
                    folded: Cow::Owned(lowered),
                    char_orig_start: None,
                    char_orig_end: None,
                };
            }
        }
        project_with_mapping(source, match_case)
    }

    fn map_byte_range(
        &self,
        source: &str,
        folded_byte_start: usize,
        folded_byte_end: usize,
    ) -> (usize, usize) {
        match (&self.char_orig_start, &self.char_orig_end) {
            (Some(starts), Some(ends)) => {
                let char_start = self.folded[..folded_byte_start].chars().count();
                let char_count = self.folded[folded_byte_start..folded_byte_end]
                    .chars()
                    .count();
                let char_end = char_start + char_count;
                let s = starts.get(char_start).copied().unwrap_or(source.len());
                let e = if char_end > 0 {
                    ends.get(char_end - 1).copied().unwrap_or(source.len())
                } else {
                    s
                };
                (s, e)
            }
            _ => (folded_byte_start, folded_byte_end),
        }
    }
}

/// Returns `Some(has_uppercase)` if `source` can bypass character-offset mapping, or `None` if slow projection is required.
fn check_identity_fast_path(source: &str) -> Option<bool> {
    let mut prev_space = false;
    let mut has_upper = false;
    let len = source.len();
    for (byte_idx, c) in source.char_indices() {
        if is_special_search_char(c) {
            return None;
        }
        if is_search_whitespace(c) {
            let is_canonical_inner = c == ' ' && !prev_space && byte_idx > 0 && byte_idx + 1 < len;
            if !is_canonical_inner {
                return None;
            }
            prev_space = true;
        } else {
            prev_space = false;
            let code = c as u32;
            if code >= 0x0300 && is_combining_mark(c) {
                return None;
            }
            if !has_upper
                && ((code < 0x80 && c.is_ascii_uppercase())
                    || (code >= 0x80 && !is_cjk_or_ideograph(c) && c.is_uppercase()))
            {
                has_upper = true;
            }
        }
    }
    Some(has_upper)
}

fn project_with_mapping(source: &str, match_case: bool) -> ProjectedText<'static> {
    let mut folded = String::with_capacity(source.len());
    let mut starts = Vec::with_capacity(source.len().min(256));
    let mut ends = Vec::with_capacity(source.len().min(256));

    let mut iter = source.char_indices().peekable();
    let mut has_content = false;
    let mut pending_ws: Option<(usize, usize)> = None;

    while let Some((byte_start, c)) = iter.next() {
        let byte_end = iter.peek().map_or(source.len(), |&(next_b, _)| next_b);
        if is_search_whitespace(c) {
            if has_content {
                match pending_ws {
                    None => pending_ws = Some((byte_start, byte_end)),
                    Some((ws_s, _)) => pending_ws = Some((ws_s, byte_end)),
                }
            }
            continue;
        }

        let cluster_start_byte = byte_start;
        let mut cluster_end_byte = byte_end;
        let mut has_combining = false;
        while let Some(&(_, next_c)) = iter.peek() {
            if !is_combining_mark(next_c) {
                break;
            }
            has_combining = true;
            iter.next();
            cluster_end_byte = iter.peek().map_or(source.len(), |&(nb, _)| nb);
        }

        let emit_char = |ch: char,
                         folded: &mut String,
                         starts: &mut Vec<usize>,
                         ends: &mut Vec<usize>,
                         has_content: &mut bool,
                         pending_ws: &mut Option<(usize, usize)>| {
            if let Some((ws_s, ws_e)) = pending_ws.take() {
                folded.push(' ');
                starts.push(ws_s);
                ends.push(ws_e);
            }
            *has_content = true;
            folded.push(ch);
            starts.push(cluster_start_byte);
            ends.push(cluster_end_byte);
        };

        if !has_combining {
            if c == SOFT_HYPHEN || c == COMBINING_ACUTE {
                continue;
            }
            let f = fold_yo(c);
            if match_case || is_cjk_or_ideograph(f) || !f.is_uppercase() {
                emit_char(
                    f,
                    &mut folded,
                    &mut starts,
                    &mut ends,
                    &mut has_content,
                    &mut pending_ws,
                );
            } else {
                for lc in f.to_lowercase() {
                    emit_char(
                        lc,
                        &mut folded,
                        &mut starts,
                        &mut ends,
                        &mut has_content,
                        &mut pending_ws,
                    );
                }
            }
        } else {
            let raw_cluster = &source[cluster_start_byte..cluster_end_byte];
            for ch in raw_cluster.nfc() {
                if ch == SOFT_HYPHEN || ch == COMBINING_ACUTE {
                    continue;
                }
                let f = fold_yo(ch);
                if match_case || is_cjk_or_ideograph(f) || !f.is_uppercase() {
                    emit_char(
                        f,
                        &mut folded,
                        &mut starts,
                        &mut ends,
                        &mut has_content,
                        &mut pending_ws,
                    );
                } else {
                    for lc in f.to_lowercase() {
                        emit_char(
                            lc,
                            &mut folded,
                            &mut starts,
                            &mut ends,
                            &mut has_content,
                            &mut pending_ws,
                        );
                    }
                }
            }
        }
    }

    ProjectedText {
        folded: Cow::Owned(folded),
        char_orig_start: Some(starts),
        char_orig_end: Some(ends),
    }
}

pub fn normalize_query(query: &str, match_case: bool) -> String {
    ProjectedText::project(query, match_case)
        .folded
        .into_owned()
}

fn has_whole_word_boundaries(folded: &str, byte_start: usize, byte_end: usize) -> bool {
    if byte_start >= byte_end || byte_end > folded.len() {
        return false;
    }
    let Some(first) = folded[byte_start..byte_end].chars().next() else {
        return false;
    };
    let Some(last) = folded[byte_start..byte_end].chars().next_back() else {
        return false;
    };
    if is_word_char(first)
        && let Some(prev) = folded[..byte_start].chars().next_back()
        && is_word_char(prev)
    {
        return false;
    }
    if is_word_char(last)
        && let Some(next) = folded[byte_end..].chars().next()
        && is_word_char(next)
    {
        return false;
    }
    true
}

#[inline]
fn is_clause_boundary(c: char) -> bool {
    matches!(
        c,
        '。' | '！' | '？' | '；' | '，' | '、' | '：' | '!' | '?' | ';' | ',' | ':' | '\n' | '\r'
    )
}

/// Extracts snippet window matching `BookSearchSnippetExtractor.extractWindow` with UTF-16 code unit offsets.
pub fn extract_snippet_window(
    source: &str,
    match_byte_start: usize,
    match_byte_end: usize,
) -> (String, i32, i32) {
    if source.is_empty() || match_byte_end <= match_byte_start || match_byte_end > source.len() {
        return (String::new(), 0, 0);
    }

    let slice_start = compute_window_byte_start(source, match_byte_start);
    let slice_end = compute_window_byte_end(source, match_byte_end);
    let slice = &source[slice_start..slice_end];
    let rel_ms = match_byte_start - slice_start;
    let rel_me = match_byte_end - slice_start;

    let mut chars: Vec<(usize, char)> = Vec::with_capacity((slice.len() / 2).min(256));
    let mut match_utf16_start = None;
    let mut match_utf16_end = None;
    let mut utf16_pos = 0usize;

    for (b_idx, ch) in slice.char_indices() {
        if b_idx == rel_ms {
            match_utf16_start = Some(utf16_pos);
        }
        chars.push((utf16_pos, ch));
        utf16_pos += ch.len_utf16();
        if b_idx + ch.len_utf8() == rel_me {
            match_utf16_end = Some(utf16_pos);
        }
    }
    let slice_utf16 = utf16_pos;
    let safe_start = match_utf16_start.unwrap_or(0).min(slice_utf16);
    let safe_end = match_utf16_end
        .unwrap_or(slice_utf16)
        .clamp(safe_start, slice_utf16);

    let find_char_idx = |target_u16: usize| -> usize {
        chars.partition_point(|&(u16_idx, _)| u16_idx < target_u16)
    };
    let match_char_start = find_char_idx(safe_start);
    let raw_win_u16_start = safe_start.saturating_sub(LEADING_CONTEXT_CHARS);
    let raw_win_char_start = find_char_idx(raw_win_u16_start);
    let win_char_start = resolve_smart_window_start(&chars, raw_win_char_start, match_char_start);
    let win_u16_end = (safe_end + TRAILING_CONTEXT_CHARS).min(slice_utf16);
    let win_char_end = find_char_idx(win_u16_end).min(chars.len());

    let has_leading_ellipsis = win_char_start > 0 || slice_start > 0;
    let has_trailing_ellipsis = win_char_end < chars.len() || slice_end < source.len();

    let mut out = String::with_capacity((win_char_end - win_char_start) * 3 + 8);
    let mut out_utf16_len = 0usize;
    if has_leading_ellipsis {
        out.push('\u{2026}');
        out_utf16_len += 1;
    }

    let mut mapped_start: Option<usize> = None;
    let mut mapped_end: Option<usize> = None;
    let mut prev_space = false;

    for &(u16_idx, c) in &chars[win_char_start..win_char_end] {
        if u16_idx == safe_start && mapped_start.is_none() {
            mapped_start = Some(out_utf16_len);
        }
        if is_search_whitespace(c) {
            if !prev_space && !out.is_empty() && !(has_leading_ellipsis && out_utf16_len == 1) {
                out.push(' ');
                out_utf16_len += 1;
                prev_space = true;
            }
        } else {
            out.push(c);
            out_utf16_len += c.len_utf16();
            prev_space = false;
        }
        if u16_idx + c.len_utf16() == safe_end && mapped_end.is_none() {
            mapped_end = Some(out_utf16_len);
        }
    }

    let ms = mapped_start.unwrap_or(out_utf16_len);
    let me = mapped_end.unwrap_or(out_utf16_len);

    while out_utf16_len > me && out.ends_with(' ') {
        out.pop();
        out_utf16_len -= 1;
    }
    if has_trailing_ellipsis {
        out.push('\u{2026}');
        out_utf16_len += 1;
    }

    let clamped_start = ms.min(out_utf16_len) as i32;
    let clamped_end = me.clamp(ms.min(out_utf16_len), out_utf16_len) as i32;
    (out, clamped_start, clamped_end)
}

fn compute_window_byte_start(source: &str, byte_pos: usize) -> usize {
    let start = byte_pos.saturating_sub(256);
    let mut pos = start;
    while pos < byte_pos && !source.is_char_boundary(pos) {
        pos += 1;
    }
    if pos > byte_pos {
        pos = byte_pos;
        while pos > 0 && !source.is_char_boundary(pos) {
            pos -= 1;
        }
    }
    let mut acc = 0usize;
    let mut cur = byte_pos;
    while cur > pos {
        let Some(prev) = source[..cur].chars().next_back() else {
            break;
        };
        acc += prev.len_utf16();
        cur -= prev.len_utf8();
        if acc >= LEADING_CONTEXT_CHARS + MAX_START_SNAP_ADVANCE + 8 {
            return cur;
        }
    }
    cur
}

fn compute_window_byte_end(source: &str, byte_pos: usize) -> usize {
    let limit = (byte_pos + 256).min(source.len());
    let mut acc = 0usize;
    let mut cur = byte_pos;
    while cur < limit {
        let Some(next) = source[cur..].chars().next() else {
            break;
        };
        cur += next.len_utf8();
        acc += next.len_utf16();
        if acc >= TRAILING_CONTEXT_CHARS + 8 {
            return cur;
        }
    }
    cur
}

fn resolve_smart_window_start(
    chars: &[(usize, char)],
    raw_start: usize,
    match_start: usize,
) -> usize {
    if raw_start == 0 || raw_start >= match_start || raw_start >= chars.len() {
        return raw_start;
    }
    let max_snap = (raw_start + MAX_START_SNAP_ADVANCE).min(match_start.saturating_sub(1));
    if max_snap < raw_start {
        return raw_start;
    }
    for i in raw_start..=max_snap {
        if is_clause_boundary(chars[i].1) {
            let mut next = i + 1;
            while next < match_start && is_search_whitespace(chars[next].1) {
                next += 1;
            }
            if next < match_start {
                return next;
            }
        }
    }
    if is_word_char(chars[raw_start].1) && is_word_char(chars[raw_start - 1].1) {
        for i in raw_start..=max_snap {
            if is_search_whitespace(chars[i].1) {
                let mut next = i + 1;
                while next < match_start && is_search_whitespace(chars[next].1) {
                    next += 1;
                }
                if next < match_start {
                    return next;
                }
            }
        }
    }
    raw_start
}

/// Fast streaming HTML-to-plain-text extractor used purely as a zero-false-negative pre-filter
/// to skip chapters that cannot contain `needle` without constructing an `html5ever` DOM.
fn fast_strip_html_for_prefilter(raw_html: &str) -> String {
    let mut out = String::with_capacity(raw_html.len() / 2);
    let bytes = raw_html.as_bytes();
    let len = bytes.len();
    let mut i = 0;
    let mut skip_depth = 0u32;
    let mut skip_tag: &[u8] = b"";
    let mut text_start = 0usize;

    while i < len {
        if let Some(lt_rel) = memchr::memchr(b'<', &bytes[i..]) {
            let lt = i + lt_rel;
            if skip_depth == 0 && lt > text_start {
                let chunk = &raw_html[text_start..lt];
                if memchr::memchr(b'&', chunk.as_bytes()).is_some() {
                    out.push_str(&decode_html_entities(chunk));
                } else {
                    out.push_str(chunk);
                }
            }
            if bytes[lt..].starts_with(b"<!--") {
                if let Some(end_rel) = memmem::find(&bytes[lt + 4..], b"-->") {
                    i = lt + 4 + end_rel + 3;
                } else {
                    i = len;
                }
                text_start = i;
                continue;
            }
            let gt = match memchr::memchr(b'>', &bytes[lt + 1..]) {
                Some(rel) => lt + 1 + rel,
                None => break,
            };
            let tag_inner = &bytes[lt + 1..gt];
            let mut pos = 0;
            while pos < tag_inner.len() && tag_inner[pos].is_ascii_whitespace() {
                pos += 1;
            }
            let is_close = pos < tag_inner.len() && tag_inner[pos] == b'/';
            if is_close {
                pos += 1;
            }
            let name_start = pos;
            while pos < tag_inner.len()
                && !tag_inner[pos].is_ascii_whitespace()
                && tag_inner[pos] != b'/'
            {
                pos += 1;
            }
            let name = &tag_inner[name_start..pos];
            let self_closing = tag_inner.last() == Some(&b'/');

            if skip_depth > 0 {
                if is_close && name.eq_ignore_ascii_case(skip_tag) {
                    skip_depth -= 1;
                } else if !is_close && !self_closing && name.eq_ignore_ascii_case(skip_tag) {
                    skip_depth += 1;
                }
            } else if !is_close && !self_closing {
                if name.eq_ignore_ascii_case(b"script") {
                    skip_depth = 1;
                    skip_tag = b"script";
                } else if name.eq_ignore_ascii_case(b"style") {
                    skip_depth = 1;
                    skip_tag = b"style";
                } else if name.eq_ignore_ascii_case(b"rt") {
                    skip_depth = 1;
                    skip_tag = b"rt";
                } else if name.eq_ignore_ascii_case(b"rp") {
                    skip_depth = 1;
                    skip_tag = b"rp";
                } else if name.eq_ignore_ascii_case(b"head") {
                    skip_depth = 1;
                    skip_tag = b"head";
                } else if is_block_break_tag_bytes(name) {
                    out.push(' ');
                }
            } else if is_block_break_tag_bytes(name) {
                out.push(' ');
            }

            i = gt + 1;
            text_start = i;
        } else {
            if skip_depth == 0 && text_start < len {
                let chunk = &raw_html[text_start..];
                if memchr::memchr(b'&', chunk.as_bytes()).is_some() {
                    out.push_str(&decode_html_entities(chunk));
                } else {
                    out.push_str(chunk);
                }
            }
            break;
        }
    }
    out
}

#[inline]
fn is_block_break_tag_bytes(name: &[u8]) -> bool {
    match name.len() {
        1 => name.eq_ignore_ascii_case(b"p"),
        2 => {
            name.eq_ignore_ascii_case(b"br")
                || name.eq_ignore_ascii_case(b"hr")
                || name.eq_ignore_ascii_case(b"li")
                || name.eq_ignore_ascii_case(b"td")
                || name.eq_ignore_ascii_case(b"th")
                || name.eq_ignore_ascii_case(b"tr")
                || name.eq_ignore_ascii_case(b"dd")
                || name.eq_ignore_ascii_case(b"dt")
                || name.eq_ignore_ascii_case(b"dl")
                || name.eq_ignore_ascii_case(b"ol")
                || name.eq_ignore_ascii_case(b"ul")
                || (name[0].eq_ignore_ascii_case(&b'h') && (b'1'..=b'6').contains(&name[1]))
        }
        3 => name.eq_ignore_ascii_case(b"div") || name.eq_ignore_ascii_case(b"pre"),
        5 => name.eq_ignore_ascii_case(b"table") || name.eq_ignore_ascii_case(b"aside"),
        6 => {
            name.eq_ignore_ascii_case(b"figure")
                || name.eq_ignore_ascii_case(b"footer")
                || name.eq_ignore_ascii_case(b"header")
        }
        7 => name.eq_ignore_ascii_case(b"section") || name.eq_ignore_ascii_case(b"article"),
        10 => name.eq_ignore_ascii_case(b"blockquote") || name.eq_ignore_ascii_case(b"figcaption"),
        _ => false,
    }
}

fn text_might_contain_needle(
    text: &str,
    needle: &str,
    finder: &memmem::Finder<'_>,
    match_case: bool,
) -> bool {
    if text.is_empty() || needle.is_empty() {
        return false;
    }
    let proj = ProjectedText::project(text, match_case);
    finder.find(proj.folded.as_bytes()).is_some()
}

#[inline]
fn count_matches_in_text(
    text: &str,
    needle: &str,
    finder: &memmem::Finder<'_>,
    options: SearchOptions,
) -> i32 {
    if text.is_empty() || needle.is_empty() {
        return 0;
    }
    let proj = ProjectedText::project(text, options.match_case);
    let folded: &str = proj.folded.as_ref();
    let needle_len = needle.len();
    if folded.len() < needle_len {
        return 0;
    }
    let mut count = 0i32;
    let mut cursor = 0usize;
    while cursor + needle_len <= folded.len() {
        let Some(rel) = finder.find(&folded.as_bytes()[cursor..]) else {
            break;
        };
        let found = cursor + rel;
        if !options.whole_word || has_whole_word_boundaries(folded, found, found + needle_len) {
            count += 1;
            cursor = found + needle_len;
        } else {
            let step = folded[found..].chars().next().map_or(1, char::len_utf8);
            cursor = found + step;
        }
    }
    count
}

pub fn count_matches_in_blocks(
    blocks: &[String],
    needle: &str,
    finder: &memmem::Finder<'_>,
    options: SearchOptions,
) -> i32 {
    if needle.is_empty() || blocks.is_empty() {
        return 0;
    }
    let mut total = 0i32;
    let needle_len = needle.len();
    for block in blocks {
        if block.is_empty() {
            continue;
        }
        let proj = ProjectedText::project(block, options.match_case);
        let folded: &str = proj.folded.as_ref();
        if folded.len() < needle_len {
            continue;
        }
        let mut cursor = 0usize;
        while cursor + needle_len <= folded.len() {
            let Some(rel) = finder.find(&folded.as_bytes()[cursor..]) else {
                break;
            };
            let found = cursor + rel;
            if !options.whole_word || has_whole_word_boundaries(folded, found, found + needle_len) {
                total += 1;
                cursor = found + needle_len;
            } else {
                let step = folded[found..].chars().next().map_or(1, char::len_utf8);
                cursor = found + step;
            }
        }
    }
    total
}

pub fn find_matches_in_blocks(
    chapter_index: i32,
    chapter_title: &str,
    blocks: &[String],
    needle: &str,
    finder: &memmem::Finder<'_>,
    options: SearchOptions,
) -> Vec<SearchMatch> {
    if needle.is_empty() || blocks.is_empty() {
        return Vec::new();
    }
    let mut matches = Vec::new();
    let total_blocks = blocks.len().max(1) as f32;
    let needle_len = needle.len();
    let mut occurrence_in_chapter = 0i32;

    for (block_index, block) in blocks.iter().enumerate() {
        if block.is_empty() {
            continue;
        }
        let proj = ProjectedText::project(block, options.match_case);
        let folded: &str = proj.folded.as_ref();
        if folded.len() < needle_len {
            continue;
        }
        let mut cursor = 0usize;
        let mut occurrence_in_block = 0i32;
        while cursor + needle_len <= folded.len() {
            let Some(rel) = finder.find(&folded.as_bytes()[cursor..]) else {
                break;
            };
            let found = cursor + rel;
            if options.whole_word && !has_whole_word_boundaries(folded, found, found + needle_len) {
                let step = folded[found..].chars().next().map_or(1, char::len_utf8);
                cursor = found + step;
                continue;
            }
            let (orig_start, orig_end) = proj.map_byte_range(block, found, found + needle_len);
            let (snippet, ms, me) = extract_snippet_window(block, orig_start, orig_end);
            matches.push(SearchMatch {
                chapter_index,
                chapter_title: chapter_title.to_owned(),
                block_index: block_index as i32,
                chapter_progress: (block_index as f32 / total_blocks).clamp(0.0, 1.0),
                snippet,
                match_start_in_snippet: ms,
                match_end_in_snippet: me,
                occurrence_index_in_block: occurrence_in_block,
                occurrence_index_in_chapter: occurrence_in_chapter,
            });
            occurrence_in_block += 1;
            occurrence_in_chapter += 1;
            cursor = found + needle_len;
        }
    }
    matches
}

fn collect_chapter_entry_paths(archive: &dyn BookArchive, chapter: &Chapter) -> Vec<String> {
    let mut paths: Vec<String> = chapter
        .resource_paths()
        .into_iter()
        .map(|p| archive.extract_entry_path(p))
        .filter(|p| archive.has_entry(p))
        .collect();
    if paths.is_empty() {
        let primary = archive.extract_entry_path(&chapter.primary_resource_path());
        if !primary.is_empty() && archive.has_entry(&primary) {
            paths.push(primary);
        }
    }
    paths
}

fn prefilter_and_load_archive_html(
    archive: &dyn BookArchive,
    chapter: &Chapter,
    needle: &str,
    finder: &memmem::Finder<'_>,
    options: SearchOptions,
) -> Option<Vec<String>> {
    let paths = collect_chapter_entry_paths(archive, chapter);
    if paths.is_empty() {
        return None;
    }
    let mut loaded: Vec<String> = Vec::with_capacity(paths.len());
    let mut matched = false;
    for path in &paths {
        let Ok(raw_html) = archive.read_text_lenient(path) else {
            continue;
        };
        if !matched {
            let stripped = fast_strip_html_for_prefilter(&raw_html);
            let text = if options.conversion_mode != ChineseConversionMode::None {
                convert_chinese_text(&stripped, options.conversion_mode)
            } else {
                stripped
            };
            if text_might_contain_needle(&text, needle, finder, options.match_case) {
                matched = true;
            }
        }
        loaded.push(raw_html);
    }
    matched.then_some(loaded)
}

/// Parallel full-book search across any `BookArchive` (EPUB / MOBI / AZW3 / FB2).
///
/// Uses lock-free `rayon` parallel scan + streaming zero-DOM prefilter to skip non-matching chapters
/// without running `html5ever`, then materializes full matches up to `eager_materialize_threshold`.
pub fn search_archive_chapters(
    archive: &dyn BookArchive,
    chapters: &[Chapter],
    query: &str,
    options: SearchOptions,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Vec<ChapterSearchResult> {
    let trimmed = query.trim();
    if trimmed.is_empty() || chapters.is_empty() {
        return Vec::new();
    }
    let effective_query = convert_chinese_text(trimmed, options.conversion_mode);
    let needle = normalize_query(&effective_query, options.match_case);
    if needle.is_empty() {
        return Vec::new();
    }
    let finder = memmem::Finder::new(needle.as_bytes());

    let raw_hits: Vec<(i32, String, Vec<String>, i32)> = chapters
        .par_iter()
        .filter_map(|chapter| {
            if chapter.is_cover() {
                return None;
            }
            let raw_parts =
                prefilter_and_load_archive_html(archive, chapter, &needle, &finder, options)?;
            let blocks = extract_blocks_from_raw_html_parts(&raw_parts, options.conversion_mode);
            let count = count_matches_in_blocks(&blocks, &needle, &finder, options);
            if count <= 0 {
                return None;
            }
            let title = convert_chinese_text(&chapter.title, options.conversion_mode);
            Some((chapter.index, title, blocks, count))
        })
        .collect();

    finalize_chapter_hits(
        raw_hits,
        &needle,
        &finder,
        options,
        materialize_all,
        eager_materialize_threshold,
        priority_chapter_index,
    )
}

fn decode_txt_chapter_text(
    source: &dyn RandomAccessSource,
    encoding: &'static encoding_rs::Encoding,
    is_utf8: bool,
    chapter: &Chapter,
) -> Option<String> {
    let start = u64::try_from(chapter.start_byte_offset.max(0)).ok()?;
    let len = usize::try_from(chapter.byte_length)
        .unwrap_or(MAX_CHAPTER_READ_BYTES)
        .min(MAX_CHAPTER_READ_BYTES);
    let bytes = source.read_range(start, len).ok()?;
    if bytes.is_empty() {
        return None;
    }
    let decoded = if is_utf8 {
        match std::str::from_utf8(&bytes) {
            Ok(s) => s.strip_prefix('\u{FEFF}').unwrap_or(s).to_owned(),
            Err(_) => {
                let d = decode_lenient(&bytes, encoding);
                d.strip_prefix('\u{FEFF}').unwrap_or(&d).to_owned()
            }
        }
    } else {
        let d = decode_lenient(&bytes, encoding);
        d.strip_prefix('\u{FEFF}').unwrap_or(&d).to_owned()
    };
    Some(decoded)
}

/// Parallel full-book search across a TXT `RandomAccessSource` (File / dup'd SAF OwnedFd / Memory).
#[allow(clippy::too_many_arguments)]
pub fn search_txt_chapters(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    chapters: &[Chapter],
    query: &str,
    options: SearchOptions,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Result<Vec<ChapterSearchResult>, AperireError> {
    let trimmed = query.trim();
    if trimmed.is_empty() || chapters.is_empty() {
        return Ok(Vec::new());
    }
    let effective_query = convert_chinese_text(trimmed, options.conversion_mode);
    let needle = normalize_query(&effective_query, options.match_case);
    if needle.is_empty() {
        return Ok(Vec::new());
    }
    let finder = memmem::Finder::new(needle.as_bytes());
    let encoding = resolve_encoding(charset_name);
    let is_utf8 = encoding == encoding_rs::UTF_8;
    let can_raw_byte_prefilter = is_utf8
        && options.conversion_mode == ChineseConversionMode::None
        && !needle
            .chars()
            .any(|c| is_search_whitespace(c) || is_special_search_char(c))
        && (options.match_case || needle.chars().all(is_cjk_or_ideograph));

    struct TxtHit<'a> {
        chapter: &'a Chapter,
        title: String,
        match_count: i32,
    }

    let mut hits: Vec<TxtHit<'_>> = chapters
        .par_iter()
        .filter_map(|chapter| {
            if chapter.is_cover() || chapter.byte_length <= 0 {
                return None;
            }
            let start = u64::try_from(chapter.start_byte_offset.max(0)).ok()?;
            let len = usize::try_from(chapter.byte_length)
                .unwrap_or(MAX_CHAPTER_READ_BYTES)
                .min(MAX_CHAPTER_READ_BYTES);
            let bytes = source.read_range(start, len).ok()?;
            if bytes.is_empty() {
                return None;
            }

            if can_raw_byte_prefilter
                && finder.find(&bytes).is_none()
                && memchr::memchr2(0xC2, 0xCC, &bytes).is_none()
            {
                return None;
            }

            let raw_text: Cow<'_, str> = if is_utf8 {
                match std::str::from_utf8(&bytes) {
                    Ok(s) => Cow::Borrowed(s.strip_prefix('\u{FEFF}').unwrap_or(s)),
                    Err(_) => {
                        let decoded = decode_lenient(&bytes, encoding);
                        Cow::Owned(
                            decoded
                                .strip_prefix('\u{FEFF}')
                                .unwrap_or(&decoded)
                                .to_owned(),
                        )
                    }
                }
            } else {
                let decoded = decode_lenient(&bytes, encoding);
                Cow::Owned(
                    decoded
                        .strip_prefix('\u{FEFF}')
                        .unwrap_or(&decoded)
                        .to_owned(),
                )
            };

            let text: Cow<'_, str> = if options.conversion_mode != ChineseConversionMode::None {
                let converted = convert_chinese_text(&raw_text, options.conversion_mode);
                if !text_might_contain_needle(&converted, &needle, &finder, options.match_case) {
                    return None;
                }
                Cow::Owned(converted)
            } else {
                if !can_raw_byte_prefilter
                    && !text_might_contain_needle(&raw_text, &needle, &finder, options.match_case)
                {
                    return None;
                }
                raw_text
            };

            let mut count = 0i32;
            for line in text.lines() {
                let t = line.trim();
                if !t.is_empty() {
                    count += count_matches_in_text(t, &needle, &finder, options);
                }
            }
            if count <= 0 {
                return None;
            }
            let title = convert_chinese_text(&chapter.title, options.conversion_mode);
            Some(TxtHit {
                chapter,
                title,
                match_count: count,
            })
        })
        .collect();

    if hits.is_empty() {
        return Ok(Vec::new());
    }
    hits.sort_by_key(|h| h.chapter.index);

    let should_materialize = compute_materialization_flags(
        hits.len(),
        |i| (hits[i].chapter.index, hits[i].match_count),
        materialize_all,
        eager_materialize_threshold,
        priority_chapter_index,
    );

    Ok(hits
        .into_par_iter()
        .zip(should_materialize.into_par_iter())
        .map(|(hit, mat)| {
            let matches = if mat {
                decode_txt_chapter_text(source, encoding, is_utf8, hit.chapter).map(|raw| {
                    let converted = if options.conversion_mode != ChineseConversionMode::None {
                        Cow::Owned(convert_chinese_text(&raw, options.conversion_mode))
                    } else {
                        Cow::Borrowed(raw.as_str())
                    };
                    let blocks: Vec<String> = converted
                        .lines()
                        .map(str::trim)
                        .filter(|l| !l.is_empty())
                        .map(ToOwned::to_owned)
                        .collect();
                    find_matches_in_blocks(
                        hit.chapter.index,
                        &hit.title,
                        &blocks,
                        &needle,
                        &finder,
                        options,
                    )
                })
            } else {
                None
            };
            ChapterSearchResult {
                chapter_index: hit.chapter.index,
                chapter_title: hit.title,
                match_count: hit.match_count,
                matches,
            }
        })
        .collect())
}

fn compute_materialization_flags<F>(
    len: usize,
    item_info: F,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Vec<bool>
where
    F: Fn(usize) -> (i32, i32),
{
    let mut should_materialize = vec![materialize_all; len];
    if !materialize_all {
        let mut order: Vec<usize> = (0..len).collect();
        order.sort_by_key(|&i| {
            let (ch_idx, _) = item_info(i);
            let dist = (ch_idx - priority_chapter_index).abs();
            (dist, ch_idx)
        });
        let mut running = 0i32;
        for &i in &order {
            let (ch_idx, count) = item_info(i);
            if ch_idx == priority_chapter_index || running <= eager_materialize_threshold {
                should_materialize[i] = true;
                running += count;
            }
        }
    }
    should_materialize
}

fn finalize_chapter_hits(
    mut hits: Vec<(i32, String, Vec<String>, i32)>,
    needle: &str,
    finder: &memmem::Finder<'_>,
    options: SearchOptions,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Vec<ChapterSearchResult> {
    if hits.is_empty() {
        return Vec::new();
    }
    hits.sort_by_key(|(idx, _, _, _)| *idx);
    let should_materialize = compute_materialization_flags(
        hits.len(),
        |i| (hits[i].0, hits[i].3),
        materialize_all,
        eager_materialize_threshold,
        priority_chapter_index,
    );

    hits.into_par_iter()
        .zip(should_materialize.into_par_iter())
        .map(
            |((chapter_index, chapter_title, blocks, match_count), mat)| {
                let matches = if mat {
                    Some(find_matches_in_blocks(
                        chapter_index,
                        &chapter_title,
                        &blocks,
                        needle,
                        finder,
                        options,
                    ))
                } else {
                    None
                };
                ChapterSearchResult {
                    chapter_index,
                    chapter_title,
                    match_count,
                    matches,
                }
            },
        )
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::parser::MemorySource;

    #[test]
    fn search_matcher_handles_yo_soft_hyphen_nfc_and_whole_word() {
        let blocks = vec![
            "Е\u{0301}жик и ё\u{00AD}жик идут в лес.".to_owned(),
            "Testing cat, caterpillar, and CAT!".to_owned(),
        ];
        let opts = SearchOptions {
            match_case: false,
            whole_word: true,
            conversion_mode: ChineseConversionMode::None,
        };
        let needle_ru = normalize_query("ежик", opts.match_case);
        let finder_ru = memmem::Finder::new(needle_ru.as_bytes());
        let ru_matches = find_matches_in_blocks(0, "Ch1", &blocks, &needle_ru, &finder_ru, opts);
        assert_eq!(ru_matches.len(), 2);

        let needle_en = normalize_query("cat", opts.match_case);
        let finder_en = memmem::Finder::new(needle_en.as_bytes());
        let en_matches = find_matches_in_blocks(0, "Ch1", &blocks, &needle_en, &finder_en, opts);
        assert_eq!(en_matches.len(), 2);
        assert_eq!(en_matches[0].occurrence_index_in_block, 0);
        assert_eq!(en_matches[1].occurrence_index_in_block, 1);
    }

    #[test]
    fn snippet_window_returns_utf16_offsets_for_surrogate_pairs() {
        let block = "开头😀测试关键词结束";
        let start = block.find("关键词").unwrap();
        let end = start + "关键词".len();
        let (snippet, ms, me) = extract_snippet_window(block, start, end);
        let u16_units: Vec<u16> = snippet.encode_utf16().collect();
        let extracted = String::from_utf16(&u16_units[ms as usize..me as usize]).unwrap();
        assert_eq!(extracted, "关键词");
    }

    #[test]
    fn parallel_txt_search_matches_cjk_and_conversion_mode() {
        let ch1 = "第一章\n這裡是繁體中文關鍵詞測試。\n".as_bytes();
        let ch2 = "第二章\n普通段落不包含目标。\n".as_bytes();
        let mut all = Vec::new();
        all.extend_from_slice(ch1);
        all.extend_from_slice(ch2);
        let chapters = vec![
            Chapter {
                index: 0,
                title: "第一章".to_owned(),
                start_byte_offset: 0,
                byte_length: ch1.len() as i64,
                resource_path: None,
                char_count: 10,
                anchor_id: None,
            },
            Chapter {
                index: 1,
                title: "第二章".to_owned(),
                start_byte_offset: ch1.len() as i64,
                byte_length: ch2.len() as i64,
                resource_path: None,
                char_count: 10,
                anchor_id: None,
            },
        ];
        let src = MemorySource::new(all);
        let results = search_txt_chapters(
            &src,
            "UTF-8",
            &chapters,
            "关键词",
            SearchOptions {
                match_case: false,
                whole_word: false,
                conversion_mode: ChineseConversionMode::ToSimplified,
            },
            true,
            200,
            0,
        )
        .unwrap();
        assert_eq!(results.len(), 1);
        assert_eq!(results[0].chapter_index, 0);
        assert_eq!(results[0].match_count, 1);
        let m = &results[0].matches.as_ref().unwrap()[0];
        let u16s: Vec<u16> = m.snippet.encode_utf16().collect();
        let hit = String::from_utf16(
            &u16s[m.match_start_in_snippet as usize..m.match_end_in_snippet as usize],
        )
        .unwrap();
        assert_eq!(hit, "关键词");
    }
}
