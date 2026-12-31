use crate::model::{AperireError, BookFormat, Chapter, ParsedBook, TocNode};
use crate::parser::archive::BookArchive;
use crate::parser::charset::{decode_lenient, trim_incomplete_utf8_trailing_bytes};
use crate::parser::epub::toc::sniff_html_heading;
use crate::parser::mobi::binary::{
    COMPRESSION_HUFFCDIC, COMPRESSION_NONE, COMPRESSION_PALMDOC, HuffCdicDecoder, IndxEntry,
    IndxTable, MobiBookHeaders, MobiDecompressor, MobiSectionHeader, PdbReader, parse_indx,
    parse_mobi_headers, read_u32_be, strip_trailing_bytes_length,
};
use crate::parser::path_math::normalize_path;
use crate::parser::word_counter::{count_html, count_html_utf8_bytes};
use crate::parser::{FileSource, RandomAccessSource};
use base64::Engine;
use flate2::read::ZlibDecoder;
use memchr::{memchr, memchr2};
use regex::{Captures, Regex};
use std::borrow::Cow;
use std::collections::{HashMap, VecDeque};
use std::fs::File;
use std::hash::Hash;
use std::io::Read;
use std::path::Path;
use std::sync::{Arc, LazyLock, Mutex, OnceLock, PoisonError};

const MAX_MOBI6_SECTION_BYTES: u64 = 200 * 1024;
const RESOURCE_SNIFF_BYTES: usize = 32;
const MAX_KF8_CHAPTER_BYTES: usize = 16 * 1024 * 1024;
const MAX_CDIC_RECORDS: usize = 256;
const FONT_SNIFF_ZLIB_BYTES: usize = 512;
const FONT_XOR_MAX_BYTES: usize = 1040;
const MAX_FONT_RECORD_BYTES: usize = 16 * 1024 * 1024;
const MOBI6_PAGEBREAK_MARKER: &[u8] = b"<mbp:pagebreak";

const COVER_SLICE_MAX_BYTES: i64 = 2048;
const IMAGE_SLICE_MAX_BYTES: i64 = 1024;
const MAX_MERGED_SLICE_COUNT: usize = 8;
const MAX_MERGED_CHAPTER_BYTES: i64 = 96 * 1024;
const COVER_VISIBLE_TEXT_LIMIT: usize = 80;
const IMAGE_SLICE_VISIBLE_TEXT_LIMIT: usize = 40;
const HEADING_SNIFF_MAX_BYTES: usize = 8192;
const BYTE_CACHE_BUDGET_BYTES: usize = 32 * 1024 * 1024;

static RESOURCE_PATH_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(images|fonts)/res(\d{1,7})\.([a-z0-9]+)$").expect("valid resource path regex")
});
static FLOW_PATH_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:styles|flows)/flow(\d+)\.(css|svg|xhtml|html|xml)$")
        .expect("valid flow path regex")
});
static KINDLE_FLOW_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r#"(?i)kindle:flow:([0-9A-Za-z]+)(?:\?[^"'\s)]*mime=([^&"'\s)]+)[^"'\s)]*|\?[^"'\s)]*)?"#,
    )
    .expect("valid kindle flow regex")
});
static KINDLE_EMBED_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)kindle:embed:([0-9A-Za-z]+)(?:\?[^"'\s)]*)?"#)
        .expect("valid kindle embed regex")
});
static KINDLE_POS_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)kindle:pos:fid:([0-9A-Za-z]+):off:([0-9A-Za-z]+)")
        .expect("valid kindle pos regex")
});
static SVG_ROOT_OPEN_TAG_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)<svg\b[^>]*>").expect("valid SVG open tag regex"));
static SVG_VIEWBOX_ATTR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)\bviewBox\s*=\s*["']\s*[-+]?\d*\.?\d+[\s,]+[-+]?\d*\.?\d+[\s,]+(\d+(?:\.\d+)?)[\s,]+(\d+(?:\.\d+)?)\s*["']"#)
        .expect("valid SVG viewBox attr regex")
});
static SVG_WIDTH_ATTR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)\bwidth\s*=\s*["']([^"']*)["']"#).expect("valid SVG width regex")
});
static SVG_HEIGHT_ATTR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)\bheight\s*=\s*["']([^"']*)["']"#).expect("valid SVG height regex")
});
static MBP_PAGEBREAK_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)<mbp:pagebreak\b[^>]*/?>").expect("valid pagebreak regex"));
static MOBI6_HEAD_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?is)<head\b[^>]*>[\s\S]*?</head>").expect("valid mobi6 head regex")
});
static MOBI6_WRAPPER_TAG_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)</?(?:html|body|mbp:frameset)\b[^>]*>").expect("valid mobi6 wrapper regex")
});
static MOBI6_RECINDEX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)(?:media)?recindex\s*=\s*["']?(\d+)["']?"#).expect("valid recindex regex")
});
static MOBI6_FILEPOS_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)filepos\s*=\s*["']?(\d+)["']?"#).expect("valid filepos regex")
});

#[derive(Debug, Clone)]
struct ResourceSlot {
    record_index: usize,
    path: String,
    is_font: bool,
}

#[derive(Debug, Clone, Copy)]
struct FlowSlot {
    start_offset: u64,
    end_offset: u64,
}

#[derive(Debug, Clone)]
struct Kf8FragSpec {
    insert_offset: u64,
    start_offset: u64,
    length: u64,
}

#[derive(Debug, Clone, Copy)]
struct Kf8OffsetRange {
    start: u64,
    end: u64,
    section_index: usize,
}

#[derive(Debug, Clone)]
struct Kf8SectionSpec {
    index: usize,
    path: String,
    skel_start: u64,
    skel_length: u64,
    fragments: Vec<Kf8FragSpec>,
}

#[derive(Debug, Clone)]
struct Mobi6SectionSpec {
    index: usize,
    path: String,
    start_offset: u64,
    end_offset: u64,
}

#[derive(Debug, Clone)]
pub struct MobiChapterDescriptor {
    pub index: usize,
    pub path: String,
    pub byte_length: i64,
}

struct SectionsState {
    flow_slots: HashMap<usize, FlowSlot>,
    kf8_sections: Vec<Kf8SectionSpec>,
    kf8_frag_to_section: HashMap<usize, usize>,
    mobi6_sections: Vec<Mobi6SectionSpec>,
    chapter_index_by_path: HashMap<String, usize>,
    descriptors: Vec<MobiChapterDescriptor>,
    toc_tree: Vec<TocNode>,
}

struct TextIndexState {
    record_start_offsets: Vec<u64>,
    indexed_record_count: usize,
    record_cache: ByteLruCache<usize>,
}

struct ByteLruCache<K> {
    map: HashMap<K, Arc<Vec<u8>>>,
    order: VecDeque<K>,
    total_bytes: usize,
    budget: usize,
}

impl<K: Eq + Hash + Clone> ByteLruCache<K> {
    fn new(budget: usize) -> Self {
        Self {
            map: HashMap::new(),
            order: VecDeque::new(),
            total_bytes: 0,
            budget,
        }
    }

    fn get(&self, key: &K) -> Option<Arc<Vec<u8>>> {
        self.map.get(key).map(Arc::clone)
    }

    fn insert(&mut self, key: K, value: Arc<Vec<u8>>) {
        let size = value.len();
        if size > self.budget {
            return;
        }
        if let Some(old) = self.map.remove(&key) {
            self.total_bytes -= old.len();
            if let Some(pos) = self.order.iter().position(|k| *k == key) {
                self.order.remove(pos);
            }
        }
        while self.total_bytes + size > self.budget {
            let Some(old_key) = self.order.pop_front() else {
                self.total_bytes = 0;
                break;
            };
            if let Some(old) = self.map.remove(&old_key) {
                self.total_bytes -= old.len();
            }
        }
        self.total_bytes += size;
        self.order.push_back(key.clone());
        self.map.insert(key, value);
    }

    fn clear(&mut self) {
        self.map.clear();
        self.order.clear();
        self.total_bytes = 0;
    }
}

pub struct MobiArchive {
    pdb: PdbReader,
    pub headers: MobiBookHeaders,
    pub is_kf8: bool,
    pub cover_path: Option<String>,
    decompressor: MobiDecompressor,
    text_record_count: usize,
    resource_start: usize,
    resource_end_exclusive: usize,
    text_state: Mutex<TextIndexState>,
    resource_slots: Mutex<HashMap<usize, Option<ResourceSlot>>>,
    chapter_cache: Mutex<ByteLruCache<String>>,
    resource_cache: Mutex<ByteLruCache<String>>,
    sections: OnceLock<SectionsState>,
}

impl MobiArchive {
    pub fn open_file(path: &Path) -> Result<Self, AperireError> {
        let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        Self::open_source(source)
    }

    pub fn open_source(source: Arc<dyn RandomAccessSource>) -> Result<Self, AperireError> {
        let pdb = PdbReader::open(source)?;
        let headers = parse_mobi_headers(&pdb)?;
        let active = &headers.active;
        let is_kf8 = active.is_kf8();
        let decompressor = build_decompressor(&pdb, active)?;

        let max_text = pdb.record_count.saturating_sub(active.first_text_record());
        let text_record_count = active.text_record_count.min(max_text);

        let resource_start = headers.resource_start;
        let resource_end_exclusive = if resource_start >= 1 && resource_start < pdb.record_count {
            if headers.is_combo && resource_start < active.header_record_index {
                active
                    .header_record_index
                    .clamp(resource_start, pdb.record_count)
            } else {
                pdb.record_count
            }
        } else {
            resource_start
        };

        let mut archive = Self {
            pdb,
            headers,
            is_kf8,
            cover_path: None,
            decompressor,
            text_record_count,
            resource_start,
            resource_end_exclusive,
            text_state: Mutex::new(TextIndexState {
                record_start_offsets: vec![0u64; text_record_count + 1],
                indexed_record_count: 0,
                record_cache: ByteLruCache::new(BYTE_CACHE_BUDGET_BYTES),
            }),
            resource_slots: Mutex::new(HashMap::new()),
            chapter_cache: Mutex::new(ByteLruCache::new(BYTE_CACHE_BUDGET_BYTES)),
            resource_cache: Mutex::new(ByteLruCache::new(BYTE_CACHE_BUDGET_BYTES)),
            sections: OnceLock::new(),
        };
        archive.cover_path = archive.resolve_cover_path();
        Ok(archive)
    }

    pub fn read_cover_bytes(&self, cover_path_override: Option<&str>) -> Option<Vec<u8>> {
        let path = cover_path_override
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .or(self.cover_path.as_deref())?;
        let bytes = self.read_bytes_or_none(path)?;
        (!bytes.is_empty()).then_some(bytes)
    }

    pub fn parse_book(&self, fallback_title: &str, format_ext: Option<&str>) -> ParsedBook {
        let meta = &self.headers.metadata;
        let resolved_format = format_ext
            .map(|e| e.trim().to_ascii_lowercase())
            .filter(|e| matches!(e.as_str(), "mobi" | "azw3" | "azw"))
            .unwrap_or_else(|| {
                if self.is_kf8 {
                    BookFormat::Azw3.extension().to_owned()
                } else {
                    BookFormat::Mobi.extension().to_owned()
                }
            });
        let book_title = if meta.title.trim().is_empty() {
            fallback_title.to_owned()
        } else {
            meta.title.clone()
        };
        let (chapters, toc_tree, total_words) = self.build_logical_chapters(&book_title);
        let subject_list: Vec<String> = meta
            .subjects
            .as_deref()
            .map(|s| {
                s.split(',')
                    .map(str::trim)
                    .filter(|t| !t.is_empty())
                    .map(ToOwned::to_owned)
                    .collect()
            })
            .unwrap_or_default();

        ParsedBook {
            title: book_title,
            format: resolved_format,
            charset: "UTF-8".to_owned(),
            author: meta.author.clone(),
            authors: meta.authors.clone(),
            description: meta.description.clone(),
            series: None,
            series_position: None,
            book_uuid: None,
            word_count: total_words,
            cover_path: self.cover_path.clone(),
            original_title: None,
            title_sort: None,
            author_sort: None,
            subtitle: None,
            illustrator: None,
            illustrators: Vec::new(),
            translator: None,
            translators: Vec::new(),
            publisher: meta.publisher.clone(),
            publish_date: meta.publish_date.clone(),
            extent: None,
            publication_type: None,
            source_url: None,
            isbn: meta.isbn.clone(),
            language: meta.language.clone(),
            subjects: meta.subjects.clone(),
            subject_list,
            rights: None,
            page_progression_direction: meta.page_progression_direction.clone(),
            primary_writing_mode: meta.primary_writing_mode.clone(),
            chapters,
            toc_tree,
        }
    }

    fn ensure_sections(&self) -> &SectionsState {
        self.sections.get_or_init(|| self.build_sections_state())
    }

    fn read_decompressed_text_record(&self, rel_idx: usize) -> Result<Arc<Vec<u8>>, AperireError> {
        if let Ok(state) = self.text_state.lock()
            && let Some(hit) = state.record_cache.get(&rel_idx)
        {
            return Ok(hit);
        }
        let raw = self
            .pdb
            .read_record(self.headers.active.first_text_record() + rel_idx)?;
        let valid_len = strip_trailing_bytes_length(&raw, self.headers.active.extra_data_flags);
        let decoded = self.decompressor.decompress(&raw[..valid_len])?;
        let arc: Arc<Vec<u8>> = Arc::new(decoded);
        if let Ok(mut state) = self.text_state.lock() {
            state.record_cache.insert(rel_idx, Arc::clone(&arc));
        }
        Ok(arc)
    }

    fn ensure_text_indexed_up_to(&self, target_offset: u64) -> u64 {
        let mut idx = {
            let state = self
                .text_state
                .lock()
                .unwrap_or_else(PoisonError::into_inner);
            if state.indexed_record_count < self.text_record_count
                && state.record_start_offsets[state.indexed_record_count] < target_offset
            {
                state.indexed_record_count
            } else {
                return state.record_start_offsets[state.indexed_record_count];
            }
        };

        while idx < self.text_record_count {
            let decoded_len = self
                .read_decompressed_text_record(idx)
                .map(|v| v.len() as u64)
                .unwrap_or(0);
            let mut state = self
                .text_state
                .lock()
                .unwrap_or_else(PoisonError::into_inner);
            if idx == state.indexed_record_count {
                let next_off = state.record_start_offsets[idx] + decoded_len;
                state.record_start_offsets[idx + 1] = next_off;
                state.indexed_record_count += 1;
                idx += 1;
                if next_off >= target_offset {
                    return next_off;
                }
            } else {
                idx = state.indexed_record_count;
                if state.record_start_offsets[idx] >= target_offset {
                    return state.record_start_offsets[idx];
                }
            }
        }
        let state = self
            .text_state
            .lock()
            .unwrap_or_else(PoisonError::into_inner);
        state.record_start_offsets[state.indexed_record_count]
    }

    fn read_text_slice(&self, start_offset: u64, length: u64) -> Vec<u8> {
        if length == 0 || self.text_record_count == 0 {
            return Vec::new();
        }
        let requested_end = start_offset.saturating_add(length);
        let avail_end = self.ensure_text_indexed_up_to(requested_end);
        let effective_end = requested_end.min(avail_end);
        if effective_end <= start_offset {
            return Vec::new();
        }
        let out_len = (effective_end - start_offset).min(MAX_KF8_CHAPTER_BYTES as u64) as usize;
        let mut out = Vec::with_capacity(out_len);

        let mut rec_idx = {
            let st = self
                .text_state
                .lock()
                .unwrap_or_else(PoisonError::into_inner);
            if st.indexed_record_count == 0 {
                return out;
            }
            find_record_containing(
                &st.record_start_offsets,
                st.indexed_record_count,
                start_offset,
            )
        };
        let mut cursor = start_offset;

        while out.len() < out_len {
            let rec_start = {
                let st = self
                    .text_state
                    .lock()
                    .unwrap_or_else(PoisonError::into_inner);
                if rec_idx >= st.indexed_record_count {
                    break;
                }
                st.record_start_offsets[rec_idx]
            };
            let Ok(rec_bytes) = self.read_decompressed_text_record(rec_idx) else {
                break;
            };
            let in_rec_start =
                cursor.saturating_sub(rec_start).min(rec_bytes.len() as u64) as usize;
            let avail = rec_bytes.len().saturating_sub(in_rec_start);
            if avail > 0 {
                let copy_len = avail.min(out_len - out.len());
                out.extend_from_slice(&rec_bytes[in_rec_start..in_rec_start + copy_len]);
                cursor += copy_len as u64;
            }
            rec_idx += 1;
        }
        out
    }

    fn resolve_resource_slot(&self, res_id: usize) -> Option<ResourceSlot> {
        if res_id == 0 {
            return None;
        }
        if let Ok(map) = self.resource_slots.lock()
            && let Some(cached) = map.get(&res_id)
        {
            return cached.clone();
        }
        let rec_idx = self.resource_start + res_id - 1;
        let slot = if rec_idx >= self.resource_start && rec_idx < self.resource_end_exclusive {
            let prefix = self
                .pdb
                .read_record_prefix(rec_idx, RESOURCE_SNIFF_BYTES)
                .unwrap_or_default();
            if prefix.len() < 4 || is_sentinel_record(&prefix) {
                None
            } else if &prefix[0..4] == b"FONT" {
                let ext = sniff_font_extension(&self.pdb, rec_idx, &prefix);
                Some(ResourceSlot {
                    record_index: rec_idx,
                    path: format!("fonts/res{res_id:05}.{ext}"),
                    is_font: true,
                })
            } else {
                sniff_image_extension(&prefix).map(|ext| ResourceSlot {
                    record_index: rec_idx,
                    path: format!("images/res{res_id:05}.{ext}"),
                    is_font: false,
                })
            }
        } else {
            None
        };
        if let Ok(mut map) = self.resource_slots.lock() {
            map.insert(res_id, slot.clone());
        }
        slot
    }

    fn resolve_resource_path(&self, res_id: usize) -> Option<String> {
        self.resolve_resource_slot(res_id).map(|s| s.path)
    }

    fn resolve_resource_by_key(&self, norm_lower_key: &str) -> Option<ResourceSlot> {
        let caps = RESOURCE_PATH_RE.captures(norm_lower_key)?;
        let res_id = caps[2].parse::<usize>().ok()?;
        let slot = self.resolve_resource_slot(res_id)?;
        slot.path
            .eq_ignore_ascii_case(norm_lower_key)
            .then_some(slot)
    }

    fn resolve_cover_path(&self) -> Option<String> {
        let meta = &self.headers.metadata;
        if !meta.has_fake_cover
            && let Some(off) = meta.cover_offset
            && let Some(p) = self.resolve_resource_path(off as usize + 1)
            && p.starts_with("images/")
        {
            return Some(p);
        }
        if let Some(off) = meta.thumbnail_offset
            && let Some(p) = self.resolve_resource_path(off as usize + 1)
            && p.starts_with("images/")
        {
            return Some(p);
        }
        None
    }

    fn read_resource_bytes(&self, slot: &ResourceSlot) -> Result<Vec<u8>, AperireError> {
        let raw = self.pdb.read_record(slot.record_index)?;
        if slot.is_font {
            decode_font_record(&raw)
        } else {
            Ok(raw)
        }
    }

    fn build_sections_state(&self) -> SectionsState {
        let active = &self.headers.active;
        let ncx_table = active
            .resolve_record_index(active.ncx_index)
            .and_then(|idx| parse_indx(&self.pdb, idx, active.encoding, true));

        let mut flow_slots = HashMap::new();
        let mut kf8_sections = Vec::new();
        let mut kf8_frag_to_section = HashMap::new();
        let mut kf8_intervals = Vec::new();
        let mut mobi6_sections = Vec::new();
        let mut chapter_index_by_path = HashMap::new();

        if self.is_kf8 {
            let fdst_flows = parse_fdst_flows(&self.pdb, active);
            let flow0_end = fdst_flows.first().map_or(active.text_length, |&(_, e)| e);
            for (i, &(s, e)) in fdst_flows.iter().enumerate().skip(1) {
                flow_slots.insert(
                    i,
                    FlowSlot {
                        start_offset: s,
                        end_offset: e,
                    },
                );
            }
            let skel_table = active
                .resolve_record_index(active.skeleton_index)
                .and_then(|idx| parse_indx(&self.pdb, idx, active.encoding, false));
            let frag_table = active
                .resolve_record_index(active.fragment_index)
                .and_then(|idx| parse_indx(&self.pdb, idx, active.encoding, false));

            if let (Some(skels), Some(frags)) = (skel_table, frag_table)
                && !skels.entries.is_empty()
            {
                let mut frag_cursor = 0usize;
                for (sec_idx, skel) in skels.entries.iter().enumerate() {
                    let raw_chunks = skel.tag_first(1).unwrap_or(0) as usize;
                    let chunk_count =
                        raw_chunks.min(frags.entries.len().saturating_sub(frag_cursor));
                    let skel_pos = skel.tag_first(6).unwrap_or(0) as u64;
                    let skel_len = skel.tag(6).and_then(|v| v.get(1)).copied().unwrap_or(0) as u64;
                    let skel_end = skel_pos + skel_len;
                    let mut sec_frags = Vec::with_capacity(chunk_count);
                    if skel_len > 0 {
                        kf8_intervals.push(Kf8OffsetRange {
                            start: skel_pos,
                            end: skel_end,
                            section_index: sec_idx,
                        });
                    }
                    for _ in 0..chunk_count {
                        let frag = &frags.entries[frag_cursor];
                        let insert_pos = frag.name.parse::<u64>().unwrap_or(skel_pos);
                        let frag_pos = skel_end + u64::from(frag.tag_first(6).unwrap_or(0));
                        let frag_len =
                            u64::from(frag.tag(6).and_then(|v| v.get(1)).copied().unwrap_or(0));
                        sec_frags.push(Kf8FragSpec {
                            insert_offset: insert_pos,
                            start_offset: frag_pos,
                            length: frag_len,
                        });
                        if frag_len > 0 {
                            kf8_intervals.push(Kf8OffsetRange {
                                start: frag_pos,
                                end: frag_pos + frag_len,
                                section_index: sec_idx,
                            });
                        }
                        kf8_frag_to_section.insert(frag_cursor, sec_idx);
                        frag_cursor += 1;
                    }
                    let path = format!("text/part{sec_idx:04}.xhtml");
                    chapter_index_by_path.insert(entry_key(&path), sec_idx);
                    kf8_sections.push(Kf8SectionSpec {
                        index: sec_idx,
                        path,
                        skel_start: skel_pos,
                        skel_length: skel_len,
                        fragments: sec_frags,
                    });
                }
            }
            if kf8_sections.is_empty() {
                let path = "text/part0000.xhtml".to_owned();
                chapter_index_by_path.insert(entry_key(&path), 0);
                kf8_sections.push(Kf8SectionSpec {
                    index: 0,
                    path,
                    skel_start: 0,
                    skel_length: flow0_end,
                    fragments: Vec::new(),
                });
                if flow0_end > 0 {
                    kf8_intervals.push(Kf8OffsetRange {
                        start: 0,
                        end: flow0_end,
                        section_index: 0,
                    });
                }
            }
            kf8_intervals.sort_by_key(|r| r.start);
        } else {
            let (total_len, page_breaks) = self.index_and_find_mobi6_pagebreaks();
            let raw_splits: Vec<u64> = if !page_breaks.is_empty() {
                page_breaks
            } else if let Some(ref ncx) = ncx_table {
                let mut pts: Vec<u64> = ncx
                    .entries
                    .iter()
                    .filter_map(|e| e.tag_first(1).map(u64::from))
                    .filter(|&p| p >= 1 && p < total_len)
                    .collect();
                pts.sort_unstable();
                pts.dedup();
                pts
            } else {
                Vec::new()
            };
            let intervals = build_safe_mobi6_intervals(&raw_splits, total_len, |target, end| {
                self.find_paragraph_cut_near(target, end)
            });
            for (idx, (s, e)) in intervals.into_iter().enumerate() {
                let path = format!("text/part{idx:04}.xhtml");
                chapter_index_by_path.insert(entry_key(&path), idx);
                mobi6_sections.push(Mobi6SectionSpec {
                    index: idx,
                    path,
                    start_offset: s,
                    end_offset: e,
                });
            }
        }

        let (descriptors, toc_tree) = if self.is_kf8 {
            let toc = ncx_table
                .as_ref()
                .filter(|n| !n.entries.is_empty())
                .map(|ncx| {
                    build_toc_from_ncx(ncx, |entry| {
                        if let Some(fid) = entry.tag_first(6)
                            && let Some(&sec) = kf8_frag_to_section.get(&(fid as usize))
                        {
                            return Some(sec as i32);
                        }
                        entry
                            .tag(1)
                            .and_then(|v| v.first())
                            .and_then(|&off| {
                                resolve_kf8_section_by_offset(&kf8_intervals, u64::from(off))
                            })
                            .map(|s| s as i32)
                    })
                })
                .unwrap_or_default();
            let descs = kf8_sections
                .iter()
                .map(|s| MobiChapterDescriptor {
                    index: s.index,
                    path: s.path.clone(),
                    byte_length: (s.skel_length + s.fragments.iter().map(|f| f.length).sum::<u64>())
                        as i64,
                })
                .collect();
            (descs, toc)
        } else {
            let toc = ncx_table
                .as_ref()
                .filter(|n| !n.entries.is_empty())
                .map(|ncx| {
                    build_toc_from_ncx(ncx, |entry| {
                        entry.tag(1).and_then(|v| v.first()).map(|&off| {
                            find_mobi6_section_for_offset(&mobi6_sections, u64::from(off)) as i32
                        })
                    })
                })
                .unwrap_or_default();
            let descs = mobi6_sections
                .iter()
                .map(|s| MobiChapterDescriptor {
                    index: s.index,
                    path: s.path.clone(),
                    byte_length: s.end_offset.saturating_sub(s.start_offset) as i64,
                })
                .collect();
            (descs, toc)
        };

        SectionsState {
            flow_slots,
            kf8_sections,
            kf8_frag_to_section,
            mobi6_sections,
            chapter_index_by_path,
            descriptors,
            toc_tree,
        }
    }

    fn index_and_find_mobi6_pagebreaks(&self) -> (u64, Vec<u64>) {
        let marker_len = MOBI6_PAGEBREAK_MARKER.len();
        let mut page_breaks = Vec::new();
        let mut bridge_buf = vec![0u8; marker_len * 2 - 2];
        let mut tail_len = 0usize;
        let mut total_len = 0u64;

        for rec_idx in 0..self.text_record_count {
            let rec_bytes = self
                .read_decompressed_text_record(rec_idx)
                .unwrap_or_else(|_| Arc::new(Vec::new()));
            let rec_start = total_len;
            {
                let mut st = self
                    .text_state
                    .lock()
                    .unwrap_or_else(PoisonError::into_inner);
                if rec_idx >= st.indexed_record_count {
                    st.record_start_offsets[rec_idx + 1] = rec_start + rec_bytes.len() as u64;
                    st.indexed_record_count = rec_idx + 1;
                }
            }
            if !rec_bytes.is_empty() {
                if tail_len > 0 {
                    let head_take = (marker_len - 1).min(rec_bytes.len());
                    bridge_buf[tail_len..tail_len + head_take]
                        .copy_from_slice(&rec_bytes[..head_take]);
                    let bridge_total = tail_len + head_take;
                    let bridge_base = rec_start - tail_len as u64;
                    let mut j = 0;
                    while j < tail_len && j + marker_len <= bridge_total {
                        if matches_ascii_ignore_case(&bridge_buf, j, MOBI6_PAGEBREAK_MARKER) {
                            let pos = bridge_base + j as u64;
                            if pos > 0 && page_breaks.last().is_none_or(|&last| pos > last) {
                                page_breaks.push(pos);
                            }
                            j += marker_len;
                        } else {
                            j += 1;
                        }
                    }
                }
                if rec_bytes.len() >= marker_len {
                    let mut i = 0;
                    let scan_end = rec_bytes.len() - marker_len;
                    while i <= scan_end {
                        if rec_bytes[i] == b'<'
                            && matches_ascii_ignore_case(&rec_bytes, i, MOBI6_PAGEBREAK_MARKER)
                        {
                            let pos = rec_start + i as u64;
                            if pos > 0 && page_breaks.last().is_none_or(|&last| pos > last) {
                                page_breaks.push(pos);
                            }
                            i += marker_len;
                        } else {
                            i += 1;
                        }
                    }
                }
                let max_tail = marker_len - 1;
                let keep = max_tail.min(rec_bytes.len());
                if keep < max_tail && tail_len > 0 {
                    let prev_keep = tail_len.min(max_tail - keep);
                    bridge_buf.copy_within(tail_len - prev_keep..tail_len, 0);
                    bridge_buf[prev_keep..prev_keep + keep].copy_from_slice(&rec_bytes[..keep]);
                    tail_len = prev_keep + keep;
                } else {
                    bridge_buf[..keep].copy_from_slice(&rec_bytes[rec_bytes.len() - keep..]);
                    tail_len = keep;
                }
            }
            total_len += rec_bytes.len() as u64;
        }
        while page_breaks.last().is_some_and(|&p| p >= total_len) {
            page_breaks.pop();
        }
        (total_len, page_breaks)
    }

    fn find_paragraph_cut_near(&self, target_offset: u64, hard_end: u64) -> u64 {
        let win_len = 8192u64.min(hard_end.saturating_sub(target_offset));
        if win_len == 0 {
            return hard_end;
        }
        let slice = self.read_text_slice(target_offset, win_len);
        for marker in [b"</p>".as_slice(), b"</div>", b"<br>", b"<br/>"] {
            if slice.len() >= marker.len() {
                for i in 0..=slice.len() - marker.len() {
                    if slice[i] == b'<' && matches_ascii_ignore_case(&slice, i, marker) {
                        return target_offset + (i + marker.len()) as u64;
                    }
                }
            }
        }
        for (i, &b) in slice.iter().enumerate() {
            if (b & 0xC0) != 0x80 {
                return target_offset + i as u64;
            }
        }
        target_offset
    }

    fn count_section_words(&self, sec_idx: usize) -> i64 {
        let secs = self.ensure_sections();
        let enc = self.headers.active.encoding;
        let is_utf8 = enc == encoding_rs::UTF_8;
        let raw = if self.is_kf8 {
            let Some(spec) = secs.kf8_sections.get(sec_idx) else {
                return 0;
            };
            assemble_kf8_raw_bytes(spec, |s, l| self.read_text_slice(s, l))
        } else {
            let Some(spec) = secs.mobi6_sections.get(sec_idx) else {
                return 0;
            };
            let len = spec.end_offset.saturating_sub(spec.start_offset);
            if len == 0 {
                return 0;
            }
            self.read_text_slice(spec.start_offset, len)
        };
        if raw.is_empty() {
            return 0;
        }
        if is_utf8 && let Some(c) = count_html_utf8_bytes(&raw) {
            return c;
        }
        count_html(&decode_lenient(&raw, enc))
    }

    fn render_chapter_bytes(&self, sec_idx: usize) -> Vec<u8> {
        let secs = self.ensure_sections();
        let enc = self.headers.active.encoding;
        if self.is_kf8 {
            let raw = assemble_kf8_raw_bytes(&secs.kf8_sections[sec_idx], |s, l| {
                self.read_text_slice(s, l)
            });
            let html = decode_lenient(&raw, enc);
            let rewritten =
                rewrite_kf8_html_links(&html, &secs.flow_slots, &secs.kf8_frag_to_section, |id| {
                    self.resolve_resource_path(id)
                });
            ensure_html_document(&rewritten).into_bytes()
        } else {
            let spec = &secs.mobi6_sections[sec_idx];
            let raw = self.read_text_slice(
                spec.start_offset,
                spec.end_offset.saturating_sub(spec.start_offset),
            );
            let html = decode_lenient(&raw, enc);
            rewrite_mobi6_html(
                &html,
                !secs.mobi6_sections.is_empty(),
                |id| self.resolve_resource_path(id),
                |off| find_mobi6_section_for_offset(&secs.mobi6_sections, off),
            )
            .into_bytes()
        }
    }

    fn resolve_flow_entry(&self, norm_lower_key: &str) -> Option<(FlowSlot, String)> {
        let caps = FLOW_PATH_RE.captures(norm_lower_key)?;
        let flow_idx = caps[1].parse::<usize>().ok()?;
        let slot = *self.ensure_sections().flow_slots.get(&flow_idx)?;
        Some((slot, caps[2].to_ascii_lowercase()))
    }

    fn render_flow_bytes(&self, flow: FlowSlot, ext: &str) -> Vec<u8> {
        let secs = self.ensure_sections();
        let raw = self.read_text_slice(
            flow.start_offset,
            flow.end_offset.saturating_sub(flow.start_offset),
        );
        let enc = self.headers.active.encoding;
        match ext {
            "css" => rewrite_kf8_css_links(&decode_lenient(&raw, enc), &secs.flow_slots, |id| {
                self.resolve_resource_path(id)
            })
            .into_bytes(),
            "svg" => rewrite_kf8_svg_flow(
                &decode_lenient(&raw, enc),
                |id| self.resolve_resource_slot(id),
                |slot| self.read_resource_bytes(slot).ok(),
            )
            .into_bytes(),
            "xhtml" | "html" => rewrite_kf8_html_links(
                &decode_lenient(&raw, enc),
                &secs.flow_slots,
                &secs.kf8_frag_to_section,
                |id| self.resolve_resource_path(id),
            )
            .into_bytes(),
            _ => raw,
        }
    }

    fn build_logical_chapters(&self, book_title: &str) -> (Vec<Chapter>, Vec<TocNode>, i64) {
        let secs = self.ensure_sections();
        let physical = &secs.descriptors;
        if physical.is_empty() {
            return (Vec::new(), Vec::new(), 0);
        }

        let mut toc_title_by_phys: HashMap<usize, String> = HashMap::new();
        collect_first_toc_titles(&secs.toc_tree, &mut toc_title_by_phys);

        struct Draft {
            title: String,
            paths: Vec<String>,
            phys_indices: Vec<usize>,
            byte_len: i64,
            word_count: i64,
        }

        let mut chapters: Vec<Chapter> = Vec::new();
        let mut phys_to_logical: HashMap<usize, i32> = HashMap::new();
        let mut current_draft: Option<Draft> = None;

        let flush = |draft_opt: &mut Option<Draft>,
                     chapters: &mut Vec<Chapter>,
                     p2l: &mut HashMap<usize, i32>| {
            if let Some(d) = draft_opt.take() {
                let logical_idx = chapters.len() as i32;
                chapters.push(Chapter {
                    index: logical_idx,
                    title: d.title,
                    start_byte_offset: 0,
                    byte_length: d.byte_len,
                    resource_path: Some(d.paths.join("|")),
                    char_count: d.word_count,
                    anchor_id: None,
                });
                for pi in d.phys_indices {
                    p2l.insert(pi, logical_idx);
                }
            }
        };

        let mut start_idx = 0usize;
        let first_sec = &physical[0];
        let first_toc_title = toc_title_by_phys.get(&first_sec.index).map(String::as_str);
        if self.is_cover_section(first_sec, first_toc_title) {
            let title = first_toc_title
                .filter(|s| !s.trim().is_empty())
                .unwrap_or("封面")
                .to_owned();
            chapters.push(Chapter {
                index: 0,
                title,
                start_byte_offset: 0,
                byte_length: first_sec.byte_length,
                resource_path: Some(first_sec.path.clone()),
                char_count: self.count_section_words(first_sec.index),
                anchor_id: None,
            });
            phys_to_logical.insert(first_sec.index, 0);
            start_idx = 1;
        }

        let has_non_cover_toc = toc_title_by_phys.keys().any(|&k| k >= start_idx);
        if has_non_cover_toc {
            for sec in &physical[start_idx..] {
                let sec_words = self.count_section_words(sec.index);
                if let Some(toc_t) = toc_title_by_phys.get(&sec.index) {
                    flush(&mut current_draft, &mut chapters, &mut phys_to_logical);
                    let title = if toc_t.trim().is_empty() {
                        format!("第 {} 节", chapters.len() + 1)
                    } else {
                        toc_t.clone()
                    };
                    current_draft = Some(Draft {
                        title,
                        paths: vec![sec.path.clone()],
                        phys_indices: vec![sec.index],
                        byte_len: sec.byte_length,
                        word_count: sec_words,
                    });
                } else {
                    let can_merge = current_draft.as_ref().is_some_and(|d| {
                        self.is_standalone_image_slice(sec)
                            || (d.paths.len() < MAX_MERGED_SLICE_COUNT
                                && d.byte_len + sec.byte_length <= MAX_MERGED_CHAPTER_BYTES)
                    });
                    if can_merge && let Some(d) = current_draft.as_mut() {
                        d.paths.push(sec.path.clone());
                        d.phys_indices.push(sec.index);
                        d.byte_len += sec.byte_length;
                        d.word_count += sec_words;
                    } else if let Some(prev_title) = current_draft.as_ref().map(|d| d.title.clone())
                    {
                        flush(&mut current_draft, &mut chapters, &mut phys_to_logical);
                        current_draft = Some(Draft {
                            title: prev_title,
                            paths: vec![sec.path.clone()],
                            phys_indices: vec![sec.index],
                            byte_len: sec.byte_length,
                            word_count: sec_words,
                        });
                    } else {
                        let title = self
                            .sniff_section_heading(sec, book_title)
                            .unwrap_or_else(|| "序言".to_owned());
                        current_draft = Some(Draft {
                            title,
                            paths: vec![sec.path.clone()],
                            phys_indices: vec![sec.index],
                            byte_len: sec.byte_length,
                            word_count: sec_words,
                        });
                    }
                }
            }
            flush(&mut current_draft, &mut chapters, &mut phys_to_logical);
        } else {
            for sec in &physical[start_idx..] {
                let sec_words = self.count_section_words(sec.index);
                if let Some(d) = current_draft
                    .as_mut()
                    .filter(|_| self.is_standalone_image_slice(sec))
                {
                    d.paths.push(sec.path.clone());
                    d.phys_indices.push(sec.index);
                    d.byte_len += sec.byte_length;
                    d.word_count += sec_words;
                } else {
                    flush(&mut current_draft, &mut chapters, &mut phys_to_logical);
                    let title = self
                        .sniff_section_heading(sec, book_title)
                        .unwrap_or_else(|| format!("第 {} 节", chapters.len() + 1));
                    current_draft = Some(Draft {
                        title,
                        paths: vec![sec.path.clone()],
                        phys_indices: vec![sec.index],
                        byte_len: sec.byte_length,
                        word_count: sec_words,
                    });
                }
            }
            flush(&mut current_draft, &mut chapters, &mut phys_to_logical);
        }

        let remapped_toc = if !secs.toc_tree.is_empty() {
            remap_toc_tree(&secs.toc_tree, &phys_to_logical)
        } else {
            chapters
                .iter()
                .map(|ch| TocNode {
                    id: format!("ch_{}", ch.index),
                    title: ch.title.clone(),
                    level: 0,
                    target_chapter_index: Some(ch.index),
                    target_anchor: None,
                    children: Vec::new(),
                })
                .collect()
        };

        let total_words = chapters.iter().map(|c| c.char_count).sum();
        (chapters, remapped_toc, total_words)
    }

    fn is_cover_section(&self, sec: &MobiChapterDescriptor, toc_title: Option<&str>) -> bool {
        if sec.index != 0 {
            return false;
        }
        if let Some(t) = toc_title
            && !t.trim().is_empty()
            && (t.contains("封面")
                || t.contains("表紙")
                || t.contains("表纸")
                || contains_ascii_ci(t.as_bytes(), b"cover"))
        {
            return true;
        }
        let Some(ref cover_path) = self.cover_path else {
            return false;
        };
        if toc_title.is_some() || sec.byte_length > COVER_SLICE_MAX_BYTES {
            return false;
        }
        let Ok(prefix) = self.read_text_prefix(&sec.path, COVER_SLICE_MAX_BYTES as usize) else {
            return false;
        };
        let bytes = prefix.as_bytes();
        let fname = cover_path
            .rsplit_once('/')
            .map_or(cover_path.as_str(), |(_, f)| f);
        if !fname.is_empty() && contains_ascii_ci(bytes, fname.as_bytes()) {
            return true;
        }
        if let Some(res_id) = fname
            .strip_prefix("res")
            .and_then(|s| s.split('.').next())
            .and_then(|s| s.parse::<u32>().ok())
        {
            let base32 = to_base32_padded4(res_id);
            if contains_ascii_ci(bytes, format!("kindle:embed:{base32}").as_bytes())
                || contains_ascii_ci(bytes, format!(r#"recindex="{res_id}""#).as_bytes())
                || contains_ascii_ci(bytes, format!("recindex='{res_id}'").as_bytes())
            {
                return true;
            }
        }
        (contains_ascii_ci(bytes, b"<img") || contains_ascii_ci(bytes, b"<svg"))
            && visible_text_length(&prefix, COVER_VISIBLE_TEXT_LIMIT) < COVER_VISIBLE_TEXT_LIMIT
    }

    fn is_standalone_image_slice(&self, sec: &MobiChapterDescriptor) -> bool {
        if sec.byte_length > IMAGE_SLICE_MAX_BYTES {
            return false;
        }
        let Ok(prefix) = self.read_text_prefix(&sec.path, IMAGE_SLICE_MAX_BYTES as usize) else {
            return false;
        };
        let bytes = prefix.as_bytes();
        (contains_ascii_ci(bytes, b"<img") || contains_ascii_ci(bytes, b"<svg"))
            && visible_text_length(&prefix, IMAGE_SLICE_VISIBLE_TEXT_LIMIT)
                < IMAGE_SLICE_VISIBLE_TEXT_LIMIT
    }

    fn sniff_section_heading(
        &self,
        sec: &MobiChapterDescriptor,
        book_title: &str,
    ) -> Option<String> {
        let html = self
            .read_text_prefix(&sec.path, HEADING_SNIFF_MAX_BYTES)
            .ok()?;
        sniff_html_heading(&html, book_title)
    }
}

impl BookArchive for MobiArchive {
    fn has_entry(&self, path: &str) -> bool {
        let key = entry_key(path);
        self.ensure_sections()
            .chapter_index_by_path
            .contains_key(&key)
            || self.resolve_flow_entry(&key).is_some()
            || self.resolve_resource_by_key(&key).is_some()
    }

    fn read_bytes(&self, path: &str) -> Result<Vec<u8>, AperireError> {
        let key = entry_key(path);
        if let Some(&ch_idx) = self.ensure_sections().chapter_index_by_path.get(&key) {
            if let Ok(cache) = self.chapter_cache.lock()
                && let Some(hit) = cache.get(&key)
            {
                return Ok(Arc::try_unwrap(hit).unwrap_or_else(|s| s.as_ref().clone()));
            }
            let rendered = self.render_chapter_bytes(ch_idx);
            if rendered.len() <= 512 * 1024
                && let Ok(mut cache) = self.chapter_cache.lock()
            {
                cache.insert(key, Arc::new(rendered.clone()));
            }
            return Ok(rendered);
        }
        if let Ok(cache) = self.resource_cache.lock()
            && let Some(hit) = cache.get(&key)
        {
            return Ok(Arc::try_unwrap(hit).unwrap_or_else(|s| s.as_ref().clone()));
        }
        let data = if let Some((flow, ext)) = self.resolve_flow_entry(&key) {
            self.render_flow_bytes(flow, &ext)
        } else if let Some(slot) = self.resolve_resource_by_key(&key) {
            self.read_resource_bytes(&slot)?
        } else {
            return Err(AperireError::EntryNotFound(path.to_owned()));
        };
        if data.len() <= 512 * 1024
            && let Ok(mut cache) = self.resource_cache.lock()
        {
            cache.insert(key, Arc::new(data.clone()));
        }
        Ok(data)
    }

    fn read_text_lenient(&self, path: &str) -> Result<String, AperireError> {
        let key = entry_key(path);
        if let Some(&ch_idx) = self.ensure_sections().chapter_index_by_path.get(&key) {
            let bytes = if let Ok(cache) = self.chapter_cache.lock()
                && let Some(hit) = cache.get(&key)
            {
                hit
            } else {
                let rendered: Arc<Vec<u8>> = Arc::new(self.render_chapter_bytes(ch_idx));
                if let Ok(mut cache) = self.chapter_cache.lock() {
                    cache.insert(key, Arc::clone(&rendered));
                }
                rendered
            };
            return Ok(String::from_utf8_lossy(&bytes).into_owned());
        }
        let bytes = self.read_bytes(path)?;
        Ok(String::from_utf8_lossy(&bytes).into_owned())
    }

    fn read_text_prefix(&self, path: &str, max_bytes: usize) -> Result<String, AperireError> {
        if max_bytes == 0 {
            return Ok(String::new());
        }
        let secs = self.ensure_sections();
        let key = entry_key(path);
        if let Some(&ch_idx) = secs.chapter_index_by_path.get(&key) {
            let raw = if !self.is_kf8 {
                let spec = &secs.mobi6_sections[ch_idx];
                let len = spec
                    .end_offset
                    .saturating_sub(spec.start_offset)
                    .min(max_bytes as u64);
                self.read_text_slice(spec.start_offset, len)
            } else {
                let spec = &secs.kf8_sections[ch_idx];
                assemble_kf8_prefix_bytes(spec, max_bytes, |s, l| self.read_text_slice(s, l))
            };
            if raw.is_empty() {
                return Ok(String::new());
            }
            let enc = self.headers.active.encoding;
            return if enc == encoding_rs::UTF_8 {
                let lim = trim_incomplete_utf8_trailing_bytes(&raw);
                Ok(String::from_utf8_lossy(&raw[..lim]).into_owned())
            } else {
                Ok(decode_lenient(&raw, enc))
            };
        }
        let raw = self.read_bytes(path)?;
        let lim = trim_incomplete_utf8_trailing_bytes(&raw[..raw.len().min(max_bytes)]);
        Ok(String::from_utf8_lossy(&raw[..lim]).into_owned())
    }

    fn split_href(&self, href: &str) -> (String, Option<String>) {
        if href.is_empty() {
            return (String::new(), None);
        }
        let without_pipe = href.split('|').next().unwrap_or(href);
        let norm_base = normalize_path(without_pipe);
        if self.has_entry(&norm_base) {
            return (norm_base, None);
        }
        if let Some((file, anchor)) = without_pipe.rsplit_once('#') {
            (
                normalize_path(file),
                (!anchor.is_empty()).then(|| anchor.to_owned()),
            )
        } else {
            (norm_base, None)
        }
    }

    fn trim_cache(&self, max_bytes: usize) {
        if max_bytes == 0 {
            if let Ok(mut st) = self.text_state.lock() {
                st.record_cache.clear();
            }
            if let Ok(mut c) = self.chapter_cache.lock() {
                c.clear();
            }
            if let Ok(mut c) = self.resource_cache.lock() {
                c.clear();
            }
        }
    }
}

fn entry_key(path: &str) -> String {
    normalize_path(path).to_lowercase()
}

fn build_decompressor(
    pdb: &PdbReader,
    header: &MobiSectionHeader,
) -> Result<MobiDecompressor, AperireError> {
    match header.compression {
        COMPRESSION_NONE => Ok(MobiDecompressor::None),
        COMPRESSION_PALMDOC => Ok(MobiDecompressor::PalmDoc),
        COMPRESSION_HUFFCDIC => {
            let huff_idx = header
                .resolve_record_index(header.huff_record_offset)
                .ok_or_else(|| {
                    AperireError::CorruptedContent(
                        "HUFF/CDIC missing HUFF record offset".to_owned(),
                    )
                })?;
            let huff = pdb.read_record(huff_idx)?;
            let max_cdics = pdb.record_count.saturating_sub(huff_idx + 1);
            let cdic_count = header
                .huff_record_count
                .saturating_sub(1)
                .min(max_cdics)
                .min(MAX_CDIC_RECORDS);
            let mut cdics = Vec::with_capacity(cdic_count);
            for i in 1..=cdic_count {
                cdics.push(pdb.read_record(huff_idx + i)?);
            }
            Ok(MobiDecompressor::HuffCdic(Box::new(HuffCdicDecoder::new(
                &huff, &cdics,
            )?)))
        }
        other => Err(AperireError::UnsupportedFormat(format!(
            "Unsupported MOBI compression type: {other}"
        ))),
    }
}

fn parse_fdst_flows(pdb: &PdbReader, header: &MobiSectionHeader) -> Vec<(u64, u64)> {
    let Some(idx) = header.resolve_record_index(header.fdst_index) else {
        return Vec::new();
    };
    let Ok(rec) = pdb.read_record(idx) else {
        return Vec::new();
    };
    if rec.len() < 12 || &rec[0..4] != b"FDST" {
        return Vec::new();
    }
    let sec_off = read_u32_be(&rec, 4) as usize;
    if sec_off < 12 || sec_off > rec.len() {
        return Vec::new();
    }
    let count = (read_u32_be(&rec, 8) as usize).min((rec.len() - sec_off) / 8);
    (0..count)
        .map(|i| {
            let pos = sec_off + i * 8;
            (
                u64::from(read_u32_be(&rec, pos)),
                u64::from(read_u32_be(&rec, pos + 4)),
            )
        })
        .collect()
}

fn find_record_containing(offsets: &[u64], indexed_count: usize, byte_offset: u64) -> usize {
    if indexed_count == 0 {
        return 0;
    }
    let mut lo = 0usize;
    let mut hi = indexed_count - 1;
    while lo <= hi {
        let mid = (lo + hi) / 2;
        if byte_offset < offsets[mid] {
            if mid == 0 {
                return 0;
            }
            hi = mid - 1;
        } else if byte_offset >= offsets[mid + 1] {
            lo = mid + 1;
        } else {
            return mid;
        }
    }
    lo.min(indexed_count - 1)
}

fn resolve_kf8_section_by_offset(intervals: &[Kf8OffsetRange], byte_pos: u64) -> Option<usize> {
    if intervals.is_empty() {
        return None;
    }
    let mut lo = 0usize;
    let mut hi = intervals.len() - 1;
    while lo <= hi {
        let mid = (lo + hi) / 2;
        let iv = intervals[mid];
        if byte_pos < iv.start {
            if mid == 0 {
                return None;
            }
            hi = mid - 1;
        } else if byte_pos >= iv.end {
            lo = mid + 1;
        } else {
            return Some(iv.section_index);
        }
    }
    None
}

fn find_mobi6_section_for_offset(sections: &[Mobi6SectionSpec], byte_offset: u64) -> usize {
    if sections.is_empty() {
        return 0;
    }
    let mut lo = 0usize;
    let mut hi = sections.len() - 1;
    while lo <= hi {
        let mid = (lo + hi) / 2;
        let sec = &sections[mid];
        if byte_offset < sec.start_offset {
            if mid == 0 {
                return 0;
            }
            hi = mid - 1;
        } else if byte_offset >= sec.end_offset {
            lo = mid + 1;
        } else {
            return sec.index;
        }
    }
    lo.min(sections.len() - 1)
}

fn assemble_kf8_raw_bytes<F>(spec: &Kf8SectionSpec, read_slice: F) -> Vec<u8>
where
    F: Fn(u64, u64) -> Vec<u8>,
{
    let skel = read_slice(spec.skel_start, spec.skel_length);
    if spec.fragments.is_empty() {
        return skel;
    }
    let est = (skel.len()
        + spec
            .fragments
            .iter()
            .map(|f| f.length as usize)
            .sum::<usize>())
    .clamp(1024, 512 * 1024);
    let mut out = Vec::with_capacity(est);
    let mut skel_cursor = 0usize;
    let mut inserted = 0u64;
    for frag in &spec.fragments {
        let target = frag
            .insert_offset
            .saturating_sub(spec.skel_start)
            .saturating_sub(inserted)
            .clamp(skel_cursor as u64, skel.len() as u64) as usize;
        if target > skel_cursor {
            out.extend_from_slice(&skel[skel_cursor..target]);
            skel_cursor = target;
        }
        let frag_bytes = read_slice(frag.start_offset, frag.length);
        inserted += frag_bytes.len() as u64;
        out.extend_from_slice(&frag_bytes);
        if out.len() >= MAX_KF8_CHAPTER_BYTES {
            out.truncate(MAX_KF8_CHAPTER_BYTES);
            return out;
        }
    }
    if skel_cursor < skel.len() {
        out.extend_from_slice(&skel[skel_cursor..]);
    }
    out
}

fn assemble_kf8_prefix_bytes<F>(spec: &Kf8SectionSpec, max_bytes: usize, read_slice: F) -> Vec<u8>
where
    F: Fn(u64, u64) -> Vec<u8>,
{
    let skel = read_slice(spec.skel_start, spec.skel_length);
    if spec.fragments.is_empty() {
        let take = skel.len().min(max_bytes);
        return skel[..take].to_vec();
    }
    let mut out = Vec::with_capacity(max_bytes.min(8192));
    let mut skel_cursor = 0usize;
    let mut inserted = 0u64;
    for frag in &spec.fragments {
        if out.len() >= max_bytes {
            break;
        }
        let target = frag
            .insert_offset
            .saturating_sub(spec.skel_start)
            .saturating_sub(inserted)
            .clamp(skel_cursor as u64, skel.len() as u64) as usize;
        if target > skel_cursor {
            let take = (target - skel_cursor).min(max_bytes - out.len());
            out.extend_from_slice(&skel[skel_cursor..skel_cursor + take]);
            skel_cursor += take;
        }
        let need = frag.length.min((max_bytes - out.len()) as u64);
        if need > 0 {
            out.extend_from_slice(&read_slice(frag.start_offset, need));
        }
        inserted += frag.length;
    }
    if out.len() < max_bytes && skel_cursor < skel.len() {
        let take = (skel.len() - skel_cursor).min(max_bytes - out.len());
        out.extend_from_slice(&skel[skel_cursor..skel_cursor + take]);
    }
    out
}

fn rewrite_kf8_html_links<F>(
    html: &str,
    flow_slots: &HashMap<usize, FlowSlot>,
    frag_to_sec: &HashMap<usize, usize>,
    resolve_res: F,
) -> String
where
    F: Fn(usize) -> Option<String>,
{
    if !contains_ascii_ci(html.as_bytes(), b"kindle:") {
        return html.to_owned();
    }
    let r1: Cow<'_, str> = KINDLE_FLOW_RE.replace_all(html, |caps: &Captures| {
        if let Some(fid) = parse_base32(&caps[1])
            && flow_slots.contains_key(&fid)
        {
            let ext = caps
                .get(2)
                .map_or("css", |m| flow_mime_ext(m.as_str().as_bytes()));
            let dir = if ext == "css" { "styles" } else { "flows" };
            return format!("../{dir}/flow{fid:04}.{ext}");
        }
        caps[0].to_owned()
    });
    let r2: Cow<'_, str> = KINDLE_EMBED_RE.replace_all(&r1, |caps: &Captures| {
        if let Some(res_path) = parse_base32(&caps[1]).and_then(&resolve_res) {
            return format!("../{res_path}");
        }
        caps[0].to_owned()
    });
    KINDLE_POS_RE
        .replace_all(&r2, |caps: &Captures| {
            if let Some(sec) = parse_base32(&caps[1]).and_then(|f| frag_to_sec.get(&f).copied()) {
                return format!("part{sec:04}.xhtml");
            }
            "#".to_owned()
        })
        .into_owned()
}

fn rewrite_kf8_css_links<F>(
    css: &str,
    flow_slots: &HashMap<usize, FlowSlot>,
    resolve_res: F,
) -> String
where
    F: Fn(usize) -> Option<String>,
{
    if !contains_ascii_ci(css.as_bytes(), b"kindle:") {
        return css.to_owned();
    }
    let r1: Cow<'_, str> = KINDLE_FLOW_RE.replace_all(css, |caps: &Captures| {
        if let Some(fid) = parse_base32(&caps[1])
            && flow_slots.contains_key(&fid)
        {
            let ext = caps
                .get(2)
                .map_or("css", |m| flow_mime_ext(m.as_str().as_bytes()));
            let fname = format!("flow{fid:04}.{ext}");
            return if ext == "css" {
                fname
            } else {
                format!("../flows/{fname}")
            };
        }
        caps[0].to_owned()
    });
    KINDLE_EMBED_RE
        .replace_all(&r1, |caps: &Captures| {
            if let Some(res_path) = parse_base32(&caps[1]).and_then(&resolve_res) {
                return format!("../{res_path}");
            }
            caps[0].to_owned()
        })
        .into_owned()
}

fn rewrite_kf8_svg_flow<F1, F2>(svg: &str, resolve_slot: F1, read_slot: F2) -> String
where
    F1: Fn(usize) -> Option<ResourceSlot>,
    F2: Fn(&ResourceSlot) -> Option<Vec<u8>>,
{
    let with_data = if contains_ascii_ci(svg.as_bytes(), b"kindle:embed:") {
        KINDLE_EMBED_RE
            .replace_all(svg, |caps: &Captures| {
                if let Some(slot) = parse_base32(&caps[1]).and_then(&resolve_slot)
                    && let Some(bytes) = read_slot(&slot)
                    && !bytes.is_empty()
                {
                    let ext = slot.path.rsplit_once('.').map_or("", |(_, e)| e);
                    let mime = mime_for_ext(ext);
                    let b64 = base64::engine::general_purpose::STANDARD.encode(&bytes);
                    return format!("data:{mime};base64,{b64}");
                }
                caps[0].to_owned()
            })
            .into_owned()
    } else {
        svg.to_owned()
    };
    normalize_svg_intrinsic_dimensions(&with_data)
}

fn normalize_svg_intrinsic_dimensions(svg: &str) -> String {
    let Some(root_m) = SVG_ROOT_OPEN_TAG_RE.find(svg) else {
        return svg.to_owned();
    };
    let root_tag = root_m.as_str();
    let Some(vb) = SVG_VIEWBOX_ATTR_RE.captures(root_tag) else {
        return svg.to_owned();
    };
    let vb_w = &vb[1];
    let vb_h = &vb[2];
    if vb_w.parse::<f64>().unwrap_or(0.0) <= 0.0 || vb_h.parse::<f64>().unwrap_or(0.0) <= 0.0 {
        return svg.to_owned();
    }
    let t1 = normalize_svg_axis_attr(root_tag, &SVG_WIDTH_ATTR_RE, "width", vb_w);
    let t2 = normalize_svg_axis_attr(&t1, &SVG_HEIGHT_ATTR_RE, "height", vb_h);
    if t2 == root_tag {
        return svg.to_owned();
    }
    format!("{}{t2}{}", &svg[..root_m.start()], &svg[root_m.end()..])
}

fn normalize_svg_axis_attr(tag: &str, re: &Regex, attr_name: &str, fallback: &str) -> String {
    if let Some(caps) = re.captures(tag) {
        let cur = caps[1].trim();
        if (cur.is_empty() || cur.ends_with('%'))
            && let Some(m) = caps.get(0)
        {
            return format!(
                r#"{}{attr_name}="{fallback}"{}"#,
                &tag[..m.start()],
                &tag[m.end()..]
            );
        }
        return tag.to_owned();
    }
    let close_idx = if tag.ends_with("/>") {
        tag.len() - 2
    } else {
        tag.len() - 1
    };
    format!(
        r#"{} {attr_name}="{fallback}"{}"#,
        &tag[..close_idx],
        &tag[close_idx..]
    )
}

fn rewrite_mobi6_html<F1, F2>(
    raw_html: &str,
    has_sections: bool,
    resolve_res: F1,
    find_sec: F2,
) -> String
where
    F1: Fn(usize) -> Option<String>,
    F2: Fn(u64) -> usize,
{
    let html: Cow<'_, str> = if contains_ascii_ci(raw_html.as_bytes(), b"<mbp:pagebreak") {
        MBP_PAGEBREAK_RE.replace_all(raw_html, "")
    } else {
        Cow::Borrowed(raw_html)
    };
    let html: Cow<'_, str> = if contains_ascii_ci(html.as_bytes(), b"<head") {
        MOBI6_HEAD_RE.replace_all(&html, "")
    } else {
        html
    };
    let html: Cow<'_, str> = if contains_ascii_ci(html.as_bytes(), b"<html")
        || contains_ascii_ci(html.as_bytes(), b"<body")
        || contains_ascii_ci(html.as_bytes(), b"mbp:frameset")
    {
        MOBI6_WRAPPER_TAG_RE.replace_all(&html, "")
    } else {
        html
    };
    let html: Cow<'_, str> = if contains_ascii_ci(html.as_bytes(), b"recindex") {
        MOBI6_RECINDEX_RE.replace_all(&html, |caps: &Captures| {
            if let Some(res_path) = caps[1].parse::<usize>().ok().and_then(&resolve_res) {
                format!(r#"src="../{res_path}""#)
            } else {
                caps[0].to_owned()
            }
        })
    } else {
        html
    };
    let html: Cow<'_, str> = if contains_ascii_ci(html.as_bytes(), b"filepos") {
        MOBI6_FILEPOS_RE.replace_all(&html, |caps: &Captures| {
            if has_sections && let Ok(off) = caps[1].parse::<u64>() {
                format!(r#"href="part{:04}.xhtml""#, find_sec(off))
            } else {
                caps[0].to_owned()
            }
        })
    } else {
        html
    };
    format!("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/></head><body>{html}</body></html>")
}

fn ensure_html_document(raw: &str) -> String {
    if contains_ascii_ci(raw.as_bytes(), b"<html") && contains_ascii_ci(raw.as_bytes(), b"<body") {
        raw.to_owned()
    } else {
        format!(
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/></head><body>{raw}</body></html>"
        )
    }
}

fn build_safe_mobi6_intervals<F>(
    split_points: &[u64],
    total_len: u64,
    find_cut: F,
) -> Vec<(u64, u64)>
where
    F: Fn(u64, u64) -> u64,
{
    if total_len == 0 {
        return vec![(0, 0)];
    }
    let mut bounds = Vec::with_capacity(split_points.len() + 2);
    bounds.push(0u64);
    for &pt in split_points {
        if bounds.last().is_some_and(|&last| pt > last) && pt < total_len {
            bounds.push(pt);
        }
    }
    bounds.push(total_len);

    let mut result = Vec::new();
    for w in bounds.windows(2) {
        let mut start = w[0];
        let end = w[1];
        while end - start > MAX_MOBI6_SECTION_BYTES {
            let cut = find_cut(start + MAX_MOBI6_SECTION_BYTES, end);
            result.push((start, cut));
            start = cut;
        }
        if end > start {
            result.push((start, end));
        }
    }
    if result.is_empty() {
        vec![(0, total_len)]
    } else {
        result
    }
}

fn build_toc_from_ncx<F>(ncx: &IndxTable, resolve_chapter: F) -> Vec<TocNode>
where
    F: Fn(&IndxEntry) -> Option<i32>,
{
    struct MutNode {
        id: String,
        title: String,
        level: i32,
        target: Option<i32>,
        parent_idx: Option<usize>,
        children: Vec<usize>,
    }

    let mut nodes: Vec<MutNode> = Vec::with_capacity(ncx.entries.len());
    for (idx, entry) in ncx.entries.iter().enumerate() {
        let title = entry
            .tag_first(3)
            .and_then(|k| ncx.cncx.get(&k))
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| {
                let n = entry.name.trim();
                if n.is_empty() {
                    format!("Section {}", idx + 1)
                } else {
                    n.to_owned()
                }
            });
        let depth = entry.tag_first(4).unwrap_or(0) as i32;
        let parent_idx = entry.tag_first(21).map(|p| p as usize).filter(|&p| p < idx);
        nodes.push(MutNode {
            id: format!("mobi_toc_{idx}"),
            title,
            level: depth,
            target: resolve_chapter(entry),
            parent_idx,
            children: Vec::new(),
        });
    }

    let mut roots: Vec<usize> = Vec::new();
    let mut level_stack: Vec<usize> = Vec::new();
    for i in 0..nodes.len() {
        if let Some(p) = nodes[i].parent_idx {
            nodes[p].children.push(i);
            continue;
        }
        let lvl = nodes[i].level;
        while let Some(&top) = level_stack.last() {
            if nodes[top].level >= lvl {
                level_stack.pop();
            } else {
                break;
            }
        }
        if let Some(&top) = level_stack.last() {
            nodes[top].children.push(i);
        } else {
            roots.push(i);
        }
        level_stack.push(i);
    }

    fn freeze(nodes: &[MutNode], idx: usize) -> TocNode {
        let n = &nodes[idx];
        TocNode {
            id: n.id.clone(),
            title: n.title.clone(),
            level: n.level,
            target_chapter_index: n.target,
            target_anchor: None,
            children: n.children.iter().map(|&c| freeze(nodes, c)).collect(),
        }
    }

    roots.into_iter().map(|r| freeze(&nodes, r)).collect()
}

fn collect_first_toc_titles(nodes: &[TocNode], out: &mut HashMap<usize, String>) {
    for n in nodes {
        if let Some(t) = n.target_chapter_index
            && t >= 0
        {
            out.entry(t as usize)
                .or_insert_with(|| n.title.trim().to_owned());
        }
        if !n.children.is_empty() {
            collect_first_toc_titles(&n.children, out);
        }
    }
}

fn remap_toc_tree(nodes: &[TocNode], phys_to_logical: &HashMap<usize, i32>) -> Vec<TocNode> {
    nodes
        .iter()
        .map(|n| TocNode {
            id: n.id.clone(),
            title: n.title.clone(),
            level: n.level,
            target_chapter_index: n.target_chapter_index.map(|i| {
                usize::try_from(i)
                    .ok()
                    .and_then(|u| phys_to_logical.get(&u).copied())
                    .unwrap_or(i)
            }),
            target_anchor: n.target_anchor.clone(),
            children: remap_toc_tree(&n.children, phys_to_logical),
        })
        .collect()
}

fn contains_ascii_ci(haystack: &[u8], needle: &[u8]) -> bool {
    if needle.is_empty() {
        return true;
    }
    let first = needle[0].to_ascii_lowercase();
    let upper = first.to_ascii_uppercase();
    let mut pos = 0usize;
    while pos + needle.len() <= haystack.len() {
        let found = if first == upper {
            memchr(first, &haystack[pos..haystack.len() - needle.len() + 1])
        } else {
            memchr2(
                first,
                upper,
                &haystack[pos..haystack.len() - needle.len() + 1],
            )
        };
        let Some(rel) = found else {
            return false;
        };
        let idx = pos + rel;
        if haystack[idx..idx + needle.len()].eq_ignore_ascii_case(needle) {
            return true;
        }
        pos = idx + 1;
    }
    false
}

fn find_ascii_ci(haystack: &[u8], needle: &[u8]) -> Option<usize> {
    if needle.is_empty() {
        return Some(0);
    }
    let first = needle[0].to_ascii_lowercase();
    let upper = first.to_ascii_uppercase();
    let mut pos = 0usize;
    while pos + needle.len() <= haystack.len() {
        let found = if first == upper {
            memchr(first, &haystack[pos..haystack.len() - needle.len() + 1])
        } else {
            memchr2(
                first,
                upper,
                &haystack[pos..haystack.len() - needle.len() + 1],
            )
        };
        let rel = found?;
        let idx = pos + rel;
        if haystack[idx..idx + needle.len()].eq_ignore_ascii_case(needle) {
            return Some(idx);
        }
        pos = idx + 1;
    }
    None
}

fn visible_text_length(html: &str, limit: usize) -> usize {
    let bytes = html.as_bytes();
    let body_start = find_ascii_ci(bytes, b"<body")
        .and_then(|idx| memchr(b'>', &bytes[idx..]).map(|gt| idx + gt + 1))
        .unwrap_or(0);
    let mut count = 0usize;
    let mut in_tag = false;
    for c in html[body_start..].chars() {
        if c == '<' {
            in_tag = true;
        } else if c == '>' {
            in_tag = false;
        } else if !in_tag && !c.is_whitespace() {
            count += 1;
            if count >= limit {
                return count;
            }
        }
    }
    count
}

fn sniff_font_extension(pdb: &PdbReader, rec_idx: usize, prefix: &[u8]) -> &'static str {
    if prefix.len() < 24 {
        return "ttf";
    }
    let flags = read_u32_be(prefix, 8);
    let data_start = (read_u32_be(prefix, 12) as usize).max(24);
    let xor_len = read_u32_be(prefix, 16) as usize;
    let xor_start = read_u32_be(prefix, 20) as usize;
    let is_comp = (flags & 0x01) != 0;
    let is_xor = (flags & 0x02) != 0;
    let payload_need = if is_comp { FONT_SNIFF_ZLIB_BYTES } else { 4 };
    let need = (data_start + payload_need).max(if is_xor { xor_start + xor_len } else { 0 });
    let Ok(raw) = pdb.read_record_prefix(rec_idx, need) else {
        return "ttf";
    };
    if raw.len() <= data_start {
        return "ttf";
    }
    let take = (raw.len() - data_start).min(payload_need);
    let mut payload = raw[data_start..data_start + take].to_vec();
    if is_xor && xor_len > 0 && xor_start + xor_len <= raw.len() {
        let key = &raw[xor_start..xor_start + xor_len];
        for (i, b) in payload.iter_mut().take(FONT_XOR_MAX_BYTES).enumerate() {
            *b ^= key[i % key.len()];
        }
    }
    let magic = if is_comp {
        let mut dec = ZlibDecoder::new(payload.as_slice());
        let mut buf = [0u8; 4];
        if dec.read_exact(&mut buf).is_err() {
            return "ttf";
        }
        buf
    } else if payload.len() >= 4 {
        [payload[0], payload[1], payload[2], payload[3]]
    } else {
        return "ttf";
    };
    match &magic {
        b"OTTO" => "otf",
        b"wOFF" => "woff",
        b"wOF2" => "woff2",
        _ => "ttf",
    }
}

fn decode_font_record(raw: &[u8]) -> Result<Vec<u8>, AperireError> {
    if raw.len() < 24 || &raw[0..4] != b"FONT" {
        return Ok(raw.to_vec());
    }
    let flags = read_u32_be(raw, 8);
    let data_start = (read_u32_be(raw, 12) as usize).clamp(24, raw.len());
    let xor_len = read_u32_be(raw, 16) as usize;
    let xor_start = (read_u32_be(raw, 20) as usize).min(raw.len());
    let mut payload = raw[data_start..].to_vec();
    let is_comp = (flags & 0x01) != 0;
    let is_xor = (flags & 0x02) != 0;
    if is_xor && xor_len > 0 && xor_start + xor_len <= raw.len() {
        let key = &raw[xor_start..xor_start + xor_len];
        for (i, b) in payload.iter_mut().take(FONT_XOR_MAX_BYTES).enumerate() {
            *b ^= key[i % key.len()];
        }
    }
    if !is_comp {
        return Ok(payload);
    }
    let mut dec = ZlibDecoder::new(payload.as_slice());
    let mut out = Vec::new();
    let mut buf = [0u8; 8192];
    loop {
        let n = dec
            .read(&mut buf)
            .map_err(|e| AperireError::CorruptedContent(format!("MOBI font inflate error: {e}")))?;
        if n == 0 {
            break;
        }
        if out.len() + n > MAX_FONT_RECORD_BYTES {
            return Err(AperireError::CorruptedContent(
                "MOBI font record exceeds maximum allowed size".to_owned(),
            ));
        }
        out.extend_from_slice(&buf[..n]);
    }
    Ok(out)
}

fn is_sentinel_record(prefix: &[u8]) -> bool {
    if prefix.len() < 4 {
        return false;
    }
    matches!(
        &prefix[0..4],
        b"FLIS"
            | b"FCIS"
            | b"FDST"
            | b"DATP"
            | b"SRSC"
            | b"RESC"
            | b"INDX"
            | b"HUFF"
            | b"CDIC"
            | b"BOUN"
            | b"AUDI"
            | b"VIDE"
            | [0xE9, 0x8E, 0x0D, 0x0A]
    )
}

fn sniff_image_extension(prefix: &[u8]) -> Option<&'static str> {
    if prefix.len() >= 3 && prefix[0..3] == [0xFF, 0xD8, 0xFF] {
        return Some("jpg");
    }
    if prefix.len() >= 8 && prefix[0..4] == [0x89, 0x50, 0x4E, 0x47] {
        return Some("png");
    }
    if prefix.len() >= 6 && &prefix[0..3] == b"GIF" {
        return Some("gif");
    }
    if prefix.len() >= 12 && &prefix[0..4] == b"RIFF" && &prefix[8..12] == b"WEBP" {
        return Some("webp");
    }
    if prefix.len() >= 2 && &prefix[0..2] == b"BM" {
        return Some("bmp");
    }
    let head: String = prefix[..prefix.len().min(32)]
        .iter()
        .map(|&b| char::from(b))
        .collect();
    let trimmed = head.trim_start().to_ascii_lowercase();
    if (trimmed.starts_with("<svg") || trimmed.starts_with("<?xml")) && trimmed.contains("svg") {
        return Some("svg");
    }
    None
}

fn parse_base32(raw: &str) -> Option<usize> {
    usize::from_str_radix(raw.trim(), 32).ok()
}

fn to_base32_padded4(mut val: u32) -> String {
    const DIGITS: &[u8; 32] = b"0123456789abcdefghijklmnopqrstuv";
    let mut chars = Vec::new();
    if val == 0 {
        chars.push('0');
    } else {
        while val > 0 {
            chars.push(char::from(DIGITS[(val % 32) as usize]));
            val /= 32;
        }
        chars.reverse();
    }
    let s: String = chars.into_iter().collect();
    format!("{s:0>4}")
}

fn flow_mime_ext(mime: &[u8]) -> &'static str {
    if contains_ascii_ci(mime, b"svg") {
        "svg"
    } else if contains_ascii_ci(mime, b"html") {
        "xhtml"
    } else if contains_ascii_ci(mime, b"xml") {
        "xml"
    } else {
        "css"
    }
}

fn mime_for_ext(ext: &str) -> &'static str {
    match ext.to_ascii_lowercase().as_str() {
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "svg" => "image/svg+xml",
        "bmp" => "image/bmp",
        _ => "application/octet-stream",
    }
}

fn matches_ascii_ignore_case(data: &[u8], offset: usize, needle: &[u8]) -> bool {
    if offset + needle.len() > data.len() {
        return false;
    }
    data[offset..offset + needle.len()].eq_ignore_ascii_case(needle)
}
