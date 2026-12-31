use crate::model::{AperireError, Chapter};
use crate::parser::charset::{decode_lenient, is_valid_utf8};
use crate::parser::txt;
use crate::parser::zip_reader::{ZipArchive, ZipEntryPatch, repackage_zip_file};
use crate::parser::{FileSource, RandomAccessSource};
use crc32fast::Hasher as Crc32Hasher;
use encoding_rs::Encoding;
use flate2::Compression;
use flate2::write::DeflateEncoder;
use quick_xml::Reader;
use quick_xml::events::Event;
use regex::Regex;
use serde::Deserialize;
use std::collections::{HashMap, HashSet};
use std::fs::{self, File};
use std::io::{BufWriter, Read, Write};
use std::path::Path;
use std::sync::{Arc, LazyLock};

const EPUB_MIMETYPE_ENTRY: &str = "mimetype";
const EPUB_MIMETYPE_VALUE: &str = "application/epub+zip";
const EPUB_SIGNATURES_PATH: &str = "META-INF/signatures.xml";
const EPUB_CONTAINER_XML: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>
"#;
const DC_NS: &str = "http://purl.org/dc/elements/1.1/";
const OPF_NS: &str = "http://www.idpf.org/2007/opf";
const INJECTED_COVER_FILENAME: &str = "aperire-cover.jpg";
const INJECTED_COVER_ITEM_ID: &str = "aperire-cover-img";
const FB2_DEFAULT_NS: &str = "http://www.gribuser.ru/xml/fictionbook/2.0";

static XML_ENCODING_CAPTURE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)encoding\s*=\s*["']([^"']+)["']"#).expect("valid XML encoding capture regex")
});
static XML_ENCODING_ATTR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)encoding\s*=\s*["'][^"']+["']"#).expect("valid XML encoding attr regex")
});
static CJK_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"[\u{4e00}-\u{9fff}\u{3040}-\u{30ff}\u{ac00}-\u{d7af}]").expect("valid CJK regex")
});
static ISBN_PREFIX_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)^(?:urn:)?isbn\s*:?\s*").expect("valid ISBN prefix regex"));
static SAFE_CHAPTER_ID_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"[^a-zA-Z0-9._-]").expect("valid safe chapter ID regex"));

const TITLE_META_NAMES: &[&str] = &[
    "subtitle",
    "marcrel:sub",
    "original-title",
    "calibre:original_title",
    "calibre:title_sort",
    "title-sort",
];
const TITLE_META_PROPS: &[&str] = &[
    "dcterms:alternative",
    "subtitle",
    "original-title",
    "title-sort",
];
const CREATOR_META_NAMES: &[&str] = &[
    "calibre:illustrator",
    "calibre:author_sort",
    "calibre:author_link_map",
];
const SERIES_META_NAMES: &[&str] = &[
    "calibre:series",
    "calibre:series_index",
    "series",
    "series-name",
    "series_name",
    "series_index",
    "series-index",
];
const FB2_TITLE_INFO_ORDER: &[&str] = &[
    "genre",
    "author",
    "book-title",
    "annotation",
    "keywords",
    "date",
    "coverpage",
    "lang",
    "src-lang",
    "translator",
    "sequence",
];
const FB2_PUBLISH_INFO_ORDER: &[&str] =
    &["book-name", "publisher", "city", "year", "isbn", "sequence"];

// ---------------------------------------------------------------------------
// Shared Export Metadata DTOs
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportExtraCreator {
    pub name: String,
    pub marc_relator: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportBookMetadata {
    pub title: String,
    #[serde(default)]
    pub subtitle: Option<String>,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub title_sort: Option<String>,
    #[serde(default)]
    pub author_sort: Option<String>,
    #[serde(default)]
    pub authors: Vec<String>,
    #[serde(default)]
    pub illustrators: Vec<String>,
    #[serde(default)]
    pub translators: Vec<String>,
    #[serde(default)]
    pub extra_creators: Vec<ExportExtraCreator>,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(default)]
    pub series: Option<String>,
    #[serde(default)]
    pub series_position: Option<f32>,
    #[serde(default)]
    pub publisher: Option<String>,
    #[serde(default)]
    pub publish_date: Option<String>,
    #[serde(default)]
    pub isbn: Option<String>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(default)]
    pub subject_list: Vec<String>,
    #[serde(default)]
    pub rights: Option<String>,
    #[serde(default)]
    pub publication_type: Option<String>,
    #[serde(default)]
    pub extent: Option<String>,
    #[serde(default)]
    pub source_url: Option<String>,
    #[serde(default)]
    pub primary_writing_mode: Option<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportFootnoteItem {
    pub chapter_index: i32,
    #[serde(default)]
    pub resource_path: Option<String>,
    pub op: String,
    #[serde(default)]
    pub native_key: Option<String>,
    #[serde(default)]
    pub native_anchor_id: Option<String>,
    #[serde(default)]
    pub start_char_offset: Option<i32>,
    #[serde(default)]
    pub quote: String,
    #[serde(default)]
    pub text_prefix: String,
    #[serde(default)]
    pub text_suffix: String,
    #[serde(default)]
    pub content: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportBookNoteItem {
    #[serde(default)]
    pub chapter_index: Option<i32>,
    #[serde(default)]
    pub resource_path: Option<String>,
    #[serde(default)]
    pub title: String,
    pub content: String,
}

#[derive(Debug, Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportAnnotationsPayload {
    #[serde(default)]
    pub footnotes: Vec<ExportFootnoteItem>,
    #[serde(default)]
    pub notes: Vec<ExportBookNoteItem>,
    #[serde(default)]
    pub chapter_notes_heading: String,
    #[serde(default)]
    pub book_notes_heading: String,
    #[serde(default)]
    pub footnote_marker: String,
}

impl ExportAnnotationsPayload {
    pub fn is_empty(&self) -> bool {
        self.footnotes.is_empty() && self.notes.is_empty()
    }

    fn effective_chapter_notes_heading(&self) -> &str {
        let trimmed = self.chapter_notes_heading.trim();
        if trimmed.is_empty() { "Notes" } else { trimmed }
    }

    fn effective_book_notes_heading(&self) -> &str {
        let trimmed = self.book_notes_heading.trim();
        if trimmed.is_empty() {
            "Book Notes"
        } else {
            trimmed
        }
    }

    fn effective_footnote_marker(&self) -> &str {
        let trimmed = self.footnote_marker.trim();
        if trimmed.is_empty() { "注" } else { trimmed }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EpubInjectRequest {
    pub metadata: ExportBookMetadata,
    pub dirty_fields: Vec<String>,
    #[serde(default)]
    pub modified_iso_utc: String,
    #[serde(default)]
    pub annotations: Option<ExportAnnotationsPayload>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Fb2InjectRequest {
    pub metadata: ExportBookMetadata,
    pub dirty_fields: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Epub3ChapterInputDto {
    pub chapter_id: String,
    pub title: String,
    pub body_html: String,
    #[serde(default)]
    pub group_id: Option<String>,
    #[serde(default)]
    pub group_title: Option<String>,
    #[serde(default)]
    pub author_note_before: Option<String>,
    #[serde(default)]
    pub author_note_after: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Epub3BuildRequest {
    pub book_uuid: String,
    pub title: String,
    #[serde(default)]
    pub language: String,
    #[serde(default)]
    pub is_vertical: bool,
    pub modified_iso_utc: String,
    pub metadata: ExportBookMetadata,
    pub chapters: Vec<Epub3ChapterInputDto>,
    #[serde(default)]
    pub annotations: Option<ExportAnnotationsPayload>,
}

#[derive(Debug, Clone)]
pub struct Epub3BinaryAsset {
    pub href: String,
    pub media_type: String,
    pub bytes: Vec<u8>,
    pub is_cover_image: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TxtToEpubRequest {
    pub book_uuid: String,
    pub charset: String,
    pub modified_iso_utc: String,
    pub metadata: ExportBookMetadata,
    #[serde(default)]
    pub chapters: Vec<TxtChapterSpec>,
    #[serde(default)]
    pub annotations: Option<ExportAnnotationsPayload>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TxtChapterSpec {
    pub index: i32,
    pub title: String,
    pub start_byte_offset: i64,
    pub byte_length: i64,
}

// ---------------------------------------------------------------------------
// Lightweight Editable XML DOM (preserves untouched elements, attrs & order)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone)]
enum XmlNodeMut {
    Element(XmlEl),
    Text(String),
    CData(String),
    Comment(String),
    Pi(String),
}

#[derive(Debug, Clone)]
struct XmlEl {
    tag: String,
    attrs: Vec<(String, String)>,
    children: Vec<XmlNodeMut>,
}

impl XmlEl {
    fn new(tag: impl Into<String>) -> Self {
        Self {
            tag: tag.into(),
            attrs: Vec::new(),
            children: Vec::new(),
        }
    }

    fn local_name(&self) -> &str {
        self.tag
            .rsplit_once(':')
            .map_or(self.tag.as_str(), |(_, l)| l)
    }

    fn attr(&self, name: &str) -> Option<&str> {
        self.attrs
            .iter()
            .find(|(k, _)| k == name)
            .map(|(_, v)| v.as_str())
    }

    fn attr_local(&self, local: &str) -> Option<&str> {
        self.attrs
            .iter()
            .find(|(k, _)| {
                let l = k.rsplit_once(':').map_or(k.as_str(), |(_, r)| r);
                l.eq_ignore_ascii_case(local)
            })
            .map(|(_, v)| v.as_str())
    }

    fn set_attr(&mut self, name: impl Into<String>, value: impl Into<String>) {
        let name = name.into();
        let value = value.into();
        if let Some((_, existing)) = self.attrs.iter_mut().find(|(k, _)| k == &name) {
            *existing = value;
        } else {
            self.attrs.push((name, value));
        }
    }

    fn remove_attr(&mut self, name: &str) {
        self.attrs.retain(|(k, _)| k != name);
    }

    fn text_content(&self) -> String {
        let mut out = String::new();
        for ch in &self.children {
            match ch {
                XmlNodeMut::Text(t) | XmlNodeMut::CData(t) => out.push_str(t),
                XmlNodeMut::Element(el) => out.push_str(&el.text_content()),
                _ => {}
            }
        }
        out
    }

    fn set_text(&mut self, text: impl Into<String>) {
        self.children.clear();
        let s = text.into();
        if !s.is_empty() {
            self.children.push(XmlNodeMut::Text(s));
        }
    }

    fn child_el_mut(&mut self, local: &str) -> Option<&mut XmlEl> {
        self.children.iter_mut().find_map(|n| match n {
            XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case(local) => Some(el),
            _ => None,
        })
    }

    fn child_el(&self, local: &str) -> Option<&XmlEl> {
        self.children.iter().find_map(|n| match n {
            XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case(local) => Some(el),
            _ => None,
        })
    }

    fn find_declared_prefix(&self, ns_uri: &str) -> Option<String> {
        for (k, v) in &self.attrs {
            if let Some(prefix) = k.strip_prefix("xmlns:")
                && v == ns_uri
            {
                return Some(prefix.to_owned());
            }
        }
        None
    }

    fn collect_ids(&self, out: &mut HashSet<String>) {
        if let Some(id) = self.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
            out.insert(id.to_owned());
        }
        for ch in &self.children {
            if let XmlNodeMut::Element(el) = ch {
                el.collect_ids(out);
            }
        }
    }

    fn write_xml(&self, out: &mut String, indent: usize) {
        out.push('<');
        out.push_str(&self.tag);
        for (k, v) in &self.attrs {
            out.push(' ');
            out.push_str(k);
            out.push_str("=\"");
            append_xml_escaped(out, v);
            out.push('"');
        }
        if self.children.is_empty() {
            out.push_str("/>");
            return;
        }
        out.push('>');
        let has_element_child = self
            .children
            .iter()
            .any(|n| matches!(n, XmlNodeMut::Element(_)));
        if has_element_child {
            for ch in &self.children {
                match ch {
                    XmlNodeMut::Text(t) if t.trim().is_empty() => {}
                    XmlNodeMut::Element(el) => {
                        out.push('\n');
                        for _ in 0..(indent + 2) {
                            out.push(' ');
                        }
                        el.write_xml(out, indent + 2);
                    }
                    XmlNodeMut::Text(t) => append_xml_escaped(out, t),
                    XmlNodeMut::CData(c) => {
                        out.push_str("<![CDATA[");
                        out.push_str(c);
                        out.push_str("]]>");
                    }
                    XmlNodeMut::Comment(c) => {
                        out.push('\n');
                        for _ in 0..(indent + 2) {
                            out.push(' ');
                        }
                        out.push_str("<!--");
                        out.push_str(c);
                        out.push_str("-->");
                    }
                    XmlNodeMut::Pi(p) => {
                        out.push_str("<?");
                        out.push_str(p);
                        out.push_str("?>");
                    }
                }
            }
            out.push('\n');
            for _ in 0..indent {
                out.push(' ');
            }
        } else {
            for ch in &self.children {
                match ch {
                    XmlNodeMut::Text(t) => append_xml_escaped(out, t),
                    XmlNodeMut::CData(c) => {
                        out.push_str("<![CDATA[");
                        out.push_str(c);
                        out.push_str("]]>");
                    }
                    XmlNodeMut::Comment(c) => {
                        out.push_str("<!--");
                        out.push_str(c);
                        out.push_str("-->");
                    }
                    XmlNodeMut::Pi(p) => {
                        out.push_str("<?");
                        out.push_str(p);
                        out.push_str("?>");
                    }
                    XmlNodeMut::Element(el) => el.write_xml(out, indent + 2),
                }
            }
        }
        out.push_str("</");
        out.push_str(&self.tag);
        out.push('>');
    }
}

fn parse_xml_document(xml: &str) -> Result<XmlEl, AperireError> {
    let cleaned = xml.strip_prefix('\u{FEFF}').unwrap_or(xml);
    let mut reader = Reader::from_str(cleaned);
    reader.config_mut().check_end_names = false;
    reader.config_mut().trim_text(false);

    let mut stack: Vec<XmlEl> = Vec::new();
    let mut root: Option<XmlEl> = None;

    loop {
        match reader.read_event() {
            Ok(Event::Start(e)) => {
                let el = xml_el_from_bytes_start(&e)?;
                stack.push(el);
            }
            Ok(Event::Empty(e)) => {
                let el = xml_el_from_bytes_start(&e)?;
                if let Some(parent) = stack.last_mut() {
                    parent.children.push(XmlNodeMut::Element(el));
                } else if root.is_none() {
                    root = Some(el);
                }
            }
            Ok(Event::End(_)) => {
                if let Some(finished) = stack.pop() {
                    if let Some(parent) = stack.last_mut() {
                        parent.children.push(XmlNodeMut::Element(finished));
                    } else {
                        root = Some(finished);
                    }
                }
            }
            Ok(Event::Text(e)) => {
                if let Some(parent) = stack.last_mut() {
                    let unescaped = e
                        .unescape()
                        .map(|c| c.into_owned())
                        .unwrap_or_else(|_| String::from_utf8_lossy(e.as_ref()).into_owned());
                    parent.children.push(XmlNodeMut::Text(unescaped));
                }
            }
            Ok(Event::CData(e)) => {
                if let Some(parent) = stack.last_mut() {
                    let text = String::from_utf8_lossy(e.as_ref()).into_owned();
                    parent.children.push(XmlNodeMut::CData(text));
                }
            }
            Ok(Event::Comment(e)) => {
                if let Some(parent) = stack.last_mut() {
                    let text = String::from_utf8_lossy(e.as_ref()).into_owned();
                    parent.children.push(XmlNodeMut::Comment(text));
                }
            }
            Ok(Event::PI(e)) => {
                if let Some(parent) = stack.last_mut() {
                    let text = String::from_utf8_lossy(e.as_ref()).into_owned();
                    parent.children.push(XmlNodeMut::Pi(text));
                }
            }
            Ok(Event::Eof) => break,
            Ok(_) => {}
            Err(e) => {
                return Err(AperireError::CorruptedContent(format!(
                    "XML parse error: {e}"
                )));
            }
        }
    }

    while let Some(finished) = stack.pop() {
        if let Some(parent) = stack.last_mut() {
            parent.children.push(XmlNodeMut::Element(finished));
        } else {
            root = Some(finished);
        }
    }

    root.ok_or_else(|| {
        AperireError::CorruptedContent("XML document has no root element".to_owned())
    })
}

fn xml_el_from_bytes_start(e: &quick_xml::events::BytesStart<'_>) -> Result<XmlEl, AperireError> {
    let tag = String::from_utf8_lossy(e.name().as_ref()).into_owned();
    let mut attrs = Vec::new();
    for attr in e.attributes().flatten() {
        let key = String::from_utf8_lossy(attr.key.as_ref()).into_owned();
        let val = attr
            .unescape_value()
            .map(|c| c.into_owned())
            .unwrap_or_else(|_| String::from_utf8_lossy(attr.value.as_ref()).into_owned());
        attrs.push((key, val));
    }
    Ok(XmlEl {
        tag,
        attrs,
        children: Vec::new(),
    })
}

fn append_xml_escaped(out: &mut String, text: &str) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&apos;"),
            _ => out.push(ch),
        }
    }
}

fn xml_escaped(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    append_xml_escaped(&mut out, text);
    out
}

fn format_series_position(position: f32) -> String {
    let int_val = position as i64;
    if (position - int_val as f32).abs() == 0.0 {
        int_val.to_string()
    } else {
        position.to_string()
    }
}

fn normalize_isbn(raw: Option<&str>) -> Option<String> {
    let text = raw?.trim();
    if text.is_empty() {
        return None;
    }
    let without_prefix = ISBN_PREFIX_RE.replace(text, "");
    let compact: String = without_prefix
        .chars()
        .filter(|c| !c.is_whitespace() && *c != '-')
        .map(|c| c.to_ascii_uppercase())
        .collect();
    if compact.len() == 13 && compact.bytes().all(|b| b.is_ascii_digit()) {
        return Some(compact);
    }
    if compact.len() == 10
        && compact.as_bytes()[..9].iter().all(|b| b.is_ascii_digit())
        && (compact.as_bytes()[9].is_ascii_digit() || compact.as_bytes()[9] == b'X')
    {
        return Some(compact);
    }
    let cleaned = text.trim();
    (!cleaned.is_empty()).then(|| cleaned.to_owned())
}

fn normalize_name_list(raw: &[String]) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        let trimmed = item.trim();
        if trimmed.is_empty() {
            continue;
        }
        if seen.insert(trimmed.to_lowercase()) {
            out.push(trimmed.to_owned());
        }
    }
    out
}

fn split_source_urls(raw: Option<&str>) -> Vec<String> {
    let Some(text) = raw else {
        return Vec::new();
    };
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for line in text.lines() {
        let trimmed = line.trim();
        if !trimmed.is_empty() && seen.insert(trimmed.to_owned()) {
            out.push(trimmed.to_owned());
        }
    }
    out
}

// ---------------------------------------------------------------------------
// 1. EPUB Surgical OPF Patcher & Repackager
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum DomCreatorRole {
    Author,
    Illustrator,
    Translator,
    OtherNonAuthor,
}

impl DomCreatorRole {
    fn is_managed(self) -> bool {
        matches!(self, Self::Author | Self::Illustrator | Self::Translator)
    }
}

struct OpfPatchCtx {
    dc_prefix: String,
    opf_prefix: Option<String>,
    is_epub3: bool,
    used_ids: HashSet<String>,
}

impl OpfPatchCtx {
    fn allocate_id(&mut self, base: &str) -> String {
        if self.used_ids.insert(base.to_owned()) {
            return base.to_owned();
        }
        let mut suffix = 2u32;
        loop {
            let candidate = format!("{base}-{suffix}");
            if self.used_ids.insert(candidate.clone()) {
                return candidate;
            }
            suffix += 1;
        }
    }

    fn make_dc_el(&self, local: &str, text: &str) -> XmlEl {
        let tag = if self.dc_prefix.is_empty() {
            local.to_owned()
        } else {
            format!("{}:{local}", self.dc_prefix)
        };
        let mut el = XmlEl::new(tag);
        el.set_text(text);
        el
    }

    fn make_property_meta(&self, property: &str, text: &str) -> XmlEl {
        let mut el = XmlEl::new("meta");
        el.set_attr("property", property);
        el.set_text(text);
        el
    }

    fn make_refining_meta(
        &self,
        target_id: &str,
        property: &str,
        text: &str,
        scheme: Option<&str>,
    ) -> XmlEl {
        let mut el = XmlEl::new("meta");
        el.set_attr("refines", format!("#{target_id}"));
        el.set_attr("property", property);
        if let Some(s) = scheme {
            el.set_attr("scheme", s);
        }
        el.set_text(text);
        el
    }

    fn make_legacy_meta(&self, name: &str, content: &str) -> XmlEl {
        let mut el = XmlEl::new("meta");
        el.set_attr("name", name);
        el.set_attr("content", content);
        el
    }

    fn set_opf_attr(&self, el: &mut XmlEl, local: &str, value: &str) {
        let prefix = self.opf_prefix.as_deref().unwrap_or("opf");
        el.set_attr(format!("{prefix}:{local}"), value);
    }
}

pub fn patch_epub_opf_xml(
    raw_opf_xml: &str,
    req: &EpubInjectRequest,
    cover_manifest_href: Option<&str>,
) -> Result<String, AperireError> {
    let mut package_el = parse_xml_document(raw_opf_xml)?;
    let is_epub3 = package_el
        .attr("version")
        .map(str::trim)
        .is_some_and(|v| v.starts_with('3'));
    let unique_id_ref = package_el
        .attr("unique-identifier")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);

    let mut used_ids = HashSet::new();
    package_el.collect_ids(&mut used_ids);

    let pkg_dc = package_el.find_declared_prefix(DC_NS);
    let pkg_opf = package_el.find_declared_prefix(OPF_NS);

    let metadata_el = package_el.child_el_mut("metadata").ok_or_else(|| {
        AperireError::CorruptedContent("OPF XML missing <metadata> element".to_owned())
    })?;

    let dc_prefix = if let Some(p) = metadata_el.find_declared_prefix(DC_NS).or(pkg_dc) {
        p
    } else {
        metadata_el.set_attr("xmlns:dc", DC_NS);
        "dc".to_owned()
    };
    let opf_prefix = if !is_epub3 {
        if let Some(p) = metadata_el.find_declared_prefix(OPF_NS).or(pkg_opf) {
            Some(p)
        } else {
            metadata_el.set_attr("xmlns:opf", OPF_NS);
            Some("opf".to_owned())
        }
    } else {
        metadata_el.find_declared_prefix(OPF_NS).or(pkg_opf)
    };

    let mut ctx = OpfPatchCtx {
        dc_prefix,
        opf_prefix,
        is_epub3,
        used_ids,
    };

    let dirty: HashSet<&str> = req.dirty_fields.iter().map(String::as_str).collect();
    let meta = &req.metadata;

    if dirty
        .iter()
        .any(|f| matches!(*f, "title" | "subtitle" | "originalTitle" | "titleSort"))
    {
        patch_opf_title_group(metadata_el, &mut ctx, meta);
    }
    if dirty.iter().any(|f| {
        matches!(
            *f,
            "author" | "illustrator" | "translator" | "extraCreators" | "authorSort"
        )
    }) {
        patch_opf_creator_group(metadata_el, &mut ctx, meta);
    }
    if dirty.contains("series") || dirty.contains("seriesPosition") {
        patch_opf_series_group(metadata_el, &mut ctx, meta);
    }

    if dirty.contains("description") {
        patch_single_dc_text(
            metadata_el,
            &ctx,
            "description",
            meta.description.as_deref(),
        );
    }
    if dirty.contains("publisher") {
        remove_metas_where(metadata_el, |el| {
            el.attr("property")
                .is_some_and(|p| p.eq_ignore_ascii_case("dcterms:publisher"))
                || el
                    .attr("name")
                    .is_some_and(|n| n.eq_ignore_ascii_case("publisher"))
        });
        patch_single_dc_text(metadata_el, &ctx, "publisher", meta.publisher.as_deref());
    }
    if dirty.contains("publishDate") {
        patch_opf_publish_date(metadata_el, &ctx, meta.publish_date.as_deref());
    }
    if dirty.contains("isbn") {
        patch_opf_isbn(
            metadata_el,
            &mut ctx,
            meta.isbn.as_deref(),
            unique_id_ref.as_deref(),
        );
    }
    if dirty.contains("language")
        && let Some(lang) = meta
            .language
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
    {
        patch_opf_language(metadata_el, &ctx, lang);
    }
    if dirty.contains("subjects") {
        patch_opf_subjects(metadata_el, &ctx, &meta.subject_list);
    }
    if dirty.contains("rights") {
        patch_single_dc_text(metadata_el, &ctx, "rights", meta.rights.as_deref());
    }
    if dirty.contains("publicationType") {
        patch_single_dc_text(metadata_el, &ctx, "type", meta.publication_type.as_deref());
    }
    if dirty.contains("extent") {
        patch_single_dc_text(metadata_el, &ctx, "extent", meta.extent.as_deref());
    }
    if dirty.contains("sourceUrl") {
        patch_opf_source_url(metadata_el, &ctx, meta.source_url.as_deref());
    }

    let mut pending_cover_id: Option<String> = None;
    if cover_manifest_href.is_some() {
        let cover_id = ctx.allocate_id(INJECTED_COVER_ITEM_ID);
        remove_metas_where(metadata_el, |el| {
            el.attr("name")
                .is_some_and(|n| n.eq_ignore_ascii_case("cover"))
        });
        metadata_el.children.push(XmlNodeMut::Element(
            ctx.make_legacy_meta("cover", &cover_id),
        ));
        pending_cover_id = Some(cover_id);
    }

    if ctx.is_epub3 && !req.modified_iso_utc.trim().is_empty() {
        upsert_dcterms_modified(metadata_el, &ctx, req.modified_iso_utc.trim());
    }

    if let (Some(cover_href), Some(cover_id)) = (cover_manifest_href, pending_cover_id)
        && let Some(manifest_el) = package_el.child_el_mut("manifest")
    {
        manifest_el.children.retain_mut(|node| match node {
            XmlNodeMut::Element(item) if item.local_name().eq_ignore_ascii_case("item") => {
                if item
                    .attr("href")
                    .is_some_and(|h| h.eq_ignore_ascii_case(cover_href))
                {
                    false
                } else {
                    strip_cover_image_property(item);
                    true
                }
            }
            _ => true,
        });
        let mut cover_item = XmlEl::new("item");
        cover_item.set_attr("id", cover_id);
        cover_item.set_attr("href", cover_href);
        cover_item.set_attr("media-type", "image/jpeg");
        if ctx.is_epub3 {
            cover_item.set_attr("properties", "cover-image");
        }
        manifest_el.children.push(XmlNodeMut::Element(cover_item));
    }

    let mut out = String::from("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    package_el.write_xml(&mut out, 0);
    out.push('\n');
    Ok(out)
}

pub fn inject_epub_metadata_file(
    source_path: &Path,
    output_path: &Path,
    req: &EpubInjectRequest,
    cover_jpeg_bytes: Option<&[u8]>,
) -> Result<(), AperireError> {
    let active_annotations = req.annotations.as_ref().filter(|a| !a.is_empty());
    if req.dirty_fields.is_empty() && cover_jpeg_bytes.is_none() && active_annotations.is_none() {
        if let Some(parent) = output_path.parent() {
            fs::create_dir_all(parent).map_err(|e| AperireError::Io(e.to_string()))?;
        }
        fs::copy(source_path, output_path).map_err(|e| AperireError::Io(e.to_string()))?;
        return Ok(());
    }

    let file = File::open(source_path).map_err(|e| AperireError::Io(e.to_string()))?;
    let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
    let zip = ZipArchive::open(source)?;
    let opf_entry_name = zip.locate_epub_opf_entry_name().ok_or_else(|| {
        AperireError::CorruptedContent("EPUB package document (.opf) not found".to_owned())
    })?;
    let opf_entry = zip.find_entry(&opf_entry_name).ok_or_else(|| {
        AperireError::EntryNotFound(format!("OPF entry missing: {opf_entry_name}"))
    })?;
    let opf_raw = zip.read_entry_bytes(opf_entry, 64 * 1024 * 1024)?;
    let raw_opf_xml = String::from_utf8_lossy(&opf_raw);

    let opf_dir = opf_entry_name
        .rfind('/')
        .map_or("", |idx| &opf_entry_name[..=idx]);
    let cover_href = cover_jpeg_bytes.map(|_| INJECTED_COVER_FILENAME);
    let mut patched_opf = if !req.dirty_fields.is_empty() || cover_href.is_some() {
        patch_epub_opf_xml(&raw_opf_xml, req, cover_href)?
    } else {
        raw_opf_xml.into_owned()
    };

    let mut replacements: Vec<ZipEntryPatch> = Vec::new();
    let mut additions: Vec<ZipEntryPatch> = Vec::new();
    if let Some(cover_bytes) = cover_jpeg_bytes {
        additions.push(ZipEntryPatch {
            name: format!("{opf_dir}{INJECTED_COVER_FILENAME}"),
            data: cover_bytes.to_vec(),
            stored: false,
        });
    }

    if let Some(annotations) = active_annotations {
        let spine_entries = collect_opf_spine_entry_paths(&patched_opf, opf_dir);
        let mut footnotes_by_entry: HashMap<String, Vec<&ExportFootnoteItem>> = HashMap::new();
        let mut notes_by_entry: HashMap<String, Vec<&ExportBookNoteItem>> = HashMap::new();
        let mut book_level_notes: Vec<&ExportBookNoteItem> = Vec::new();

        for fn_item in &annotations.footnotes {
            if let Some(entry_path) = resolve_annotation_zip_entry(
                &zip,
                fn_item.resource_path.as_deref(),
                Some(fn_item.chapter_index),
                &spine_entries,
            ) {
                footnotes_by_entry
                    .entry(entry_path)
                    .or_default()
                    .push(fn_item);
            }
        }
        for note in &annotations.notes {
            if note.chapter_index.is_none() {
                book_level_notes.push(note);
            } else if let Some(entry_path) = resolve_annotation_zip_entry(
                &zip,
                note.resource_path.as_deref(),
                note.chapter_index,
                &spine_entries,
            ) {
                notes_by_entry.entry(entry_path).or_default().push(note);
            }
        }

        let touched_entries: HashSet<String> = footnotes_by_entry
            .keys()
            .chain(notes_by_entry.keys())
            .cloned()
            .collect();
        for entry_name in touched_entries {
            let Some(entry) = zip.find_entry(&entry_name) else {
                continue;
            };
            let raw_bytes = zip.read_entry_bytes(entry, 32 * 1024 * 1024)?;
            let raw_xhtml = String::from_utf8_lossy(&raw_bytes);
            let fns = footnotes_by_entry
                .get(&entry_name)
                .map(Vec::as_slice)
                .unwrap_or(&[]);
            let nts = notes_by_entry
                .get(&entry_name)
                .map(Vec::as_slice)
                .unwrap_or(&[]);
            if let Ok(patched_xhtml) =
                patch_chapter_xhtml_with_annotations(&raw_xhtml, fns, nts, annotations)
            {
                replacements.push(ZipEntryPatch {
                    name: entry_name,
                    data: patched_xhtml.into_bytes(),
                    stored: false,
                });
            }
        }

        if !book_level_notes.is_empty() {
            let appendix_href = "aperire-reading-notes.xhtml";
            let appendix_entry = format!("{opf_dir}{appendix_href}");
            let lang = req.metadata.language.as_deref().unwrap_or("und");
            let appendix_xhtml = build_book_notes_appendix_xhtml(
                annotations.effective_book_notes_heading(),
                &book_level_notes,
                lang,
            );
            patched_opf = register_appendix_in_opf(&patched_opf, appendix_href)?;
            if zip.find_entry(&appendix_entry).is_some() {
                replacements.push(ZipEntryPatch {
                    name: appendix_entry,
                    data: appendix_xhtml.into_bytes(),
                    stored: false,
                });
            } else {
                additions.push(ZipEntryPatch {
                    name: appendix_entry,
                    data: appendix_xhtml.into_bytes(),
                    stored: false,
                });
            }
        }
    }

    replacements.push(ZipEntryPatch {
        name: opf_entry_name,
        data: patched_opf.into_bytes(),
        stored: false,
    });

    repackage_zip_file(
        source_path,
        output_path,
        Some(&ZipEntryPatch {
            name: EPUB_MIMETYPE_ENTRY.to_owned(),
            data: EPUB_MIMETYPE_VALUE.as_bytes().to_vec(),
            stored: true,
        }),
        &[EPUB_SIGNATURES_PATH.to_owned()],
        &replacements,
        &additions,
    )
}

fn remove_children_by_local(parent: &mut XmlEl, local: &str) -> HashSet<String> {
    let mut removed_ids = HashSet::new();
    parent.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case(local) => {
            if let Some(id) = el.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
                removed_ids.insert(id.to_owned());
            }
            false
        }
        _ => true,
    });
    removed_ids
}

fn remove_refining_metas(metadata_el: &mut XmlEl, target_ids: &HashSet<String>) {
    if target_ids.is_empty() {
        return;
    }
    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("meta") => {
            let refines = el
                .attr("refines")
                .map(|s| s.trim().trim_start_matches('#'))
                .unwrap_or("");
            !target_ids.contains(refines)
        }
        _ => true,
    });
}

fn remove_metas_where<F>(metadata_el: &mut XmlEl, predicate: F)
where
    F: Fn(&XmlEl) -> bool,
{
    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("meta") => !predicate(el),
        _ => true,
    });
}

fn build_refining_property_map(metadata_el: &XmlEl) -> HashMap<String, HashMap<String, String>> {
    let mut map: HashMap<String, HashMap<String, String>> = HashMap::new();
    for node in &metadata_el.children {
        if let XmlNodeMut::Element(el) = node
            && el.local_name().eq_ignore_ascii_case("meta")
        {
            let refines = el
                .attr("refines")
                .map(|s| s.trim().trim_start_matches('#'))
                .unwrap_or("");
            let prop = el
                .attr("property")
                .map(|s| s.trim().to_ascii_lowercase())
                .unwrap_or_default();
            if !refines.is_empty() && !prop.is_empty() {
                map.entry(refines.to_owned())
                    .or_default()
                    .insert(prop, el.text_content().trim().to_owned());
            }
        }
    }
    map
}

fn build_refining_role_map(metadata_el: &XmlEl) -> HashMap<String, String> {
    let mut roles = HashMap::new();
    for node in &metadata_el.children {
        if let XmlNodeMut::Element(el) = node
            && el.local_name().eq_ignore_ascii_case("meta")
        {
            let refines = el
                .attr("refines")
                .map(|s| s.trim().trim_start_matches('#'))
                .unwrap_or("");
            let prop = el.attr("property").map(str::trim).unwrap_or("");
            if !refines.is_empty() && prop.eq_ignore_ascii_case("role") {
                roles.insert(refines.to_owned(), el.text_content().trim().to_owned());
            }
        }
    }
    roles
}

fn resolve_dom_creator_role(
    el: &XmlEl,
    default_role: DomCreatorRole,
    refining_map: &HashMap<String, String>,
) -> DomCreatorRole {
    let id = el.attr("id").map(str::trim).unwrap_or("");
    let refined = (!id.is_empty()).then(|| refining_map.get(id)).flatten();
    let attr_role = el.attr_local("role").filter(|s| !s.trim().is_empty());
    let Some(raw) = refined.map(String::as_str).or(attr_role) else {
        return default_role;
    };
    match raw.trim().to_lowercase().as_str() {
        "aut" | "author" | "writer" | "wri" | "原作" | "著" | "作者" | "文" => {
            DomCreatorRole::Author
        }
        "ill" | "illustrator" | "art" | "artist" | "cov" | "绘" | "画" | "插画" | "イラスト" => {
            DomCreatorRole::Illustrator
        }
        "trl" | "translator" | "译" | "译者" | "翻译" | "訳" => DomCreatorRole::Translator,
        _ => DomCreatorRole::OtherNonAuthor,
    }
}

fn patch_opf_title_group(
    metadata_el: &mut XmlEl,
    ctx: &mut OpfPatchCtx,
    meta: &ExportBookMetadata,
) {
    let removed_ids = remove_children_by_local(metadata_el, "title");
    remove_refining_metas(metadata_el, &removed_ids);
    remove_metas_where(metadata_el, |el| {
        let name = el
            .attr("name")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        let prop = el
            .attr("property")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        TITLE_META_NAMES.contains(&name.as_str()) || TITLE_META_PROPS.contains(&prop.as_str())
    });

    let main_title = meta.title.trim();
    let subtitle = meta
        .subtitle
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty());
    let original_title = meta
        .original_title
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty());
    let title_sort = meta
        .title_sort
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty());

    if ctx.is_epub3 {
        let main_id = ctx.allocate_id("aperire-title-main");
        let mut el = ctx.make_dc_el("title", main_title);
        el.set_attr("id", &main_id);
        metadata_el.children.push(XmlNodeMut::Element(el));
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_refining_meta(
                &main_id,
                "title-type",
                "main",
                None,
            )));
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_refining_meta(
                &main_id,
                "display-seq",
                "1",
                None,
            )));
        if let Some(ts) = title_sort {
            metadata_el.children.push(XmlNodeMut::Element(
                ctx.make_refining_meta(&main_id, "file-as", ts, None),
            ));
            metadata_el.children.push(XmlNodeMut::Element(
                ctx.make_legacy_meta("calibre:title_sort", ts),
            ));
        }
        let mut seq = 2u32;
        if let Some(sub) = subtitle {
            let sub_id = ctx.allocate_id("aperire-title-sub");
            let mut el = ctx.make_dc_el("title", sub);
            el.set_attr("id", &sub_id);
            metadata_el.children.push(XmlNodeMut::Element(el));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &sub_id,
                    "title-type",
                    "subtitle",
                    None,
                )));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &sub_id,
                    "display-seq",
                    &seq.to_string(),
                    None,
                )));
            seq += 1;
        }
        if let Some(orig) = original_title {
            let alt_id = ctx.allocate_id("aperire-title-alt");
            let mut el = ctx.make_dc_el("title", orig);
            el.set_attr("id", &alt_id);
            metadata_el.children.push(XmlNodeMut::Element(el));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &alt_id,
                    "title-type",
                    "alternative",
                    None,
                )));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &alt_id,
                    "display-seq",
                    &seq.to_string(),
                    None,
                )));
        }
    } else {
        let mut main_el = ctx.make_dc_el("title", main_title);
        if let Some(ts) = title_sort {
            ctx.set_opf_attr(&mut main_el, "file-as", ts);
        }
        metadata_el.children.push(XmlNodeMut::Element(main_el));
        if let Some(ts) = title_sort {
            metadata_el.children.push(XmlNodeMut::Element(
                ctx.make_legacy_meta("calibre:title_sort", ts),
            ));
        }
        if let Some(sub) = subtitle {
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_legacy_meta("subtitle", sub)));
        }
        if let Some(orig) = original_title {
            metadata_el.children.push(XmlNodeMut::Element(
                ctx.make_legacy_meta("calibre:original_title", orig),
            ));
        }
    }
}

fn patch_opf_creator_group(
    metadata_el: &mut XmlEl,
    ctx: &mut OpfPatchCtx,
    meta: &ExportBookMetadata,
) {
    let refining_map = build_refining_role_map(metadata_el);
    let mut removed_ids = HashSet::new();

    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("creator") => {
            let role = resolve_dom_creator_role(el, DomCreatorRole::Author, &refining_map);
            if role.is_managed() {
                if let Some(id) = el.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
                    removed_ids.insert(id.to_owned());
                }
                false
            } else {
                true
            }
        }
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("contributor") => {
            let id = el.attr("id").map(str::trim).unwrap_or("");
            let role = resolve_dom_creator_role(el, DomCreatorRole::OtherNonAuthor, &refining_map);
            if role.is_managed() || id.starts_with("aperire-extra-") {
                if !id.is_empty() {
                    removed_ids.insert(id.to_owned());
                }
                false
            } else {
                true
            }
        }
        _ => true,
    });
    remove_refining_metas(metadata_el, &removed_ids);
    remove_metas_where(metadata_el, |el| {
        let name = el
            .attr("name")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        let prop = el
            .attr("property")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        CREATOR_META_NAMES.contains(&name.as_str()) || prop == "dcterms:creator"
    });

    let author_sort = meta
        .author_sort
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty());
    let mut seq = 1u32;

    let mut emit_creators = |names: &[String], marc_role: &str, file_as: Option<&str>| {
        for (idx, name) in names.iter().enumerate() {
            let mut el = ctx.make_dc_el("creator", name);
            let effective_file_as = (idx == 0).then_some(file_as).flatten();
            if ctx.is_epub3 {
                let id = ctx.allocate_id(&format!("aperire-{marc_role}-{}", idx + 1));
                el.set_attr("id", &id);
                metadata_el.children.push(XmlNodeMut::Element(el));
                metadata_el
                    .children
                    .push(XmlNodeMut::Element(ctx.make_refining_meta(
                        &id,
                        "role",
                        marc_role,
                        Some("marc:relators"),
                    )));
                metadata_el
                    .children
                    .push(XmlNodeMut::Element(ctx.make_refining_meta(
                        &id,
                        "display-seq",
                        &seq.to_string(),
                        None,
                    )));
                seq += 1;
                if let Some(fa) = effective_file_as {
                    metadata_el.children.push(XmlNodeMut::Element(
                        ctx.make_refining_meta(&id, "file-as", fa, None),
                    ));
                }
            } else {
                ctx.set_opf_attr(&mut el, "role", marc_role);
                if let Some(fa) = effective_file_as {
                    ctx.set_opf_attr(&mut el, "file-as", fa);
                }
                metadata_el.children.push(XmlNodeMut::Element(el));
            }
        }
    };

    emit_creators(&meta.authors, "aut", author_sort);
    emit_creators(&meta.illustrators, "ill", None);
    emit_creators(&meta.translators, "trl", None);

    for (idx, extra) in meta.extra_creators.iter().enumerate() {
        let name = extra.name.trim();
        if name.is_empty() {
            continue;
        }
        let mut el = ctx.make_dc_el("contributor", name);
        let marc_role = extra.marc_relator.trim();
        if ctx.is_epub3 {
            let id = ctx.allocate_id(&format!("aperire-extra-{marc_role}-{}", idx + 1));
            el.set_attr("id", &id);
            metadata_el.children.push(XmlNodeMut::Element(el));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &id,
                    "role",
                    marc_role,
                    Some("marc:relators"),
                )));
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &id,
                    "display-seq",
                    &seq.to_string(),
                    None,
                )));
            seq += 1;
        } else {
            ctx.set_opf_attr(&mut el, "role", marc_role);
            metadata_el.children.push(XmlNodeMut::Element(el));
        }
    }

    if let Some(asort) = author_sort {
        metadata_el.children.push(XmlNodeMut::Element(
            ctx.make_legacy_meta("calibre:author_sort", asort),
        ));
    }
}

fn patch_opf_series_group(
    metadata_el: &mut XmlEl,
    ctx: &mut OpfPatchCtx,
    meta: &ExportBookMetadata,
) {
    let refining_map = build_refining_property_map(metadata_el);
    let mut removed_ids = HashSet::new();

    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("meta") => {
            let prop = el
                .attr("property")
                .map(|s| s.trim().to_ascii_lowercase())
                .unwrap_or_default();
            let name = el
                .attr("name")
                .map(|s| s.trim().to_ascii_lowercase())
                .unwrap_or_default();
            if prop == "belongs-to-collection" {
                let id = el.attr("id").map(str::trim).unwrap_or("");
                let ctype = (!id.is_empty())
                    .then(|| {
                        refining_map
                            .get(id)
                            .and_then(|m| m.get("collection-type"))
                            .map(|s| s.to_ascii_lowercase())
                    })
                    .flatten();
                if ctype.is_none() || ctype.as_deref() == Some("series") {
                    if !id.is_empty() {
                        removed_ids.insert(id.to_owned());
                    }
                    return false;
                }
            } else if SERIES_META_NAMES.contains(&name.as_str())
                || SERIES_META_NAMES.contains(&prop.as_str())
            {
                return false;
            }
            true
        }
        _ => true,
    });
    remove_refining_metas(metadata_el, &removed_ids);

    let Some(series) = meta
        .series
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    else {
        return;
    };
    let pos_text = meta.series_position.map(format_series_position);

    if ctx.is_epub3 {
        let collection_id = ctx.allocate_id("aperire-series");
        let mut el = ctx.make_property_meta("belongs-to-collection", series);
        el.set_attr("id", &collection_id);
        metadata_el.children.push(XmlNodeMut::Element(el));
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_refining_meta(
                &collection_id,
                "collection-type",
                "series",
                None,
            )));
        if let Some(pos) = pos_text.as_deref() {
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_refining_meta(
                    &collection_id,
                    "group-position",
                    pos,
                    None,
                )));
        }
    }
    metadata_el.children.push(XmlNodeMut::Element(
        ctx.make_legacy_meta("calibre:series", series),
    ));
    if let Some(pos) = pos_text.as_deref() {
        metadata_el.children.push(XmlNodeMut::Element(
            ctx.make_legacy_meta("calibre:series_index", pos),
        ));
    }
}

fn patch_single_dc_text(
    metadata_el: &mut XmlEl,
    ctx: &OpfPatchCtx,
    local: &str,
    value: Option<&str>,
) {
    let removed_ids = remove_children_by_local(metadata_el, local);
    remove_refining_metas(metadata_el, &removed_ids);
    if let Some(v) = value.map(str::trim).filter(|s| !s.is_empty()) {
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_dc_el(local, v)));
    }
}

fn patch_opf_publish_date(metadata_el: &mut XmlEl, ctx: &OpfPatchCtx, publish_date: Option<&str>) {
    let mut removed_ids = HashSet::new();
    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("date") => {
            let ev = el
                .attr_local("event")
                .map(|s| s.trim().to_ascii_lowercase())
                .unwrap_or_default();
            if ev.is_empty() || ev == "publication" || ev == "original-publication" {
                if let Some(id) = el.attr("id").map(str::trim).filter(|s| !s.is_empty()) {
                    removed_ids.insert(id.to_owned());
                }
                false
            } else {
                true
            }
        }
        _ => true,
    });
    remove_refining_metas(metadata_el, &removed_ids);
    remove_metas_where(metadata_el, |el| {
        let prop = el
            .attr("property")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        prop == "dcterms:issued" || prop == "dcterms:date"
    });

    let Some(cleaned) = publish_date.map(str::trim).filter(|s| !s.is_empty()) else {
        return;
    };
    let mut el = ctx.make_dc_el("date", cleaned);
    if !ctx.is_epub3 {
        ctx.set_opf_attr(&mut el, "event", "publication");
    }
    metadata_el.children.push(XmlNodeMut::Element(el));
}

fn patch_opf_isbn(
    metadata_el: &mut XmlEl,
    ctx: &mut OpfPatchCtx,
    isbn: Option<&str>,
    unique_id_ref: Option<&str>,
) {
    let mut removed_ids = HashSet::new();
    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("identifier") => {
            let id = el.attr("id").map(str::trim).unwrap_or("");
            let is_primary = unique_id_ref.is_some_and(|u| u.eq_ignore_ascii_case(id));
            let is_isbn = !is_primary
                && (id.eq_ignore_ascii_case("isbn")
                    || el
                        .attr_local("scheme")
                        .is_some_and(|s| s.eq_ignore_ascii_case("isbn"))
                    || el.text_content().to_ascii_lowercase().contains("isbn"));
            if is_isbn {
                if !id.is_empty() {
                    removed_ids.insert(id.to_owned());
                }
                false
            } else {
                true
            }
        }
        _ => true,
    });
    remove_refining_metas(metadata_el, &removed_ids);
    remove_metas_where(metadata_el, |el| {
        let name = el
            .attr("name")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        let prop = el
            .attr("property")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        name == "isbn" || prop == "bibo:isbn" || prop == "isbn"
    });

    let Some(cleaned) = normalize_isbn(isbn) else {
        return;
    };
    let new_id = ctx.allocate_id("aperire-isbn");
    let mut id_el = ctx.make_dc_el("identifier", &format!("urn:isbn:{cleaned}"));
    id_el.set_attr("id", &new_id);
    if ctx.is_epub3 {
        metadata_el.children.push(XmlNodeMut::Element(id_el));
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_refining_meta(
                &new_id,
                "identifier-type",
                "15",
                Some("onix:codelist5"),
            )));
    } else {
        ctx.set_opf_attr(&mut id_el, "scheme", "ISBN");
        metadata_el.children.push(XmlNodeMut::Element(id_el));
    }
}

fn patch_opf_language(metadata_el: &mut XmlEl, ctx: &OpfPatchCtx, language: &str) {
    for node in &mut metadata_el.children {
        if let XmlNodeMut::Element(el) = node
            && el.local_name().eq_ignore_ascii_case("language")
        {
            el.set_text(language);
            return;
        }
    }
    metadata_el
        .children
        .push(XmlNodeMut::Element(ctx.make_dc_el("language", language)));
}

fn patch_opf_subjects(metadata_el: &mut XmlEl, ctx: &OpfPatchCtx, subjects: &[String]) {
    let removed_ids = remove_children_by_local(metadata_el, "subject");
    remove_refining_metas(metadata_el, &removed_ids);
    for tag in normalize_name_list(subjects) {
        metadata_el
            .children
            .push(XmlNodeMut::Element(ctx.make_dc_el("subject", &tag)));
    }
}

fn patch_opf_source_url(metadata_el: &mut XmlEl, ctx: &OpfPatchCtx, source_url: Option<&str>) {
    metadata_el.children.retain(|node| match node {
        XmlNodeMut::Element(el) if el.local_name().eq_ignore_ascii_case("link") => !el
            .attr("rel")
            .is_some_and(|r| r.eq_ignore_ascii_case("related")),
        _ => true,
    });
    let removed_ids = remove_children_by_local(metadata_el, "source");
    remove_refining_metas(metadata_el, &removed_ids);

    for url in split_source_urls(source_url) {
        if ctx.is_epub3 {
            let mut link = XmlEl::new("link");
            link.set_attr("rel", "related");
            link.set_attr("href", &url);
            metadata_el.children.push(XmlNodeMut::Element(link));
        } else {
            metadata_el
                .children
                .push(XmlNodeMut::Element(ctx.make_dc_el("source", &url)));
        }
    }
}

fn strip_cover_image_property(item: &mut XmlEl) {
    let Some(props) = item
        .attr("properties")
        .map(str::trim)
        .filter(|s| !s.is_empty())
    else {
        return;
    };
    let filtered: Vec<&str> = props
        .split_whitespace()
        .filter(|&p| p != "cover-image")
        .collect();
    if filtered.is_empty() {
        item.remove_attr("properties");
    } else {
        item.set_attr("properties", filtered.join(" "));
    }
}

fn upsert_dcterms_modified(metadata_el: &mut XmlEl, ctx: &OpfPatchCtx, iso_timestamp: &str) {
    let mut updated = false;
    metadata_el.children.retain_mut(|node| match node {
        XmlNodeMut::Element(el)
            if el.local_name().eq_ignore_ascii_case("meta")
                && el
                    .attr("property")
                    .map(str::trim)
                    .is_some_and(|p| p.eq_ignore_ascii_case("dcterms:modified"))
                && el.attr("refines").is_none_or(|r| r.trim().is_empty()) =>
        {
            if !updated {
                el.set_text(iso_timestamp);
                updated = true;
                true
            } else {
                false
            }
        }
        _ => true,
    });
    if !updated {
        metadata_el.children.push(XmlNodeMut::Element(
            ctx.make_property_meta("dcterms:modified", iso_timestamp),
        ));
    }
}

// ---------------------------------------------------------------------------
// 2. FB2 / FB2.ZIP Range-Surgical Metadata Injector (never parses <body>/<binary>)
// ---------------------------------------------------------------------------

pub fn patch_fb2_bytes(raw_bytes: &[u8], req: &Fb2InjectRequest) -> Result<Vec<u8>, AperireError> {
    let decoded = decode_fb2_bytes_to_utf8(raw_bytes);
    let header_limit = decoded.len().min(2048);
    let normalized_decl: std::borrow::Cow<'_, str> =
        if decoded.as_bytes().starts_with(b"\xEF\xBB\xBF") {
            normalize_fb2_decl(&decoded[3..header_limit], &decoded[..3], &decoded)
        } else {
            normalize_fb2_decl(&decoded[..header_limit], "", &decoded)
        };

    let dirty: HashSet<&str> = req.dirty_fields.iter().map(String::as_str).collect();
    let meta = &req.metadata;

    // Locate <description ...>...</description> slice without touching <body> or huge <binary> blocks.
    if let Some((desc_start, desc_end)) =
        find_xml_element_byte_span(&normalized_decl, "description")
    {
        let desc_slice = &normalized_decl[desc_start..desc_end];
        let mut desc_el = parse_xml_document(desc_slice)?;
        patch_fb2_description_el(&mut desc_el, meta, &dirty);

        let mut patched_desc = String::with_capacity(desc_slice.len() + 256);
        desc_el.write_xml(&mut patched_desc, 2);

        let mut out = String::with_capacity(
            normalized_decl.len() - (desc_end - desc_start) + patched_desc.len(),
        );
        out.push_str(&normalized_decl[..desc_start]);
        out.push_str(&patched_desc);
        out.push_str(&normalized_decl[desc_end..]);
        return Ok(out.into_bytes());
    }

    // Fallback: no <description> existed; insert a fresh one right after <FictionBook ...>
    let Some(insert_pos) = find_root_open_tag_end(&normalized_decl) else {
        return Err(AperireError::CorruptedContent(
            "Invalid FB2 XML: missing root element".to_owned(),
        ));
    };
    let mut desc_el = XmlEl::new("description");
    patch_fb2_description_el(&mut desc_el, meta, &dirty);
    let mut patched_desc = String::from("\n  ");
    desc_el.write_xml(&mut patched_desc, 2);

    let mut out = String::with_capacity(normalized_decl.len() + patched_desc.len());
    out.push_str(&normalized_decl[..insert_pos]);
    out.push_str(&patched_desc);
    out.push_str(&normalized_decl[insert_pos..]);
    Ok(out.into_bytes())
}

fn normalize_fb2_decl<'a>(head: &str, prefix: &str, full: &'a str) -> std::borrow::Cow<'a, str> {
    let trimmed = head.trim_start();
    if !trimmed.starts_with("<?xml") {
        return std::borrow::Cow::Borrowed(full);
    }
    let Some(decl_end_rel) = trimmed.find("?>") else {
        return std::borrow::Cow::Borrowed(full);
    };
    let lead_len = head.len() - trimmed.len();
    let decl_end = lead_len + decl_end_rel + 2;
    let mut out = String::with_capacity(full.len());
    out.push_str(prefix);
    out.push_str(&head[..lead_len]);
    out.push_str(&XML_ENCODING_ATTR_RE.replace(&head[lead_len..decl_end], r#"encoding="UTF-8""#));
    out.push_str(&head[decl_end..]);
    out.push_str(&full[head.len()..]);
    std::borrow::Cow::Owned(out)
}

pub fn inject_fb2_metadata_file(
    source_path: &Path,
    output_path: &Path,
    req: &Fb2InjectRequest,
) -> Result<(), AperireError> {
    if req.dirty_fields.is_empty() {
        if let Some(parent) = output_path.parent() {
            fs::create_dir_all(parent).map_err(|e| AperireError::Io(e.to_string()))?;
        }
        fs::copy(source_path, output_path).map_err(|e| AperireError::Io(e.to_string()))?;
        return Ok(());
    }

    if let Some(parent) = output_path.parent() {
        fs::create_dir_all(parent).map_err(|e| AperireError::Io(e.to_string()))?;
    }

    if is_zip_magic_file(source_path) {
        let file = File::open(source_path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        let zip = ZipArchive::open(source)?;
        let target_entry_name = zip.locate_primary_fb2_entry_name().ok_or_else(|| {
            AperireError::CorruptedContent("No FB2 entry found inside archive".to_owned())
        })?;
        let entry = zip.find_entry(&target_entry_name).ok_or_else(|| {
            AperireError::EntryNotFound(format!("FB2 entry missing: {target_entry_name}"))
        })?;
        let raw_bytes = zip.read_entry_bytes(entry, 128 * 1024 * 1024)?;
        let patched_bytes = patch_fb2_bytes(&raw_bytes, req)?;
        repackage_zip_file(
            source_path,
            output_path,
            None,
            &[],
            &[ZipEntryPatch {
                name: target_entry_name,
                data: patched_bytes,
                stored: false,
            }],
            &[],
        )
    } else {
        let raw_bytes = fs::read(source_path).map_err(|e| AperireError::Io(e.to_string()))?;
        let patched_bytes = patch_fb2_bytes(&raw_bytes, req)?;
        let tmp_path = output_path.with_extension("fb2.tmp");
        if let Err(e) = fs::write(&tmp_path, &patched_bytes) {
            let _ = fs::remove_file(&tmp_path);
            return Err(AperireError::Io(e.to_string()));
        }
        if let Err(e) = fs::rename(&tmp_path, output_path) {
            let _ = fs::remove_file(&tmp_path);
            return Err(AperireError::Io(e.to_string()));
        }
        Ok(())
    }
}

fn patch_fb2_description_el(desc_el: &mut XmlEl, meta: &ExportBookMetadata, dirty: &HashSet<&str>) {
    if desc_el.child_el("title-info").is_none() {
        desc_el
            .children
            .insert(0, XmlNodeMut::Element(XmlEl::new("title-info")));
    }
    if let Some(title_info) = desc_el.child_el_mut("title-info") {
        if dirty.contains("subjects") {
            remove_children_by_local(title_info, "genre");
            for genre in &meta.subject_list {
                let mut el = XmlEl::new("genre");
                el.set_text(genre.as_str());
                insert_in_order(title_info, el, "genre", FB2_TITLE_INFO_ORDER);
            }
        }
        if dirty.contains("author") {
            remove_children_by_local(title_info, "author");
            for author in &meta.authors {
                let el = build_fb2_author_el(author);
                insert_in_order(title_info, el, "author", FB2_TITLE_INFO_ORDER);
            }
        }
        if dirty.contains("title") {
            remove_children_by_local(title_info, "book-title");
            let mut el = XmlEl::new("book-title");
            el.set_text(meta.title.trim());
            insert_in_order(title_info, el, "book-title", FB2_TITLE_INFO_ORDER);
        }
        if dirty.contains("description") {
            remove_children_by_local(title_info, "annotation");
            if let Some(desc) = meta
                .description
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                let mut ann = XmlEl::new("annotation");
                for line in desc.lines().map(str::trim).filter(|s| !s.is_empty()) {
                    let mut p = XmlEl::new("p");
                    p.set_text(line);
                    ann.children.push(XmlNodeMut::Element(p));
                }
                insert_in_order(title_info, ann, "annotation", FB2_TITLE_INFO_ORDER);
            }
        }
        if dirty.contains("language")
            && let Some(lang) = meta
                .language
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
        {
            remove_children_by_local(title_info, "lang");
            let mut el = XmlEl::new("lang");
            el.set_text(lang);
            insert_in_order(title_info, el, "lang", FB2_TITLE_INFO_ORDER);
        }
        if dirty.contains("series") || dirty.contains("seriesPosition") {
            remove_children_by_local(title_info, "sequence");
            if let Some(series) = meta
                .series
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                let mut seq = XmlEl::new("sequence");
                seq.set_attr("name", series);
                if let Some(pos) = meta.series_position {
                    seq.set_attr("number", format_series_position(pos));
                }
                insert_in_order(title_info, seq, "sequence", FB2_TITLE_INFO_ORDER);
            }
        }
    }

    let touches_publish =
        dirty.contains("publisher") || dirty.contains("publishDate") || dirty.contains("isbn");
    if touches_publish {
        if desc_el.child_el("publish-info").is_none() {
            desc_el
                .children
                .push(XmlNodeMut::Element(XmlEl::new("publish-info")));
        }
        if let Some(pub_info) = desc_el.child_el_mut("publish-info") {
            if dirty.contains("publisher") {
                remove_children_by_local(pub_info, "publisher");
                if let Some(pub_name) = meta
                    .publisher
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                {
                    let mut el = XmlEl::new("publisher");
                    el.set_text(pub_name);
                    insert_in_order(pub_info, el, "publisher", FB2_PUBLISH_INFO_ORDER);
                }
            }
            if dirty.contains("publishDate") {
                remove_children_by_local(pub_info, "year");
                if let Some(year) = meta
                    .publish_date
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                {
                    let mut el = XmlEl::new("year");
                    el.set_text(year);
                    insert_in_order(pub_info, el, "year", FB2_PUBLISH_INFO_ORDER);
                }
            }
            if dirty.contains("isbn") {
                remove_children_by_local(pub_info, "isbn");
                if let Some(isbn) = normalize_isbn(meta.isbn.as_deref()) {
                    let mut el = XmlEl::new("isbn");
                    el.set_text(isbn);
                    insert_in_order(pub_info, el, "isbn", FB2_PUBLISH_INFO_ORDER);
                }
            }
        }
    }
    let _ = FB2_DEFAULT_NS;
}

fn build_fb2_author_el(full_name: &str) -> XmlEl {
    let mut author = XmlEl::new("author");
    let trimmed = full_name.trim();
    let parts: Vec<&str> = trimmed.split_whitespace().collect();
    if !CJK_RE.is_match(trimmed) && parts.len() >= 2 {
        let mut first = XmlEl::new("first-name");
        first.set_text(parts[0]);
        author.children.push(XmlNodeMut::Element(first));
        if parts.len() >= 3 {
            let mut middle = XmlEl::new("middle-name");
            middle.set_text(parts[1..parts.len() - 1].join(" "));
            author.children.push(XmlNodeMut::Element(middle));
        }
        let mut last = XmlEl::new("last-name");
        last.set_text(parts[parts.len() - 1]);
        author.children.push(XmlNodeMut::Element(last));
    } else {
        let mut first = XmlEl::new("first-name");
        first.set_text(trimmed);
        author.children.push(XmlNodeMut::Element(first));
        author
            .children
            .push(XmlNodeMut::Element(XmlEl::new("last-name")));
    }
    author
}

fn insert_in_order(parent: &mut XmlEl, new_el: XmlEl, local_name: &str, order: &[&str]) {
    let Some(target_rank) = order.iter().position(|&n| n == local_name) else {
        parent.children.push(XmlNodeMut::Element(new_el));
        return;
    };
    let insert_idx = parent.children.iter().position(|node| {
        if let XmlNodeMut::Element(el) = node {
            let child_local = el.local_name().to_ascii_lowercase();
            if let Some(rank) = order.iter().position(|&n| n == child_local) {
                return rank > target_rank;
            }
        }
        false
    });
    match insert_idx {
        Some(idx) => parent.children.insert(idx, XmlNodeMut::Element(new_el)),
        None => parent.children.push(XmlNodeMut::Element(new_el)),
    }
}

fn decode_fb2_bytes_to_utf8(bytes: &[u8]) -> String {
    if bytes.starts_with(&[0xEF, 0xBB, 0xBF]) {
        return String::from_utf8_lossy(&bytes[3..])
            .trim_start_matches('\u{FEFF}')
            .to_owned();
    }
    if bytes.starts_with(&[0xFF, 0xFE]) {
        return decode_lenient(&bytes[2..], encoding_rs::UTF_16LE)
            .trim_start_matches('\u{FEFF}')
            .to_owned();
    }
    if bytes.starts_with(&[0xFE, 0xFF]) {
        return decode_lenient(&bytes[2..], encoding_rs::UTF_16BE)
            .trim_start_matches('\u{FEFF}')
            .to_owned();
    }
    let header_len = bytes.len().min(512);
    let header: String = bytes[..header_len].iter().map(|&b| char::from(b)).collect();
    if let Some(cap) = XML_ENCODING_CAPTURE_RE.captures(&header)
        && let Some(label) = cap.get(1).map(|m| m.as_str().trim())
        && let Some(enc) = Encoding::for_label(label.as_bytes())
    {
        return decode_lenient(bytes, enc)
            .trim_start_matches('\u{FEFF}')
            .to_owned();
    }
    let sample = &bytes[..bytes.len().min(8192)];
    let enc = if is_valid_utf8(sample) {
        encoding_rs::UTF_8
    } else {
        encoding_rs::WINDOWS_1251
    };
    decode_lenient(bytes, enc)
        .trim_start_matches('\u{FEFF}')
        .to_owned()
}

fn find_xml_element_byte_span(xml: &str, local_name: &str) -> Option<(usize, usize)> {
    let mut reader = Reader::from_str(xml);
    reader.config_mut().check_end_names = false;
    let mut depth = 0usize;
    let mut start_pos: Option<usize> = None;

    loop {
        let pos_before = reader.buffer_position() as usize;
        match reader.read_event() {
            Ok(Event::Start(e)) => {
                let qname = e.name();
                let raw = String::from_utf8_lossy(qname.as_ref());
                let l = raw.rsplit_once(':').map_or(raw.as_ref(), |(_, r)| r);
                if start_pos.is_some() {
                    depth += 1;
                } else if l.eq_ignore_ascii_case(local_name) {
                    start_pos = Some(pos_before);
                    depth = 1;
                }
            }
            Ok(Event::Empty(e)) => {
                if start_pos.is_none() {
                    let qname = e.name();
                    let raw = String::from_utf8_lossy(qname.as_ref());
                    let l = raw.rsplit_once(':').map_or(raw.as_ref(), |(_, r)| r);
                    if l.eq_ignore_ascii_case(local_name) {
                        return Some((pos_before, reader.buffer_position() as usize));
                    }
                }
            }
            Ok(Event::End(_)) => {
                if let Some(s) = start_pos {
                    depth = depth.saturating_sub(1);
                    if depth == 0 {
                        return Some((s, reader.buffer_position() as usize));
                    }
                }
            }
            Ok(Event::Eof) | Err(_) => break,
            Ok(_) => {}
        }
    }
    None
}

fn find_root_open_tag_end(xml: &str) -> Option<usize> {
    let mut reader = Reader::from_str(xml);
    reader.config_mut().check_end_names = false;
    loop {
        match reader.read_event() {
            Ok(Event::Start(_)) => return Some(reader.buffer_position() as usize),
            Ok(Event::Eof) | Err(_) => return None,
            Ok(_) => {}
        }
    }
}

fn is_zip_magic_file(path: &Path) -> bool {
    let Ok(mut f) = File::open(path) else {
        return false;
    };
    let mut magic = [0u8; 4];
    f.read_exact(&mut magic).is_ok() && magic == [0x50, 0x4B, 0x03, 0x04]
}

// ---------------------------------------------------------------------------
// 3. Standard EPUB 3.0 Builder & Zero-Copy TXT -> EPUB 3.0 Exporter
// ---------------------------------------------------------------------------

pub fn epub3_chapter_href(chapter_id: &str) -> String {
    let safe = SAFE_CHAPTER_ID_RE.replace_all(chapter_id, "_");
    format!("Text/ep_{safe}.xhtml")
}

pub fn build_epub3_file(
    req: &Epub3BuildRequest,
    assets: &[Epub3BinaryAsset],
    output_path: &Path,
) -> Result<(), AperireError> {
    if req.chapters.is_empty() {
        return Err(AperireError::CorruptedContent(
            "EPUB 3 requires at least one chapter".to_owned(),
        ));
    }
    if let Some(parent) = output_path.parent() {
        fs::create_dir_all(parent).map_err(|e| AperireError::Io(e.to_string()))?;
    }
    let tmp_path = output_path.with_extension("epub.tmp");
    let res = write_epub3_to_path(&tmp_path, req, assets);
    if let Err(e) = res {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }
    if let Err(e) = fs::rename(&tmp_path, output_path) {
        let _ = fs::remove_file(&tmp_path);
        return Err(AperireError::Io(e.to_string()));
    }
    Ok(())
}

pub fn export_txt_to_epub_file(
    source_txt_path: &Path,
    output_path: &Path,
    req: &TxtToEpubRequest,
    cover_jpeg_bytes: Option<&[u8]>,
) -> Result<(), AperireError> {
    let file = File::open(source_txt_path).map_err(|e| AperireError::Io(e.to_string()))?;
    let source = FileSource::from_file(file)?;
    let charset = if req.charset.trim().is_empty() {
        "UTF-8".to_owned()
    } else {
        req.charset.clone()
    };

    let resolved_chapters: Vec<Chapter> = if !req.chapters.is_empty() {
        req.chapters
            .iter()
            .map(|c| Chapter {
                index: c.index,
                title: c.title.clone(),
                start_byte_offset: c.start_byte_offset,
                byte_length: c.byte_length,
                resource_path: None,
                char_count: 0,
                anchor_id: None,
            })
            .collect()
    } else {
        let parsed = txt::parse_txt_source(&source, &req.metadata.title)?;
        parsed.chapters
    };

    if resolved_chapters.is_empty() {
        return Err(AperireError::CorruptedContent(
            "TXT file contains no exportable chapters".to_owned(),
        ));
    }

    let mut chapter_inputs = Vec::with_capacity(resolved_chapters.len());
    let mut bodies = Vec::with_capacity(resolved_chapters.len());
    for ch in &resolved_chapters {
        let blocks = txt::extract_chapter_blocks(
            &source,
            &charset,
            ch.start_byte_offset,
            ch.byte_length,
            crate::parser::chinese::ChineseConversionMode::None,
        )?;
        let body_html = build_txt_chapter_body_xhtml(&blocks, &ch.title);
        drop(blocks);
        let title = if ch.title.trim().is_empty() {
            format!("Chapter {}", ch.index + 1)
        } else {
            ch.title.clone()
        };
        chapter_inputs.push(Epub3ChapterInputDto {
            chapter_id: (ch.index + 1).to_string(),
            title,
            body_html: String::new(),
            group_id: None,
            group_title: None,
            author_note_before: None,
            author_note_after: None,
        });
        bodies.push(body_html);
    }

    let assets = if let Some(cover) = cover_jpeg_bytes.filter(|b| !b.is_empty()) {
        vec![Epub3BinaryAsset {
            href: "Images/cover.jpg".to_owned(),
            media_type: "image/jpeg".to_owned(),
            bytes: cover.to_vec(),
            is_cover_image: true,
        }]
    } else {
        Vec::new()
    };

    let lang = req
        .metadata
        .language
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("und")
        .to_owned();
    let is_vertical = req
        .metadata
        .primary_writing_mode
        .as_deref()
        .is_some_and(|m| m.eq_ignore_ascii_case("vertical-rl"));

    let epub_req = Epub3BuildRequest {
        book_uuid: req.book_uuid.clone(),
        title: req.metadata.title.clone(),
        language: lang,
        is_vertical,
        modified_iso_utc: req.modified_iso_utc.clone(),
        metadata: req.metadata.clone(),
        chapters: chapter_inputs,
        annotations: req.annotations.clone(),
    };

    write_epub3_with_bodies(output_path, &epub_req, &assets, Some(&bodies))
}

pub fn build_txt_chapter_body_xhtml(blocks: &[String], chapter_title: &str) -> String {
    let cleaned: Vec<&str> = blocks
        .iter()
        .filter_map(|raw| {
            let trimmed = raw.trim_start_matches('\u{FEFF}').trim();
            (!trimmed.is_empty()).then_some(trimmed)
        })
        .collect();
    if cleaned.is_empty() {
        return "<p></p>".to_owned();
    }
    let first = cleaned[0];
    let drop_first = if !chapter_title.trim().is_empty() {
        let stripped = first.trim().trim_end_matches(['\r', '\n']);
        first == chapter_title || stripped == chapter_title
    } else {
        txt::match_primary_title(first).is_some()
    };
    let body_lines = if drop_first {
        &cleaned[1..]
    } else {
        &cleaned[..]
    };
    if body_lines.is_empty() {
        return "<p></p>".to_owned();
    }
    let cap: usize = body_lines.iter().map(|l| l.len() + 12).sum();
    let mut out = String::with_capacity(cap);
    for line in body_lines {
        out.push_str("<p>");
        append_xml_escaped(&mut out, line);
        out.push_str("</p>\n");
    }
    out
}

fn write_epub3_to_path(
    path: &Path,
    req: &Epub3BuildRequest,
    assets: &[Epub3BinaryAsset],
) -> Result<(), AperireError> {
    write_epub3_with_bodies(path, req, assets, None)
}

fn write_epub3_with_bodies(
    path: &Path,
    req: &Epub3BuildRequest,
    assets: &[Epub3BinaryAsset],
    override_bodies: Option<&[String]>,
) -> Result<(), AperireError> {
    let active_annotations = req.annotations.as_ref().filter(|a| !a.is_empty());
    let book_level_notes: Vec<&ExportBookNoteItem> = active_annotations
        .map(|a| {
            a.notes
                .iter()
                .filter(|n| n.chapter_index.is_none())
                .collect()
        })
        .unwrap_or_default();

    let mut effective_req_owned: Option<Epub3BuildRequest> = None;
    let mut extended_bodies: Option<Vec<String>> = None;
    if let (Some(annotations), false) = (active_annotations, book_level_notes.is_empty()) {
        let mut cloned = req.clone();
        let appendix_body = build_book_notes_appendix_body(&book_level_notes);
        cloned.chapters.push(Epub3ChapterInputDto {
            chapter_id: "aperire_reading_notes".to_owned(),
            title: annotations.effective_book_notes_heading().to_owned(),
            body_html: if override_bodies.is_some() {
                String::new()
            } else {
                appendix_body.clone()
            },
            group_id: None,
            group_title: None,
            author_note_before: None,
            author_note_after: None,
        });
        if let Some(bodies) = override_bodies {
            let mut next_bodies = bodies.to_vec();
            next_bodies.push(appendix_body);
            extended_bodies = Some(next_bodies);
        }
        effective_req_owned = Some(cloned);
    }

    let eff_req = effective_req_owned.as_ref().unwrap_or(req);
    let eff_bodies = extended_bodies.as_deref().or(override_bodies);

    let file = File::create(path).map_err(|e| AperireError::Io(e.to_string()))?;
    let mut writer = BufWriter::with_capacity(256 * 1024, file);
    let mut written: u64 = 0;
    let mut central_dir: Vec<u8> = Vec::new();
    let mut entry_count: u16 = 0;

    let lang = if eff_req.language.trim().is_empty() {
        "und"
    } else {
        eff_req.language.trim()
    };

    write_zip_entry(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        EPUB_MIMETYPE_ENTRY,
        EPUB_MIMETYPE_VALUE.as_bytes(),
        false,
    )?;
    write_zip_entry(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        "META-INF/container.xml",
        EPUB_CONTAINER_XML.as_bytes(),
        true,
    )?;
    let css = build_epub3_style_css(eff_req.is_vertical);
    write_zip_entry(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        "OEBPS/Styles/style.css",
        css.as_bytes(),
        true,
    )?;
    let nav = build_epub3_nav_xhtml(eff_req, lang);
    write_zip_entry(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        "OEBPS/nav.xhtml",
        nav.as_bytes(),
        true,
    )?;
    let opf = build_epub3_content_opf(eff_req, assets, lang);
    write_zip_entry(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        "OEBPS/content.opf",
        opf.as_bytes(),
        true,
    )?;

    for asset in assets {
        let name = format!("OEBPS/{}", asset.href.trim_start_matches('/'));
        write_zip_entry(
            &mut writer,
            &mut written,
            &mut central_dir,
            &mut entry_count,
            &name,
            &asset.bytes,
            true,
        )?;
    }

    for (idx, ch) in eff_req.chapters.iter().enumerate() {
        let body = eff_bodies
            .and_then(|b| b.get(idx))
            .map_or(ch.body_html.as_str(), String::as_str);
        let mut xhtml = build_epub3_chapter_xhtml(ch, lang, eff_req.is_vertical, body);
        if let Some(annotations) = active_annotations
            && ch.chapter_id != "aperire_reading_notes"
        {
            let ch_idx = idx as i32;
            let ch_fns: Vec<&ExportFootnoteItem> = annotations
                .footnotes
                .iter()
                .filter(|f| f.chapter_index == ch_idx)
                .collect();
            let ch_notes: Vec<&ExportBookNoteItem> = annotations
                .notes
                .iter()
                .filter(|n| n.chapter_index == Some(ch_idx))
                .collect();
            if (!ch_fns.is_empty() || !ch_notes.is_empty())
                && let Ok(patched) =
                    patch_chapter_xhtml_with_annotations(&xhtml, &ch_fns, &ch_notes, annotations)
            {
                xhtml = patched;
            }
        }
        let name = format!("OEBPS/{}", epub3_chapter_href(&ch.chapter_id));
        write_zip_entry(
            &mut writer,
            &mut written,
            &mut central_dir,
            &mut entry_count,
            &name,
            xhtml.as_bytes(),
            true,
        )?;
        xhtml.clear();
    }

    let cd_offset = u32::try_from(written).map_err(|_| {
        AperireError::CorruptedContent("EPUB archive exceeds 4GB ZIP limit".to_owned())
    })?;
    let cd_size = u32::try_from(central_dir.len()).map_err(|_| {
        AperireError::CorruptedContent("EPUB central directory exceeds 4GB".to_owned())
    })?;
    let mut eocd = [0u8; 22];
    eocd[0..4].copy_from_slice(&0x0605_4b50u32.to_le_bytes());
    eocd[8..10].copy_from_slice(&entry_count.to_le_bytes());
    eocd[10..12].copy_from_slice(&entry_count.to_le_bytes());
    eocd[12..16].copy_from_slice(&cd_size.to_le_bytes());
    eocd[16..20].copy_from_slice(&cd_offset.to_le_bytes());
    writer
        .write_all(&central_dir)
        .and_then(|()| writer.write_all(&eocd))
        .and_then(|()| writer.flush())
        .map_err(|e| AperireError::Io(e.to_string()))
}

fn write_zip_entry<W: Write>(
    out: &mut W,
    written: &mut u64,
    central_dir: &mut Vec<u8>,
    entry_count: &mut u16,
    name: &str,
    raw: &[u8],
    deflate: bool,
) -> Result<(), AperireError> {
    let mut hasher = Crc32Hasher::new();
    hasher.update(raw);
    let crc = hasher.finalize();

    let (method, compressed_owned): (u16, Option<Vec<u8>>) = if deflate {
        let mut enc = DeflateEncoder::new(Vec::with_capacity(raw.len() / 2), Compression::fast());
        enc.write_all(raw)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        let data = enc.finish().map_err(|e| AperireError::Io(e.to_string()))?;
        (8u16, Some(data))
    } else {
        (0u16, None)
    };
    let payload: &[u8] = compressed_owned.as_deref().unwrap_or(raw);
    let local_offset = u32::try_from(*written).map_err(|_| {
        AperireError::CorruptedContent("EPUB archive exceeds 4GB ZIP limit".to_owned())
    })?;
    let name_bytes = name.as_bytes();
    let name_len = name_bytes.len() as u16;
    let comp_len = payload.len() as u32;
    let raw_len = raw.len() as u32;
    let flags: u16 = 0x0800;

    let mut lfh = [0u8; 30];
    lfh[0..4].copy_from_slice(&0x0403_4b50u32.to_le_bytes());
    lfh[4..6].copy_from_slice(&20u16.to_le_bytes());
    lfh[6..8].copy_from_slice(&flags.to_le_bytes());
    lfh[8..10].copy_from_slice(&method.to_le_bytes());
    lfh[14..18].copy_from_slice(&crc.to_le_bytes());
    lfh[18..22].copy_from_slice(&comp_len.to_le_bytes());
    lfh[22..26].copy_from_slice(&raw_len.to_le_bytes());
    lfh[26..28].copy_from_slice(&name_len.to_le_bytes());

    out.write_all(&lfh)
        .and_then(|()| out.write_all(name_bytes))
        .and_then(|()| out.write_all(payload))
        .map_err(|e| AperireError::Io(e.to_string()))?;
    *written = written.saturating_add(30 + name_bytes.len() as u64 + payload.len() as u64);

    central_dir.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
    central_dir.extend_from_slice(&20u16.to_le_bytes());
    central_dir.extend_from_slice(&20u16.to_le_bytes());
    central_dir.extend_from_slice(&flags.to_le_bytes());
    central_dir.extend_from_slice(&method.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&crc.to_le_bytes());
    central_dir.extend_from_slice(&comp_len.to_le_bytes());
    central_dir.extend_from_slice(&raw_len.to_le_bytes());
    central_dir.extend_from_slice(&name_len.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u32.to_le_bytes());
    central_dir.extend_from_slice(&local_offset.to_le_bytes());
    central_dir.extend_from_slice(name_bytes);
    *entry_count = entry_count.saturating_add(1);
    Ok(())
}

fn build_epub3_style_css(is_vertical: bool) -> String {
    let mut s = String::new();
    if is_vertical {
        s.push_str(
            "html.aperire-vertical {\n  writing-mode: vertical-rl;\n  -webkit-writing-mode: vertical-rl;\n}\n",
        );
    }
    s.push_str(".emphasisDots {\n  font-style: normal;\n  text-emphasis-style: filled dot;\n  -webkit-text-emphasis-style: filled dot;\n}\n");
    s.push_str("ruby rt { font-size: 0.55em; }\n");
    s.push_str(".chapter-group { opacity: 0.72; margin-block-end: 0.4em; }\n");
    s.push_str(".chapter-title { margin-block-end: 1.4em; }\n");
    s.push_str(".author-note { opacity: 0.85; margin-block: 1.2em; padding: 0.8em; }\n");
    s
}

fn build_epub3_content_opf(
    req: &Epub3BuildRequest,
    assets: &[Epub3BinaryAsset],
    lang: &str,
) -> String {
    let ppd = if req.is_vertical { "rtl" } else { "ltr" };
    let meta = &req.metadata;
    let main_title = if meta.title.trim().is_empty() {
        req.title.as_str()
    } else {
        meta.title.as_str()
    };

    let mut s = String::with_capacity(2048);
    s.push_str("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    s.push_str(&format!(
        "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"bookid\" xml:lang=\"{}\">\n",
        xml_escaped(lang)
    ));
    s.push_str("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n");
    s.push_str(&format!(
        "    <dc:identifier id=\"bookid\">urn:uuid:{}</dc:identifier>\n",
        xml_escaped(&req.book_uuid)
    ));
    if let Some(isbn) = normalize_isbn(meta.isbn.as_deref()) {
        s.push_str(&format!(
            "    <dc:identifier id=\"isbn\">urn:isbn:{}</dc:identifier>\n",
            xml_escaped(&isbn)
        ));
        s.push_str("    <meta refines=\"#isbn\" property=\"identifier-type\" scheme=\"onix:codelist5\">15</meta>\n");
    }
    s.push_str(&format!(
        "    <dc:title id=\"title-main\">{}</dc:title>\n",
        xml_escaped(main_title)
    ));
    s.push_str("    <meta refines=\"#title-main\" property=\"title-type\">main</meta>\n");
    if let Some(ts) = meta
        .title_sort
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <meta refines=\"#title-main\" property=\"file-as\">{}</meta>\n",
            xml_escaped(ts)
        ));
        s.push_str(&format!(
            "    <meta name=\"calibre:title_sort\" content=\"{}\"/>\n",
            xml_escaped(ts)
        ));
    }
    if let Some(sub) = meta
        .subtitle
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <dc:title id=\"title-sub\">{}</dc:title>\n",
            xml_escaped(sub)
        ));
        s.push_str("    <meta refines=\"#title-sub\" property=\"title-type\">subtitle</meta>\n");
    }
    if let Some(orig) = meta
        .original_title
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <dc:title id=\"title-alt\">{}</dc:title>\n",
            xml_escaped(orig)
        ));
        s.push_str("    <meta refines=\"#title-alt\" property=\"title-type\">alternative</meta>\n");
    }

    let author_sort = meta
        .author_sort
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty());
    let mut seq = 1u32;
    fn emit_role(
        s: &mut String,
        seq: &mut u32,
        names: &[String],
        role: &str,
        file_as: Option<&str>,
    ) {
        for (idx, name) in names.iter().enumerate() {
            let id = format!("{role}_{}", idx + 1);
            s.push_str(&format!(
                "    <dc:creator id=\"{id}\">{}</dc:creator>\n",
                xml_escaped(name)
            ));
            s.push_str(&format!(
                "    <meta refines=\"#{id}\" property=\"role\" scheme=\"marc:relators\">{role}</meta>\n"
            ));
            s.push_str(&format!(
                "    <meta refines=\"#{id}\" property=\"display-seq\">{}</meta>\n",
                *seq
            ));
            *seq += 1;
            if idx == 0
                && let Some(fa) = file_as
            {
                s.push_str(&format!(
                    "    <meta refines=\"#{id}\" property=\"file-as\">{}</meta>\n",
                    xml_escaped(fa)
                ));
            }
        }
    }
    emit_role(&mut s, &mut seq, &meta.authors, "aut", author_sort);
    if let Some(fa) = author_sort {
        s.push_str(&format!(
            "    <meta name=\"calibre:author_sort\" content=\"{}\"/>\n",
            xml_escaped(fa)
        ));
    }
    emit_role(&mut s, &mut seq, &meta.illustrators, "ill", None);
    emit_role(&mut s, &mut seq, &meta.translators, "trl", None);

    if let Some(series) = meta
        .series
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        let pos = meta.series_position.map(format_series_position);
        s.push_str(&format!(
            "    <meta property=\"belongs-to-collection\" id=\"series-main\">{}</meta>\n",
            xml_escaped(series)
        ));
        s.push_str(
            "    <meta refines=\"#series-main\" property=\"collection-type\">series</meta>\n",
        );
        if let Some(p) = pos.as_deref() {
            s.push_str(&format!(
                "    <meta refines=\"#series-main\" property=\"group-position\">{}</meta>\n",
                xml_escaped(p)
            ));
        }
        s.push_str(&format!(
            "    <meta name=\"calibre:series\" content=\"{}\"/>\n",
            xml_escaped(series)
        ));
        if let Some(p) = pos.as_deref() {
            s.push_str(&format!(
                "    <meta name=\"calibre:series_index\" content=\"{}\"/>\n",
                xml_escaped(p)
            ));
        }
    }

    s.push_str(&format!(
        "    <dc:language>{}</dc:language>\n",
        xml_escaped(lang)
    ));
    if let Some(v) = meta
        .description
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <dc:description>{}</dc:description>\n",
            xml_escaped(v)
        ));
    }
    if let Some(v) = meta
        .publisher
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <dc:publisher>{}</dc:publisher>\n",
            xml_escaped(v)
        ));
    }
    if let Some(v) = meta
        .publish_date
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!("    <dc:date>{}</dc:date>\n", xml_escaped(v)));
    }
    if let Some(v) = meta
        .publication_type
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!("    <dc:type>{}</dc:type>\n", xml_escaped(v)));
    }
    if let Some(v) = meta
        .extent
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!("    <dc:extent>{}</dc:extent>\n", xml_escaped(v)));
    }
    if let Some(v) = meta
        .rights
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!("    <dc:rights>{}</dc:rights>\n", xml_escaped(v)));
    }
    if let Some(v) = meta
        .source_url
        .as_deref()
        .map(str::trim)
        .filter(|v| !v.is_empty())
    {
        s.push_str(&format!(
            "    <link rel=\"related\" href=\"{}\"/>\n",
            xml_escaped(v)
        ));
    }
    for tag in normalize_name_list(&meta.subject_list) {
        s.push_str(&format!(
            "    <dc:subject>{}</dc:subject>\n",
            xml_escaped(&tag)
        ));
    }
    s.push_str(&format!(
        "    <meta property=\"dcterms:modified\">{}</meta>\n",
        xml_escaped(&req.modified_iso_utc)
    ));
    s.push_str("  </metadata>\n");

    s.push_str("  <manifest>\n");
    s.push_str("    <item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n");
    s.push_str("    <item id=\"style\" href=\"Styles/style.css\" media-type=\"text/css\"/>\n");
    for (idx, asset) in assets.iter().enumerate() {
        let props = if asset.is_cover_image {
            " properties=\"cover-image\""
        } else {
            ""
        };
        s.push_str(&format!(
            "    <item id=\"asset_{idx}\" href=\"{}\" media-type=\"{}\"{props}/>\n",
            xml_escaped(asset.href.trim_start_matches('/')),
            xml_escaped(&asset.media_type)
        ));
    }
    for (idx, ch) in req.chapters.iter().enumerate() {
        s.push_str(&format!(
            "    <item id=\"ch_{idx}\" href=\"{}\" media-type=\"application/xhtml+xml\"/>\n",
            xml_escaped(&epub3_chapter_href(&ch.chapter_id))
        ));
    }
    s.push_str("  </manifest>\n");

    s.push_str(&format!("  <spine page-progression-direction=\"{ppd}\">\n"));
    for idx in 0..req.chapters.len() {
        s.push_str(&format!("    <itemref idref=\"ch_{idx}\"/>\n"));
    }
    s.push_str("  </spine>\n");
    s.push_str("</package>\n");
    s
}

fn build_epub3_nav_xhtml(req: &Epub3BuildRequest, lang: &str) -> String {
    let escaped_lang = xml_escaped(lang);
    let escaped_title = xml_escaped(&req.title);
    let mut s = String::with_capacity(1024);
    s.push_str("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    s.push_str("<!DOCTYPE html>\n");
    s.push_str(&format!(
        "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"{escaped_lang}\" lang=\"{escaped_lang}\">\n"
    ));
    s.push_str("<head>\n  <meta charset=\"UTF-8\"/>\n");
    s.push_str(&format!("  <title>{escaped_title}</title>\n"));
    s.push_str("</head>\n<body>\n  <nav epub:type=\"toc\" id=\"toc\">\n");
    s.push_str(&format!("    <h1>{escaped_title}</h1>\n    <ol>\n"));

    let mut open_group_key: Option<String> = None;
    for ch in &req.chapters {
        let href = xml_escaped(&epub3_chapter_href(&ch.chapter_id));
        let title = xml_escaped(&ch.title);
        let group_title = ch.group_title.as_deref().filter(|g| !g.trim().is_empty());
        let group_key =
            group_title.map(|g| format!("{}|{g}", ch.group_id.as_deref().unwrap_or("")));

        if group_key != open_group_key {
            if open_group_key.is_some() {
                s.push_str("        </ol>\n      </li>\n");
            }
            if let Some(gt) = group_title {
                s.push_str("      <li>\n");
                s.push_str(&format!(
                    "        <a href=\"{href}\">{}</a>\n",
                    xml_escaped(gt)
                ));
                s.push_str("        <ol>\n");
            }
            open_group_key = group_key;
        }
        let indent = if open_group_key.is_some() {
            "          "
        } else {
            "      "
        };
        s.push_str(&format!(
            "{indent}<li><a href=\"{href}\">{title}</a></li>\n"
        ));
    }
    if open_group_key.is_some() {
        s.push_str("        </ol>\n      </li>\n");
    }
    s.push_str("    </ol>\n  </nav>\n</body>\n</html>\n");
    s
}

fn build_epub3_chapter_xhtml(
    ch: &Epub3ChapterInputDto,
    lang: &str,
    is_vertical: bool,
    body_html: &str,
) -> String {
    let escaped_lang = xml_escaped(lang);
    let html_class = if is_vertical {
        " class=\"aperire-vertical\""
    } else {
        ""
    };
    let mut s = String::with_capacity(body_html.len() + 512);
    s.push_str("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE html>\n");
    s.push_str(&format!(
        "<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"{escaped_lang}\" lang=\"{escaped_lang}\"{html_class}>\n"
    ));
    s.push_str("<head>\n  <meta charset=\"UTF-8\"/>\n");
    s.push_str(&format!("  <title>{}</title>\n", xml_escaped(&ch.title)));
    s.push_str("  <link rel=\"stylesheet\" type=\"text/css\" href=\"../Styles/style.css\"/>\n");
    s.push_str("</head>\n<body>\n");
    if let Some(g) = ch.group_title.as_deref().filter(|v| !v.trim().is_empty()) {
        s.push_str(&format!(
            "  <p class=\"chapter-group\">{}</p>\n",
            xml_escaped(g)
        ));
    }
    s.push_str(&format!(
        "  <h1 class=\"chapter-title\">{}</h1>\n",
        xml_escaped(&ch.title)
    ));
    if let Some(note) = ch
        .author_note_before
        .as_deref()
        .filter(|v| !v.trim().is_empty())
    {
        s.push_str(&format!("  <aside class=\"author-note\">{note}</aside>\n"));
    }
    s.push_str("  <div class=\"chapter-body\">");
    s.push_str(body_html);
    s.push_str("</div>\n");
    if let Some(note) = ch
        .author_note_after
        .as_deref()
        .filter(|v| !v.trim().is_empty())
    {
        s.push_str(&format!("  <aside class=\"author-note\">{note}</aside>\n"));
    }
    s.push_str("</body>\n</html>\n");
    s
}

// ---------------------------------------------------------------------------
// EPUB Annotation Merging (Unified Footnotes & Reading Notes)
// ---------------------------------------------------------------------------

const EPUB_OPS_NS: &str = "http://www.idpf.org/2007/ops";
const EXPORT_NOTES_STYLE_ID: &str = "aperire-export-notes-style";
const EXPORT_NOTES_CSS: &str = r#"
a.aperire-noteref { font-size: 0.78em; vertical-align: super; text-decoration: none; margin: 0 0.12em; }
section.aperire-footnotes { margin-top: 2em; padding-top: 0.8em; border-top: 1px solid rgba(128,128,128,0.3); font-size: 0.9em; }
section.aperire-footnotes aside { margin: 0.6em 0; }
section.aperire-chapter-notes { margin-top: 2em; padding: 0.9em 1em; border-top: 1px solid rgba(128,128,128,0.3); }
section.aperire-chapter-notes article { margin: 0.8em 0; }
section.aperire-chapter-notes h3, section.aperire-chapter-notes h4 { margin: 0 0 0.4em; }
"#;

fn collect_opf_spine_entry_paths(raw_opf_xml: &str, opf_dir: &str) -> Vec<String> {
    let Ok(pkg) = parse_xml_document(raw_opf_xml) else {
        return Vec::new();
    };
    let mut id_to_href: HashMap<String, String> = HashMap::new();
    if let Some(manifest) = pkg.child_el("manifest") {
        for node in &manifest.children {
            if let XmlNodeMut::Element(el) = node
                && el.local_name().eq_ignore_ascii_case("item")
                && let (Some(id), Some(href)) = (el.attr("id"), el.attr("href"))
            {
                let normalized = normalize_zip_rel_path(opf_dir, href);
                id_to_href.insert(id.to_owned(), normalized);
            }
        }
    }
    let mut spine_entries = Vec::new();
    if let Some(spine) = pkg.child_el("spine") {
        for node in &spine.children {
            if let XmlNodeMut::Element(el) = node
                && el.local_name().eq_ignore_ascii_case("itemref")
                && let Some(idref) = el.attr("idref")
                && let Some(path) = id_to_href.get(idref)
            {
                spine_entries.push(path.clone());
            }
        }
    }
    spine_entries
}

fn normalize_zip_rel_path(base_dir: &str, href: &str) -> String {
    let clean_href = href.split('#').next().unwrap_or(href).trim();
    let combined = if clean_href.starts_with('/') {
        clean_href.trim_start_matches('/').to_owned()
    } else {
        format!("{base_dir}{clean_href}")
    };
    let mut parts: Vec<&str> = Vec::new();
    for seg in combined.split('/') {
        match seg {
            "" | "." => {}
            ".." => {
                parts.pop();
            }
            other => parts.push(other),
        }
    }
    parts.join("/")
}

fn resolve_annotation_zip_entry(
    zip: &ZipArchive,
    resource_path: Option<&str>,
    chapter_index: Option<i32>,
    spine_entries: &[String],
) -> Option<String> {
    if let Some(raw_path) = resource_path.map(str::trim).filter(|s| !s.is_empty()) {
        let stripped = raw_path
            .split('#')
            .next()
            .unwrap_or(raw_path)
            .trim_start_matches('/');
        if zip.find_entry(stripped).is_some() {
            return Some(stripped.to_owned());
        }
    }
    let idx = chapter_index.and_then(|i| usize::try_from(i).ok())?;
    let candidate = spine_entries.get(idx)?;
    zip.find_entry(candidate).map(|_| candidate.clone())
}

fn register_appendix_in_opf(
    raw_opf_xml: &str,
    appendix_href: &str,
) -> Result<String, AperireError> {
    let mut pkg = parse_xml_document(raw_opf_xml)?;
    let item_id = "aperire-reading-notes";
    if let Some(manifest) = pkg.child_el_mut("manifest") {
        let already = manifest.children.iter().any(|n| match n {
            XmlNodeMut::Element(el) => {
                el.attr("id") == Some(item_id) || el.attr("href") == Some(appendix_href)
            }
            _ => false,
        });
        if !already {
            let mut item = XmlEl::new("item");
            item.set_attr("id", item_id);
            item.set_attr("href", appendix_href);
            item.set_attr("media-type", "application/xhtml+xml");
            manifest.children.push(XmlNodeMut::Element(item));
        }
    }
    if let Some(spine) = pkg.child_el_mut("spine") {
        let already = spine.children.iter().any(|n| match n {
            XmlNodeMut::Element(el) => el.attr("idref") == Some(item_id),
            _ => false,
        });
        if !already {
            let mut itemref = XmlEl::new("itemref");
            itemref.set_attr("idref", item_id);
            spine.children.push(XmlNodeMut::Element(itemref));
        }
    }
    let mut out = String::from("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    pkg.write_xml(&mut out, 0);
    out.push('\n');
    Ok(out)
}

fn build_book_notes_appendix_body(notes: &[&ExportBookNoteItem]) -> String {
    let mut out = String::new();
    out.push_str("<section class=\"aperire-chapter-notes\">\n");
    for note in notes {
        out.push_str("  <article>\n");
        let title = note.title.trim();
        if !title.is_empty() {
            out.push_str("    <h4>");
            append_xml_escaped(&mut out, title);
            out.push_str("</h4>\n");
        }
        for line in note.content.lines() {
            let t = line.trim();
            if !t.is_empty() {
                out.push_str("    <p>");
                append_xml_escaped(&mut out, t);
                out.push_str("</p>\n");
            }
        }
        out.push_str("  </article>\n");
    }
    out.push_str("</section>\n");
    out
}

fn build_book_notes_appendix_xhtml(
    heading: &str,
    notes: &[&ExportBookNoteItem],
    lang: &str,
) -> String {
    let safe_lang = xml_escaped(lang);
    let safe_heading = xml_escaped(heading);
    let body = build_book_notes_appendix_body(notes);
    format!(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\
         <!DOCTYPE html>\n\
         <html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"{EPUB_OPS_NS}\" xml:lang=\"{safe_lang}\" lang=\"{safe_lang}\">\n\
         <head>\n  <meta charset=\"utf-8\"/>\n  <title>{safe_heading}</title>\n  <style id=\"{EXPORT_NOTES_STYLE_ID}\">{EXPORT_NOTES_CSS}</style>\n</head>\n\
         <body>\n  <h1>{safe_heading}</h1>\n{body}</body>\n</html>\n"
    )
}

fn patch_chapter_xhtml_with_annotations(
    raw_xhtml: &str,
    footnotes: &[&ExportFootnoteItem],
    notes: &[&ExportBookNoteItem],
    payload: &ExportAnnotationsPayload,
) -> Result<String, AperireError> {
    if footnotes.is_empty() && notes.is_empty() {
        return Ok(raw_xhtml.to_owned());
    }
    let mut root = parse_xml_document(raw_xhtml)?;
    if root.attr("xmlns:epub").is_none() {
        root.set_attr("xmlns:epub", EPUB_OPS_NS);
    }

    if let Some(head) = root.child_el_mut("head") {
        let has_style = head.children.iter().any(|n| match n {
            XmlNodeMut::Element(el) => el.attr("id") == Some(EXPORT_NOTES_STYLE_ID),
            _ => false,
        });
        if !has_style {
            let mut style_el = XmlEl::new("style");
            style_el.set_attr("id", EXPORT_NOTES_STYLE_ID);
            style_el.set_text(EXPORT_NOTES_CSS);
            head.children.push(XmlNodeMut::Element(style_el));
        }
    }

    let Some(body) = root.child_el_mut("body") else {
        return Ok(raw_xhtml.to_owned());
    };

    let mut used_ids = HashSet::new();
    body.collect_ids(&mut used_ids);

    // 1. Apply native OVERRIDE & DELETE first
    for fn_item in footnotes {
        match fn_item.op.as_str() {
            "OVERRIDE" => {
                if !fn_item.content.trim().is_empty() {
                    apply_native_footnote_override(body, fn_item);
                }
            }
            "DELETE" => {
                apply_native_footnote_delete(body, fn_item);
            }
            _ => {}
        }
    }

    // 2. Apply CUSTOM footnotes via safe single-point text-node split + end-of-body <aside>
    let custom_items: Vec<&ExportFootnoteItem> = footnotes
        .iter()
        .copied()
        .filter(|f| f.op == "CUSTOM" && !f.content.trim().is_empty())
        .collect();

    if !custom_items.is_empty() {
        let mut aside_nodes: Vec<XmlEl> = Vec::new();
        let marker = payload.effective_footnote_marker();
        let mut seq = 1usize;

        for item in custom_items {
            while used_ids.contains(&format!("aperire-fn-{seq}"))
                || used_ids.contains(&format!("aperire-ref-{seq}"))
            {
                seq += 1;
            }
            let fn_id = format!("aperire-fn-{seq}");
            let ref_id = format!("aperire-ref-{seq}");
            used_ids.insert(fn_id.clone());
            used_ids.insert(ref_id.clone());
            seq += 1;

            let inserted_inline =
                insert_custom_noteref_in_body(body, item, &ref_id, &fn_id, marker);

            let mut aside = XmlEl::new("aside");
            aside.set_attr("id", fn_id);
            aside.set_attr("epub:type", "footnote");
            aside.set_attr("role", "doc-footnote");
            if !inserted_inline && !item.quote.trim().is_empty() {
                let mut bq = XmlEl::new("blockquote");
                bq.set_text(item.quote.trim());
                aside.children.push(XmlNodeMut::Element(bq));
            }
            append_text_paragraphs(&mut aside, item.content.trim());
            aside_nodes.push(aside);
        }

        if !aside_nodes.is_empty() {
            let mut fn_section = XmlEl::new("section");
            fn_section.set_attr("class", "aperire-footnotes");
            fn_section.set_attr("epub:type", "footnotes");
            for aside in aside_nodes {
                fn_section.children.push(XmlNodeMut::Element(aside));
            }
            body.children.push(XmlNodeMut::Element(fn_section));
        }
    }

    // 3. Append chapter notes section
    if !notes.is_empty() {
        let mut notes_section = XmlEl::new("section");
        notes_section.set_attr("class", "aperire-chapter-notes");
        let mut h3 = XmlEl::new("h3");
        h3.set_text(payload.effective_chapter_notes_heading());
        notes_section.children.push(XmlNodeMut::Element(h3));
        for note in notes {
            let mut article = XmlEl::new("article");
            let t = note.title.trim();
            if !t.is_empty() {
                let mut h4 = XmlEl::new("h4");
                h4.set_text(t);
                article.children.push(XmlNodeMut::Element(h4));
            }
            append_text_paragraphs(&mut article, note.content.trim());
            notes_section.children.push(XmlNodeMut::Element(article));
        }
        body.children.push(XmlNodeMut::Element(notes_section));
    }

    let mut out = String::from("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    root.write_xml(&mut out, 0);
    out.push('\n');
    Ok(out)
}

fn append_text_paragraphs(parent: &mut XmlEl, text: &str) {
    let mut added = false;
    for line in text.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let mut p = XmlEl::new("p");
        p.set_text(trimmed);
        parent.children.push(XmlNodeMut::Element(p));
        added = true;
    }
    if !added && !text.trim().is_empty() {
        let mut p = XmlEl::new("p");
        p.set_text(text.trim());
        parent.children.push(XmlNodeMut::Element(p));
    }
}

fn extract_target_anchor_id(fn_item: &ExportFootnoteItem) -> Option<String> {
    if let Some(id) = fn_item
        .native_anchor_id
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        return Some(id.to_owned());
    }
    let key = fn_item.native_key.as_deref()?;
    let rest = key.strip_prefix("href:#")?;
    let id = rest.split('@').next().unwrap_or(rest).trim();
    (!id.is_empty()).then(|| id.to_owned())
}

fn parse_inline_occ(native_key: Option<&str>) -> Option<usize> {
    let rest = native_key?.strip_prefix("inline:")?;
    let occ_str = rest.split(':').next()?;
    occ_str.parse::<usize>().ok()
}

fn apply_native_footnote_override(body: &mut XmlEl, fn_item: &ExportFootnoteItem) {
    if let Some(target_id) = extract_target_anchor_id(fn_item)
        && replace_element_body_by_id(body, &target_id, fn_item.content.trim())
    {
        return;
    }
    if let Some(target_occ) = parse_inline_occ(fn_item.native_key.as_deref()) {
        let mut seen = 0usize;
        let _ =
            update_inline_footnote_attr_by_occ(body, target_occ, &mut seen, fn_item.content.trim());
    }
}

fn replace_element_body_by_id(el: &mut XmlEl, target_id: &str, new_text: &str) -> bool {
    if el.attr("id") == Some(target_id) {
        let backlinks: Vec<XmlNodeMut> = el
            .children
            .iter()
            .filter(|n| match n {
                XmlNodeMut::Element(child) if child.local_name().eq_ignore_ascii_case("a") => {
                    child
                        .attr_local("type")
                        .is_some_and(|t| t.contains("backlink"))
                        || child.attr("role") == Some("doc-backlink")
                }
                _ => false,
            })
            .cloned()
            .collect();
        el.children.clear();
        append_text_paragraphs(el, new_text);
        el.children.extend(backlinks);
        return true;
    }
    for ch in &mut el.children {
        if let XmlNodeMut::Element(child) = ch
            && replace_element_body_by_id(child, target_id, new_text)
        {
            return true;
        }
    }
    false
}

fn is_inline_footnote_xml_el(el: &XmlEl) -> bool {
    el.attr("data-footnote").is_some()
        || el.attr("data-note").is_some()
        || el.attr("zy-footnote").is_some()
        || el.attr("data-wr-footernote").is_some()
}

fn update_inline_footnote_attr_by_occ(
    el: &mut XmlEl,
    target_occ: usize,
    seen: &mut usize,
    new_text: &str,
) -> bool {
    if is_inline_footnote_xml_el(el) {
        if *seen == target_occ {
            for attr_name in [
                "data-footnote",
                "zy-footnote",
                "data-wr-footernote",
                "data-note",
            ] {
                if el.attr(attr_name).is_some() {
                    el.set_attr(attr_name, new_text);
                    return true;
                }
            }
            el.set_attr("data-footnote", new_text);
            return true;
        }
        *seen += 1;
    }
    for ch in &mut el.children {
        if let XmlNodeMut::Element(child) = ch
            && update_inline_footnote_attr_by_occ(child, target_occ, seen, new_text)
        {
            return true;
        }
    }
    false
}

fn apply_native_footnote_delete(body: &mut XmlEl, fn_item: &ExportFootnoteItem) {
    if let Some(target_id) = extract_target_anchor_id(fn_item) {
        let target_href = format!("#{target_id}");
        strip_anchor_noteref(body, &target_href);
    }
}

fn strip_anchor_noteref(el: &mut XmlEl, target_href: &str) {
    let mut i = 0;
    while i < el.children.len() {
        let action = match &el.children[i] {
            XmlNodeMut::Element(child)
                if child.local_name().eq_ignore_ascii_case("a")
                    && child.attr("href").map(str::trim) == Some(target_href) =>
            {
                let text = child.text_content();
                let trimmed = text.trim();
                let has_img = child.child_el("img").is_some();
                if has_img || trimmed.chars().count() <= 4 {
                    Some(false) // remove entire badge/icon trigger
                } else {
                    Some(true) // unwrap phrase anchor, keep text children
                }
            }
            _ => None,
        };
        match action {
            Some(false) => {
                el.children.remove(i);
            }
            Some(true) => {
                if let XmlNodeMut::Element(removed) = el.children.remove(i) {
                    let count = removed.children.len();
                    for (offset, inner) in removed.children.into_iter().enumerate() {
                        el.children.insert(i + offset, inner);
                    }
                    i += count;
                }
            }
            None => {
                if let XmlNodeMut::Element(child) = &mut el.children[i] {
                    strip_anchor_noteref(child, target_href);
                }
                i += 1;
            }
        }
    }
}

struct XmlTextSpan {
    path: Vec<usize>,
    char_start: usize,
    char_end: usize,
}

fn collect_xml_text_spans(
    el: &XmlEl,
    path: &mut Vec<usize>,
    out_spans: &mut Vec<XmlTextSpan>,
    out_text: &mut String,
    char_cursor: &mut usize,
) {
    let local = el.local_name();
    if local.eq_ignore_ascii_case("script")
        || local.eq_ignore_ascii_case("style")
        || local.eq_ignore_ascii_case("rt")
        || local.eq_ignore_ascii_case("rp")
    {
        return;
    }
    for (idx, child) in el.children.iter().enumerate() {
        path.push(idx);
        match child {
            XmlNodeMut::Text(t) if !t.is_empty() => {
                let len_chars = t.chars().count();
                out_spans.push(XmlTextSpan {
                    path: path.clone(),
                    char_start: *char_cursor,
                    char_end: *char_cursor + len_chars,
                });
                out_text.push_str(t);
                *char_cursor += len_chars;
            }
            XmlNodeMut::Element(child_el) => {
                collect_xml_text_spans(child_el, path, out_spans, out_text, char_cursor);
            }
            _ => {}
        }
        path.pop();
    }
}

fn char_idx_to_byte_idx(s: &str, char_idx: usize) -> usize {
    s.char_indices()
        .nth(char_idx)
        .map_or(s.len(), |(byte_idx, _)| byte_idx)
}

fn locate_custom_quote_end_char(full_text: &str, item: &ExportFootnoteItem) -> Option<usize> {
    let quote = item.quote.trim();
    if quote.is_empty() {
        return None;
    }
    let prefix = item.text_prefix.as_str();
    let suffix = item.text_suffix.as_str();
    let hint_char = item.start_char_offset.and_then(|v| usize::try_from(v).ok());

    let mut best_end_char: Option<usize> = None;
    let mut best_score: i64 = -1;
    let mut search_byte = 0usize;

    while search_byte <= full_text.len() {
        let Some(rel_byte) = full_text[search_byte..].find(quote) else {
            break;
        };
        let match_byte = search_byte + rel_byte;
        let match_end_byte = match_byte + quote.len();
        let before = &full_text[..match_byte];
        let after = &full_text[match_end_byte..];

        let mut score: i64 = 1;
        if !prefix.is_empty() {
            if before.ends_with(prefix) {
                score += 100;
            } else {
                let tail: String = prefix
                    .chars()
                    .rev()
                    .take(8)
                    .collect::<Vec<_>>()
                    .into_iter()
                    .rev()
                    .collect();
                if !tail.is_empty() && before.ends_with(&tail) {
                    score += 40;
                }
            }
        }
        if !suffix.is_empty() {
            if after.starts_with(suffix) {
                score += 100;
            } else {
                let head: String = suffix.chars().take(8).collect();
                if !head.is_empty() && after.starts_with(&head) {
                    score += 40;
                }
            }
        }
        let start_char = before.chars().count();
        if let Some(hint) = hint_char {
            let dist = start_char.abs_diff(hint) as i64;
            score += (20 - dist / 20).max(0);
        }
        if score > best_score {
            best_score = score;
            best_end_char = Some(start_char + quote.chars().count());
        }
        search_byte = match_byte
            + full_text[match_byte..]
                .chars()
                .next()
                .map_or(1, char::len_utf8);
    }

    best_end_char
}

fn insert_custom_noteref_in_body(
    body: &mut XmlEl,
    item: &ExportFootnoteItem,
    ref_id: &str,
    fn_id: &str,
    marker: &str,
) -> bool {
    let mut path = Vec::new();
    let mut spans = Vec::new();
    let mut full_text = String::new();
    let mut cursor = 0usize;
    collect_xml_text_spans(body, &mut path, &mut spans, &mut full_text, &mut cursor);

    let Some(end_char) = locate_custom_quote_end_char(&full_text, item) else {
        return false;
    };
    let Some(target_span) = spans
        .iter()
        .find(|s| end_char > s.char_start && end_char <= s.char_end)
    else {
        return false;
    };
    let local_char_offset = end_char - target_span.char_start;

    let Some((&leaf_idx, parent_path)) = target_span.path.split_last() else {
        return false;
    };
    let mut parent = body;
    for &step in parent_path {
        match parent.children.get_mut(step) {
            Some(XmlNodeMut::Element(el)) => parent = el,
            _ => return false,
        }
    }

    let original_text = match parent.children.get(leaf_idx) {
        Some(XmlNodeMut::Text(t)) => t.clone(),
        _ => return false,
    };
    let split_byte = char_idx_to_byte_idx(&original_text, local_char_offset);
    let head = original_text[..split_byte].to_owned();
    let tail = original_text[split_byte..].to_owned();

    let mut noteref = XmlEl::new("a");
    noteref.set_attr("class", "aperire-noteref");
    noteref.set_attr("epub:type", "noteref");
    noteref.set_attr("role", "doc-noteref");
    noteref.set_attr("id", ref_id);
    noteref.set_attr("href", format!("#{fn_id}"));
    noteref.set_text(marker);

    parent.children[leaf_idx] = XmlNodeMut::Text(head);
    parent
        .children
        .insert(leaf_idx + 1, XmlNodeMut::Element(noteref));
    if !tail.is_empty() {
        parent.children.insert(leaf_idx + 2, XmlNodeMut::Text(tail));
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::parser::epub::archive::EpubArchive;
    use crate::parser::epub::toc::parse_epub;
    use crate::parser::fb2::Fb2Archive;

    #[test]
    fn epub_opf_patch_handles_epub3_metadata_and_cover() {
        let raw_opf = r#"<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier>
    <dc:title>Old Title</dc:title>
    <dc:creator>Old Author</dc:creator>
    <dc:language>en</dc:language>
  </metadata>
  <manifest>
    <item id="oldcov" href="old.jpg" media-type="image/jpeg" properties="cover-image"/>
    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine><itemref idref="ch1"/></spine>
</package>"#;

        let req = EpubInjectRequest {
            metadata: ExportBookMetadata {
                title: "Dune".to_owned(),
                subtitle: Some("Book One".to_owned()),
                authors: vec!["Frank Herbert".to_owned()],
                series: Some("Dune Chronicles".to_owned()),
                series_position: Some(1.0),
                isbn: Some("978-0-441-17271-9".to_owned()),
                ..Default::default()
            },
            dirty_fields: vec![
                "title".to_owned(),
                "author".to_owned(),
                "series".to_owned(),
                "isbn".to_owned(),
            ],
            modified_iso_utc: "2026-12-28T05:00:00Z".to_owned(),
            annotations: None,
        };

        let patched = patch_epub_opf_xml(raw_opf, &req, Some(INJECTED_COVER_FILENAME)).unwrap();
        assert!(patched.contains(">Dune</dc:title>"));
        assert!(patched.contains(">Book One</dc:title>"));
        assert!(patched.contains(">Frank Herbert</dc:creator>"));
        assert!(patched.contains("urn:isbn:9780441172719"));
        assert!(patched.contains("belongs-to-collection"));
        assert!(patched.contains("aperire-cover.jpg"));
        assert!(patched.contains("2026-12-28T05:00:00Z"));
        assert!(
            !patched.contains(r#"href="old.jpg" media-type="image/jpeg" properties="cover-image""#)
        );
    }

    #[test]
    fn fb2_surgical_patch_preserves_body_and_binary_untouched() {
        let raw_fb2 = r#"<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
  <description>
    <title-info>
      <author><first-name>Old</first-name><last-name>Writer</last-name></author>
      <book-title>Old Book</book-title>
      <lang>ru</lang>
    </title-info>
  </description>
  <body><section><p>Untouched Body Text</p></section></body>
  <binary id="cover.jpg" content-type="image/jpeg">AAAA/BBB+CCC==</binary>
</FictionBook>"#;

        let req = Fb2InjectRequest {
            metadata: ExportBookMetadata {
                title: "Updated Title".to_owned(),
                authors: vec!["Jane Doe".to_owned()],
                series: Some("Chronicles".to_owned()),
                series_position: Some(2.0),
                publisher: Some("Aperire Press".to_owned()),
                ..Default::default()
            },
            dirty_fields: vec![
                "title".to_owned(),
                "author".to_owned(),
                "series".to_owned(),
                "publisher".to_owned(),
            ],
        };

        let patched = patch_fb2_bytes(raw_fb2.as_bytes(), &req).unwrap();
        let text = String::from_utf8(patched.clone()).unwrap();
        assert!(text.contains("Untouched Body Text"));
        assert!(text.contains("AAAA/BBB+CCC=="));
        let parsed = Fb2Archive::open_source(Arc::new(crate::parser::MemorySource::new(patched)))
            .unwrap()
            .parse_book("fallback");
        assert_eq!(parsed.title, "Updated Title");
        assert_eq!(parsed.author.as_deref(), Some("Jane Doe"));
        assert_eq!(parsed.series.as_deref(), Some("Chronicles"));
        assert_eq!(parsed.series_position, Some(2.0));
        assert_eq!(parsed.publisher.as_deref(), Some("Aperire Press"));
    }

    #[test]
    fn txt_to_epub_exports_parseable_epub3() {
        let dir = std::env::temp_dir().join("aperire_export_txt_test");
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let txt_file = dir.join("novel.txt");
        fs::write(
            &txt_file,
            "第一章 启程\n这是第一段内容。\n第二段内容。\n\n第二章 抵达\n新的旅程开始了。\n",
        )
        .unwrap();
        let epub_file = dir.join("novel.epub");

        let req = TxtToEpubRequest {
            book_uuid: "12345678-1234-1234-1234-1234567890ab".to_owned(),
            charset: "UTF-8".to_owned(),
            modified_iso_utc: "2026-12-28T05:00:00Z".to_owned(),
            metadata: ExportBookMetadata {
                title: "星海漫游".to_owned(),
                authors: vec!["测试作者".to_owned()],
                language: Some("zh-CN".to_owned()),
                ..Default::default()
            },
            chapters: vec![],
            annotations: None,
        };
        export_txt_to_epub_file(&txt_file, &epub_file, &req, None).unwrap();

        let archive = EpubArchive::open_file(&epub_file).unwrap();
        let parsed = parse_epub(&archive, "fallback").unwrap();
        assert_eq!(parsed.title, "星海漫游");
        assert_eq!(parsed.author.as_deref(), Some("测试作者"));
        assert_eq!(parsed.chapters.len(), 2);

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn epub_annotation_patch_injects_custom_footnotes_overrides_native_and_appends_notes() {
        let raw_xhtml = r##"<?xml version="1.0" encoding="utf-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
  <head><title>Chapter 1</title></head>
  <body>
    <p>古老的星象仪指向北方<a epub:type="noteref" href="#fn1">[1]</a>，群星闪烁。</p>
    <p>另一处原书词注<a epub:type="noteref" href="#fn2">专有名词解释</a>继续前行。</p>
    <aside id="fn1" epub:type="footnote"><p>旧版原书注释</p></aside>
    <aside id="fn2" epub:type="footnote"><p>待删除注释</p></aside>
  </body>
</html>"##;

        let annotations = ExportAnnotationsPayload {
            footnotes: vec![
                ExportFootnoteItem {
                    chapter_index: 0,
                    op: "CUSTOM".to_owned(),
                    quote: "星象仪".to_owned(),
                    text_prefix: "古老的".to_owned(),
                    text_suffix: "指向北方".to_owned(),
                    content: "古代观星仪器".to_owned(),
                    ..Default::default()
                },
                ExportFootnoteItem {
                    chapter_index: 0,
                    op: "OVERRIDE".to_owned(),
                    native_key: Some("href:#fn1".to_owned()),
                    native_anchor_id: Some("fn1".to_owned()),
                    content: "修订后的原书注释".to_owned(),
                    ..Default::default()
                },
                ExportFootnoteItem {
                    chapter_index: 0,
                    op: "DELETE".to_owned(),
                    native_key: Some("href:#fn2".to_owned()),
                    native_anchor_id: Some("fn2".to_owned()),
                    ..Default::default()
                },
            ],
            notes: vec![ExportBookNoteItem {
                chapter_index: Some(0),
                title: "本章小结".to_owned(),
                content: "伏笔埋得很自然。".to_owned(),
                ..Default::default()
            }],
            chapter_notes_heading: "章节笔记".to_owned(),
            book_notes_heading: "全书笔记".to_owned(),
            footnote_marker: "注".to_owned(),
        };

        let fns: Vec<&ExportFootnoteItem> = annotations.footnotes.iter().collect();
        let notes: Vec<&ExportBookNoteItem> = annotations.notes.iter().collect();
        let patched =
            patch_chapter_xhtml_with_annotations(raw_xhtml, &fns, &notes, &annotations).unwrap();

        // 验证重新解析为严格 XML 无报错
        let reparsed = parse_xml_document(&patched).unwrap();
        assert_eq!(reparsed.local_name(), "html");
        assert!(patched.contains("epub:type=\"noteref\""));
        assert!(patched.contains("古代观星仪器"));
        assert!(patched.contains("修订后的原书注释"));
        assert!(!patched.contains("旧版原书注释"));
        assert!(patched.contains("专有名词解释"));
        assert!(!patched.contains("href=\"#fn2\""));
        assert!(patched.contains("本章小结"));
        assert!(patched.contains("伏笔埋得很自然。"));
    }

    #[test]
    fn txt_to_epub_with_annotations_creates_chapter_footnotes_and_book_notes_appendix() {
        let dir = std::env::temp_dir().join("aperire_export_txt_notes_test");
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let txt_file = dir.join("annotated.txt");
        fs::write(&txt_file, "第一章 初见\n星海在窗外流动。\n").unwrap();
        let epub_file = dir.join("annotated.epub");

        let req = TxtToEpubRequest {
            book_uuid: "22345678-1234-1234-1234-1234567890ab".to_owned(),
            charset: "UTF-8".to_owned(),
            modified_iso_utc: "2026-12-28T05:00:00Z".to_owned(),
            metadata: ExportBookMetadata {
                title: "星海笔记".to_owned(),
                language: Some("zh-CN".to_owned()),
                ..Default::default()
            },
            chapters: vec![],
            annotations: Some(ExportAnnotationsPayload {
                footnotes: vec![ExportFootnoteItem {
                    chapter_index: 0,
                    op: "CUSTOM".to_owned(),
                    quote: "星海".to_owned(),
                    text_suffix: "在窗外流动。".to_owned(),
                    content: "象征未知世界".to_owned(),
                    ..Default::default()
                }],
                notes: vec![ExportBookNoteItem {
                    chapter_index: None,
                    title: "总评".to_owned(),
                    content: "节奏克制优美。".to_owned(),
                    ..Default::default()
                }],
                chapter_notes_heading: "章节笔记".to_owned(),
                book_notes_heading: "全书笔记".to_owned(),
                footnote_marker: "注".to_owned(),
            }),
        };

        export_txt_to_epub_file(&txt_file, &epub_file, &req, None).unwrap();
        let archive = EpubArchive::open_file(&epub_file).unwrap();
        let parsed = parse_epub(&archive, "fallback").unwrap();
        // 原 1 章 + 1 附录全书笔记章
        assert_eq!(parsed.chapters.len(), 2);
        assert_eq!(parsed.chapters[1].title, "全书笔记");

        let _ = fs::remove_dir_all(&dir);
    }
}
