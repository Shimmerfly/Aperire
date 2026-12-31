use crate::model::{AperireError, BookFormat, Chapter, ParsedBook, TocNode};
use crate::parser::archive::BookArchive;
use crate::parser::charset::{
    canonical_charset_name, decode_lenient, detect_xml_declared_encoding, has_utf8_bom,
    is_valid_utf8, trim_incomplete_utf8_trailing_bytes,
};
use crate::parser::path_math::{normalize_language_tag, normalize_path};
use crate::parser::word_counter::count_html;
use crate::parser::xml_tree::{XmlChild, XmlNode, decode_html_entities, parse_xml};
use crate::parser::zip_reader::ZipArchive;
use crate::parser::{FileSource, MemorySource, RandomAccessSource};
use base64::Engine;
use encoding_rs::Encoding;
use regex::{Captures, Regex};
use std::collections::{HashMap, HashSet};
use std::fs::File;
use std::path::Path;
use std::sync::{Arc, LazyLock, Mutex, OnceLock};

const MAX_CONTAINER_BYTES: u64 = 64 * 1024 * 1024;
const MAX_BINARY_DECODED_BYTES: usize = 24 * 1024 * 1024;
const MAX_CHAPTERS: usize = 2000;
const MAX_SECTION_DEPTH: usize = 16;
const CSS_ENTRY_PATH: &str = "styles/fb2.css";
const DEFAULT_COVER_TITLE: &str = "封面";
const DEFAULT_NOTES_TITLE: &str = "注释";

static HREF_HASH_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r##"href="#([^"]+)""##).expect("valid href hash regex"));

const FB2_CSS: &str = "body { margin: 0; padding: 0; }
.fb2-chapter { display: block; }
.fb2-subtitle { margin-block: 0.8em 0.4em; text-align: center; font-weight: 600; font-size: 1.05em; }
.fb2-epigraph { margin-block: 0.9em 1.1em; margin-inline: auto 0; padding-inline-start: 1.2em; max-inline-size: 82%; font-style: italic; }
.fb2-author { margin-block-start: 0.4em; text-align: end; font-style: normal; }
.fb2-poem { margin-block: 1em; }
.fb2-stanza { margin-block: 0.65em; padding-inline-start: 1em; }
.fb2-v { margin-block: 0.15em; text-indent: 0; }
.fb2-cite { margin-block: 0.9em; margin-inline: 1.2em 0; padding-inline-start: 0.9em; border-inline-start: 2px solid currentColor; opacity: 0.88; }
.fb2-empty-line { block-size: 1em; }
.fb2-image { margin-block: 1em; text-align: center; }
.fb2-image img { max-width: 100%; height: auto; }
.fb2-inline-image { vertical-align: middle; max-width: 1.6em; height: auto; }
.fb2-table { width: 100%; border-collapse: collapse; margin-block: 1em; }
.fb2-table th, .fb2-table td { border: 1px solid currentColor; padding: 0.35em 0.5em; vertical-align: top; }
.fb2-note-ref { text-decoration: none; }
.fb2-footnote { font-size: 0.92em; }
.fb2-annotation { font-style: italic; }";

struct Fb2BinaryEntry {
    content_type: String,
    base64_text: String,
    path: String,
}

struct Fb2Converted {
    title: String,
    author: Option<String>,
    authors: Vec<String>,
    description: Option<String>,
    series: Option<String>,
    series_position: Option<f32>,
    publisher: Option<String>,
    publish_date: Option<String>,
    isbn: Option<String>,
    language: Option<String>,
    subjects: Option<String>,
    cover_path: Option<String>,
    chapters: Vec<Chapter>,
    chapter_bytes: HashMap<String, Vec<u8>>,
    toc_tree: Vec<TocNode>,
    word_count: i64,
}

pub struct Fb2Archive {
    charset_name: String,
    root: XmlNode,
    binaries_by_id: HashMap<String, Fb2BinaryEntry>,
    image_path_to_id: HashMap<String, String>,
    pub cover_path: Option<String>,
    converted: OnceLock<Fb2Converted>,
    image_cache: Mutex<HashMap<String, Vec<u8>>>,
}

impl Fb2Archive {
    pub fn open_file(path: &Path) -> Result<Self, AperireError> {
        let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        Self::open_source(source)
    }

    pub fn open_source(source: Arc<dyn RandomAccessSource>) -> Result<Self, AperireError> {
        let header = source.read_range(0, 4)?;
        let container_bytes = if header.len() == 4 && header == [0x50, 0x4B, 0x03, 0x04] {
            extract_fb2_from_zip(source)?
        } else {
            if source.len() > MAX_CONTAINER_BYTES {
                return Err(AperireError::CorruptedContent(
                    "FB2 file exceeds maximum size".to_owned(),
                ));
            }
            source.read_range(0, source.len() as usize)?
        };
        Self::from_xml_bytes(&container_bytes)
    }

    pub fn from_bytes(bytes: &[u8]) -> Result<Self, AperireError> {
        let source: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(bytes.to_vec()));
        Self::open_source(source)
    }

    fn from_xml_bytes(bytes: &[u8]) -> Result<Self, AperireError> {
        let enc = resolve_fb2_encoding(bytes);
        let charset_name = canonical_charset_name(enc).to_owned();
        let xml_text = decode_fb2_xml(bytes, enc);
        let stripped = strip_doctype(&xml_text);
        let parsed = parse_xml(stripped.as_ref());
        let root = parsed
            .find_first_local("FictionBook")
            .or_else(|| parsed.element_children().next())
            .cloned()
            .ok_or_else(|| {
                AperireError::CorruptedContent(
                    "Failed to parse FB2 XML: FictionBook root missing".to_owned(),
                )
            })?;
        drop(parsed);

        let (binaries_by_id, image_path_to_id) = index_binaries(&root);
        let cover_path = resolve_cover_path(&root, &binaries_by_id);

        Ok(Self {
            charset_name,
            root,
            binaries_by_id,
            image_path_to_id,
            cover_path,
            converted: OnceLock::new(),
            image_cache: Mutex::new(HashMap::new()),
        })
    }

    pub fn parse_book(&self, fallback_title: &str) -> ParsedBook {
        let conv = self.ensure_converted();
        let title = if conv.title.trim().is_empty() {
            fallback_title.to_owned()
        } else {
            conv.title.clone()
        };
        let subject_list: Vec<String> = conv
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
            title,
            format: BookFormat::Fb2.extension().to_owned(),
            charset: self.charset_name.clone(),
            author: conv.author.clone(),
            authors: conv.authors.clone(),
            description: conv.description.clone(),
            series: conv.series.clone(),
            series_position: conv.series_position,
            book_uuid: None,
            word_count: conv.word_count,
            cover_path: conv.cover_path.clone(),
            original_title: None,
            title_sort: None,
            author_sort: None,
            subtitle: None,
            illustrator: None,
            illustrators: Vec::new(),
            translator: None,
            translators: Vec::new(),
            publisher: conv.publisher.clone(),
            publish_date: conv.publish_date.clone(),
            extent: None,
            publication_type: None,
            source_url: None,
            isbn: conv.isbn.clone(),
            language: conv.language.clone(),
            subjects: conv.subjects.clone(),
            subject_list,
            rights: None,
            page_progression_direction: None,
            primary_writing_mode: None,
            chapters: conv.chapters.clone(),
            toc_tree: conv.toc_tree.clone(),
        }
    }

    pub fn read_cover_bytes(&self) -> Option<Vec<u8>> {
        let cover = self.cover_path.as_deref()?;
        let bytes = self.read_image_by_key(&entry_key(cover))?;
        (bytes.len() <= 32 * 1024 * 1024).then_some(bytes)
    }

    fn ensure_converted(&self) -> &Fb2Converted {
        self.converted.get_or_init(|| {
            convert_document(&self.root, &self.binaries_by_id, self.cover_path.clone())
        })
    }

    fn read_image_by_key(&self, key: &str) -> Option<Vec<u8>> {
        let id = self.image_path_to_id.get(key)?;
        if let Ok(cache) = self.image_cache.lock()
            && let Some(hit) = cache.get(id)
        {
            return Some(hit.clone());
        }
        let entry = self.binaries_by_id.get(id)?;
        let cleaned: Vec<u8> = entry
            .base64_text
            .bytes()
            .filter(|b| !b.is_ascii_whitespace())
            .collect();
        let decoded = base64::engine::general_purpose::STANDARD
            .decode(&cleaned)
            .or_else(|_| base64::engine::general_purpose::STANDARD_NO_PAD.decode(&cleaned))
            .ok()?;
        if decoded.is_empty() || decoded.len() > MAX_BINARY_DECODED_BYTES {
            return None;
        }
        if decoded.len() <= 4 * 1024 * 1024
            && let Ok(mut cache) = self.image_cache.lock()
        {
            cache.insert(id.clone(), decoded.clone());
        }
        Some(decoded)
    }
}

impl BookArchive for Fb2Archive {
    fn has_entry(&self, path: &str) -> bool {
        let key = entry_key(path);
        let conv = self.ensure_converted();
        conv.chapter_bytes.contains_key(&key)
            || key == CSS_ENTRY_PATH
            || self.image_path_to_id.contains_key(&key)
    }

    fn read_bytes(&self, path: &str) -> Result<Vec<u8>, AperireError> {
        let key = entry_key(path);
        let conv = self.ensure_converted();
        if let Some(ch) = conv.chapter_bytes.get(&key) {
            return Ok(ch.clone());
        }
        if key == CSS_ENTRY_PATH {
            return Ok(FB2_CSS.as_bytes().to_vec());
        }
        self.read_image_by_key(&key)
            .ok_or_else(|| AperireError::EntryNotFound(path.to_owned()))
    }

    fn read_text_prefix(&self, path: &str, max_bytes: usize) -> Result<String, AperireError> {
        if max_bytes == 0 {
            return Ok(String::new());
        }
        let key = entry_key(path);
        if let Some(ch) = self.ensure_converted().chapter_bytes.get(&key) {
            let valid = trim_incomplete_utf8_trailing_bytes(&ch[..ch.len().min(max_bytes)]);
            return Ok(String::from_utf8_lossy(&ch[..valid]).into_owned());
        }
        let raw = self.read_bytes(path)?;
        let valid = trim_incomplete_utf8_trailing_bytes(&raw[..raw.len().min(max_bytes)]);
        Ok(String::from_utf8_lossy(&raw[..valid]).into_owned())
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
        if let Some((file, anchor)) = without_pipe.split_once('#') {
            (
                normalize_path(file),
                (!anchor.is_empty()).then(|| anchor.to_owned()),
            )
        } else {
            (norm_base, None)
        }
    }

    fn trim_cache(&self, max_bytes: usize) {
        if max_bytes == 0
            && let Ok(mut cache) = self.image_cache.lock()
        {
            cache.clear();
        }
    }
}

fn entry_key(path: &str) -> String {
    normalize_path(path).to_lowercase()
}

fn extract_fb2_from_zip(source: Arc<dyn RandomAccessSource>) -> Result<Vec<u8>, AperireError> {
    let zip = ZipArchive::open(source)?;
    let candidates: Vec<_> = zip
        .entries()
        .iter()
        .filter(|e| !e.is_directory && !is_zip_noise(&e.name))
        .collect();
    if candidates.is_empty() {
        return Err(AperireError::CorruptedContent(
            "FB2 zip container has no usable entries".to_owned(),
        ));
    }

    let mut ordered = Vec::new();
    for e in &candidates {
        if e.name.to_ascii_lowercase().ends_with(".fb2") {
            ordered.push(*e);
        }
    }
    let mut others: Vec<_> = candidates
        .iter()
        .copied()
        .filter(|e| is_likely_text_entry(&e.name) && !e.name.to_ascii_lowercase().ends_with(".fb2"))
        .collect();
    others.sort_by_key(|e| std::cmp::Reverse(e.uncompressed_size));
    ordered.extend(others);

    for e in ordered {
        if let Ok(bytes) = zip.read_entry_bytes(e, MAX_CONTAINER_BYTES) {
            let probe_len = bytes.len().min(1024);
            let probe: String = bytes[..probe_len].iter().map(|&b| char::from(b)).collect();
            if probe.to_ascii_lowercase().contains("<fictionbook") {
                return Ok(bytes);
            }
        }
    }

    let largest = candidates
        .iter()
        .copied()
        .filter(|e| is_likely_text_entry(&e.name))
        .max_by_key(|e| e.uncompressed_size)
        .or_else(|| {
            candidates
                .iter()
                .copied()
                .max_by_key(|e| e.uncompressed_size)
        })
        .ok_or_else(|| {
            AperireError::CorruptedContent("FB2 zip has no usable entries".to_owned())
        })?;
    zip.read_entry_bytes(largest, MAX_CONTAINER_BYTES)
}

fn is_likely_text_entry(name: &str) -> bool {
    let ext = name
        .rsplit_once('.')
        .map_or("", |(_, e)| e)
        .to_ascii_lowercase();
    !matches!(
        ext.as_str(),
        "jpg"
            | "jpeg"
            | "png"
            | "gif"
            | "webp"
            | "bmp"
            | "svg"
            | "avif"
            | "ico"
            | "mp3"
            | "m4a"
            | "ogg"
            | "wav"
            | "mp4"
            | "ttf"
            | "otf"
            | "woff"
            | "woff2"
            | "zip"
    )
}

fn is_zip_noise(name: &str) -> bool {
    let clean = name.replace('\\', "/");
    if clean.to_ascii_lowercase().contains("__macosx") {
        return true;
    }
    let fname = clean.rsplit_once('/').map_or(clean.as_str(), |(_, f)| f);
    fname.starts_with('.')
        || fname.eq_ignore_ascii_case("thumbs.db")
        || fname.eq_ignore_ascii_case("desktop.ini")
}

fn resolve_fb2_encoding(bytes: &[u8]) -> &'static Encoding {
    if has_utf8_bom(bytes) {
        return encoding_rs::UTF_8;
    }
    if bytes.len() >= 2 {
        if bytes[0] == 0xFE && bytes[1] == 0xFF {
            return encoding_rs::UTF_16BE;
        }
        if bytes[0] == 0xFF && bytes[1] == 0xFE {
            return encoding_rs::UTF_16LE;
        }
    }
    let sample_len = bytes.len().min(4096);
    if let Some(declared) = detect_xml_declared_encoding(bytes, sample_len) {
        return declared;
    }
    let valid_len = trim_incomplete_utf8_trailing_bytes(&bytes[..sample_len]);
    if is_valid_utf8(&bytes[..valid_len]) {
        encoding_rs::UTF_8
    } else {
        encoding_rs::WINDOWS_1251
    }
}

fn decode_fb2_xml(bytes: &[u8], enc: &'static Encoding) -> String {
    let bom_len = if has_utf8_bom(bytes) {
        3
    } else if bytes.len() >= 2
        && ((bytes[0] == 0xFE && bytes[1] == 0xFF) || (bytes[0] == 0xFF && bytes[1] == 0xFE))
    {
        2
    } else {
        0
    };
    let decoded = decode_lenient(&bytes[bom_len..], enc);
    if let Some(rest) = decoded.strip_prefix('\u{FEFF}') {
        rest.to_owned()
    } else {
        decoded
    }
}

fn strip_doctype(xml: &str) -> std::borrow::Cow<'_, str> {
    let probe_end = xml.len().min(65536);
    if !crate::parser::contains_ascii_ci(&xml.as_bytes()[..probe_end], b"<!doctype") {
        return std::borrow::Cow::Borrowed(xml);
    }
    let lower = xml[..probe_end].to_ascii_lowercase();
    let Some(idx) = lower.find("<!doctype") else {
        return std::borrow::Cow::Borrowed(xml);
    };
    let Some(mut end) = xml[idx..].find('>').map(|r| idx + r) else {
        return std::borrow::Cow::Borrowed(xml);
    };
    if let Some(bracket) = xml[idx..end].find('[').map(|r| idx + r) {
        let Some(close_br) = xml[bracket..].find(']').map(|r| bracket + r) else {
            return std::borrow::Cow::Borrowed(xml);
        };
        let Some(close_gt) = xml[close_br..].find('>').map(|r| close_br + r) else {
            return std::borrow::Cow::Borrowed(xml);
        };
        end = close_gt;
    }
    std::borrow::Cow::Owned(format!("{}{}", &xml[..idx], &xml[end + 1..]))
}

fn normalize_binary_id(raw: &str) -> String {
    raw.trim()
        .trim_start_matches('#')
        .replace('\\', "/")
        .trim_matches('/')
        .to_owned()
}

fn index_binaries(root: &XmlNode) -> (HashMap<String, Fb2BinaryEntry>, HashMap<String, String>) {
    let mut by_id = HashMap::new();
    let mut path_to_id = HashMap::new();
    let mut used_names = HashSet::new();
    let mut collision = 0usize;

    for bin in root.children_by_local("binary") {
        let orig_id = bin.attr("id").map(str::trim).unwrap_or("");
        let norm_id = normalize_binary_id(orig_id);
        if norm_id.is_empty() || by_id.contains_key(&norm_id) {
            continue;
        }
        let b64 = bin.text();
        if b64.trim().is_empty() {
            continue;
        }
        let ct = bin
            .attr("content-type")
            .map(str::trim)
            .unwrap_or("")
            .to_owned();
        let ext = binary_extension(&ct, &norm_id);
        let base_name = sanitize_binary_filename(&norm_id);
        let preferred = if base_name.to_ascii_lowercase().ends_with(&format!(".{ext}")) {
            base_name
        } else {
            format!("{base_name}.{ext}")
        };
        let mut cand = preferred.clone();
        while !used_names.insert(cand.clone()) {
            collision += 1;
            cand = format!("{preferred}_{collision}");
        }
        let path = format!("images/{cand}");
        path_to_id.insert(entry_key(&path), norm_id.clone());
        by_id.insert(
            norm_id,
            Fb2BinaryEntry {
                content_type: ct,
                base64_text: b64,
                path,
            },
        );
    }

    (by_id, path_to_id)
}

fn binary_extension(content_type: &str, id: &str) -> String {
    let ct = content_type
        .split(';')
        .next()
        .unwrap_or("")
        .trim()
        .to_ascii_lowercase();
    let mapped = match ct.as_str() {
        "image/jpeg" | "image/jpg" => Some("jpg"),
        "image/png" => Some("png"),
        "image/gif" => Some("gif"),
        "image/webp" => Some("webp"),
        "image/bmp" => Some("bmp"),
        "image/svg+xml" => Some("svg"),
        "image/avif" => Some("avif"),
        "image/x-icon" => Some("ico"),
        _ => None,
    };
    if let Some(ext) = mapped {
        return ext.to_owned();
    }
    if let Some((_, ext)) = id.rsplit_once('.') {
        let el = ext.to_ascii_lowercase();
        if matches!(
            el.as_str(),
            "jpg" | "jpeg" | "png" | "gif" | "webp" | "bmp" | "svg" | "avif" | "ico"
        ) {
            return el;
        }
    }
    if let Some(sub) = ct.strip_prefix("image/")
        && !sub.is_empty()
    {
        return sub.to_owned();
    }
    "bin".to_owned()
}

fn sanitize_binary_filename(id: &str) -> String {
    let cleaned: String = id
        .replace('/', "_")
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-') {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = cleaned.trim_matches(['.', '_']);
    if trimmed.is_empty() {
        "image".to_owned()
    } else {
        trimmed.to_owned()
    }
}

fn resolve_binary_path<'a>(
    raw_href: &str,
    binaries: &'a HashMap<String, Fb2BinaryEntry>,
) -> Option<&'a str> {
    let norm = normalize_binary_id(raw_href);
    if norm.is_empty() {
        return None;
    }
    if let Some(e) = binaries.get(&norm) {
        return Some(e.path.as_str());
    }
    let last = norm.rsplit_once('/').map_or(norm.as_str(), |(_, s)| s);
    binaries.get(last).map(|e| e.path.as_str())
}

fn resolve_cover_path(
    root: &XmlNode,
    binaries: &HashMap<String, Fb2BinaryEntry>,
) -> Option<String> {
    if let Some(img) = root
        .first_child_local("description")
        .and_then(|d| d.first_child_local("title-info"))
        .and_then(|ti| ti.first_child_local("coverpage"))
        .and_then(|cp| cp.first_child_local("image"))
        && let Some(path) = resolve_binary_path(&image_href(img), binaries)
    {
        return Some(path.to_owned());
    }
    binaries
        .iter()
        .find(|(id, entry)| {
            id.to_ascii_lowercase().contains("cover")
                && (entry
                    .content_type
                    .to_ascii_lowercase()
                    .starts_with("image/")
                    || matches!(
                        id.rsplit_once('.')
                            .map_or("", |(_, e)| e)
                            .to_ascii_lowercase()
                            .as_str(),
                        "jpg" | "jpeg" | "png" | "gif" | "webp" | "bmp" | "svg" | "avif" | "ico"
                    ))
        })
        .map(|(_, e)| e.path.clone())
}

fn image_href(node: &XmlNode) -> String {
    node.attr_by_local("href")
        .map(str::trim)
        .unwrap_or("")
        .to_owned()
}

struct Draft {
    index: i32,
    path: String,
    title: String,
    body_html: String,
}

struct TocBuilder {
    title: String,
    chapter_index: i32,
    anchor_id: Option<String>,
    children: Vec<TocBuilder>,
}

struct RenderCtx<'a> {
    binaries: &'a HashMap<String, Fb2BinaryEntry>,
    id_to_chapter_path: &'a mut HashMap<String, String>,
    note_ids: &'a HashSet<String>,
    chapter_path: String,
    depth: usize,
}

fn convert_document(
    root: &XmlNode,
    binaries: &HashMap<String, Fb2BinaryEntry>,
    cover_path: Option<String>,
) -> Fb2Converted {
    let desc = root.first_child_local("description");
    let title_info = desc.and_then(|d| d.first_child_local("title-info"));
    let publish_info = desc.and_then(|d| d.first_child_local("publish-info"));

    let raw_title = title_info
        .and_then(|ti| ti.first_child_local("book-title"))
        .map(|el| normalize_text(&el.text()))
        .unwrap_or_default();
    let doc_title = if raw_title.is_empty() {
        "FB2".to_owned()
    } else {
        raw_title
    };
    let authors = extract_fb2_authors(title_info);
    let author = (!authors.is_empty()).then(|| authors.join(" / "));
    let description = title_info
        .and_then(|ti| ti.first_child_local("annotation"))
        .and_then(extract_fb2_annotation);
    let seq_node = title_info.and_then(|ti| ti.first_child_local("sequence"));
    let series = seq_node
        .and_then(|s| s.attr("name"))
        .map(normalize_text)
        .filter(|s| !s.is_empty());
    let series_position = seq_node
        .and_then(|s| s.attr("number"))
        .and_then(|n| n.trim().parse::<f32>().ok())
        .filter(|&v| v >= 0.0);
    let mut genre_seen = HashSet::new();
    let genres: Vec<String> = title_info
        .map(|ti| {
            ti.children_by_local("genre")
                .map(|g| normalize_text(&g.text()))
                .filter(|s| !s.is_empty() && genre_seen.insert(s.clone()))
                .collect()
        })
        .unwrap_or_default();
    let subjects = (!genres.is_empty()).then(|| genres.join(", "));
    let language = title_info
        .and_then(|ti| ti.first_child_local("lang"))
        .and_then(|l| normalize_language_tag(Some(&l.text())));
    let publisher = publish_info
        .and_then(|pi| pi.first_child_local("publisher"))
        .map(|p| normalize_text(&p.text()))
        .filter(|s| !s.is_empty());
    let publish_date = publish_info
        .and_then(|pi| pi.first_child_local("year"))
        .map(|y| normalize_text(&y.text()))
        .filter(|s| !s.is_empty());
    let isbn = publish_info
        .and_then(|pi| pi.first_child_local("isbn"))
        .map(|i| normalize_fb2_isbn(&i.text()))
        .filter(|s| !s.is_empty());

    let bodies: Vec<&XmlNode> = root.children_by_local("body").collect();
    let notes_bodies: Vec<&XmlNode> = bodies
        .iter()
        .copied()
        .filter(|b| is_notes_body(b))
        .collect();
    let main_body = bodies
        .iter()
        .copied()
        .find(|b| !is_notes_body(b))
        .or_else(|| bodies.first().copied());

    let mut note_ids = HashSet::new();
    for nb in &notes_bodies {
        collect_ids(nb, &mut note_ids);
    }

    let mut id_to_chapter_path: HashMap<String, String> = HashMap::new();
    let mut drafts: Vec<Draft> = Vec::new();
    let mut toc_builders: Vec<TocBuilder> = Vec::new();

    if let Some(ref cp) = cover_path {
        let idx = drafts.len() as i32;
        let path = chapter_path(idx);
        let html = format!(
            r#"<figure class="fb2-image"><img src="../{cp}" alt="{DEFAULT_COVER_TITLE}"/></figure>"#
        );
        drafts.push(Draft {
            index: idx,
            path,
            title: DEFAULT_COVER_TITLE.to_owned(),
            body_html: html,
        });
        toc_builders.push(TocBuilder {
            title: DEFAULT_COVER_TITLE.to_owned(),
            chapter_index: idx,
            anchor_id: None,
            children: Vec::new(),
        });
    }

    let sections: Vec<&XmlNode> = main_body
        .map(|b| b.children_by_local("section").collect())
        .unwrap_or_default();
    if sections.is_empty() {
        let idx = drafts.len() as i32;
        let path = chapter_path(idx);
        let mut ctx = RenderCtx {
            binaries,
            id_to_chapter_path: &mut id_to_chapter_path,
            note_ids: &note_ids,
            chapter_path: path.clone(),
            depth: 0,
        };
        let html = main_body
            .map(|b| convert_flow_container(b, &mut ctx))
            .unwrap_or_default();
        drafts.push(Draft {
            index: idx,
            path,
            title: doc_title.clone(),
            body_html: html,
        });
        toc_builders.push(TocBuilder {
            title: doc_title.clone(),
            chapter_index: idx,
            anchor_id: None,
            children: Vec::new(),
        });
    } else {
        for sec in sections {
            if drafts.len() >= MAX_CHAPTERS {
                break;
            }
            if !has_meaningful_content(sec) {
                continue;
            }
            let idx = drafts.len() as i32;
            let path = chapter_path(idx);
            let mut ctx = RenderCtx {
                binaries,
                id_to_chapter_path: &mut id_to_chapter_path,
                note_ids: &note_ids,
                chapter_path: path.clone(),
                depth: 0,
            };
            let html = convert_section(sec, &mut ctx, true);
            let title = match section_title(sec) {
                Some(t) => t,
                None if html.trim().is_empty() => continue,
                None => format!("第 {} 节", idx + 1),
            };
            let anchor = sec
                .attr("id")
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned);
            let children = build_section_children(sec, 1, idx);
            drafts.push(Draft {
                index: idx,
                path,
                title: title.clone(),
                body_html: html,
            });
            toc_builders.push(TocBuilder {
                title,
                chapter_index: idx,
                anchor_id: anchor,
                children,
            });
        }
    }

    if !notes_bodies.is_empty() && drafts.len() < MAX_CHAPTERS {
        let idx = drafts.len() as i32;
        let path = chapter_path(idx);
        let mut ctx = RenderCtx {
            binaries,
            id_to_chapter_path: &mut id_to_chapter_path,
            note_ids: &note_ids,
            chapter_path: path.clone(),
            depth: 0,
        };
        let mut html = String::new();
        for body in &notes_bodies {
            if let Some(t) = body.first_child_local("title") {
                html.push_str(&render_title(t, 0, None));
            }
            for sec in body.children_by_local("section") {
                if let Some(sid) = sec.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
                    ctx.id_to_chapter_path
                        .entry(sid.to_owned())
                        .or_insert_with(|| path.clone());
                }
                html.push_str(&render_block(sec, &mut ctx));
            }
        }
        if !html.trim().is_empty() {
            let title = notes_bodies
                .iter()
                .find_map(|b| {
                    b.first_child_local("title")
                        .map(|t| t.text().trim().to_owned())
                        .filter(|s| !s.is_empty())
                })
                .unwrap_or_else(|| DEFAULT_NOTES_TITLE.to_owned());
            drafts.push(Draft {
                index: idx,
                path,
                title: title.clone(),
                body_html: html,
            });
            toc_builders.push(TocBuilder {
                title,
                chapter_index: idx,
                anchor_id: None,
                children: Vec::new(),
            });
        }
    }

    let mut chapters = Vec::with_capacity(drafts.len());
    let mut chapter_bytes = HashMap::with_capacity(drafts.len());
    let mut total_words = 0i64;
    for mut draft in drafts {
        rewrite_anchors(&mut draft.body_html, &id_to_chapter_path, &draft.path);
        let wc = count_html(&draft.body_html);
        total_words += wc;
        let full_doc = wrap_chapter_document(&draft.body_html, &draft.title, language.as_deref());
        chapter_bytes.insert(entry_key(&draft.path), full_doc.into_bytes());
        chapters.push(Chapter {
            index: draft.index,
            title: draft.title,
            start_byte_offset: 0,
            byte_length: draft.body_html.chars().count() as i64,
            resource_path: Some(draft.path),
            char_count: wc,
            anchor_id: None,
        });
    }

    let toc_tree = map_toc_builders(&toc_builders, &chapters);

    Fb2Converted {
        title: doc_title,
        author,
        authors,
        description,
        series,
        series_position,
        publisher,
        publish_date,
        isbn,
        language,
        subjects,
        cover_path,
        chapters,
        chapter_bytes,
        toc_tree,
        word_count: total_words,
    }
}

fn wrap_chapter_document(body_html: &str, title: &str, language: Option<&str>) -> String {
    let lang_attr = language
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(|l| format!(r#" lang="{}""#, escape_xml(l)))
        .unwrap_or_default();
    format!(
        "<!DOCTYPE html><html xmlns=\"http://www.w3.org/1999/xhtml\"{lang_attr}><head><meta charset=\"utf-8\"/><title>{}</title><link rel=\"stylesheet\" href=\"../{CSS_ENTRY_PATH}\"/></head><body><section class=\"fb2-chapter\">{body_html}</section></body></html>",
        escape_xml(title)
    )
}

fn chapter_path(index: i32) -> String {
    format!("chapters/ch{:04}.xhtml", index + 1)
}

fn is_notes_body(body: &XmlNode) -> bool {
    let name = body.attr("name").map(|s| s.trim().to_ascii_lowercase());
    matches!(name.as_deref(), Some("notes" | "comments" | "footnotes"))
}

fn collect_ids(node: &XmlNode, out: &mut HashSet<String>) {
    if let Some(id) = node.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
        out.insert(id.to_owned());
    }
    for child in node.element_children() {
        collect_ids(child, out);
    }
}

fn has_meaningful_content(node: &XmlNode) -> bool {
    if has_rendered_content(node) {
        return true;
    }
    node.children_by_local("section")
        .any(has_meaningful_content)
}

fn has_rendered_content(node: &XmlNode) -> bool {
    if matches!(node.local_name(), "image" | "empty-line" | "table") {
        return true;
    }
    for child in &node.children {
        match child {
            XmlChild::Text(t) if !t.trim().is_empty() => return true,
            XmlChild::Element(el) if has_rendered_content(el) => return true,
            _ => {}
        }
    }
    false
}

fn section_title(sec: &XmlNode) -> Option<String> {
    let t = normalize_text(&sec.first_child_local("title")?.text());
    (!t.is_empty()).then_some(t)
}

fn convert_flow_container(container: &XmlNode, ctx: &mut RenderCtx<'_>) -> String {
    let mut out = String::new();
    for child in &container.children {
        match child {
            XmlChild::Text(t) => {
                let trimmed = t.trim();
                if !trimmed.is_empty() {
                    out.push_str("<p>");
                    out.push_str(&escape_xml(trimmed));
                    out.push_str("</p>");
                }
            }
            XmlChild::Element(el) => {
                if el.local_name() == "section" {
                    let prev_depth = ctx.depth;
                    ctx.depth = 0;
                    out.push_str(&convert_section(el, ctx, true));
                    ctx.depth = prev_depth;
                } else {
                    out.push_str(&render_block(el, ctx));
                }
            }
        }
    }
    out
}

fn convert_section(sec: &XmlNode, ctx: &mut RenderCtx<'_>, include_root_title: bool) -> String {
    if ctx.depth > MAX_SECTION_DEPTH {
        return escape_xml(&sec.text());
    }
    let mut out = String::new();
    let sec_id = sec.attr("id").map(str::trim).unwrap_or("");
    if !sec_id.is_empty() {
        ctx.id_to_chapter_path
            .entry(sec_id.to_owned())
            .or_insert_with(|| ctx.chapter_path.clone());
    }
    let title_node = sec.first_child_local("title");
    let title_id = title_node
        .and_then(|t| t.attr("id"))
        .map(str::trim)
        .unwrap_or("");
    if !title_id.is_empty() {
        ctx.id_to_chapter_path
            .entry(title_id.to_owned())
            .or_insert_with(|| ctx.chapter_path.clone());
    }
    let anchor_id = if !title_id.is_empty() {
        Some(title_id)
    } else if !sec_id.is_empty() {
        Some(sec_id)
    } else {
        None
    };
    let render_title_with_anchor =
        include_root_title && anchor_id.is_some() && title_node.is_some() && title_id.is_empty();

    let mut rendered_first_title = false;
    for child in &sec.children {
        match child {
            XmlChild::Text(t) => {
                let trimmed = t.trim();
                if !trimmed.is_empty() {
                    out.push_str("<p>");
                    out.push_str(&escape_xml(trimmed));
                    out.push_str("</p>");
                }
            }
            XmlChild::Element(el) => {
                if el.local_name() == "section" {
                    ctx.depth += 1;
                    out.push_str(&convert_section(el, ctx, true));
                    ctx.depth -= 1;
                } else if el.local_name() == "title" && !include_root_title {
                    continue;
                } else if el.local_name() == "title"
                    && !rendered_first_title
                    && render_title_with_anchor
                {
                    rendered_first_title = true;
                    out.push_str(&render_title(el, ctx.depth, anchor_id));
                } else {
                    if el.local_name() == "title" {
                        rendered_first_title = true;
                    }
                    out.push_str(&render_block(el, ctx));
                }
            }
        }
    }

    if let Some(aid) = anchor_id
        && !render_title_with_anchor
        && !(title_node.is_some() && !title_id.is_empty())
    {
        let needle = format!(r#"id="{}""#, escape_xml(aid));
        if !out.contains(&needle) {
            out = format!(r#"<span class="fb2-anchor" {needle}></span>{out}"#);
        }
    }
    out
}

fn build_section_children(sec: &XmlNode, depth: usize, chapter_index: i32) -> Vec<TocBuilder> {
    if depth > MAX_SECTION_DEPTH {
        return Vec::new();
    }
    let mut out = Vec::new();
    for child in sec.children_by_local("section") {
        if !has_meaningful_content(child) {
            continue;
        }
        let Some(title) = section_title(child) else {
            continue;
        };
        let anchor = child
            .attr("id")
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .or_else(|| {
                child
                    .first_child_local("title")
                    .and_then(|t| t.attr("id"))
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
            })
            .map(ToOwned::to_owned);
        out.push(TocBuilder {
            title,
            chapter_index,
            anchor_id: anchor,
            children: build_section_children(child, depth + 1, chapter_index),
        });
    }
    out
}

fn render_block(node: &XmlNode, ctx: &mut RenderCtx<'_>) -> String {
    let mut out = String::new();
    render_block_into(&mut out, node, ctx);
    out
}

fn render_block_into(out: &mut String, node: &XmlNode, ctx: &mut RenderCtx<'_>) {
    let node_id = node.attr("id").map(str::trim).unwrap_or("");
    if !node_id.is_empty() {
        ctx.id_to_chapter_path
            .entry(node_id.to_owned())
            .or_insert_with(|| ctx.chapter_path.clone());
    }
    match node.local_name() {
        "title" => {
            let title = render_title(node, ctx.depth, None);
            out.push_str(&title);
        }
        "subtitle" => {
            out.push_str(r#"<h4 class="fb2-subtitle""#);
            push_id_attr(out, node_id);
            out.push('>');
            render_inline_children_into(out, node, ctx);
            out.push_str("</h4>");
        }
        "p" => {
            out.push_str("<p");
            push_id_attr(out, node_id);
            if node.attr("type").map(str::trim) == Some("footnote") {
                out.push_str(r#" class="fb2-footnote""#);
            }
            push_lang_attr(out, node);
            out.push('>');
            render_inline_children_into(out, node, ctx);
            out.push_str("</p>");
        }
        "epigraph" => {
            out.push_str(r#"<blockquote class="fb2-epigraph">"#);
            render_flow_children_into(out, node, ctx);
            out.push_str("</blockquote>");
        }
        "poem" => out.push_str(&render_poem(node, ctx)),
        "cite" => {
            out.push_str(r#"<blockquote class="fb2-cite""#);
            push_id_attr(out, node_id);
            out.push('>');
            render_flow_children_into(out, node, ctx);
            out.push_str("</blockquote>");
        }
        "empty-line" => out.push_str(r#"<div class="fb2-empty-line"></div>"#),
        "image" => {
            if let Some(img) = render_block_image(node, ctx.binaries) {
                out.push_str(&img);
            }
        }
        "table" => out.push_str(&render_table(node, ctx)),
        "annotation" => {
            out.push_str(r#"<div class="fb2-annotation">"#);
            render_flow_children_into(out, node, ctx);
            out.push_str("</div>");
        }
        "text-author" => {
            out.push_str(r#"<footer class="fb2-author">"#);
            render_inline_children_into(out, node, ctx);
            out.push_str("</footer>");
        }
        "section" => {
            ctx.depth += 1;
            out.push_str(&convert_section(node, ctx, true));
            ctx.depth -= 1;
        }
        _ => {
            let mut inner = String::new();
            render_inline_into(&mut inner, node, ctx);
            let trimmed = inner.trim();
            if !trimmed.is_empty() {
                out.push_str("<p>");
                out.push_str(trimmed);
                out.push_str("</p>");
            }
        }
    }
}

fn render_title(node: &XmlNode, depth: usize, forced_id: Option<&str>) -> String {
    let text = normalize_text(&node.text());
    if text.is_empty() {
        return String::new();
    }
    let level = (depth + 1).clamp(1, 4);
    let id = node
        .attr("id")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or(forced_id)
        .unwrap_or("");
    format!("<h{level}{}>{}</h{level}>", id_attr(id), escape_xml(&text))
}

fn render_poem(node: &XmlNode, ctx: &mut RenderCtx<'_>) -> String {
    let mut out = String::from(r#"<div class="fb2-poem">"#);
    for child in &node.children {
        append_poem_child(&mut out, child, ctx);
    }
    out.push_str("</div>");
    out
}

fn append_poem_child(out: &mut String, child: &XmlChild, ctx: &mut RenderCtx<'_>) {
    match child {
        XmlChild::Text(t) => {
            let trimmed = t.trim();
            if !trimmed.is_empty() {
                out.push_str(r#"<p class="fb2-v">"#);
                escape_xml_into(&normalize_text(trimmed), out);
                out.push_str("</p>");
            }
        }
        XmlChild::Element(el) => match el.local_name() {
            "stanza" => {
                out.push_str(r#"<div class="fb2-stanza">"#);
                for line in &el.children {
                    append_poem_child(out, line, ctx);
                }
                out.push_str("</div>");
            }
            "v" => {
                out.push_str(r#"<p class="fb2-v">"#);
                render_inline_children_into(out, el, ctx);
                out.push_str("</p>");
            }
            _ => render_block_into(out, el, ctx),
        },
    }
}

fn render_block_image(
    node: &XmlNode,
    binaries: &HashMap<String, Fb2BinaryEntry>,
) -> Option<String> {
    let path = resolve_binary_path(&image_href(node), binaries)?;
    let alt = node
        .attr("alt")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or_else(|| node.attr("title").map(str::trim))
        .unwrap_or("");
    let id = node.attr("id").map(str::trim).unwrap_or("");
    Some(format!(
        r#"<figure class="fb2-image"{}><img src="../{path}" alt="{}"/></figure>"#,
        id_attr(id),
        escape_xml(alt)
    ))
}

fn render_table(node: &XmlNode, ctx: &mut RenderCtx<'_>) -> String {
    let mut out = String::from(r#"<table class="fb2-table">"#);
    for row in node.element_children() {
        if row.local_name() != "tr" {
            continue;
        }
        out.push_str("<tr>");
        for cell in row.element_children() {
            if cell.local_name() != "td" && cell.local_name() != "th" {
                continue;
            }
            let mut attrs = String::new();
            let id = cell.attr("id").map(str::trim).unwrap_or("");
            if !id.is_empty() {
                attrs.push_str(&id_attr(id));
            }
            if let Some(cs) = cell.attr("colspan").map(str::trim)
                && !cs.is_empty()
                && cs.bytes().all(|b| b.is_ascii_digit())
            {
                attrs.push_str(&format!(r#" colspan="{cs}""#));
            }
            if let Some(rs) = cell.attr("rowspan").map(str::trim)
                && !rs.is_empty()
                && rs.bytes().all(|b| b.is_ascii_digit())
            {
                attrs.push_str(&format!(r#" rowspan="{rs}""#));
            }
            if let Some(al) = cell.attr("align").map(|s| s.trim().to_ascii_lowercase())
                && matches!(al.as_str(), "left" | "right" | "center" | "justify")
            {
                attrs.push_str(&format!(r#" style="text-align:{al}""#));
            }
            out.push('<');
            out.push_str(cell.local_name());
            out.push_str(&attrs);
            out.push('>');
            render_flow_children_into(&mut out, cell, ctx);
            out.push_str("</");
            out.push_str(cell.local_name());
            out.push('>');
        }
        out.push_str("</tr>");
    }
    out.push_str("</table>");
    out
}

fn render_flow_children_into(out: &mut String, node: &XmlNode, ctx: &mut RenderCtx<'_>) {
    let mut pending_inline = String::new();
    let flush = |pending: &mut String, out: &mut String| {
        let trimmed = pending.trim();
        if !trimmed.is_empty() {
            out.push_str("<p>");
            out.push_str(trimmed);
            out.push_str("</p>");
        }
        pending.clear();
    };

    for child in &node.children {
        match child {
            XmlChild::Text(t) => {
                let trimmed = t.trim();
                if !trimmed.is_empty() {
                    escape_xml_into(&normalize_text(trimmed), &mut pending_inline);
                }
            }
            XmlChild::Element(el) => match el.local_name() {
                "title" | "subtitle" | "p" | "epigraph" | "poem" | "cite" | "empty-line"
                | "image" | "table" | "annotation" | "text-author" | "section" => {
                    flush(&mut pending_inline, out);
                    render_block_into(out, el, ctx);
                }
                "v" => {
                    flush(&mut pending_inline, out);
                    out.push_str(r#"<p class="fb2-v">"#);
                    render_inline_children_into(out, el, ctx);
                    out.push_str("</p>");
                }
                _ => render_inline_into(&mut pending_inline, el, ctx),
            },
        }
    }
    flush(&mut pending_inline, out);
}

fn render_inline_children_into(out: &mut String, node: &XmlNode, ctx: &mut RenderCtx<'_>) {
    let mut buf = String::new();
    for child in &node.children {
        match child {
            XmlChild::Text(t) => append_inline_text_escaped(t, &mut buf),
            XmlChild::Element(el) => render_inline_into(&mut buf, el, ctx),
        }
    }
    out.push_str(buf.trim());
}

fn append_inline_text_escaped(t: &str, out: &mut String) {
    let unescaped = decode_html_entities(t);
    let s = unescaped.as_ref();
    if s.chars()
        .any(|c| c.is_whitespace() && !matches!(c, ' ' | '\t' | '\r' | '\n' | '\u{00A0}'))
    {
        escape_xml_into(&normalize_inline_text(t), out);
        return;
    }
    let mut prev_ws = true;
    let mut at_start = true;
    for ch in s.chars() {
        if matches!(ch, ' ' | '\t' | '\r' | '\n' | '\u{00A0}') {
            prev_ws = true;
        } else {
            if prev_ws && !at_start {
                out.push(' ');
            }
            push_escaped_char(out, ch);
            prev_ws = false;
            at_start = false;
        }
    }
}

fn render_inline_into(out: &mut String, node: &XmlNode, ctx: &mut RenderCtx<'_>) {
    let id = node.attr("id").map(str::trim).unwrap_or("");
    if !id.is_empty() {
        ctx.id_to_chapter_path
            .entry(id.to_owned())
            .or_insert_with(|| ctx.chapter_path.clone());
    }
    let tag = match node.local_name() {
        "emphasis" => "em",
        "strong" => "strong",
        "strikethrough" => "del",
        "sub" => "sub",
        "sup" => "sup",
        "code" => "code",
        "a" => {
            render_anchor_into(out, node, ctx);
            return;
        }
        "image" => {
            if let Some(path) = resolve_binary_path(&image_href(node), ctx.binaries) {
                let alt = node.attr("alt").map(str::trim).unwrap_or("");
                out.push_str(r#"<img class="fb2-inline-image" src="../"#);
                out.push_str(path);
                out.push_str(r#"" alt=""#);
                push_xml_escaped_quoted(out, alt);
                out.push_str(r#""/>"#);
            }
            return;
        }
        "p" | "subtitle" | "title" => {
            render_inline_children_into(out, node, ctx);
            return;
        }
        _ => {
            let mut lang = String::new();
            push_lang_attr(&mut lang, node);
            if !lang.is_empty() {
                out.push_str("<span");
                out.push_str(&lang);
                out.push('>');
                render_inline_children_into(out, node, ctx);
                out.push_str("</span>");
            } else {
                render_inline_children_into(out, node, ctx);
            }
            return;
        }
    };
    out.push('<');
    out.push_str(tag);
    push_lang_attr(out, node);
    out.push('>');
    render_inline_children_into(out, node, ctx);
    out.push_str("</");
    out.push_str(tag);
    out.push('>');
}

fn render_anchor_into(out: &mut String, node: &XmlNode, ctx: &mut RenderCtx<'_>) {
    let raw_href = node.attr_by_local("href").map(str::trim).unwrap_or("");
    let mut inner_raw = String::new();
    render_inline_children_into(&mut inner_raw, node, ctx);
    let inner = if inner_raw.is_empty() {
        escape_xml(raw_href.trim_start_matches('#'))
    } else {
        inner_raw
    };
    if let Some(id) = raw_href.strip_prefix('#').map(str::trim) {
        if id.is_empty() {
            out.push_str(&inner);
            return;
        }
        let is_note = ctx.note_ids.contains(id)
            || node
                .attr("type")
                .is_some_and(|t| t.trim().eq_ignore_ascii_case("note"));
        let css = if is_note {
            r#" class="fb2-note-ref""#
        } else {
            ""
        };
        let href = match ctx.id_to_chapter_path.get(id) {
            Some(target) if target != &ctx.chapter_path => {
                let fname = target.rsplit_once('/').map_or(target.as_str(), |(_, f)| f);
                format!("{fname}#{id}")
            }
            _ => format!("#{id}"),
        };
        out.push_str("<a");
        out.push_str(css);
        out.push_str(r#" href=""#);
        escape_xml_into(&href, out);
        out.push_str(r#"">"#);
        out.push_str(&inner);
        out.push_str("</a>");
        return;
    }
    if raw_href.is_empty() {
        out.push_str(&inner);
        return;
    }
    let scheme = raw_href.split_once(':').map(|(s, _)| s).unwrap_or("");
    if !scheme.eq_ignore_ascii_case("http")
        && !scheme.eq_ignore_ascii_case("https")
        && !scheme.eq_ignore_ascii_case("mailto")
    {
        out.push_str(&inner);
        return;
    }
    out.push_str(r#"<a href=""#);
    escape_xml_into(raw_href, out);
    out.push_str(r#"" rel="noopener noreferrer">"#);
    out.push_str(&inner);
    out.push_str("</a>");
}

fn rewrite_anchors(html: &mut String, id_to_path: &HashMap<String, String>, current_path: &str) {
    if !html.contains(r##"href="#"##) {
        return;
    }
    let next = HREF_HASH_RE
        .replace_all(html, |caps: &Captures| {
            let id = &caps[1];
            match id_to_path.get(id) {
                Some(target) if target != current_path => {
                    let fname = target.rsplit_once('/').map_or(target.as_str(), |(_, f)| f);
                    format!(r#"href="{fname}#{id}""#)
                }
                _ => caps[0].to_owned(),
            }
        })
        .into_owned();
    *html = next;
}

fn map_toc_builders(builders: &[TocBuilder], chapters: &[Chapter]) -> Vec<TocNode> {
    fn map_children(
        builders: &[TocBuilder],
        chapters: &[Chapter],
        level: i32,
        parent_id: &str,
    ) -> Vec<TocNode> {
        builders
            .iter()
            .enumerate()
            .map(|(idx, b)| {
                let id = format!("{parent_id}_{idx}");
                TocNode {
                    id: id.clone(),
                    title: b.title.clone(),
                    level,
                    target_chapter_index: chapters
                        .get(b.chapter_index as usize)
                        .map_or(Some(b.chapter_index), |c| Some(c.index)),
                    target_anchor: b.anchor_id.clone(),
                    children: map_children(&b.children, chapters, level + 1, &id),
                }
            })
            .collect()
    }

    builders
        .iter()
        .enumerate()
        .map(|(idx, b)| {
            let id = format!("toc_{}_{idx}", b.chapter_index);
            TocNode {
                id: id.clone(),
                title: b.title.clone(),
                level: 0,
                target_chapter_index: chapters
                    .get(b.chapter_index as usize)
                    .map_or(Some(b.chapter_index), |c| Some(c.index)),
                target_anchor: b.anchor_id.clone(),
                children: map_children(&b.children, chapters, 1, &id),
            }
        })
        .collect()
}

fn extract_fb2_authors(title_info: Option<&XmlNode>) -> Vec<String> {
    let Some(ti) = title_info else {
        return Vec::new();
    };
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for author in ti.children_by_local("author") {
        let parts: Vec<String> = ["first-name", "middle-name", "last-name"]
            .into_iter()
            .filter_map(|p| {
                let s = normalize_text(&author.first_child_local(p)?.text());
                (!s.is_empty()).then_some(s)
            })
            .collect();
        let has_cjk = parts.iter().any(|p| {
            p.chars().any(|c| {
                ('\u{4E00}'..='\u{9FFF}').contains(&c)
                    || ('\u{3040}'..='\u{30FF}').contains(&c)
                    || ('\u{AC00}'..='\u{D7AF}').contains(&c)
            })
        });
        let full = parts.join(if has_cjk { "" } else { " " });
        let resolved = if !full.is_empty() {
            Some(full)
        } else {
            author
                .first_child_local("nickname")
                .map(|n| normalize_text(&n.text()))
                .filter(|s| !s.is_empty())
        };
        if let Some(name) = resolved
            && seen.insert(name.clone())
        {
            out.push(name);
        }
    }
    out
}

fn extract_fb2_annotation(node: &XmlNode) -> Option<String> {
    let mut paragraphs = Vec::new();
    fn collect(cur: &XmlNode, out: &mut Vec<String>) {
        for child in &cur.children {
            match child {
                XmlChild::Text(t) => {
                    let s = normalize_text(t);
                    if !s.is_empty() {
                        out.push(s);
                    }
                }
                XmlChild::Element(el) => {
                    if matches!(el.local_name(), "p" | "subtitle" | "empty-line") {
                        let s = normalize_text(&el.text());
                        if !s.is_empty() {
                            out.push(s);
                        }
                    } else {
                        collect(el, out);
                    }
                }
            }
        }
    }
    collect(node, &mut paragraphs);
    if paragraphs.is_empty() {
        let s = normalize_text(&node.text());
        (!s.is_empty()).then_some(s)
    } else {
        Some(paragraphs.join("\n"))
    }
}

fn normalize_fb2_isbn(raw: &str) -> String {
    let stripped = raw
        .trim()
        .strip_prefix("ISBN")
        .or_else(|| raw.trim().strip_prefix("isbn"))
        .unwrap_or(raw.trim());
    stripped
        .chars()
        .filter(|c| c.is_ascii_digit() || *c == 'X' || *c == 'x')
        .collect()
}

fn id_attr(id: &str) -> String {
    if id.is_empty() {
        String::new()
    } else {
        format!(r#" id="{}""#, escape_xml(id))
    }
}

fn push_id_attr(out: &mut String, id: &str) {
    if !id.is_empty() {
        out.push_str(r#" id=""#);
        push_xml_escaped_quoted(out, id);
    }
}

fn push_lang_attr(out: &mut String, node: &XmlNode) {
    let raw = node
        .attr("xml:lang")
        .filter(|s| !s.trim().is_empty())
        .or_else(|| node.attr("lang"));
    if let Some(n) = normalize_language_tag(raw) {
        out.push_str(r#" lang=""#);
        push_xml_escaped_quoted(out, &n);
    }
}

fn push_xml_escaped_quoted(out: &mut String, val: &str) {
    escape_xml_into(val, out);
    out.push('"');
}

fn push_escaped_char(out: &mut String, ch: char) {
    let cp = ch as u32;
    if cp < 0x20 && !matches!(ch, '\t' | '\n' | '\r') {
        return;
    }
    match ch {
        '&' => out.push_str("&amp;"),
        '<' => out.push_str("&lt;"),
        '>' => out.push_str("&gt;"),
        '"' => out.push_str("&quot;"),
        _ => out.push(ch),
    }
}

fn escape_xml_into(raw: &str, out: &mut String) {
    for ch in raw.chars() {
        push_escaped_char(out, ch);
    }
}

fn normalize_text(raw: &str) -> String {
    let unescaped = decode_html_entities(raw);
    unescaped.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn normalize_inline_text(raw: &str) -> String {
    let unescaped = decode_html_entities(raw);
    let mut out = String::with_capacity(unescaped.len());
    let mut prev_ws = false;
    for ch in unescaped.chars() {
        if matches!(ch, ' ' | '\t' | '\r' | '\n' | '\u{00A0}') {
            if !prev_ws {
                out.push(' ');
                prev_ws = true;
            }
        } else {
            out.push(ch);
            prev_ws = false;
        }
    }
    out.trim().to_owned()
}

fn escape_xml(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len() + 16);
    for ch in raw.chars() {
        let cp = ch as u32;
        if cp < 0x20 && !matches!(ch, '\t' | '\n' | '\r') {
            continue;
        }
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            _ => out.push(ch),
        }
    }
    out
}
