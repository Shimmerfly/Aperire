use crate::model::{AperireError, BookFormat, Chapter, ChapterBundlePayload, ParsedBook, TocNode};
use crate::parser::bundle_wire::{BundleCapabilities, encode_bundle_wire};
use crate::parser::charset::{
    canonical_charset_name, decode_lenient, detect_txt_charset, resolve_encoding,
};
use crate::parser::chinese::{ChineseConversionMode, convert_chinese_text};
use crate::parser::word_counter::{count_utf8_bytes, count_words};
use crate::parser::{FileSource, RandomAccessSource};
use encoding_rs::Encoding;
use rayon::prelude::*;
use regex::Regex;
use std::collections::HashMap;
use std::fs::File;
use std::path::Path;
use std::sync::LazyLock;

pub const MAX_TITLE_LENGTH: usize = 50;
pub const MAX_TITLE_UTF8_BYTES: usize = MAX_TITLE_LENGTH * 4 + 32;
pub const MAX_CHAPTER_BYTES: i64 = 64 * 1024;
pub const CHECKPOINT_INTERVAL_BYTES: i64 = 4 * 1024;

const CHARSET_SAMPLE_SIZE: usize = 8192;
const SNIPPET_MAX_READ_BYTES: i64 = 4096;
const MAX_CHAPTER_READ_BYTES: usize = 16 * 1024 * 1024;
const STREAM_CHUNK_BYTES: usize = 64 * 1024;

const MAX_NO_SEP_TAIL_LENGTH: usize = 16;
const TARGET_FALLBACK_CHUNK_BYTES: i64 = 40 * 1024;
const TOC_BLOCK_MIN_RUN: usize = 5;
const TOC_BLOCK_MAX_GAP_BYTES: i64 = 160;
const TIER2_MIN_CANDIDATES: usize = 3;
const TIER2_MIN_MEDIAN_GAP_BYTES: i64 = 600;
const TIER2_MIN_COVERAGE_RATIO: f64 = 0.45;
const TIER2_MIN_ACCEPT_SCORE: f64 = 55.0;

const VALID_TAIL_SEPARATORS: &str = " \t\u{3000}:：、.-—·】]）)《「『|";
const PROSE_PARTICLE_STARTERS: &str = "里中的就被把是说看才也还已都正在给从向和与对为";
const TRAILING_DECORATORS: &str = " \t\u{3000}】]）)=*☆★●◆◇■□※·•─—";

static CHINESE_CHAPTER_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"^(?:[☆★●◆◇■□※·•=*─—\-【\[（(]+[\s、.]*|(?:正文|VIP|免费)?卷?\s+)?(第\s*([0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)\s*[章节節回卷巻折篇編集幕部话話讲講])(.*)$",
    )
    .expect("valid Chinese chapter regex")
});

static ENGLISH_CHAPTER_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"(?i)^(?:[☆★●◆◇■□=*【\[（(]+\s*)?((?:Chapter|Part|Book|Section|Act|Episode|Volume)\s+([0-9]+|[IVXLCDM]+)(?:$|[\s:：.\-—].{0,40})|(?:Prologue|Epilogue)(?:$|[\s:：\-—].{0,40}))$",
    )
    .expect("valid English chapter regex")
});

static RUSSIAN_CHAPTER_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"(?i)^(?:[☆★●◆◇■□=*【\[（(]+\s*)?((?:Глава|Часть|Книга|Раздел|Том|Акт|Действие|Эпизод|Песнь)\s+([0-9]+|[IVXLCDM]+)(?:$|[\s:：.\-—].{0,40})|(?:Пролог|Эпилог|Предисловие|Послесловие|Введение|Заключение)(?:$|[\s:：\-—].{0,40}))$",
    )
    .expect("valid Russian chapter regex")
});

static SPECIAL_SECTION_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"^(?:[☆★●◆◇■□※·•=*【\[（(]+[\s、.]*)?((?:楔子|序章|序幕|前言|引子|尾声|终章|終章|后记|後記|あとがき|まえがき|プロローグ|エピローグ|幕間|番外編|番外|外传|外伝|完本感言|大结局)(?:\s*([0-9０-９零〇一二两三四五六七八九十百]+))?|序言)(.*)$",
    )
    .expect("valid special section regex")
});

static TIER2_NUMERIC_DELIM_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:[☆★●◆◇■□※·•]+[\s、.]*)?([0-9０-９]{1,4})\s*([.、:：\s])\s*(.*)$")
        .expect("valid numeric delim regex")
});

static TIER2_NUMERIC_BARE_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^([0-9０-９]{1,4})$").expect("valid numeric bare regex"));

static TIER2_NUMERIC_BRACKET_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^[（(【\[]\s*([0-9０-９]{1,4})\s*[）)】\]](.*)$")
        .expect("valid numeric bracket regex")
});

static TIER2_CHINESE_NUM_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"^(?:[（(【\[]\s*([零〇一二两三四五六七八九十百千]+)\s*[）)】\]](.*)|([零〇一二两三四五六七八九十百千]+)\s*[、.．:：\s](.*))$",
    )
    .expect("valid Chinese num regex")
});

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
enum CandidateFamily {
    Primary,
    NumericDelimited,
    NumericBare,
    NumericBracketed,
    ChineseNumeric,
}

#[derive(Debug, Clone)]
struct CandidateMatch {
    family: CandidateFamily,
    title: String,
    sequence_number: Option<i32>,
    byte_offset: i64,
    cum_words_before: i64,
    prev_line_blank: bool,
}

#[derive(Default)]
struct BoundaryCheckpoints {
    offsets: Vec<i64>,
    cum_words: Vec<i64>,
}

impl BoundaryCheckpoints {
    fn record(&mut self, byte_offset: i64, words: i64) {
        self.offsets.push(byte_offset);
        self.cum_words.push(words);
    }

    fn find_split_index(
        &self,
        start_exclusive: i64,
        target_offset: i64,
        end_exclusive: i64,
    ) -> Option<usize> {
        if self.offsets.is_empty() {
            return None;
        }
        let mut lo = 0usize;
        let mut hi = self.offsets.len() - 1;
        let mut best: Option<usize> = None;
        while lo <= hi {
            let mid = lo + (hi - lo) / 2;
            let off = self.offsets[mid];
            if off <= start_exclusive {
                lo = mid + 1;
            } else if off >= end_exclusive {
                if mid == 0 {
                    break;
                }
                hi = mid - 1;
            } else {
                best = Some(mid);
                if off <= target_offset {
                    lo = mid + 1;
                } else {
                    if mid == 0 {
                        break;
                    }
                    hi = mid - 1;
                }
            }
        }
        if let Some(b) = best
            && b > 0
            && self.offsets[b] > target_offset
            && self.offsets[b - 1] > start_exclusive
        {
            let prev_diff = target_offset - self.offsets[b - 1];
            let curr_diff = self.offsets[b] - target_offset;
            if prev_diff <= curr_diff {
                return Some(b - 1);
            }
        }
        best
    }
}

pub struct TxtChaptersResult {
    pub chapters: Vec<Chapter>,
    pub word_count: i64,
    pub toc_tree: Vec<TocNode>,
}

pub fn parse_txt_file(path: &Path, fallback_title: &str) -> Result<ParsedBook, AperireError> {
    let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
    let source = FileSource::from_file(file)?;
    parse_txt_source(&source, fallback_title)
}

pub fn parse_txt_source(
    source: &dyn RandomAccessSource,
    fallback_title: &str,
) -> Result<ParsedBook, AperireError> {
    let sample_len = (source.len() as usize).min(CHARSET_SAMPLE_SIZE);
    let sample = source.read_range(0, sample_len)?;
    let detected = detect_txt_charset(&sample);
    let result = extract_chapters_from_source(source, detected.encoding())?;

    Ok(ParsedBook {
        title: fallback_title.to_owned(),
        format: BookFormat::Txt.extension().to_owned(),
        charset: detected.canonical_name().to_owned(),
        author: None,
        authors: Vec::new(),
        description: None,
        series: None,
        series_position: None,
        book_uuid: None,
        word_count: result.word_count,
        cover_path: None,
        original_title: None,
        title_sort: None,
        author_sort: None,
        subtitle: None,
        illustrator: None,
        illustrators: Vec::new(),
        translator: None,
        translators: Vec::new(),
        publisher: None,
        publish_date: None,
        extent: None,
        publication_type: None,
        source_url: None,
        isbn: None,
        language: None,
        subjects: None,
        subject_list: Vec::new(),
        rights: None,
        page_progression_direction: None,
        primary_writing_mode: None,
        chapters: result.chapters,
        toc_tree: result.toc_tree,
    })
}

pub fn extract_chapters_from_bytes(
    bytes: &[u8],
    charset_name: &str,
) -> Result<TxtChaptersResult, AperireError> {
    extract_chapters_from_source(
        &crate::parser::SliceSource::new(bytes),
        resolve_encoding(charset_name),
    )
}

const PARALLEL_TXT_MIN_BYTES: u64 = 512 * 1024;
const PARALLEL_CHUNK_MIN_BYTES: u64 = 256 * 1024;

#[inline]
fn is_lf_parallel_safe(encoding: &'static Encoding) -> bool {
    encoding != encoding_rs::UTF_16LE
        && encoding != encoding_rs::UTF_16BE
        && encoding != encoding_rs::ISO_2022_JP
}

struct ChunkScanResult {
    start_offset: u64,
    primary_candidates: Vec<CandidateMatch>,
    fallback_candidates: Vec<CandidateMatch>,
    checkpoints: BoundaryCheckpoints,
    word_count: i64,
    first_content_offset: i64,
    ends_with_blank: bool,
}

fn snap_split_offset_to_newline(
    source: &dyn RandomAccessSource,
    target: u64,
    total_len: u64,
) -> Result<u64, AperireError> {
    let mut pos = target.min(total_len);
    let mut probe = [0u8; 4096];
    while pos < total_len {
        let to_read = ((total_len - pos) as usize).min(probe.len());
        let n = source.read_at(pos, &mut probe[..to_read])?;
        if n == 0 {
            return Ok(total_len);
        }
        if let Some(nl) = memchr::memchr(b'\n', &probe[..n]) {
            return Ok(pos + nl as u64 + 1);
        }
        pos += n as u64;
    }
    Ok(total_len)
}

fn scan_txt_range(
    source: &dyn RandomAccessSource,
    encoding: &'static Encoding,
    start_offset: u64,
    end_offset: u64,
) -> Result<ChunkScanResult, AperireError> {
    let is_utf8 = encoding == encoding_rs::UTF_8;
    let is_utf16_le = encoding == encoding_rs::UTF_16LE;
    let is_utf16_be = encoding == encoding_rs::UTF_16BE;

    let mut primary_candidates = Vec::new();
    let mut fallback_candidates = Vec::new();
    let mut checkpoints = BoundaryCheckpoints::default();

    let mut total_bytes_read = start_offset as i64;
    let mut chunk_word_count = 0i64;
    let mut last_checkpoint_offset = total_bytes_read;
    let mut prev_line_blank = true;
    let mut first_content_offset = -1i64;
    let mut decode_scratch = String::with_capacity(if is_utf8 { 0 } else { 512 });

    let mut reader =
        SourceLineReader::new_range(source, start_offset, end_offset, is_utf16_le, is_utf16_be);
    while let Some((line_slice, line_byte_count)) = reader.read_next_line()? {
        let line_start_offset = total_bytes_read;
        let line_words_before = chunk_word_count;

        let (line_words, is_blank_line, candidate_line) = if is_utf8 {
            let words = count_utf8_bytes(line_slice);
            let first_non_blank = find_first_non_blank_utf8_offset(line_slice);
            match first_non_blank {
                None => (words, true, None),
                Some(start) => {
                    let rem = &line_slice[start..];
                    let cand = if rem.len() <= MAX_TITLE_UTF8_BYTES
                        && is_possible_utf8_chapter_start(rem)
                    {
                        let text = String::from_utf8_lossy(rem);
                        let trimmed = text.trim();
                        (trimmed.chars().count() <= MAX_TITLE_LENGTH).then(|| trimmed.to_owned())
                    } else {
                        None
                    };
                    (words, false, cand)
                }
            }
        } else {
            decode_into_scratch(line_slice, encoding, &mut decode_scratch);
            let decoded = decode_scratch
                .strip_prefix('\u{FEFF}')
                .unwrap_or(&decode_scratch);
            let words = count_words(decoded);
            let trimmed = decoded.trim_matches(|c: char| c.is_whitespace() || c == '\u{FEFF}');
            if let Some(first_char) = trimmed.chars().next() {
                let cand = if is_possible_chapter_start(first_char)
                    && trimmed.chars().count() <= MAX_TITLE_LENGTH
                {
                    Some(trimmed.to_owned())
                } else {
                    None
                };
                (words, false, cand)
            } else {
                (words, true, None)
            }
        };

        if !is_blank_line && first_content_offset < 0 {
            first_content_offset = line_start_offset;
        }

        if let Some(cand) = candidate_line {
            record_candidate(
                &cand,
                line_start_offset,
                line_words_before,
                prev_line_blank,
                &mut primary_candidates,
                &mut fallback_candidates,
            );
        }

        total_bytes_read += line_byte_count;
        chunk_word_count += line_words;
        prev_line_blank = is_blank_line;

        if total_bytes_read - last_checkpoint_offset >= CHECKPOINT_INTERVAL_BYTES {
            checkpoints.record(total_bytes_read, chunk_word_count);
            last_checkpoint_offset = total_bytes_read;
        }
    }

    Ok(ChunkScanResult {
        start_offset,
        primary_candidates,
        fallback_candidates,
        checkpoints,
        word_count: chunk_word_count,
        first_content_offset,
        ends_with_blank: prev_line_blank,
    })
}

fn decode_into_scratch(bytes: &[u8], encoding: &'static Encoding, out: &mut String) {
    out.clear();
    if bytes.is_empty() {
        return;
    }
    let mut decoder = encoding.new_decoder_without_bom_handling();
    if let Some(cap) = decoder.max_utf8_buffer_length(bytes.len())
        && out.capacity() < cap
    {
        out.reserve(cap - out.len());
    }
    let _ = decoder.decode_to_string(bytes, out, true);
}

pub fn extract_chapters_from_source(
    source: &dyn RandomAccessSource,
    encoding: &'static Encoding,
) -> Result<TxtChaptersResult, AperireError> {
    let total_len = source.len();
    if total_len >= PARALLEL_TXT_MIN_BYTES && is_lf_parallel_safe(encoding) {
        let threads = rayon::current_num_threads().clamp(1, 16) as u64;
        let chunk_size = (total_len / threads).max(PARALLEL_CHUNK_MIN_BYTES);
        let mut boundaries = Vec::with_capacity((threads as usize) + 1);
        boundaries.push(0u64);
        let mut cursor = chunk_size;
        while cursor < total_len {
            let snapped = snap_split_offset_to_newline(source, cursor, total_len)?;
            if boundaries.last().is_some_and(|&last| snapped > last) && snapped < total_len {
                boundaries.push(snapped);
            }
            if snapped >= total_len {
                break;
            }
            cursor = snapped + chunk_size;
        }
        boundaries.push(total_len);

        if boundaries.len() > 2 {
            let ranges: Vec<(u64, u64)> = boundaries.windows(2).map(|w| (w[0], w[1])).collect();
            let chunk_results: Result<Vec<ChunkScanResult>, AperireError> = ranges
                .into_par_iter()
                .map(|(s, e)| scan_txt_range(source, encoding, s, e))
                .collect();
            let chunk_results = chunk_results?;

            let mut primary_candidates = Vec::new();
            let mut fallback_candidates = Vec::new();
            let mut checkpoints = BoundaryCheckpoints::default();
            let mut total_word_count = 0i64;
            let mut first_content_offset = -1i64;
            let mut prev_chunk_ended_blank = true;

            for chunk in chunk_results {
                let chunk_start_i64 = chunk.start_offset as i64;
                if first_content_offset < 0 && chunk.first_content_offset >= 0 {
                    first_content_offset = chunk.first_content_offset;
                }
                for mut cand in chunk.primary_candidates {
                    if cand.byte_offset == chunk_start_i64 {
                        cand.prev_line_blank = prev_chunk_ended_blank;
                    }
                    cand.cum_words_before += total_word_count;
                    primary_candidates.push(cand);
                }
                for mut cand in chunk.fallback_candidates {
                    if cand.byte_offset == chunk_start_i64 {
                        cand.prev_line_blank = prev_chunk_ended_blank;
                    }
                    cand.cum_words_before += total_word_count;
                    fallback_candidates.push(cand);
                }
                for (off, words) in chunk
                    .checkpoints
                    .offsets
                    .into_iter()
                    .zip(chunk.checkpoints.cum_words)
                {
                    checkpoints.record(off, words + total_word_count);
                }
                total_word_count += chunk.word_count;
                prev_chunk_ended_blank = chunk.ends_with_blank;
            }

            let (chapters, toc_tree) = build_chapters(
                primary_candidates,
                fallback_candidates,
                first_content_offset,
                total_len as i64,
                total_word_count,
                &checkpoints,
            );
            return Ok(TxtChaptersResult {
                chapters,
                word_count: total_word_count,
                toc_tree,
            });
        }
    }

    let scan = scan_txt_range(source, encoding, 0, total_len)?;
    let (chapters, toc_tree) = build_chapters(
        scan.primary_candidates,
        scan.fallback_candidates,
        scan.first_content_offset,
        total_len as i64,
        scan.word_count,
        &scan.checkpoints,
    );

    Ok(TxtChaptersResult {
        chapters,
        word_count: scan.word_count,
        toc_tree,
    })
}

pub fn load_chapter_text(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    start_byte_offset: i64,
    byte_length: i64,
) -> Result<String, AperireError> {
    if byte_length <= 0 {
        return Ok(String::new());
    }
    let start = u64::try_from(start_byte_offset.max(0)).unwrap_or(0);
    let len = usize::try_from(byte_length)
        .unwrap_or(MAX_CHAPTER_READ_BYTES)
        .min(MAX_CHAPTER_READ_BYTES);
    let bytes = source.read_range(start, len)?;
    let enc = resolve_encoding(charset_name);
    Ok(decode_lenient(&bytes, enc))
}

pub fn load_chapter_html(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    chapter_index: i32,
    chapter_title: &str,
    start_byte_offset: i64,
    byte_length: i64,
) -> Result<String, AperireError> {
    let raw = load_chapter_text(source, charset_name, start_byte_offset, byte_length)?;
    Ok(parse_content_to_html(
        &raw,
        chapter_index,
        Some(chapter_title),
    ))
}

pub fn load_chapter_bundle(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    chapter_index: i32,
    chapter_title: &str,
    start_byte_offset: i64,
    byte_length: i64,
) -> Result<ChapterBundlePayload, AperireError> {
    let section_html = load_chapter_html(
        source,
        charset_name,
        chapter_index,
        chapter_title,
        start_byte_offset,
        byte_length,
    )?;
    Ok(ChapterBundlePayload {
        chapter_index,
        external_css_urls: Vec::new(),
        inline_css: String::new(),
        body_classes: Vec::new(),
        section_html,
        is_fixed_layout: false,
        viewport_width: 0,
        viewport_height: 0,
    })
}

pub fn load_chapter_bundle_wire(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    chapter_index: i32,
    chapter_title: &str,
    start_byte_offset: i64,
    byte_length: i64,
    conversion_mode: ChineseConversionMode,
) -> Result<Vec<u8>, AperireError> {
    let raw = load_chapter_text(source, charset_name, start_byte_offset, byte_length)?;
    let section_html =
        parse_content_to_html_with_block_hint(&raw, chapter_index, Some(chapter_title), true);
    let payload = ChapterBundlePayload {
        chapter_index,
        external_css_urls: Vec::new(),
        inline_css: String::new(),
        body_classes: Vec::new(),
        section_html,
        is_fixed_layout: false,
        viewport_width: 0,
        viewport_height: 0,
    };
    let caps = BundleCapabilities {
        pre_annotated: true,
        has_inline_colors: false,
        has_footnote_candidates: false,
    };
    Ok(encode_bundle_wire(&payload, caps, conversion_mode))
}

pub fn load_chapter_snippet(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    chapter_title: &str,
    start_byte_offset: i64,
    byte_length: i64,
    max_length: usize,
) -> Result<String, AperireError> {
    let target_size = byte_length.min(SNIPPET_MAX_READ_BYTES);
    if target_size <= 0 || max_length == 0 {
        return Ok(String::new());
    }
    let raw = load_chapter_text(source, charset_name, start_byte_offset, target_size)?;
    Ok(extract_snippet(&raw, max_length, Some(chapter_title)))
}

pub fn extract_chapter_blocks(
    source: &dyn RandomAccessSource,
    charset_name: &str,
    start_byte_offset: i64,
    byte_length: i64,
    conversion_mode: ChineseConversionMode,
) -> Result<Vec<String>, AperireError> {
    if byte_length <= 0 {
        return Ok(Vec::new());
    }
    let raw = load_chapter_text(source, charset_name, start_byte_offset, byte_length)?;
    let stripped = raw.strip_prefix('\u{FEFF}').unwrap_or(&raw);
    let normalized = convert_chinese_text(stripped, conversion_mode);
    Ok(normalized
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .map(ToOwned::to_owned)
        .collect())
}

pub fn parse_content_to_html(
    raw_content: &str,
    chapter_index: i32,
    expected_title: Option<&str>,
) -> String {
    parse_content_to_html_with_block_hint(raw_content, chapter_index, expected_title, false)
}

fn parse_content_to_html_with_block_hint(
    raw_content: &str,
    chapter_index: i32,
    expected_title: Option<&str>,
    mark_flat_blocks: bool,
) -> String {
    let content = raw_content.strip_prefix('\u{FEFF}').unwrap_or(raw_content);
    let mut out = String::with_capacity((content.len() + 64).max(128));
    out.push_str("<section class=\"mr-chapter\" id=\"chapter-");
    out.push_str(&chapter_index.to_string());
    out.push_str("\" data-chapter-index=\"");
    out.push_str(&chapter_index.to_string());
    if mark_flat_blocks {
        out.push_str("\" data-mr-blocks=\"children\">");
    } else {
        out.push_str("\">");
    }

    let mut is_first_non_blank = true;
    for line in content.split('\n') {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        if is_first_non_blank {
            is_first_non_blank = false;
            if let Some(matched_title) = resolve_heading_for_first_line(trimmed, expected_title) {
                out.push_str("<h2>");
                append_escaped_html(&mut out, &matched_title);
                out.push_str("</h2>");
                continue;
            }
        }
        out.push_str("<p>");
        append_escaped_html(&mut out, trimmed);
        out.push_str("</p>");
    }
    out.push_str("</section>");
    out
}

pub fn extract_snippet(
    raw_content: &str,
    max_length: usize,
    expected_title: Option<&str>,
) -> String {
    let content = raw_content.strip_prefix('\u{FEFF}').unwrap_or(raw_content);
    let mut is_first_non_blank = true;
    for raw_line in content.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }
        if is_first_non_blank && resolve_heading_for_first_line(line, expected_title).is_some() {
            is_first_non_blank = false;
            continue;
        }
        return line.chars().take(max_length).collect();
    }
    String::new()
}

pub fn match_primary_title(line: &str) -> Option<String> {
    classify_primary_candidate(line.trim()).map(|m| m.title)
}

pub fn resolve_heading_for_first_line(line: &str, expected_title: Option<&str>) -> Option<String> {
    if let Some(expected) = expected_title.filter(|s| !s.trim().is_empty()) {
        let cleaned = clean_title(line);
        return if line == expected || cleaned == expected {
            Some(expected.to_owned())
        } else {
            None
        };
    }
    match_primary_title(line)
}

pub fn detect_txt_charset_name(sample_bytes: &[u8]) -> &'static str {
    detect_txt_charset(sample_bytes).canonical_name()
}

pub fn canonical_charset_for_label(label: &str) -> &'static str {
    canonical_charset_name(resolve_encoding(label))
}

fn append_escaped_html(out: &mut String, text: &str) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&#39;"),
            _ => out.push(ch),
        }
    }
}

fn find_first_non_blank_utf8_offset(bytes: &[u8]) -> Option<usize> {
    let mut i = 0;
    let end = bytes.len();
    while i < end {
        let b0 = bytes[i];
        if b0 <= 0x20 {
            i += 1;
        } else if (b0 == 0xE3 && i + 2 < end && bytes[i + 1] == 0x80 && bytes[i + 2] == 0x80)
            || (b0 == 0xEF && i + 2 < end && bytes[i + 1] == 0xBB && bytes[i + 2] == 0xBF)
        {
            i += 3;
        } else {
            return Some(i);
        }
    }
    None
}

pub fn is_possible_chapter_start(c: char) -> bool {
    matches!(
        c,
        '0'..='9'
            | '０'..='９'
            | 'C' | 'c' | 'P' | 'p' | 'B' | 'b' | 'S' | 's' | 'A' | 'a' | 'E' | 'e' | 'V' | 'v'
            | 'А' | 'а' | 'В' | 'в' | 'Г' | 'г' | 'Д' | 'д' | 'З' | 'з' | 'К' | 'к'
            | 'П' | 'п' | 'Р' | 'р' | 'Т' | 'т' | 'Ч' | 'ч' | 'Э' | 'э'
            | '[' | '(' | '=' | '-' | '*'
            | '第' | '楔' | '序' | '尾' | '番' | '后' | '後' | '前' | '引'
            | '终' | '終' | '外' | '完' | '大' | '正' | '卷' | '免' | '幕'
            | 'あ' | 'ま' | 'プ' | 'エ'
            | '零' | '〇' | '一' | '二' | '两' | '三' | '四' | '五' | '六' | '七' | '八' | '九' | '十' | '百' | '千'
            | '☆' | '★' | '●' | '◆' | '◇' | '■' | '□' | '※' | '·' | '•' | '─' | '—' | '【' | '（'
    )
}

pub fn is_possible_utf8_chapter_start(bytes: &[u8]) -> bool {
    if bytes.is_empty() {
        return false;
    }
    let b0 = bytes[0];
    if b0 < 0x80 {
        return is_possible_chapter_start(char::from(b0));
    }
    if b0 == 0xC2 && bytes.len() >= 2 && bytes[1] == 0xB7 {
        return true;
    }
    if (b0 == 0xD0 || b0 == 0xD1) && bytes.len() >= 2 {
        let seq2 = (u16::from(b0) << 8) | u16::from(bytes[1]);
        return matches!(
            seq2,
            0xD090
                | 0xD0B0
                | 0xD092
                | 0xD0B2
                | 0xD093
                | 0xD0B3
                | 0xD094
                | 0xD0B4
                | 0xD097
                | 0xD0B7
                | 0xD09A
                | 0xD0BA
                | 0xD09F
                | 0xD0BF
                | 0xD0A0
                | 0xD180
                | 0xD0A2
                | 0xD182
                | 0xD0A7
                | 0xD187
                | 0xD0AD
                | 0xD18D
        );
    }
    if bytes.len() < 3 {
        return false;
    }
    let seq = (u32::from(b0) << 16) | (u32::from(bytes[1]) << 8) | u32::from(bytes[2]);
    if (0xEFBC90..=0xEFBC99).contains(&seq) {
        return true;
    }
    matches!(
        seq,
        0xE7ACAC
            | 0xE795AA
            | 0xE5BA8F
            | 0xE5B0BE
            | 0xE5908E
            | 0xE5BE8C
            | 0xE5898D
            | 0xE5BC95
            | 0xE6A594
            | 0xE7BB88
            | 0xE7B582
            | 0xE5A496
            | 0xE5AE8C
            | 0xE5A4A7
            | 0xE6ADA3
            | 0xE58DB7
            | 0xE5858D
            | 0xE5B995
            | 0xE38182
            | 0xE381BE
            | 0xE38397
            | 0xE382A8
            | 0xE99BB6
            | 0xE38087
            | 0xE4B880
            | 0xE4BA8C
            | 0xE4B8A4
            | 0xE4B889
            | 0xE59B9B
            | 0xE4BA94
            | 0xE585AD
            | 0xE4B883
            | 0xE585AB
            | 0xE4B99D
            | 0xE58D81
            | 0xE799BE
            | 0xE58D83
            | 0xE29886
            | 0xE29885
            | 0xE2978F
            | 0xE29786
            | 0xE29787
            | 0xE296A0
            | 0xE296A1
            | 0xE280BB
            | 0xE280A2
            | 0xE29480
            | 0xE28094
            | 0xE38090
            | 0xEFBC88
    )
}

fn record_candidate(
    candidate_line: &str,
    line_start_offset: i64,
    line_words_before: i64,
    prev_line_blank: bool,
    primary_out: &mut Vec<CandidateMatch>,
    fallback_out: &mut Vec<CandidateMatch>,
) {
    if let Some(mut primary) = classify_primary_candidate(candidate_line) {
        primary.byte_offset = line_start_offset;
        primary.cum_words_before = line_words_before;
        primary.prev_line_blank = prev_line_blank;
        primary_out.push(primary);
        return;
    }
    if let Some(mut tier2) = classify_tier2_candidate(candidate_line, prev_line_blank) {
        tier2.byte_offset = line_start_offset;
        tier2.cum_words_before = line_words_before;
        tier2.prev_line_blank = prev_line_blank;
        fallback_out.push(tier2);
    }
}

fn classify_primary_candidate(trimmed: &str) -> Option<CandidateMatch> {
    let first = trimmed.chars().next()?;
    if trimmed.chars().count() > MAX_TITLE_LENGTH || !is_possible_chapter_start(first) {
        return None;
    }
    match_chinese_chapter(trimmed)
        .or_else(|| match_english_chapter(trimmed))
        .or_else(|| match_russian_chapter(trimmed))
        .or_else(|| match_special_section(trimmed))
}

fn classify_tier2_candidate(trimmed: &str, prev_line_blank: bool) -> Option<CandidateMatch> {
    if trimmed.is_empty() || trimmed.chars().count() > MAX_TITLE_LENGTH {
        return None;
    }
    if prev_line_blank && let Some(m) = match_numeric_bare(trimmed) {
        return Some(m);
    }
    match_numeric_delimited(trimmed)
        .or_else(|| match_numeric_bracketed(trimmed))
        .or_else(|| match_chinese_numeric(trimmed))
}

fn match_chinese_chapter(trimmed: &str) -> Option<CandidateMatch> {
    let caps = CHINESE_CHAPTER_RE.captures(trimmed)?;
    let tail = caps.get(3).map_or("", |m| m.as_str());
    if !is_valid_heading_tail(tail) {
        return None;
    }
    let seq = caps
        .get(2)
        .and_then(|m| parse_chinese_or_arabic_number(m.as_str()));
    Some(CandidateMatch {
        family: CandidateFamily::Primary,
        title: clean_title(trimmed),
        sequence_number: seq,
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_english_chapter(trimmed: &str) -> Option<CandidateMatch> {
    let caps = ENGLISH_CHAPTER_RE.captures(trimmed)?;
    let title = clean_title(trimmed);
    if ends_with_prose_sentence_punctuation(&title) {
        return None;
    }
    let seq = caps
        .get(2)
        .and_then(|m| parse_arabic_or_roman_number(m.as_str()));
    Some(CandidateMatch {
        family: CandidateFamily::Primary,
        title,
        sequence_number: seq,
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_russian_chapter(trimmed: &str) -> Option<CandidateMatch> {
    let caps = RUSSIAN_CHAPTER_RE.captures(trimmed)?;
    let title = clean_title(trimmed);
    if ends_with_prose_sentence_punctuation(&title) {
        return None;
    }
    let seq = caps
        .get(2)
        .and_then(|m| parse_arabic_or_roman_number(m.as_str()));
    Some(CandidateMatch {
        family: CandidateFamily::Primary,
        title,
        sequence_number: seq,
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_special_section(trimmed: &str) -> Option<CandidateMatch> {
    let caps = SPECIAL_SECTION_RE.captures(trimmed)?;
    let head = caps.get(1).map_or("", |m| m.as_str());
    let tail = caps.get(3).map_or("", |m| m.as_str());
    let valid_tail = if head == "序言" {
        tail.trim_end_matches(|c| TRAILING_DECORATORS.contains(c))
            .is_empty()
    } else {
        is_valid_special_tail(tail)
    };
    if !valid_tail {
        return None;
    }
    let seq = caps
        .get(2)
        .and_then(|m| parse_chinese_or_arabic_number(m.as_str()));
    Some(CandidateMatch {
        family: CandidateFamily::Primary,
        title: clean_title(trimmed),
        sequence_number: seq,
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_numeric_bare(trimmed: &str) -> Option<CandidateMatch> {
    let caps = TIER2_NUMERIC_BARE_RE.captures(trimmed)?;
    let seq = parse_full_or_half_arabic(caps.get(1)?.as_str())?;
    Some(CandidateMatch {
        family: CandidateFamily::NumericBare,
        title: trimmed.to_owned(),
        sequence_number: Some(seq),
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_numeric_delimited(trimmed: &str) -> Option<CandidateMatch> {
    let caps = TIER2_NUMERIC_DELIM_RE.captures(trimmed)?;
    let sep = caps.get(2).map_or("", |m| m.as_str());
    let tail = caps.get(3).map_or("", |m| m.as_str());
    let is_decimal = sep == "." && tail.chars().next().is_some_and(|c| c.is_ascii_digit());
    if is_decimal || tail.chars().count() > 36 || ends_with_prose_sentence_punctuation(tail) {
        return None;
    }
    let seq = parse_full_or_half_arabic(caps.get(1)?.as_str())?;
    Some(CandidateMatch {
        family: CandidateFamily::NumericDelimited,
        title: clean_title(trimmed),
        sequence_number: Some(seq),
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_numeric_bracketed(trimmed: &str) -> Option<CandidateMatch> {
    let caps = TIER2_NUMERIC_BRACKET_RE.captures(trimmed)?;
    let tail = caps.get(2).map_or("", |m| m.as_str()).trim();
    if tail.chars().count() > 36 || ends_with_prose_sentence_punctuation(tail) {
        return None;
    }
    let seq = parse_full_or_half_arabic(caps.get(1)?.as_str())?;
    Some(CandidateMatch {
        family: CandidateFamily::NumericBracketed,
        title: clean_title(trimmed),
        sequence_number: Some(seq),
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn match_chinese_numeric(trimmed: &str) -> Option<CandidateMatch> {
    let caps = TIER2_CHINESE_NUM_RE.captures(trimmed)?;
    let num_token = caps.get(1).or_else(|| caps.get(3))?.as_str();
    let tail = caps
        .get(2)
        .or_else(|| caps.get(4))
        .map_or("", |m| m.as_str())
        .trim();
    if tail.chars().count() > 36 || ends_with_prose_sentence_punctuation(tail) {
        return None;
    }
    let seq = parse_chinese_or_arabic_number(num_token)?;
    Some(CandidateMatch {
        family: CandidateFamily::ChineseNumeric,
        title: clean_title(trimmed),
        sequence_number: Some(seq),
        byte_offset: 0,
        cum_words_before: 0,
        prev_line_blank: false,
    })
}

fn is_valid_heading_tail(raw_tail: &str) -> bool {
    let cleaned = raw_tail.trim_end_matches(|c| TRAILING_DECORATORS.contains(c));
    if cleaned.is_empty() {
        return true;
    }
    let char_len = cleaned.chars().count();
    if char_len > 40 {
        return false;
    }
    let Some(first) = cleaned.chars().next() else {
        return true;
    };
    if VALID_TAIL_SEPARATORS.contains(first) {
        return !ends_with_strict_prose_break(cleaned);
    }
    char_len <= MAX_NO_SEP_TAIL_LENGTH
        && !PROSE_PARTICLE_STARTERS.contains(first)
        && !ends_with_prose_sentence_punctuation(cleaned)
}

fn is_valid_special_tail(raw_tail: &str) -> bool {
    let cleaned = raw_tail.trim_end_matches(|c| TRAILING_DECORATORS.contains(c));
    if cleaned.is_empty() {
        return true;
    }
    let Some(first) = cleaned.chars().next() else {
        return true;
    };
    cleaned.chars().count() <= 36
        && VALID_TAIL_SEPARATORS.contains(first)
        && !ends_with_strict_prose_break(cleaned)
}

fn ends_with_strict_prose_break(text: &str) -> bool {
    matches!(
        text.trim_end().chars().last(),
        Some('。' | '，' | '；' | ',' | ';')
    )
}

fn ends_with_prose_sentence_punctuation(text: &str) -> bool {
    ends_with_strict_prose_break(text)
        || matches!(text.trim_end().chars().last(), Some('”' | '’' | '…'))
}

fn clean_title(raw: &str) -> String {
    raw.trim().trim_end_matches(['\r', '\n']).to_owned()
}

fn build_chapters(
    primary_raw: Vec<CandidateMatch>,
    fallback_raw: Vec<CandidateMatch>,
    first_content_offset: i64,
    total_bytes: i64,
    total_words: i64,
    checkpoints: &BoundaryCheckpoints,
) -> (Vec<Chapter>, Vec<TocNode>) {
    let resolved_headings = resolve_winning_headings(primary_raw, fallback_raw, total_bytes);
    let has_detected = !resolved_headings.is_empty();
    let raw_chapters = build_raw_chapters(
        &resolved_headings,
        first_content_offset,
        total_bytes,
        total_words,
    );
    split_oversized_chapters(raw_chapters, has_detected, checkpoints)
}

fn resolve_winning_headings(
    primary_raw: Vec<CandidateMatch>,
    fallback_raw: Vec<CandidateMatch>,
    total_bytes: i64,
) -> Vec<CandidateMatch> {
    let primary = filter_embedded_toc_blocks(primary_raw, total_bytes);
    let primary_largest_gap = compute_largest_gap(&primary, total_bytes);
    let primary_covers_book = primary.len() >= 2
        && (total_bytes <= MAX_CHAPTER_BYTES
            || (primary_largest_gap as f64) < (total_bytes as f64) * 0.65);
    if primary_covers_book || (primary.len() == 1 && total_bytes <= MAX_CHAPTER_BYTES) {
        return primary;
    }
    let winning_tier2 = select_best_tier2_family(fallback_raw, total_bytes);
    if winning_tier2.is_empty() {
        primary
    } else if primary.is_empty() {
        winning_tier2
    } else {
        let mut combined = primary;
        combined.extend(winning_tier2);
        combined.sort_by_key(|c| c.byte_offset);
        combined
    }
}

fn filter_embedded_toc_blocks(
    candidates: Vec<CandidateMatch>,
    total_bytes: i64,
) -> Vec<CandidateMatch> {
    if candidates.len() < TOC_BLOCK_MIN_RUN {
        return candidates;
    }
    let mut keep = vec![true; candidates.len()];
    let mut i = 0;
    while i < candidates.len() {
        let mut j = i;
        while j < candidates.len() {
            let next_offset = if j + 1 < candidates.len() {
                candidates[j + 1].byte_offset
            } else {
                total_bytes
            };
            if next_offset - candidates[j].byte_offset > TOC_BLOCK_MAX_GAP_BYTES {
                break;
            }
            j += 1;
        }
        if j - i >= TOC_BLOCK_MIN_RUN {
            keep[i..j].fill(false);
        }
        i = j.max(i + 1);
    }
    candidates
        .into_iter()
        .enumerate()
        .filter_map(|(idx, c)| keep[idx].then_some(c))
        .collect()
}

fn compute_largest_gap(headings: &[CandidateMatch], total_bytes: i64) -> i64 {
    if headings.is_empty() {
        return total_bytes;
    }
    let mut max_gap = headings[0].byte_offset;
    for w in headings.windows(2) {
        let gap = w[1].byte_offset - w[0].byte_offset;
        if gap > max_gap {
            max_gap = gap;
        }
    }
    headings
        .last()
        .map_or(total_bytes, |h| max_gap.max(total_bytes - h.byte_offset))
}

fn select_best_tier2_family(
    candidates: Vec<CandidateMatch>,
    total_bytes: i64,
) -> Vec<CandidateMatch> {
    if candidates.len() < TIER2_MIN_CANDIDATES || total_bytes <= 0 {
        return Vec::new();
    }
    let mut grouped: HashMap<CandidateFamily, Vec<CandidateMatch>> = HashMap::new();
    for c in candidates {
        grouped.entry(c.family).or_default().push(c);
    }
    let order = [
        CandidateFamily::NumericDelimited,
        CandidateFamily::NumericBare,
        CandidateFamily::NumericBracketed,
        CandidateFamily::ChineseNumeric,
    ];
    let mut best_score = TIER2_MIN_ACCEPT_SCORE;
    let mut best_list = Vec::new();
    for fam in order {
        let Some(raw_list) = grouped.remove(&fam) else {
            continue;
        };
        let list = filter_embedded_toc_blocks(raw_list, total_bytes);
        let score = score_tier2_family(&list, total_bytes);
        if score >= best_score {
            best_score = score;
            best_list = list;
        }
    }
    best_list
}

fn score_tier2_family(list: &[CandidateMatch], total_bytes: i64) -> f64 {
    if list.len() < TIER2_MIN_CANDIDATES {
        return 0.0;
    }
    let (Some(first), Some(last)) = (list.first(), list.last()) else {
        return 0.0;
    };
    let coverage = (last.byte_offset - first.byte_offset) as f64 / total_bytes as f64;
    if coverage < TIER2_MIN_COVERAGE_RATIO {
        return 0.0;
    }
    let mut gaps: Vec<i64> = list
        .windows(2)
        .map(|w| w[1].byte_offset - w[0].byte_offset)
        .collect();
    gaps.sort_unstable();
    let median_gap = gaps[gaps.len() / 2];
    if median_gap < TIER2_MIN_MEDIAN_GAP_BYTES {
        return 0.0;
    }

    let mut monotonic_pairs = 0usize;
    let mut comparable_pairs = 0usize;
    for w in list.windows(2) {
        if let (Some(prev), Some(curr)) = (w[0].sequence_number, w[1].sequence_number) {
            comparable_pairs += 1;
            if curr > prev && curr <= prev + 3 {
                monotonic_pairs += 1;
            }
        }
    }
    let monotonicity = if comparable_pairs > 0 {
        monotonic_pairs as f64 / comparable_pairs as f64
    } else {
        0.0
    };
    let blank_ratio = list.iter().filter(|c| c.prev_line_blank).count() as f64 / list.len() as f64;
    let ideal_len_score = if (2_000..=60_000).contains(&median_gap) {
        20.0
    } else if (1_000..=120_000).contains(&median_gap) {
        12.0
    } else {
        4.0
    };
    monotonicity * 50.0 + coverage * 25.0 + ideal_len_score + blank_ratio * 5.0
}

fn build_raw_chapters(
    headings: &[CandidateMatch],
    first_content_offset: i64,
    total_bytes: i64,
    total_words: i64,
) -> Vec<Chapter> {
    if headings.is_empty() {
        return vec![Chapter {
            index: 0,
            title: "序言".to_owned(),
            start_byte_offset: 0,
            byte_length: total_bytes,
            resource_path: Some("chapter_0.html".to_owned()),
            char_count: total_words,
            anchor_id: None,
        }];
    }

    let mut chapters = Vec::with_capacity(headings.len() + 1);
    let first_heading = &headings[0];
    if first_content_offset >= 0 && first_content_offset < first_heading.byte_offset {
        chapters.push(Chapter {
            index: 0,
            title: "序言".to_owned(),
            start_byte_offset: 0,
            byte_length: first_heading.byte_offset,
            resource_path: Some("chapter_0.html".to_owned()),
            char_count: first_heading.cum_words_before,
            anchor_id: None,
        });
    }

    for (i, h) in headings.iter().enumerate() {
        let start_offset = if i == 0 && chapters.is_empty() {
            0
        } else {
            h.byte_offset
        };
        let start_words = if i == 0 && chapters.is_empty() {
            0
        } else {
            h.cum_words_before
        };
        let end_offset = headings.get(i + 1).map_or(total_bytes, |n| n.byte_offset);
        let end_words = headings
            .get(i + 1)
            .map_or(total_words, |n| n.cum_words_before);
        let byte_len = (end_offset - start_offset).max(0);
        if byte_len == 0 {
            continue;
        }
        let idx = chapters.len() as i32;
        chapters.push(Chapter {
            index: idx,
            title: h.title.clone(),
            start_byte_offset: start_offset,
            byte_length: byte_len,
            resource_path: Some(format!("chapter_{idx}.html")),
            char_count: (end_words - start_words).max(0),
            anchor_id: None,
        });
    }

    chapters
}

fn split_oversized_chapters(
    raw_chapters: Vec<Chapter>,
    has_detected_headings: bool,
    checkpoints: &BoundaryCheckpoints,
) -> (Vec<Chapter>, Vec<TocNode>) {
    if raw_chapters
        .iter()
        .all(|c| c.byte_length <= MAX_CHAPTER_BYTES)
    {
        let toc = raw_chapters
            .iter()
            .map(|ch| TocNode {
                id: format!("ch_{}", ch.index),
                title: ch.title.clone(),
                level: 0,
                target_chapter_index: Some(ch.index),
                target_anchor: None,
                children: Vec::new(),
            })
            .collect();
        return (raw_chapters, toc);
    }

    let mut result = Vec::with_capacity(raw_chapters.len() + 8);
    let mut toc_nodes = Vec::with_capacity(raw_chapters.len());
    for ch in raw_chapters {
        let split_points = if ch.byte_length > MAX_CHAPTER_BYTES {
            collect_chunk_split_points(
                ch.start_byte_offset,
                ch.start_byte_offset + ch.byte_length,
                checkpoints,
            )
        } else {
            Vec::new()
        };
        if split_points.is_empty() {
            let idx = result.len() as i32;
            let title = ch.title.clone();
            result.push(Chapter {
                index: idx,
                resource_path: Some(format!("chapter_{idx}.html")),
                ..ch
            });
            toc_nodes.push(TocNode {
                id: format!("ch_{idx}"),
                title,
                level: 0,
                target_chapter_index: Some(idx),
                target_anchor: None,
                children: Vec::new(),
            });
        } else {
            append_split_chunks(
                &mut result,
                &mut toc_nodes,
                &ch,
                &split_points,
                has_detected_headings,
            );
        }
    }
    (result, toc_nodes)
}

fn collect_chunk_split_points(
    ch_start: i64,
    ch_end: i64,
    checkpoints: &BoundaryCheckpoints,
) -> Vec<(i64, i64)> {
    let mut split_points = Vec::new();
    let mut cursor = ch_start;
    while ch_end - cursor > MAX_CHAPTER_BYTES {
        let Some(cp_idx) =
            checkpoints.find_split_index(cursor, cursor + TARGET_FALLBACK_CHUNK_BYTES, ch_end)
        else {
            break;
        };
        let split_offset = checkpoints.offsets[cp_idx];
        if split_offset <= cursor || split_offset >= ch_end {
            break;
        }
        split_points.push((split_offset, checkpoints.cum_words[cp_idx]));
        cursor = split_offset;
    }
    split_points
}

fn append_split_chunks(
    out: &mut Vec<Chapter>,
    toc_out: &mut Vec<TocNode>,
    ch: &Chapter,
    split_points: &[(i64, i64)],
    has_detected_headings: bool,
) {
    let ch_end = ch.start_byte_offset + ch.byte_length;
    let total_parts = split_points.len() + 1;
    let mut prev_offset = ch.start_byte_offset;
    let mut prev_words: Option<i64> = None;
    let mut emitted_words = 0i64;

    for part in 0..total_parts {
        let next_offset = if part < split_points.len() {
            split_points[part].0
        } else {
            ch_end
        };
        let part_bytes = (next_offset - prev_offset).max(1);
        let part_words = if part < split_points.len() {
            let cum = split_points[part].1;
            let w = if let Some(pw) = prev_words {
                (cum - pw).max(0)
            } else {
                ((ch.char_count * part_bytes) / ch.byte_length.max(1)).max(0)
            };
            prev_words = Some(cum);
            emitted_words += w;
            w
        } else {
            (ch.char_count - emitted_words).max(0)
        };
        let part_title = if !has_detected_headings {
            format!("第 {} 节", part + 1)
        } else if part == 0 {
            ch.title.clone()
        } else {
            format!("{} ({})", ch.title, part + 1)
        };
        let idx = out.len() as i32;
        out.push(Chapter {
            index: idx,
            title: part_title.clone(),
            start_byte_offset: prev_offset,
            byte_length: part_bytes,
            resource_path: Some(format!("chapter_{idx}.html")),
            char_count: part_words,
            anchor_id: None,
        });
        if !has_detected_headings || part == 0 {
            toc_out.push(TocNode {
                id: format!("ch_{idx}"),
                title: part_title,
                level: 0,
                target_chapter_index: Some(idx),
                target_anchor: None,
                children: Vec::new(),
            });
        }
        prev_offset = next_offset;
    }
}

fn parse_full_or_half_arabic(token: &str) -> Option<i32> {
    if token.is_empty() {
        return None;
    }
    let mut acc = 0i32;
    for c in token.chars() {
        let d = match c {
            '0'..='9' => (c as u32 - '0' as u32) as i32,
            '０'..='９' => (c as u32 - '０' as u32) as i32,
            _ => return None,
        };
        acc = acc * 10 + d;
        if acc > 100_000 {
            return None;
        }
    }
    Some(acc)
}

fn parse_arabic_or_roman_number(token: &str) -> Option<i32> {
    if let Some(v) = parse_full_or_half_arabic(token) {
        return Some(v);
    }
    let mut total = 0i32;
    let mut prev = 0i32;
    for c in token.chars().rev() {
        let v = match c.to_ascii_uppercase() {
            'I' => 1,
            'V' => 5,
            'X' => 10,
            'L' => 50,
            'C' => 100,
            'D' => 500,
            'M' => 1000,
            _ => return None,
        };
        if v < prev {
            total -= v;
        } else {
            total += v;
        }
        prev = v;
    }
    (total > 0).then_some(total)
}

fn parse_chinese_or_arabic_number(token: &str) -> Option<i32> {
    if let Some(v) = parse_full_or_half_arabic(token) {
        return Some(v);
    }
    if token.is_empty() {
        return None;
    }
    let mut total = 0i32;
    let mut section = 0i32;
    let mut number = 0i32;
    let mut seen_any = false;
    for c in token.chars() {
        let digit = match c {
            '零' | '〇' => Some(0),
            '一' | '壹' => Some(1),
            '二' | '两' | '贰' => Some(2),
            '三' | '叁' => Some(3),
            '四' | '肆' => Some(4),
            '五' | '伍' => Some(5),
            '六' | '陆' => Some(6),
            '七' | '柒' => Some(7),
            '八' | '捌' => Some(8),
            '九' | '玖' => Some(9),
            _ => None,
        };
        if let Some(d) = digit {
            number = d;
            seen_any = true;
            continue;
        }
        let unit = match c {
            '十' | '拾' => 10,
            '百' | '佰' => 100,
            '千' | '仟' => 1000,
            '万' => 10_000,
            _ => return None,
        };
        seen_any = true;
        if unit == 10_000 {
            total += (section + number) * unit;
            section = 0;
            number = 0;
        } else {
            let base = if number == 0 && unit == 10 && section == 0 {
                1
            } else {
                number
            };
            section += base * unit;
            number = 0;
        }
    }
    seen_any.then_some(total + section + number)
}

struct SourceLineReader<'a> {
    source: &'a dyn RandomAccessSource,
    source_offset: u64,
    source_end: u64,
    buf: Vec<u8>,
    buf_pos: usize,
    buf_len: usize,
    line_buf: Vec<u8>,
    is_utf16_le: bool,
    is_utf16_be: bool,
}

impl<'a> SourceLineReader<'a> {
    fn new_range(
        source: &'a dyn RandomAccessSource,
        start_offset: u64,
        end_offset: u64,
        is_utf16_le: bool,
        is_utf16_be: bool,
    ) -> Self {
        Self {
            source,
            source_offset: start_offset,
            source_end: end_offset.min(source.len()),
            buf: vec![0u8; STREAM_CHUNK_BYTES],
            buf_pos: 0,
            buf_len: 0,
            line_buf: Vec::with_capacity(512),
            is_utf16_le,
            is_utf16_be,
        }
    }

    fn refill(&mut self) -> Result<bool, AperireError> {
        if self.source_offset >= self.source_end {
            self.buf_pos = 0;
            self.buf_len = 0;
            return Ok(false);
        }
        let remaining = (self.source_end - self.source_offset) as usize;
        let to_read = remaining.min(self.buf.len());
        let n = self
            .source
            .read_at(self.source_offset, &mut self.buf[..to_read])?;
        self.source_offset += n as u64;
        self.buf_pos = 0;
        self.buf_len = n;
        Ok(n > 0)
    }

    fn next_byte(&mut self) -> Result<Option<u8>, AperireError> {
        if self.buf_pos >= self.buf_len && !self.refill()? {
            return Ok(None);
        }
        let b = self.buf[self.buf_pos];
        self.buf_pos += 1;
        Ok(Some(b))
    }

    fn read_next_line(&mut self) -> Result<Option<(&[u8], i64)>, AperireError> {
        if self.is_utf16_le || self.is_utf16_be {
            self.line_buf.clear();
            let mut byte_count = 0i64;
            while let Some(b0) = self.next_byte()? {
                let Some(b1) = self.next_byte()? else {
                    self.line_buf.push(b0);
                    byte_count += 1;
                    break;
                };
                byte_count += 2;
                let is_lf = if self.is_utf16_le {
                    b0 == b'\n' && b1 == 0
                } else {
                    b0 == 0 && b1 == b'\n'
                };
                if is_lf {
                    break;
                }
                self.line_buf.push(b0);
                self.line_buf.push(b1);
            }
            if byte_count == 0 {
                return Ok(None);
            }
            let mut content_len = self.line_buf.len();
            if content_len >= 2 {
                let trailing_cr = if self.is_utf16_le {
                    self.line_buf[content_len - 2] == b'\r' && self.line_buf[content_len - 1] == 0
                } else {
                    self.line_buf[content_len - 2] == 0 && self.line_buf[content_len - 1] == b'\r'
                };
                if trailing_cr {
                    content_len -= 2;
                }
            }
            return Ok(Some((&self.line_buf[..content_len], byte_count)));
        }

        if self.buf_pos >= self.buf_len && !self.refill()? {
            return Ok(None);
        }

        // Zero-copy fast path: entire line lies inside current 64KB chunk buffer.
        if let Some(nl_rel) = memchr::memchr(b'\n', &self.buf[self.buf_pos..self.buf_len]) {
            let start = self.buf_pos;
            let end = start + nl_rel;
            let byte_count = (nl_rel + 1) as i64;
            self.buf_pos = end + 1;
            let content_end = if end > start && self.buf[end - 1] == b'\r' {
                end - 1
            } else {
                end
            };
            return Ok(Some((&self.buf[start..content_end], byte_count)));
        }

        // Slow path: line spans across chunk boundary or ends at EOF without '\n'.
        self.line_buf.clear();
        self.line_buf
            .extend_from_slice(&self.buf[self.buf_pos..self.buf_len]);
        let mut byte_count = (self.buf_len - self.buf_pos) as i64;
        self.buf_pos = self.buf_len;

        loop {
            if !self.refill()? {
                break;
            }
            let slice = &self.buf[self.buf_pos..self.buf_len];
            if let Some(nl_rel) = memchr::memchr(b'\n', slice) {
                self.line_buf.extend_from_slice(&slice[..nl_rel]);
                byte_count += (nl_rel + 1) as i64;
                self.buf_pos += nl_rel + 1;
                let mut content_len = self.line_buf.len();
                if content_len > 0 && self.line_buf[content_len - 1] == b'\r' {
                    content_len -= 1;
                }
                return Ok(Some((&self.line_buf[..content_len], byte_count)));
            }
            self.line_buf.extend_from_slice(slice);
            byte_count += slice.len() as i64;
            self.buf_pos = self.buf_len;
        }

        if byte_count == 0 {
            return Ok(None);
        }
        let mut content_len = self.line_buf.len();
        if content_len > 0 && self.line_buf[content_len - 1] == b'\r' {
            content_len -= 1;
        }
        Ok(Some((&self.line_buf[..content_len], byte_count)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn utf8_start_precheck_covers_every_possible_chapter_starter() {
        for code in 0u32..=0xFFFF {
            let Some(ch) = char::from_u32(code) else {
                continue;
            };
            if is_possible_chapter_start(ch) {
                let mut buf = [0u8; 4];
                let bytes = ch.encode_utf8(&mut buf).as_bytes();
                assert!(
                    is_possible_utf8_chapter_start(bytes),
                    "missing UTF-8 precheck for {ch:?} (U+{code:04X})"
                );
            }
        }
    }
}
