const CLS_SEP: u8 = 0;
const CLS_WORD: u8 = 1;
const CLS_JOIN: u8 = 2;

const NON_ASCII_SEP: u8 = 0;
const NON_ASCII_CJK: u8 = 1;
const NON_ASCII_WORD: u8 = 2;
const NON_ASCII_JOIN: u8 = 3;

const ASCII_CLASS: [u8; 128] = {
    let mut table = [CLS_SEP; 128];
    let mut c = b'0';
    while c <= b'9' {
        table[c as usize] = CLS_WORD;
        c += 1;
    }
    let mut c = b'A';
    while c <= b'Z' {
        table[c as usize] = CLS_WORD;
        c += 1;
    }
    let mut c = b'a';
    while c <= b'z' {
        table[c as usize] = CLS_WORD;
        c += 1;
    }
    table[b'.' as usize] = CLS_JOIN;
    table[b'\'' as usize] = CLS_JOIN;
    table[b'-' as usize] = CLS_JOIN;
    table
};

pub fn count_words(text: &str) -> i64 {
    if text.is_empty() {
        return 0;
    }
    let mut state = CounterState::default();
    for ch in text.chars() {
        let cp = ch as u32;
        if cp < 128 {
            state.push_ascii(cp as usize);
        } else {
            state.push_non_ascii(cp);
        }
    }
    state.count
}

pub fn count_utf8_bytes(bytes: &[u8]) -> i64 {
    if bytes.is_empty() {
        return 0;
    }
    let mut state = CounterState::default();
    let mut i = 0;
    let end = bytes.len();
    while i < end {
        let b0 = bytes[i];
        if b0 < 0x80 {
            state.push_ascii(b0 as usize);
            i += 1;
        } else if (0xE5..=0xE8).contains(&b0) && i + 2 < end {
            // Fast path: 0xE5..=0xE8 covers U+5000..=U+8FFF, strictly inside U+4E00..=U+9FA5 CJK Unified Ideographs.
            state.count += 1;
            state.in_word = false;
            state.pending_join = false;
            i += 3;
        } else if (b0 & 0xF0) == 0xE0 && i + 2 < end {
            let cp = (u32::from(b0 & 0x0F) << 12)
                | (u32::from(bytes[i + 1] & 0x3F) << 6)
                | u32::from(bytes[i + 2] & 0x3F);
            state.push_non_ascii(cp);
            i += 3;
        } else if (b0 & 0xE0) == 0xC0 && i + 1 < end {
            let cp = (u32::from(b0 & 0x1F) << 6) | u32::from(bytes[i + 1] & 0x3F);
            state.push_non_ascii(cp);
            i += 2;
        } else if (b0 & 0xF8) == 0xF0 && i + 3 < end {
            let cp = (u32::from(b0 & 0x07) << 18)
                | (u32::from(bytes[i + 1] & 0x3F) << 12)
                | (u32::from(bytes[i + 2] & 0x3F) << 6)
                | u32::from(bytes[i + 3] & 0x3F);
            state.push_non_ascii(cp);
            i += 4;
        } else {
            state.break_word();
            i += 1;
        }
    }
    state.count
}

pub fn count_html_utf8_bytes(bytes: &[u8]) -> Option<i64> {
    if bytes.is_empty() {
        return Some(0);
    }
    let mut scanner = HtmlScanner::default();
    if !scanner.feed_utf8(bytes) {
        return None;
    }
    scanner.finish_utf8().then_some(scanner.counter.count)
}

pub fn count_html(html: &str) -> i64 {
    if html.is_empty() {
        return 0;
    }
    let mut scanner = HtmlScanner::default();
    scanner.scan_str(html);
    scanner.counter.count
}

#[inline]
fn is_full_width_alnum(cp: u32) -> bool {
    (0xFF10..=0xFF19).contains(&cp)
        || (0xFF21..=0xFF3A).contains(&cp)
        || (0xFF41..=0xFF5A).contains(&cp)
}

#[inline]
fn is_extended_cjk_or_kana(cp: u32) -> bool {
    (0x3040..=0x30FF).contains(&cp)
        || (0x3400..=0x4DBF).contains(&cp)
        || (0xAC00..=0xD7AF).contains(&cp)
}

#[inline]
fn is_compat_cjk(cp: u32) -> bool {
    (0xF900..=0xFAFF).contains(&cp) || (0x20000..=0x2FA1F).contains(&cp)
}

#[inline]
fn classify_non_ascii(cp: u32) -> u8 {
    if (0x4E00..=0x9FA5).contains(&cp) {
        NON_ASCII_CJK
    } else if (0x3000..=0x303F).contains(&cp) {
        if cp == 0x3007 {
            NON_ASCII_CJK
        } else {
            NON_ASCII_SEP
        }
    } else if (0xFF00..=0xFFEF).contains(&cp) {
        if is_full_width_alnum(cp) {
            NON_ASCII_WORD
        } else {
            NON_ASCII_SEP
        }
    } else if cp == 0x2019 {
        NON_ASCII_JOIN
    } else if (0x2000..=0x206F).contains(&cp) {
        NON_ASCII_SEP
    } else if is_extended_cjk_or_kana(cp) || is_compat_cjk(cp) {
        NON_ASCII_CJK
    } else if char::from_u32(cp).is_some_and(char::is_alphanumeric) {
        NON_ASCII_WORD
    } else {
        NON_ASCII_SEP
    }
}

#[derive(Default)]
struct CounterState {
    count: i64,
    in_word: bool,
    pending_join: bool,
}

impl CounterState {
    #[inline]
    fn push_ascii(&mut self, b: usize) {
        match ASCII_CLASS[b] {
            CLS_WORD => {
                if !self.in_word {
                    self.count += 1;
                    self.in_word = true;
                }
                self.pending_join = false;
            }
            CLS_JOIN => {
                if self.in_word && !self.pending_join {
                    self.pending_join = true;
                } else {
                    self.break_word();
                }
            }
            _ => self.break_word(),
        }
    }

    #[inline]
    fn push_non_ascii(&mut self, cp: u32) {
        if (0x4E00..=0x9FA5).contains(&cp) {
            self.count += 1;
            self.in_word = false;
            self.pending_join = false;
            return;
        }
        match classify_non_ascii(cp) {
            NON_ASCII_CJK => {
                self.count += 1;
                self.break_word();
            }
            NON_ASCII_WORD => {
                if !self.in_word {
                    self.count += 1;
                    self.in_word = true;
                }
                self.pending_join = false;
            }
            NON_ASCII_JOIN => {
                if self.in_word && !self.pending_join {
                    self.pending_join = true;
                } else {
                    self.break_word();
                }
            }
            _ => self.break_word(),
        }
    }

    #[inline]
    fn break_word(&mut self) {
        self.in_word = false;
        self.pending_join = false;
    }
}

const ST_TEXT: u8 = 0;
const ST_TAG_OPEN: u8 = 1;
const ST_TAG_NAME: u8 = 2;
const ST_TAG_BODY: u8 = 3;
const ST_TAG_QUOTE: u8 = 4;
const ST_BANG: u8 = 5;
const ST_COMMENT: u8 = 6;
const ST_ENTITY: u8 = 7;

const SKIP_NONE: u8 = 0;
const SKIP_HEAD: u8 = 1;
const SKIP_SCRIPT: u8 = 2;
const SKIP_STYLE: u8 = 3;
const SKIP_RT: u8 = 4;

#[derive(Default)]
struct HtmlScanner {
    counter: CounterState,
    utf8_expected: u8,
    utf8_cp: u32,
    state: u8,
    quote_char: u8,
    tag_name_len: usize,
    tag_name: [u8; 16],
    is_closing_tag: bool,
    tag_self_closing: bool,
    skip_depth: u32,
    skip_tag_id: u8,
    comment_stage: u8,
    entity_len: usize,
    entity_buf: [u8; 12],
}

impl HtmlScanner {
    #[inline]
    fn is_active_text(&self) -> bool {
        self.state == ST_TEXT && self.skip_depth == 0
    }

    fn feed_utf8(&mut self, bytes: &[u8]) -> bool {
        let mut i = 0;
        let end = bytes.len();
        while i < end {
            if self.utf8_expected > 0 {
                let b = bytes[i];
                if (b & 0xC0) != 0x80 {
                    return false;
                }
                self.utf8_cp = (self.utf8_cp << 6) | u32::from(b & 0x3F);
                self.utf8_expected -= 1;
                if self.utf8_expected == 0 && self.is_active_text() {
                    self.counter.push_non_ascii(self.utf8_cp);
                }
                i += 1;
                continue;
            }
            let b0 = bytes[i];
            if b0 < 0x80 {
                self.step_ascii(b0);
                i += 1;
            } else if self.is_active_text() && (b0 & 0xF0) == 0xE0 && i + 2 < end {
                let b1 = bytes[i + 1];
                let b2 = bytes[i + 2];
                if (b1 & 0xC0) != 0x80 || (b2 & 0xC0) != 0x80 {
                    return false;
                }
                let cp = (u32::from(b0 & 0x0F) << 12)
                    | (u32::from(b1 & 0x3F) << 6)
                    | u32::from(b2 & 0x3F);
                self.counter.push_non_ascii(cp);
                i += 3;
            } else if self.begin_utf8(b0) {
                i += 1;
            } else {
                return false;
            }
        }
        true
    }

    fn begin_utf8(&mut self, b0: u8) -> bool {
        if (b0 & 0xE0) == 0xC0 && b0 >= 0xC2 {
            self.utf8_cp = u32::from(b0 & 0x1F);
            self.utf8_expected = 1;
            true
        } else if (b0 & 0xF0) == 0xE0 {
            self.utf8_cp = u32::from(b0 & 0x0F);
            self.utf8_expected = 2;
            true
        } else if (b0 & 0xF8) == 0xF0 && b0 <= 0xF4 {
            self.utf8_cp = u32::from(b0 & 0x07);
            self.utf8_expected = 3;
            true
        } else {
            false
        }
    }

    fn finish_utf8(&self) -> bool {
        self.utf8_expected == 0
    }

    fn scan_str(&mut self, html: &str) {
        for ch in html.chars() {
            let cp = ch as u32;
            if cp >= 128 {
                if self.is_active_text() {
                    self.counter.push_non_ascii(cp);
                }
            } else if self.is_active_text() && cp != b'<' as u32 && cp != b'&' as u32 {
                self.counter.push_ascii(cp as usize);
            } else {
                self.step_ascii(cp as u8);
            }
        }
    }

    fn open_tag(&mut self) {
        self.state = ST_TAG_OPEN;
        self.tag_name_len = 0;
        self.is_closing_tag = false;
        self.tag_self_closing = false;
    }

    fn step_ascii(&mut self, b: u8) {
        match self.state {
            ST_TEXT => match b {
                b'<' => self.open_tag(),
                b'&' => {
                    if self.skip_depth == 0 {
                        self.state = ST_ENTITY;
                        self.entity_len = 0;
                    }
                }
                _ => {
                    if self.skip_depth == 0 {
                        self.counter.push_ascii(b as usize);
                    }
                }
            },
            ST_ENTITY => match b {
                b';' => {
                    self.resolve_entity();
                    self.state = ST_TEXT;
                }
                b'<' => {
                    self.counter.break_word();
                    self.open_tag();
                }
                _ if b <= b' ' || self.entity_len >= self.entity_buf.len() => {
                    self.counter.break_word();
                    self.state = ST_TEXT;
                }
                _ => {
                    self.entity_buf[self.entity_len] = b;
                    self.entity_len += 1;
                }
            },
            ST_TAG_OPEN => match b {
                b'/' => {
                    self.is_closing_tag = true;
                    self.state = ST_TAG_NAME;
                }
                b'!' => {
                    self.state = ST_BANG;
                    self.comment_stage = 0;
                }
                b'?' => self.state = ST_TAG_BODY,
                b'>' => self.state = ST_TEXT,
                _ if b.is_ascii_alphabetic() => {
                    self.tag_name[0] = b.to_ascii_lowercase();
                    self.tag_name_len = 1;
                    self.state = ST_TAG_NAME;
                }
                _ => self.state = ST_TEXT,
            },
            ST_BANG => match b {
                b'-' => {
                    self.comment_stage += 1;
                    if self.comment_stage == 2 {
                        self.state = ST_COMMENT;
                        self.comment_stage = 0;
                    }
                }
                b'>' => self.state = ST_TEXT,
                _ => self.state = ST_TAG_BODY,
            },
            ST_COMMENT => match b {
                b'-' => {
                    if self.comment_stage < 2 {
                        self.comment_stage += 1;
                    }
                }
                b'>' if self.comment_stage == 2 => {
                    self.state = ST_TEXT;
                    self.comment_stage = 0;
                }
                _ => self.comment_stage = 0,
            },
            ST_TAG_NAME => match b {
                b'>' => {
                    self.finish_tag();
                    self.state = ST_TEXT;
                }
                b'/' => {
                    self.tag_self_closing = true;
                    self.state = ST_TAG_BODY;
                }
                _ if b <= b' ' => self.state = ST_TAG_BODY,
                _ if self.tag_name_len < self.tag_name.len() => {
                    self.tag_name[self.tag_name_len] = b.to_ascii_lowercase();
                    self.tag_name_len += 1;
                }
                _ => {}
            },
            ST_TAG_BODY => match b {
                b'"' | b'\'' => {
                    self.quote_char = b;
                    self.state = ST_TAG_QUOTE;
                }
                b'/' => self.tag_self_closing = true,
                b'>' => {
                    self.finish_tag();
                    self.state = ST_TEXT;
                }
                _ if b > b' ' => self.tag_self_closing = false,
                _ => {}
            },
            ST_TAG_QUOTE if b == self.quote_char => {
                self.state = ST_TAG_BODY;
            }
            _ => {}
        }
    }

    fn finish_tag(&mut self) {
        let name = &self.tag_name[..self.tag_name_len];
        let tag_id = match name {
            b"rt" => SKIP_RT,
            b"head" => SKIP_HEAD,
            b"style" => SKIP_STYLE,
            b"script" => SKIP_SCRIPT,
            _ => SKIP_NONE,
        };
        if tag_id != SKIP_NONE {
            if self.is_closing_tag {
                if self.skip_depth > 0 && self.skip_tag_id == tag_id {
                    self.skip_depth -= 1;
                    if self.skip_depth == 0 {
                        self.skip_tag_id = SKIP_NONE;
                    }
                }
            } else if !self.tag_self_closing {
                if self.skip_depth == 0 {
                    self.skip_tag_id = tag_id;
                    self.skip_depth = 1;
                } else if self.skip_tag_id == tag_id {
                    self.skip_depth += 1;
                }
            }
            self.counter.break_word();
            return;
        }
        if !is_inline_tag(name) {
            self.counter.break_word();
        }
    }

    fn resolve_entity(&mut self) {
        let entity = &self.entity_buf[..self.entity_len];
        if entity.is_empty() {
            self.counter.break_word();
            return;
        }
        if entity[0] == b'#' {
            if let Some(cp) = parse_numeric_entity(entity) {
                if (1..=127).contains(&cp) {
                    self.counter.push_ascii(cp as usize);
                } else if cp >= 128 {
                    self.counter.push_non_ascii(cp);
                } else {
                    self.counter.break_word();
                }
            } else {
                self.counter.break_word();
            }
            return;
        }
        if entity == b"apos" || entity == b"rsquo" {
            self.counter.push_ascii(b'\'' as usize);
        } else {
            self.counter.break_word();
        }
    }
}

fn is_inline_tag(name: &[u8]) -> bool {
    matches!(
        name,
        b"a" | b"b"
            | b"i"
            | b"u"
            | b"s"
            | b"q"
            | b"em"
            | b"rb"
            | b"rp"
            | b"sup"
            | b"sub"
            | b"bdi"
            | b"span"
            | b"ruby"
            | b"mark"
            | b"code"
            | b"small"
            | b"strong"
    )
}

fn parse_numeric_entity(buf: &[u8]) -> Option<u32> {
    if buf.len() < 2 {
        return None;
    }
    let is_hex = buf[1] == b'x' || buf[1] == b'X';
    let start = if is_hex { 2 } else { 1 };
    if start >= buf.len() {
        return None;
    }
    let mut value = 0u32;
    for &b in &buf[start..] {
        let digit = match b {
            b'0'..=b'9' => u32::from(b - b'0'),
            b'a'..=b'f' if is_hex => u32::from(b - b'a' + 10),
            b'A'..=b'F' if is_hex => u32::from(b - b'A' + 10),
            _ => return None,
        };
        value = value
            .checked_mul(if is_hex { 16 } else { 10 })?
            .checked_add(digit)?;
        if value > 0x10_FFFF {
            return None;
        }
    }
    Some(value)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn counts_cjk_latin_and_html_words_excluding_scripts() {
        assert_eq!(count_words("Hello, world! 你好世界"), 6);
        assert_eq!(
            count_html(
                "<html><head><style>body{color:red}</style><script>alert(1)</script></head><body><p>测试 <b>one-two</b></p></body></html>"
            ),
            3
        );
        assert_eq!(count_words(""), 0);
    }
}
