use aperire_domain::{
    AperireError, CORE_PROTOCOL_VERSION, Chapter, ChapterBundlePayload, FontClassification,
    ParsedBook, ParserVersions, TocNode,
};
use aperire_parser::archive::{BookArchive, BookIllustration};
use aperire_parser::charset::is_valid_utf8;
use aperire_parser::chinese::{
    ChineseConversionMode, convert_chinese_html, convert_chinese_text,
};
use aperire_parser::epub::archive::EpubArchive;
use aperire_parser::epub::metadata::{clean_description, extract_creators_from_names};
use aperire_parser::epub::toc::{parse_epub, read_epub_cover_bytes};
use aperire_parser::fb2::Fb2Archive;
use aperire_parser::image_header::parse_image_dimensions;
use aperire_parser::mobi::archive::MobiArchive;
use aperire_parser::opentype::{parse_opentype_bytes, parse_opentype_file};
use aperire_parser::pipeline::{
    ChapterPipeline, aggregate_book_illustrations as core_aggregate_illustrations,
    extract_archive_chapter_blocks, extract_archive_chapter_snippet,
    extract_html_blocks as core_extract_html_blocks,
    extract_html_visible_snippet as core_extract_html_visible_snippet,
    normalize_raw_chapter_html as core_normalize_raw_chapter_html,
    rebase_root_absolute_css_urls as core_rebase_root_absolute_css_urls,
    sanitize_css as core_sanitize_css,
};
use aperire_parser::search::{
    ChapterSearchResult, SearchMatch, SearchOptions, search_archive_chapters, search_txt_chapters,
};
use aperire_parser::txt;
use aperire_parser::zip_reader::{
    ZipArchive, ZipEntryPatch, repackage_zip_file as core_repackage_zip_file,
};
use aperire_parser::{AssetStream, FileSource, MemorySource, RandomAccessSource};
use std::fs::File;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::path::Path;
use std::sync::{Arc, Mutex};
use thiserror::Error;

uniffi::setup_scaffolding!();

#[derive(Debug, Error, uniffi::Error)]
pub enum AperireFfiError {
    #[error("unsupported format: {detail}")]
    UnsupportedFormat { detail: String },
    #[error("drm protected: {detail}")]
    DrmProtected { detail: String },
    #[error("corrupted content: {detail}")]
    CorruptedContent { detail: String },
    #[error("entry not found: {detail}")]
    EntryNotFound { detail: String },
    #[error("io error: {detail}")]
    Io { detail: String },
    #[error("cancelled")]
    Cancelled,
    #[error("internal panic: {detail}")]
    InternalPanic { detail: String },
}

impl From<AperireError> for AperireFfiError {
    fn from(value: AperireError) -> Self {
        match value {
            AperireError::UnsupportedFormat(detail) => Self::UnsupportedFormat { detail },
            AperireError::DrmProtected(detail) => Self::DrmProtected { detail },
            AperireError::CorruptedContent(detail) => Self::CorruptedContent { detail },
            AperireError::EntryNotFound(detail) => Self::EntryNotFound { detail },
            AperireError::Io(detail) => Self::Io { detail },
            AperireError::Cancelled => Self::Cancelled,
        }
    }
}

fn guard_ffi<T, F>(f: F) -> Result<T, AperireFfiError>
where
    F: FnOnce() -> Result<T, AperireFfiError>,
{
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(res) => res,
        Err(payload) => {
            let detail = if let Some(s) = payload.downcast_ref::<&str>() {
                (*s).to_owned()
            } else if let Some(s) = payload.downcast_ref::<String>() {
                s.clone()
            } else {
                "unknown panic".to_owned()
            };
            Err(AperireFfiError::InternalPanic { detail })
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct CoreVersions {
    pub protocol_version: u32,
    pub core_version: String,
    pub epub_parser_version: u32,
    pub mobi_parser_version: u32,
    pub fb2_parser_version: u32,
    pub txt_parser_version: u32,
}

#[uniffi::export]
pub fn get_core_versions() -> CoreVersions {
    CoreVersions {
        protocol_version: CORE_PROTOCOL_VERSION,
        core_version: env!("CARGO_PKG_VERSION").to_owned(),
        epub_parser_version: ParserVersions::EPUB,
        mobi_parser_version: ParserVersions::MOBI,
        fb2_parser_version: ParserVersions::FB2,
        txt_parser_version: ParserVersions::TXT,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiFontClassification {
    Serif,
    SansSerif,
    Monospace,
    Script,
    Display,
}

impl From<FontClassification> for FfiFontClassification {
    fn from(value: FontClassification) -> Self {
        match value {
            FontClassification::Serif => Self::Serif,
            FontClassification::SansSerif => Self::SansSerif,
            FontClassification::Monospace => Self::Monospace,
            FontClassification::Script => Self::Script,
            FontClassification::Display => Self::Display,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiFontMetadata {
    pub family_name: Option<String>,
    pub full_name: Option<String>,
    pub classification: Option<FfiFontClassification>,
    pub is_variable: bool,
    pub min_weight: u32,
    pub max_weight: u32,
    pub native_weight: u32,
}

impl From<aperire_domain::ParsedFontMetadata> for FfiFontMetadata {
    fn from(m: aperire_domain::ParsedFontMetadata) -> Self {
        Self {
            family_name: m.family_name,
            full_name: m.full_name,
            classification: m.classification.map(Into::into),
            is_variable: m.is_variable,
            min_weight: m.min_weight,
            max_weight: m.max_weight,
            native_weight: m.native_weight,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiChineseConversionMode {
    None,
    ToSimplified,
    ToTraditional,
}

impl From<FfiChineseConversionMode> for ChineseConversionMode {
    fn from(value: FfiChineseConversionMode) -> Self {
        match value {
            FfiChineseConversionMode::None => Self::None,
            FfiChineseConversionMode::ToSimplified => Self::ToSimplified,
            FfiChineseConversionMode::ToTraditional => Self::ToTraditional,
        }
    }
}

#[uniffi::export]
pub fn parse_font_metadata_file(path: String) -> Result<FfiFontMetadata, AperireFfiError> {
    guard_ffi(|| Ok(parse_opentype_file(Path::new(&path)).into()))
}

#[uniffi::export]
pub fn parse_font_metadata_bytes(bytes: Vec<u8>) -> Result<FfiFontMetadata, AperireFfiError> {
    guard_ffi(|| Ok(parse_opentype_bytes(&bytes).into()))
}

#[uniffi::export]
pub fn convert_script_text(
    text: String,
    mode: FfiChineseConversionMode,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(convert_chinese_text(&text, mode.into())))
}

#[uniffi::export]
pub fn convert_script_html(
    html: String,
    mode: FfiChineseConversionMode,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(convert_chinese_html(&html, mode.into())))
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiChapter {
    pub index: i32,
    pub title: String,
    pub start_byte_offset: i64,
    pub byte_length: i64,
    pub resource_path: Option<String>,
    pub char_count: i64,
    pub anchor_id: Option<String>,
}

impl From<Chapter> for FfiChapter {
    fn from(c: Chapter) -> Self {
        Self {
            index: c.index,
            title: c.title,
            start_byte_offset: c.start_byte_offset,
            byte_length: c.byte_length,
            resource_path: c.resource_path,
            char_count: c.char_count,
            anchor_id: c.anchor_id,
        }
    }
}

impl From<FfiChapter> for Chapter {
    fn from(c: FfiChapter) -> Self {
        Self {
            index: c.index,
            title: c.title,
            start_byte_offset: c.start_byte_offset,
            byte_length: c.byte_length,
            resource_path: c.resource_path,
            char_count: c.char_count,
            anchor_id: c.anchor_id,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiTocNode {
    pub id: String,
    pub title: String,
    pub level: i32,
    pub target_chapter_index: Option<i32>,
    pub target_anchor: Option<String>,
    pub children: Vec<FfiTocNode>,
}

impl From<TocNode> for FfiTocNode {
    fn from(n: TocNode) -> Self {
        Self {
            id: n.id,
            title: n.title,
            level: n.level,
            target_chapter_index: n.target_chapter_index,
            target_anchor: n.target_anchor,
            children: n.children.into_iter().map(Into::into).collect(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiParsedBook {
    pub title: String,
    pub format: String,
    pub charset: String,
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub description: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f32>,
    pub book_uuid: Option<String>,
    pub word_count: i64,
    pub cover_path: Option<String>,
    pub original_title: Option<String>,
    pub title_sort: Option<String>,
    pub author_sort: Option<String>,
    pub subtitle: Option<String>,
    pub illustrator: Option<String>,
    pub illustrators: Vec<String>,
    pub translator: Option<String>,
    pub translators: Vec<String>,
    pub publisher: Option<String>,
    pub publish_date: Option<String>,
    pub extent: Option<String>,
    pub publication_type: Option<String>,
    pub source_url: Option<String>,
    pub isbn: Option<String>,
    pub language: Option<String>,
    pub subjects: Option<String>,
    pub subject_list: Vec<String>,
    pub rights: Option<String>,
    pub page_progression_direction: Option<String>,
    pub primary_writing_mode: Option<String>,
    pub chapters: Vec<FfiChapter>,
    pub toc_tree: Vec<FfiTocNode>,
}

impl From<ParsedBook> for FfiParsedBook {
    fn from(b: ParsedBook) -> Self {
        Self {
            title: b.title,
            format: b.format,
            charset: b.charset,
            author: b.author,
            authors: b.authors,
            description: b.description,
            series: b.series,
            series_position: b.series_position,
            book_uuid: b.book_uuid,
            word_count: b.word_count,
            cover_path: b.cover_path,
            original_title: b.original_title,
            title_sort: b.title_sort,
            author_sort: b.author_sort,
            subtitle: b.subtitle,
            illustrator: b.illustrator,
            illustrators: b.illustrators,
            translator: b.translator,
            translators: b.translators,
            publisher: b.publisher,
            publish_date: b.publish_date,
            extent: b.extent,
            publication_type: b.publication_type,
            source_url: b.source_url,
            isbn: b.isbn,
            language: b.language,
            subjects: b.subjects,
            subject_list: b.subject_list,
            rights: b.rights,
            page_progression_direction: b.page_progression_direction,
            primary_writing_mode: b.primary_writing_mode,
            chapters: b.chapters.into_iter().map(Into::into).collect(),
            toc_tree: b.toc_tree.into_iter().map(Into::into).collect(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiChapterBundle {
    pub chapter_index: i32,
    pub external_css_urls: Vec<String>,
    pub inline_css: String,
    pub body_classes: Vec<String>,
    pub section_html: String,
    pub is_fixed_layout: bool,
    pub viewport_width: i32,
    pub viewport_height: i32,
}

impl From<ChapterBundlePayload> for FfiChapterBundle {
    fn from(p: ChapterBundlePayload) -> Self {
        Self {
            chapter_index: p.chapter_index,
            external_css_urls: p.external_css_urls,
            inline_css: p.inline_css,
            body_classes: p.body_classes,
            section_html: p.section_html,
            is_fixed_layout: p.is_fixed_layout,
            viewport_width: p.viewport_width,
            viewport_height: p.viewport_height,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiBookIllustration {
    pub path: String,
    pub chapter_index: i32,
    pub chapter_title: String,
    pub alt: Option<String>,
    pub width: i32,
    pub height: i32,
    pub block_index: i32,
}

impl From<BookIllustration> for FfiBookIllustration {
    fn from(i: BookIllustration) -> Self {
        Self {
            path: i.path,
            chapter_index: i.chapter_index,
            chapter_title: i.chapter_title,
            alt: i.alt,
            width: i.width,
            height: i.height,
            block_index: i.block_index,
        }
    }
}

impl From<FfiBookIllustration> for BookIllustration {
    fn from(i: FfiBookIllustration) -> Self {
        Self {
            path: i.path,
            chapter_index: i.chapter_index,
            chapter_title: i.chapter_title,
            alt: i.alt,
            width: i.width,
            height: i.height,
            block_index: i.block_index,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiSplitHref {
    pub path: String,
    pub fragment: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiImageDimensions {
    pub width: u32,
    pub height: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiExtractedCreators {
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub illustrator: Option<String>,
    pub illustrators: Vec<String>,
    pub translator: Option<String>,
    pub translators: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiZipEntryPatch {
    pub name: String,
    pub data: Vec<u8>,
    pub stored: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiTxtChaptersResult {
    pub chapters: Vec<FfiChapter>,
    pub word_count: i64,
    pub toc_tree: Vec<FfiTocNode>,
}

// ---------------------------------------------------------------------------
// Unified Polymorphic Book Archive (EPUB / MOBI / AZW3 / AZW / FB2)
// ---------------------------------------------------------------------------

enum ArchiveInner {
    Epub(EpubArchive),
    Mobi(MobiArchive),
    Fb2(Fb2Archive),
}

impl ArchiveInner {
    fn as_book_archive(&self) -> &dyn BookArchive {
        match self {
            Self::Epub(a) => a,
            Self::Mobi(a) => a,
            Self::Fb2(a) => a,
        }
    }
}

/// Thread-safe, lock-free archive handle unifying EPUB, MOBI/KF8, and FB2 containers
/// together with a per-session `ChapterPipeline` image dimension cache.
#[derive(uniffi::Object)]
pub struct RustBookArchive {
    inner: ArchiveInner,
    pipeline: ChapterPipeline,
}

impl RustBookArchive {
    fn open_source(
        source: Arc<dyn RandomAccessSource>,
        format: &str,
    ) -> Result<Arc<Self>, AperireError> {
        let lower = format.trim().to_ascii_lowercase();
        let inner = match lower.as_str() {
            "epub" => ArchiveInner::Epub(EpubArchive::open_source(source)?),
            "mobi" | "azw3" | "azw" => ArchiveInner::Mobi(MobiArchive::open_source(source)?),
            "fb2" | "fb2.zip" => ArchiveInner::Fb2(Fb2Archive::open_source(source)?),
            _ => {
                return Err(AperireError::UnsupportedFormat(format!(
                    "unsupported archive format: {format}"
                )));
            }
        };
        Ok(Arc::new(Self {
            inner,
            pipeline: ChapterPipeline::new(),
        }))
    }
}

#[uniffi::export]
impl RustBookArchive {
    #[uniffi::constructor]
    pub fn open_file(path: String, format: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
            let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
            Ok(Self::open_source(source, &format)?)
        })
    }

    #[uniffi::constructor]
    pub fn open_fd(fd: i32, format: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            #[cfg(unix)]
            {
                let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_raw_fd(fd)?);
                Ok(Self::open_source(source, &format)?)
            }
            #[cfg(not(unix))]
            {
                let _ = (fd, format);
                Err(AperireFfiError::Io {
                    detail: "raw fd is only supported on Unix platforms".to_owned(),
                })
            }
        })
    }

    #[uniffi::constructor]
    pub fn open_bytes(bytes: Vec<u8>, format: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            let source: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(bytes));
            Ok(Self::open_source(source, &format)?)
        })
    }

    pub fn parse_book(
        &self,
        fallback_title: String,
        format_hint: Option<String>,
    ) -> Result<FfiParsedBook, AperireFfiError> {
        guard_ffi(|| {
            let parsed = match &self.inner {
                ArchiveInner::Epub(a) => parse_epub(a, &fallback_title)?,
                ArchiveInner::Mobi(a) => a.parse_book(&fallback_title, format_hint.as_deref()),
                ArchiveInner::Fb2(a) => a.parse_book(&fallback_title),
            };
            Ok(parsed.into())
        })
    }

    pub fn read_cover_bytes(
        &self,
        cover_path_override: Option<String>,
    ) -> Result<Option<Vec<u8>>, AperireFfiError> {
        guard_ffi(|| {
            let bytes = match &self.inner {
                ArchiveInner::Epub(a) => read_epub_cover_bytes(a, cover_path_override.as_deref()),
                ArchiveInner::Mobi(a) => a.read_cover_bytes(cover_path_override.as_deref()),
                ArchiveInner::Fb2(a) => {
                    if let Some(p) = cover_path_override
                        .as_deref()
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                    {
                        a.read_bytes_or_none(p)
                    } else {
                        a.read_cover_bytes()
                    }
                }
            };
            Ok(bytes)
        })
    }

    pub fn has_entry(&self, path: String) -> bool {
        catch_unwind(AssertUnwindSafe(|| self.inner.as_book_archive().has_entry(&path)))
            .unwrap_or(false)
    }

    pub fn read_bytes(&self, path: String) -> Result<Vec<u8>, AperireFfiError> {
        guard_ffi(|| Ok(self.inner.as_book_archive().read_bytes(&path)?))
    }

    pub fn read_bytes_or_null(&self, path: String) -> Option<Vec<u8>> {
        catch_unwind(AssertUnwindSafe(|| {
            self.inner.as_book_archive().read_bytes_or_none(&path)
        }))
        .ok()
        .flatten()
    }

    pub fn read_text(&self, path: String) -> Result<String, AperireFfiError> {
        guard_ffi(|| Ok(self.inner.as_book_archive().read_text(&path)?))
    }

    pub fn read_text_lenient(&self, path: String) -> Result<String, AperireFfiError> {
        guard_ffi(|| Ok(self.inner.as_book_archive().read_text_lenient(&path)?))
    }

    pub fn read_text_prefix(&self, path: String, max_bytes: u32) -> Result<String, AperireFfiError> {
        guard_ffi(|| {
            Ok(self
                .inner
                .as_book_archive()
                .read_text_prefix(&path, max_bytes as usize)?)
        })
    }

    pub fn split_href(&self, href: String) -> FfiSplitHref {
        let (path, fragment) = self.inner.as_book_archive().split_href(&href);
        FfiSplitHref { path, fragment }
    }

    pub fn open_entry_stream(
        &self,
        path: String,
        sanitize_css_prefix: Option<String>,
    ) -> Result<Option<Arc<AssetStreamHandle>>, AperireFfiError> {
        guard_ffi(|| {
            let archive = self.inner.as_book_archive();
            if !archive.has_entry(&path) {
                return Ok(None);
            }
            if let Some(prefix) = sanitize_css_prefix {
                let raw_css = archive.read_text_lenient(&path)?;
                let sanitized = core_sanitize_css(&raw_css);
                let bytes = core_rebase_root_absolute_css_urls(&sanitized, &prefix).into_bytes();
                Ok(Some(AssetStreamHandle::from_bytes(bytes)))
            } else {
                let stream = archive.open_entry_stream(&path)?;
                Ok(Some(AssetStreamHandle::from_stream(stream)))
            }
        })
    }

    pub fn process_chapter_bundle(
        &self,
        target_path: String,
        chapters: Vec<FfiChapter>,
        resolved_chapter: Option<FfiChapter>,
        resource_prefix: String,
    ) -> Result<FfiChapterBundle, AperireFfiError> {
        guard_ffi(|| {
            let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
            let domain_resolved: Option<Chapter> = resolved_chapter.map(Into::into);
            let bundle = self.pipeline.process_chapter_bundle(
                self.inner.as_book_archive(),
                &target_path,
                &domain_chapters,
                domain_resolved.as_ref(),
                &resource_prefix,
            )?;
            Ok(bundle.into())
        })
    }

    pub fn harvest_chapter_illustrations(
        &self,
        chapter: FfiChapter,
    ) -> Result<Vec<FfiBookIllustration>, AperireFfiError> {
        guard_ffi(|| {
            let domain_ch: Chapter = chapter.into();
            let list = self
                .pipeline
                .harvest_chapter_illustrations(self.inner.as_book_archive(), &domain_ch);
            Ok(list.into_iter().map(Into::into).collect())
        })
    }

    pub fn harvest_book_illustrations(
        &self,
        chapters: Vec<FfiChapter>,
        cover_path: Option<String>,
    ) -> Result<Vec<FfiBookIllustration>, AperireFfiError> {
        guard_ffi(|| {
            let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
            let list = self.pipeline.harvest_book_illustrations(
                self.inner.as_book_archive(),
                &domain_chapters,
                cover_path.as_deref(),
            );
            Ok(list.into_iter().map(Into::into).collect())
        })
    }

    #[allow(clippy::too_many_arguments)]
    pub fn search_chapters(
        &self,
        chapters: Vec<FfiChapter>,
        query: String,
        match_case: bool,
        whole_word: bool,
        conversion_mode: FfiChineseConversionMode,
        materialize_all: bool,
        eager_materialize_threshold: i32,
        priority_chapter_index: i32,
    ) -> Result<Vec<FfiChapterSearchResult>, AperireFfiError> {
        guard_ffi(|| {
            let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
            let results = search_archive_chapters(
                self.inner.as_book_archive(),
                &domain_chapters,
                &query,
                SearchOptions {
                    match_case,
                    whole_word,
                    conversion_mode: conversion_mode.into(),
                },
                materialize_all,
                eager_materialize_threshold,
                priority_chapter_index,
            );
            Ok(results.into_iter().map(Into::into).collect())
        })
    }

    pub fn extract_chapter_blocks(
        &self,
        chapter: FfiChapter,
        conversion_mode: FfiChineseConversionMode,
    ) -> Result<Vec<String>, AperireFfiError> {
        guard_ffi(|| {
            let domain_ch: Chapter = chapter.into();
            Ok(extract_archive_chapter_blocks(
                self.inner.as_book_archive(),
                &domain_ch,
                conversion_mode.into(),
            ))
        })
    }

    pub fn extract_chapter_snippet(
        &self,
        resource_paths: Vec<String>,
        max_length: u32,
    ) -> Result<String, AperireFfiError> {
        guard_ffi(|| {
            Ok(extract_archive_chapter_snippet(
                self.inner.as_book_archive(),
                &resource_paths,
                max_length as usize,
            ))
        })
    }

    pub fn trim_cache(&self, max_bytes: u32) {
        let _ = catch_unwind(AssertUnwindSafe(|| {
            self.inner.as_book_archive().trim_cache(max_bytes as usize);
            if max_bytes == 0 {
                self.pipeline.clear_cache();
            }
        }));
    }

    pub fn clear_pipeline_cache(&self) {
        let _ = catch_unwind(AssertUnwindSafe(|| self.pipeline.clear_cache()));
    }
}

// ---------------------------------------------------------------------------
// Full-Book Parallel Search FFI
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiBookSearchMatch {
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

impl From<SearchMatch> for FfiBookSearchMatch {
    fn from(m: SearchMatch) -> Self {
        Self {
            chapter_index: m.chapter_index,
            chapter_title: m.chapter_title,
            block_index: m.block_index,
            chapter_progress: m.chapter_progress,
            snippet: m.snippet,
            match_start_in_snippet: m.match_start_in_snippet,
            match_end_in_snippet: m.match_end_in_snippet,
            occurrence_index_in_block: m.occurrence_index_in_block,
            occurrence_index_in_chapter: m.occurrence_index_in_chapter,
        }
    }
}

#[derive(Debug, Clone, PartialEq, uniffi::Record)]
pub struct FfiChapterSearchResult {
    pub chapter_index: i32,
    pub chapter_title: String,
    pub match_count: i32,
    pub matches: Option<Vec<FfiBookSearchMatch>>,
}

impl From<ChapterSearchResult> for FfiChapterSearchResult {
    fn from(r: ChapterSearchResult) -> Self {
        Self {
            chapter_index: r.chapter_index,
            chapter_title: r.chapter_title,
            match_count: r.match_count,
            matches: r.matches.map(|v| v.into_iter().map(Into::into).collect()),
        }
    }
}

#[uniffi::export]
#[allow(clippy::too_many_arguments)]
pub fn search_txt_file(
    path: String,
    charset_name: String,
    chapters: Vec<FfiChapter>,
    query: String,
    match_case: bool,
    whole_word: bool,
    conversion_mode: FfiChineseConversionMode,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Result<Vec<FfiChapterSearchResult>, AperireFfiError> {
    guard_ffi(|| {
        let file = File::open(Path::new(&path)).map_err(|e| AperireFfiError::Io {
            detail: e.to_string(),
        })?;
        let source = FileSource::from_file(file)?;
        let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
        let results = search_txt_chapters(
            &source,
            &charset_name,
            &domain_chapters,
            &query,
            SearchOptions {
                match_case,
                whole_word,
                conversion_mode: conversion_mode.into(),
            },
            materialize_all,
            eager_materialize_threshold,
            priority_chapter_index,
        )?;
        Ok(results.into_iter().map(Into::into).collect())
    })
}

#[uniffi::export]
#[allow(clippy::too_many_arguments)]
pub fn search_txt_fd(
    fd: i32,
    charset_name: String,
    chapters: Vec<FfiChapter>,
    query: String,
    match_case: bool,
    whole_word: bool,
    conversion_mode: FfiChineseConversionMode,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Result<Vec<FfiChapterSearchResult>, AperireFfiError> {
    guard_ffi(|| {
        #[cfg(unix)]
        {
            let source = FileSource::from_raw_fd(fd)?;
            let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
            let results = search_txt_chapters(
                &source,
                &charset_name,
                &domain_chapters,
                &query,
                SearchOptions {
                    match_case,
                    whole_word,
                    conversion_mode: conversion_mode.into(),
                },
                materialize_all,
                eager_materialize_threshold,
                priority_chapter_index,
            )?;
            Ok(results.into_iter().map(Into::into).collect())
        }
        #[cfg(not(unix))]
        {
            let _ = (
                fd,
                charset_name,
                chapters,
                query,
                match_case,
                whole_word,
                conversion_mode,
                materialize_all,
                eager_materialize_threshold,
                priority_chapter_index,
            );
            Err(AperireFfiError::UnsupportedFormat {
                detail: "raw fd search is only supported on Unix platforms".to_owned(),
            })
        }
    })
}

#[uniffi::export]
#[allow(clippy::too_many_arguments)]
pub fn search_txt_bytes(
    bytes: Vec<u8>,
    charset_name: String,
    chapters: Vec<FfiChapter>,
    query: String,
    match_case: bool,
    whole_word: bool,
    conversion_mode: FfiChineseConversionMode,
    materialize_all: bool,
    eager_materialize_threshold: i32,
    priority_chapter_index: i32,
) -> Result<Vec<FfiChapterSearchResult>, AperireFfiError> {
    guard_ffi(|| {
        let source = MemorySource::new(bytes);
        let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
        let results = search_txt_chapters(
            &source,
            &charset_name,
            &domain_chapters,
            &query,
            SearchOptions {
                match_case,
                whole_word,
                conversion_mode: conversion_mode.into(),
            },
            materialize_all,
            eager_materialize_threshold,
            priority_chapter_index,
        )?;
        Ok(results.into_iter().map(Into::into).collect())
    })
}

// ---------------------------------------------------------------------------
// Pipeline / HTML / CSS / Metadata / ZIP Top-Level Helpers
// ---------------------------------------------------------------------------

#[uniffi::export]
pub fn aggregate_book_illustrations(
    chapter_illustrations: Vec<Vec<FfiBookIllustration>>,
    cover_path: Option<String>,
) -> Result<Vec<FfiBookIllustration>, AperireFfiError> {
    guard_ffi(|| {
        let nested: Vec<Vec<BookIllustration>> = chapter_illustrations
            .into_iter()
            .map(|ch| ch.into_iter().map(Into::into).collect())
            .collect();
        Ok(core_aggregate_illustrations(&nested, cover_path.as_deref())
            .into_iter()
            .map(Into::into)
            .collect())
    })
}

#[uniffi::export]
pub fn sanitize_css(css: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(core_sanitize_css(&css)))
}

#[uniffi::export]
pub fn rebase_root_absolute_css_urls(
    css: String,
    resource_prefix: String,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(core_rebase_root_absolute_css_urls(&css, &resource_prefix)))
}

#[uniffi::export]
pub fn normalize_raw_chapter_html(html: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(core_normalize_raw_chapter_html(&html)))
}

#[uniffi::export]
pub fn extract_html_blocks(
    raw_html: String,
    is_fragment: bool,
) -> Result<Vec<String>, AperireFfiError> {
    guard_ffi(|| Ok(core_extract_html_blocks(&raw_html, is_fragment)))
}

#[uniffi::export]
pub fn extract_html_visible_snippet(
    raw_html: String,
    max_length: u32,
    is_fragment: bool,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        Ok(core_extract_html_visible_snippet(
            &raw_html,
            max_length as usize,
            is_fragment,
        ))
    })
}

#[uniffi::export]
pub fn parse_image_dimensions_bytes(
    bytes: Vec<u8>,
    ext_hint: String,
) -> Option<FfiImageDimensions> {
    catch_unwind(AssertUnwindSafe(|| {
        parse_image_dimensions(&bytes, &ext_hint)
            .map(|(width, height)| FfiImageDimensions { width, height })
    }))
    .ok()
    .flatten()
}

#[uniffi::export]
pub fn clean_metadata_description(raw_html: String) -> Option<String> {
    catch_unwind(AssertUnwindSafe(|| clean_description(&raw_html)))
        .ok()
        .flatten()
}

#[uniffi::export]
pub fn extract_creators_from_names_ffi(raw_names: Vec<String>) -> FfiExtractedCreators {
    let extracted = extract_creators_from_names(&raw_names);
    FfiExtractedCreators {
        author: extracted.author,
        authors: extracted.authors,
        illustrator: extracted.illustrator,
        illustrators: extracted.illustrators,
        translator: extracted.translator,
        translators: extracted.translators,
    }
}

#[uniffi::export]
pub fn list_zip_entries_file(path: String) -> Result<Vec<String>, AperireFfiError> {
    guard_ffi(|| {
        let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        let zip = ZipArchive::open(source)?;
        Ok(zip.entry_names())
    })
}

#[uniffi::export]
pub fn list_zip_entries_fd(fd: i32) -> Result<Vec<String>, AperireFfiError> {
    guard_ffi(|| {
        #[cfg(unix)]
        {
            let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_raw_fd(fd)?);
            let zip = ZipArchive::open(source)?;
            Ok(zip.entry_names())
        }
        #[cfg(not(unix))]
        {
            let _ = fd;
            Err(AperireFfiError::Io {
                detail: "raw fd is only supported on Unix platforms".to_owned(),
            })
        }
    })
}

#[uniffi::export]
pub fn locate_epub_opf_entry_file(path: String) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| {
        let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        let zip = ZipArchive::open(source)?;
        Ok(zip.locate_epub_opf_entry_name())
    })
}

#[uniffi::export]
pub fn locate_primary_fb2_entry_file(path: String) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| {
        let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        let zip = ZipArchive::open(source)?;
        Ok(zip.locate_primary_fb2_entry_name())
    })
}

#[uniffi::export]
pub fn read_zip_entry_bytes_file(
    path: String,
    entry_name: String,
) -> Result<Option<Vec<u8>>, AperireFfiError> {
    guard_ffi(|| {
        let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        let zip = ZipArchive::open(source)?;
        let Some(entry) = zip.find_entry(&entry_name) else {
            return Ok(None);
        };
        Ok(Some(zip.read_entry_bytes(entry, 64 * 1024 * 1024)?))
    })
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiEpub3Asset {
    pub href: String,
    pub media_type: String,
    pub bytes: Vec<u8>,
    pub is_cover_image: bool,
}

#[uniffi::export]
pub fn patch_epub_opf_xml_ffi(
    raw_opf_xml: String,
    request_json: String,
    cover_manifest_href: Option<String>,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::EpubInjectRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid EPUB inject request: {e}"))
            })?;
        aperire_parser::export::patch_epub_opf_xml(
            &raw_opf_xml,
            &req,
            cover_manifest_href.as_deref(),
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn inject_epub_metadata_file_ffi(
    source_path: String,
    output_path: String,
    request_json: String,
    cover_jpeg_bytes: Option<Vec<u8>>,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::EpubInjectRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid EPUB inject request: {e}"))
            })?;
        aperire_parser::export::inject_epub_metadata_file(
            Path::new(&source_path),
            Path::new(&output_path),
            &req,
            cover_jpeg_bytes.as_deref(),
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn patch_fb2_bytes_ffi(
    raw_bytes: Vec<u8>,
    request_json: String,
) -> Result<Vec<u8>, AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::Fb2InjectRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid FB2 inject request: {e}"))
            })?;
        aperire_parser::export::patch_fb2_bytes(&raw_bytes, &req).map_err(Into::into)
    })
}

#[uniffi::export]
pub fn inject_fb2_metadata_file_ffi(
    source_path: String,
    output_path: String,
    request_json: String,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::Fb2InjectRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid FB2 inject request: {e}"))
            })?;
        aperire_parser::export::inject_fb2_metadata_file(
            Path::new(&source_path),
            Path::new(&output_path),
            &req,
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn build_epub3_file_ffi(
    request_json: String,
    assets: Vec<FfiEpub3Asset>,
    output_path: String,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::Epub3BuildRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid EPUB3 build request: {e}"))
            })?;
        let bin_assets: Vec<aperire_parser::export::Epub3BinaryAsset> = assets
            .into_iter()
            .map(|a| aperire_parser::export::Epub3BinaryAsset {
                href: a.href,
                media_type: a.media_type,
                bytes: a.bytes,
                is_cover_image: a.is_cover_image,
            })
            .collect();
        aperire_parser::export::build_epub3_file(&req, &bin_assets, Path::new(&output_path))
            .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn export_txt_to_epub_file_ffi(
    source_txt_path: String,
    output_path: String,
    request_json: String,
    cover_jpeg_bytes: Option<Vec<u8>>,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let req: aperire_parser::export::TxtToEpubRequest =
            serde_json::from_str(&request_json).map_err(|e| {
                AperireError::CorruptedContent(format!("invalid TXT->EPUB request: {e}"))
            })?;
        aperire_parser::export::export_txt_to_epub_file(
            Path::new(&source_txt_path),
            Path::new(&output_path),
            &req,
            cover_jpeg_bytes.as_deref(),
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn repackage_zip_file(
    source_path: String,
    output_path: String,
    first_stored_entry: Option<FfiZipEntryPatch>,
    skip_entries_ci: Vec<String>,
    replacements: Vec<FfiZipEntryPatch>,
    additions: Vec<FfiZipEntryPatch>,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let to_patch = |p: FfiZipEntryPatch| ZipEntryPatch {
            name: p.name,
            data: p.data,
            stored: p.stored,
        };
        let first = first_stored_entry.map(to_patch);
        let reps: Vec<ZipEntryPatch> = replacements.into_iter().map(to_patch).collect();
        let adds: Vec<ZipEntryPatch> = additions.into_iter().map(to_patch).collect();
        core_repackage_zip_file(
            Path::new(&source_path),
            Path::new(&output_path),
            first.as_ref(),
            &skip_entries_ci,
            &reps,
            &adds,
        )?;
        Ok(())
    })
}

// ---------------------------------------------------------------------------
// TXT Pipeline FFI
// ---------------------------------------------------------------------------

#[uniffi::export]
pub fn detect_txt_charset(sample_bytes: Vec<u8>) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(txt::detect_txt_charset_name(&sample_bytes).to_owned()))
}

#[uniffi::export]
pub fn check_valid_utf8(bytes: Vec<u8>) -> Result<bool, AperireFfiError> {
    guard_ffi(|| Ok(is_valid_utf8(&bytes)))
}

#[uniffi::export]
pub fn match_txt_chapter_title(line: String) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| Ok(txt::match_primary_title(&line)))
}

#[uniffi::export]
pub fn parse_txt_content_to_html(
    raw_content: String,
    chapter_index: i32,
    expected_title: Option<String>,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        Ok(txt::parse_content_to_html(
            &raw_content,
            chapter_index,
            expected_title.as_deref(),
        ))
    })
}

#[uniffi::export]
pub fn extract_txt_chapters_bytes(
    bytes: Vec<u8>,
    charset_name: String,
) -> Result<FfiTxtChaptersResult, AperireFfiError> {
    guard_ffi(|| {
        let res = txt::extract_chapters_from_bytes(&bytes, &charset_name)?;
        Ok(FfiTxtChaptersResult {
            chapters: res.chapters.into_iter().map(Into::into).collect(),
            word_count: res.word_count,
            toc_tree: res.toc_tree.into_iter().map(Into::into).collect(),
        })
    })
}

#[uniffi::export]
pub fn parse_txt_file(path: String, fallback_title: String) -> Result<FfiParsedBook, AperireFfiError> {
    guard_ffi(|| Ok(txt::parse_txt_file(Path::new(&path), &fallback_title)?.into()))
}

#[uniffi::export]
pub fn parse_txt_bytes(bytes: Vec<u8>, fallback_title: String) -> Result<FfiParsedBook, AperireFfiError> {
    guard_ffi(|| {
        let src = MemorySource::new(bytes);
        Ok(txt::parse_txt_source(&src, &fallback_title)?.into())
    })
}

#[cfg(unix)]
#[uniffi::export]
pub fn parse_txt_fd(fd: i32, fallback_title: String) -> Result<FfiParsedBook, AperireFfiError> {
    guard_ffi(|| {
        let src = FileSource::from_raw_fd(fd)?;
        Ok(txt::parse_txt_source(&src, &fallback_title)?.into())
    })
}

#[cfg(not(unix))]
#[uniffi::export]
pub fn parse_txt_fd(_fd: i32, _fallback_title: String) -> Result<FfiParsedBook, AperireFfiError> {
    Err(AperireFfiError::Io {
        detail: "raw fd is only supported on Unix platforms".to_owned(),
    })
}

/// Lock-free random-access TXT book handle backed by OS file/dup'd OwnedFd (`pread`).
#[derive(uniffi::Object)]
pub struct TxtBookHandle {
    source: Arc<dyn RandomAccessSource>,
    charset: String,
}

#[uniffi::export]
impl TxtBookHandle {
    #[uniffi::constructor]
    pub fn open_file(path: String, charset: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            let file = File::open(&path).map_err(|e| AperireError::Io(e.to_string()))?;
            let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
            Ok(Arc::new(Self { source, charset }))
        })
    }

    #[uniffi::constructor]
    pub fn open_fd(fd: i32, charset: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            #[cfg(unix)]
            {
                let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_raw_fd(fd)?);
                Ok(Arc::new(Self { source, charset }))
            }
            #[cfg(not(unix))]
            {
                let _ = (fd, charset);
                Err(AperireFfiError::Io {
                    detail: "raw fd is only supported on Unix platforms".to_owned(),
                })
            }
        })
    }

    #[uniffi::constructor]
    pub fn open_bytes(bytes: Vec<u8>, charset: String) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            let source: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(bytes));
            Ok(Arc::new(Self { source, charset }))
        })
    }

    pub fn load_chapter_html(
        &self,
        chapter_index: i32,
        chapter_title: String,
        start_byte_offset: i64,
        byte_length: i64,
    ) -> Result<String, AperireFfiError> {
        guard_ffi(|| {
            Ok(txt::load_chapter_html(
                self.source.as_ref(),
                &self.charset,
                chapter_index,
                &chapter_title,
                start_byte_offset,
                byte_length,
            )?)
        })
    }

    pub fn load_chapter_bundle(
        &self,
        chapter_index: i32,
        chapter_title: String,
        start_byte_offset: i64,
        byte_length: i64,
    ) -> Result<FfiChapterBundle, AperireFfiError> {
        guard_ffi(|| {
            Ok(txt::load_chapter_bundle(
                self.source.as_ref(),
                &self.charset,
                chapter_index,
                &chapter_title,
                start_byte_offset,
                byte_length,
            )?
            .into())
        })
    }

    pub fn load_chapter_snippet(
        &self,
        chapter_title: String,
        start_byte_offset: i64,
        byte_length: i64,
        max_length: u32,
    ) -> Result<String, AperireFfiError> {
        guard_ffi(|| {
            Ok(txt::load_chapter_snippet(
                self.source.as_ref(),
                &self.charset,
                &chapter_title,
                start_byte_offset,
                byte_length,
                max_length as usize,
            )?)
        })
    }

    pub fn extract_chapter_blocks(
        &self,
        start_byte_offset: i64,
        byte_length: i64,
        conversion_mode: FfiChineseConversionMode,
    ) -> Result<Vec<String>, AperireFfiError> {
        guard_ffi(|| {
            Ok(txt::extract_chapter_blocks(
                self.source.as_ref(),
                &self.charset,
                start_byte_offset,
                byte_length,
                conversion_mode.into(),
            )?)
        })
    }

    #[allow(clippy::too_many_arguments)]
    pub fn search_chapters(
        &self,
        chapters: Vec<FfiChapter>,
        query: String,
        match_case: bool,
        whole_word: bool,
        conversion_mode: FfiChineseConversionMode,
        materialize_all: bool,
        eager_materialize_threshold: i32,
        priority_chapter_index: i32,
    ) -> Result<Vec<FfiChapterSearchResult>, AperireFfiError> {
        guard_ffi(|| {
            let domain_chapters: Vec<Chapter> = chapters.into_iter().map(Into::into).collect();
            let results = search_txt_chapters(
                self.source.as_ref(),
                &self.charset,
                &domain_chapters,
                &query,
                SearchOptions {
                    match_case,
                    whole_word,
                    conversion_mode: conversion_mode.into(),
                },
                materialize_all,
                eager_materialize_threshold,
                priority_chapter_index,
            )?;
            Ok(results.into_iter().map(Into::into).collect())
        })
    }
}

/// Chunked pull handle for streaming WebView asset responses without whole-file FFI copies.
#[derive(uniffi::Object)]
pub struct AssetStreamHandle {
    inner: Mutex<Option<AssetStream>>,
}

impl AssetStreamHandle {
    fn from_stream(stream: AssetStream) -> Arc<Self> {
        Arc::new(Self {
            inner: Mutex::new(Some(stream)),
        })
    }
}

#[uniffi::export]
impl AssetStreamHandle {
    #[uniffi::constructor]
    pub fn from_bytes(bytes: Vec<u8>) -> Arc<Self> {
        Self::from_stream(AssetStream::from_bytes(bytes))
    }

    pub fn remaining_bytes(&self) -> Result<u64, AperireFfiError> {
        guard_ffi(|| {
            let guard = self.inner.lock().map_err(|_| AperireFfiError::InternalPanic {
                detail: "asset stream lock poisoned".to_owned(),
            })?;
            Ok(guard.as_ref().map_or(0, AssetStream::remaining_bytes))
        })
    }

    pub fn next_chunk(&self, max_bytes: u32) -> Result<Vec<u8>, AperireFfiError> {
        guard_ffi(|| {
            let mut guard = self.inner.lock().map_err(|_| AperireFfiError::InternalPanic {
                detail: "asset stream lock poisoned".to_owned(),
            })?;
            let Some(stream) = guard.as_mut() else {
                return Ok(Vec::new());
            };
            stream.next_chunk(max_bytes as usize).map_err(Into::into)
        })
    }

    pub fn release(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            *guard = None;
        }
    }
}

// ---------------------------------------------------------------------------
// Extension HTML, Formatter, Remote Metadata, and QuickJS Sandbox FFI
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiKeyValue {
    pub key: String,
    pub value: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiOnlineChapterInput {
    pub title: String,
    pub group_title: Option<String>,
    pub author_note_before: Option<String>,
    pub body_html: String,
    pub author_note_after: Option<String>,
    pub image_urls: Vec<String>,
}

impl From<FfiOnlineChapterInput> for aperire_extension::html::OnlineChapterInput {
    fn from(v: FfiOnlineChapterInput) -> Self {
        Self {
            title: v.title,
            group_title: v.group_title,
            author_note_before: v.author_note_before,
            body_html: v.body_html,
            author_note_after: v.author_note_after,
            image_urls: v.image_urls,
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiFormattedOnlineChapter {
    pub payload: FfiChapterBundle,
    pub image_url_map: Vec<FfiKeyValue>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiNdlXmlItem {
    pub title: String,
    pub volume: Option<String>,
    pub creators: Vec<String>,
    pub subjects: Vec<String>,
    pub series_title: Option<String>,
    pub publisher: Option<String>,
    pub issued: Option<String>,
    pub pub_date: Option<String>,
    pub language: Option<String>,
    pub extent: Option<String>,
    pub title_transcription: Option<String>,
    pub creator_transcription: Option<String>,
    pub link: Option<String>,
    pub isbn_candidates: Vec<String>,
}

#[uniffi::export]
pub fn extension_html_select_all(
    html: String,
    css_selector: String,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        aperire_extension::html::select_all_json(&html, &css_selector).map_err(Into::into)
    })
}

#[uniffi::export]
pub fn extension_html_select_first(
    html: String,
    css_selector: String,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        aperire_extension::html::select_first_json(&html, &css_selector).map_err(Into::into)
    })
}

#[uniffi::export]
pub fn extension_html_clean_chapter(html: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::html::clean_chapter_html(&html)))
}

#[uniffi::export]
pub fn extension_build_proxy_relative_path(remote_url: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::html::build_proxy_relative_path(&remote_url)))
}

#[uniffi::export]
pub fn extension_format_online_chapter(
    input: FfiOnlineChapterInput,
    chapter_index: i32,
    resource_prefix: String,
) -> Result<FfiFormattedOnlineChapter, AperireFfiError> {
    guard_ffi(|| {
        let domain_in: aperire_extension::html::OnlineChapterInput = input.into();
        let res = aperire_extension::html::format_online_chapter(
            &domain_in,
            chapter_index,
            &resource_prefix,
        );
        Ok(FfiFormattedOnlineChapter {
            payload: res.payload.into(),
            image_url_map: res
                .image_url_map
                .into_iter()
                .map(|(key, value)| FfiKeyValue { key, value })
                .collect(),
        })
    })
}

#[uniffi::export]
pub fn extension_count_online_readable_chars(
    input: FfiOnlineChapterInput,
) -> Result<i64, AperireFfiError> {
    guard_ffi(|| {
        let domain_in: aperire_extension::html::OnlineChapterInput = input.into();
        Ok(aperire_extension::html::count_online_readable_chars(&domain_in))
    })
}

#[uniffi::export]
pub fn extension_rewrite_html_images_for_epub(
    raw_html: String,
    url_to_href: Vec<FfiKeyValue>,
) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        let map: std::collections::HashMap<String, String> =
            url_to_href.into_iter().map(|kv| (kv.key, kv.value)).collect();
        Ok(aperire_extension::html::rewrite_html_images_for_epub(
            &raw_html, &map,
        ))
    })
}

#[uniffi::export]
pub fn extension_extract_remote_image_urls(
    input: FfiOnlineChapterInput,
) -> Result<Vec<String>, AperireFfiError> {
    guard_ffi(|| {
        let domain_in: aperire_extension::html::OnlineChapterInput = input.into();
        Ok(aperire_extension::html::extract_remote_image_urls(&domain_in))
    })
}

#[uniffi::export]
pub fn parse_ndl_opensearch_xml_ffi(xml: String) -> Result<Vec<FfiNdlXmlItem>, AperireFfiError> {
    guard_ffi(|| {
        Ok(aperire_extension::html::parse_ndl_opensearch_xml(&xml)
            .into_iter()
            .map(|it| FfiNdlXmlItem {
                title: it.title,
                volume: it.volume,
                creators: it.creators,
                subjects: it.subjects,
                series_title: it.series_title,
                publisher: it.publisher,
                issued: it.issued,
                pub_date: it.pub_date,
                language: it.language,
                extent: it.extent,
                title_transcription: it.title_transcription,
                creator_transcription: it.creator_transcription,
                link: it.link,
                isbn_candidates: it.isbn_candidates,
            })
            .collect())
    })
}

#[uniffi::export]
pub fn extract_bing_cover_meta_json_ffi(html: String) -> Result<Vec<String>, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::html::extract_bing_cover_meta_json(&html)))
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiSessionCookieCheckItem {
    pub name: String,
    pub value: String,
    pub domain: String,
    pub expires_at: i64,
}

#[uniffi::export]
pub fn parse_ndl_opensearch_candidates_ffi(xml: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::metadata::parse_ndl_opensearch_candidates_json(&xml)))
}

#[uniffi::export]
pub fn parse_openbd_enrichment_ffi(json_text: String) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::metadata::parse_openbd_enrichment_json(&json_text)))
}

#[uniffi::export]
pub fn parse_bangumi_search_ffi(json_text: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::metadata::parse_bangumi_search_json(&json_text)))
}

#[uniffi::export]
pub fn parse_bangumi_subject_detail_ffi(
    json_text: String,
) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::metadata::parse_bangumi_subject_detail_json(&json_text)))
}

#[uniffi::export]
pub fn parse_google_books_volumes_ffi(json_text: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| Ok(aperire_extension::metadata::parse_google_books_volumes_json(&json_text)))
}

#[uniffi::export]
pub fn extension_compute_added_domains(
    previous: Vec<String>,
    next: Vec<String>,
) -> Vec<String> {
    aperire_extension::security::compute_added_domains(&previous, &next)
}

#[uniffi::export]
pub fn extension_is_public_ip_bytes(ip_bytes: Vec<u8>) -> bool {
    aperire_extension::security::is_public_ip_bytes(&ip_bytes)
}

#[uniffi::export]
pub fn extension_has_satisfied_session_cookies(
    cookies: Vec<FfiSessionCookieCheckItem>,
    cookie_domains: Vec<String>,
    required_cookie_names: Vec<String>,
    now_ms: i64,
) -> bool {
    let items: Vec<aperire_extension::security::SessionCookieCheckItem> = cookies
        .into_iter()
        .map(|c| aperire_extension::security::SessionCookieCheckItem {
            name: c.name,
            value: c.value,
            domain: c.domain,
            expires_at: c.expires_at,
        })
        .collect();
    aperire_extension::security::has_satisfied_session_cookies(
        &items,
        &cookie_domains,
        &required_cookie_names,
        now_ms,
    )
}

#[uniffi::export]
pub fn fold_cjk_variants_ffi(text: String) -> String {
    aperire_domain::library::fold_cjk_variants(&text)
}

#[uniffi::export]
pub fn normalize_bookshelf_group_key_ffi(
    raw: String,
    merge_cjk_variants: bool,
    strip_creator_roles: bool,
) -> String {
    aperire_domain::library::normalize_bookshelf_group_key(
        &raw,
        merge_cjk_variants,
        strip_creator_roles,
    )
}

#[uniffi::export]
pub fn sort_bookshelf_indices_ffi(keys: Vec<String>) -> Vec<u32> {
    aperire_domain::library::sort_bookshelf_indices(&keys)
}

#[uniffi::export]
pub fn extension_is_host_allowed(host: String, allowed_domains: Vec<String>) -> bool {
    aperire_extension::security::is_host_allowed(&host, &allowed_domains)
}

#[uniffi::export]
pub fn extension_is_public_external_asset_host(host: String) -> bool {
    aperire_extension::security::is_public_external_asset_host(&host)
}

#[uniffi::export]
pub fn extension_compare_versions(a: String, b: String) -> i32 {
    aperire_extension::security::compare_extension_versions(&a, &b)
}

#[uniffi::export]
pub fn extension_sha256_hex(bytes: Vec<u8>) -> String {
    aperire_extension::security::sha256_hex(&bytes)
}

#[uniffi::export(callback_interface)]
pub trait FfiExtensionHostBridge: Send + Sync {
    fn fetch_json(&self, request_json: String) -> Result<String, AperireFfiError>;
    fn storage_get(&self, key: String) -> Option<String>;
    fn storage_set(&self, key: String, value: Option<String>);
    fn get_setting(&self, key: String) -> Option<String>;
    fn get_settings_json(&self) -> String;
    fn log(&self, level: String, message: String);
}

struct FfiHostBridgeAdapter(Box<dyn FfiExtensionHostBridge>);

impl aperire_extension::runtime::ExtensionHostBridge for FfiHostBridgeAdapter {
    fn fetch_json(&self, request_json: String) -> Result<String, String> {
        self.0.fetch_json(request_json).map_err(|e| e.to_string())
    }

    fn storage_get(&self, key: String) -> Option<String> {
        self.0.storage_get(key)
    }

    fn storage_set(&self, key: String, value: Option<String>) {
        self.0.storage_set(key, value);
    }

    fn get_setting(&self, key: String) -> Option<String> {
        self.0.get_setting(key)
    }

    fn get_settings_json(&self) -> String {
        self.0.get_settings_json()
    }

    fn log(&self, level: String, message: String) {
        self.0.log(level, message);
    }
}

#[derive(uniffi::Object)]
pub struct RustExtensionJsRuntime {
    engine: aperire_extension::runtime::ExtensionJsEngine,
}

#[uniffi::export]
impl RustExtensionJsRuntime {
    #[uniffi::constructor]
    pub fn create(
        extension_id: String,
        script_source: String,
        init_timeout_ms: u64,
        host: Box<dyn FfiExtensionHostBridge>,
    ) -> Result<Arc<Self>, AperireFfiError> {
        guard_ffi(|| {
            let engine = aperire_extension::runtime::ExtensionJsEngine::create(
                extension_id,
                script_source,
                init_timeout_ms,
                Arc::new(FfiHostBridgeAdapter(host)),
            )?;
            Ok(Arc::new(Self { engine }))
        })
    }

    pub fn dispatch_raw(
        &self,
        method: String,
        payload_json: String,
        timeout_ms: u64,
    ) -> Result<String, AperireFfiError> {
        guard_ffi(|| {
            self.engine
                .dispatch_raw(method, payload_json, timeout_ms)
                .map_err(Into::into)
        })
    }

    pub fn cancel_active(&self) {
        let _ = catch_unwind(AssertUnwindSafe(|| self.engine.cancel_active()));
    }

    pub fn shutdown(&self) {
        let _ = catch_unwind(AssertUnwindSafe(|| self.engine.close()));
    }
}

// ---------------------------------------------------------------------------
// Sync Archive (.aperire) and Cloud Protocol (S3 SigV4 / XML & WebDAV XML) FFI
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiArchiveCoverEntry {
    pub cover_hash: String,
    pub bytes: Vec<u8>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiArchiveCoverFileRef {
    pub cover_hash: String,
    pub file_path: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiReadAperireArchive {
    pub manifest_json: Option<String>,
    pub snapshot_json: String,
    pub extracted_cover_hashes: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiS3ObjectSummary {
    pub key: String,
    pub size: i64,
    pub last_modified_millis: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiS3ListObjectsV2Page {
    pub objects: Vec<FfiS3ObjectSummary>,
    pub common_prefixes: Vec<String>,
    pub is_truncated: bool,
    pub next_continuation_token: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiWebDavFileEntry {
    pub id_or_path: String,
    pub name: String,
    pub is_directory: bool,
    pub size: i64,
    pub last_modified_millis: i64,
    pub display_path: String,
}

#[uniffi::export]
pub fn write_aperire_archive_file_ffi(
    output_path: String,
    manifest_json: String,
    snapshot_json: String,
    cover_files: Vec<FfiArchiveCoverFileRef>,
    inline_covers: Vec<FfiArchiveCoverEntry>,
) -> Result<(), AperireFfiError> {
    guard_ffi(|| {
        let file_refs: Vec<aperire_sync::archive::ArchiveCoverFileRef> = cover_files
            .into_iter()
            .map(|c| aperire_sync::archive::ArchiveCoverFileRef {
                cover_hash: c.cover_hash,
                file_path: c.file_path,
            })
            .collect();
        let entries: Vec<aperire_sync::archive::ArchiveCoverEntry> = inline_covers
            .into_iter()
            .map(|c| aperire_sync::archive::ArchiveCoverEntry {
                cover_hash: c.cover_hash,
                bytes: c.bytes,
            })
            .collect();
        aperire_sync::archive::write_aperire_archive_file(
            Path::new(&output_path),
            &manifest_json,
            &snapshot_json,
            &file_refs,
            &entries,
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn read_aperire_manifest_file_ffi(path: String) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| aperire_sync::archive::read_aperire_manifest_file(Path::new(&path)).map_err(Into::into))
}

#[uniffi::export]
pub fn read_aperire_manifest_fd_ffi(fd: i32) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| {
        #[cfg(unix)]
        {
            aperire_sync::archive::read_aperire_manifest_fd(fd).map_err(Into::into)
        }
        #[cfg(not(unix))]
        {
            let _ = fd;
            Err(AperireFfiError::Io {
                detail: "raw fd is only supported on Unix platforms".to_owned(),
            })
        }
    })
}

#[uniffi::export]
pub fn read_aperire_archive_file_ffi(
    path: String,
    extract_covers: bool,
    covers_dir: String,
) -> Result<FfiReadAperireArchive, AperireFfiError> {
    guard_ffi(|| {
        let res = aperire_sync::archive::read_aperire_archive_file(
            Path::new(&path),
            extract_covers,
            Path::new(&covers_dir),
        )?;
        Ok(FfiReadAperireArchive {
            manifest_json: res.manifest_json,
            snapshot_json: res.snapshot_json,
            extracted_cover_hashes: res.extracted_cover_hashes,
        })
    })
}

#[uniffi::export]
pub fn read_aperire_archive_fd_ffi(
    fd: i32,
    extract_covers: bool,
    covers_dir: String,
) -> Result<FfiReadAperireArchive, AperireFfiError> {
    guard_ffi(|| {
        #[cfg(unix)]
        {
            let res = aperire_sync::archive::read_aperire_archive_fd(
                fd,
                extract_covers,
                Path::new(&covers_dir),
            )?;
            Ok(FfiReadAperireArchive {
                manifest_json: res.manifest_json,
                snapshot_json: res.snapshot_json,
                extracted_cover_hashes: res.extracted_cover_hashes,
            })
        }
        #[cfg(not(unix))]
        {
            let _ = (fd, extract_covers, covers_dir);
            Err(AperireFfiError::Io {
                detail: "raw fd is only supported on Unix platforms".to_owned(),
            })
        }
    })
}

#[uniffi::export]
pub fn write_aperire_archive_bytes_ffi(
    manifest_json: String,
    snapshot_json: String,
    covers: Vec<FfiArchiveCoverEntry>,
) -> Result<Vec<u8>, AperireFfiError> {
    guard_ffi(|| {
        let entries: Vec<aperire_sync::archive::ArchiveCoverEntry> = covers
            .into_iter()
            .map(|c| aperire_sync::archive::ArchiveCoverEntry {
                cover_hash: c.cover_hash,
                bytes: c.bytes,
            })
            .collect();
        aperire_sync::archive::write_aperire_archive_bytes(
            &manifest_json,
            &snapshot_json,
            &entries,
        )
        .map_err(Into::into)
    })
}

#[uniffi::export]
pub fn read_aperire_manifest_bytes_ffi(
    archive_bytes: Vec<u8>,
) -> Result<Option<String>, AperireFfiError> {
    guard_ffi(|| {
        aperire_sync::archive::read_aperire_manifest_bytes(archive_bytes).map_err(Into::into)
    })
}

#[uniffi::export]
pub fn read_aperire_archive_bytes_ffi(
    archive_bytes: Vec<u8>,
    extract_covers: bool,
    covers_dir: String,
) -> Result<FfiReadAperireArchive, AperireFfiError> {
    guard_ffi(|| {
        let res = aperire_sync::archive::read_aperire_archive_bytes(
            archive_bytes,
            extract_covers,
            Path::new(&covers_dir),
        )?;
        Ok(FfiReadAperireArchive {
            manifest_json: res.manifest_json,
            snapshot_json: res.snapshot_json,
            extracted_cover_hashes: res.extracted_cover_hashes,
        })
    })
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiBackupSnapshotSummary {
    pub version: i32,
    pub device_name: String,
    pub export_time: i64,
    pub progress_count: i32,
    pub bookmark_count: i32,
    pub category_count: i32,
    pub history_count: i32,
    pub has_settings: bool,
    pub book_count: i32,
    pub on_shelf_book_count: i32,
    pub archived_book_count: i32,
    pub cover_count: i32,
}

#[uniffi::export]
pub fn parse_snapshot_summary_ffi(
    snapshot_json: String,
) -> Result<FfiBackupSnapshotSummary, AperireFfiError> {
    guard_ffi(|| {
        let s = aperire_sync::merge::parse_snapshot_summary(&snapshot_json)?;
        Ok(FfiBackupSnapshotSummary {
            version: s.version,
            device_name: s.device_name,
            export_time: s.export_time,
            progress_count: s.progress_count,
            bookmark_count: s.bookmark_count,
            category_count: s.category_count,
            history_count: s.history_count,
            has_settings: s.has_settings,
            book_count: s.book_count,
            on_shelf_book_count: s.on_shelf_book_count,
            archived_book_count: s.archived_book_count,
            cover_count: s.cover_count,
        })
    })
}

#[uniffi::export]
pub fn compute_sync_merge_plan_ffi(request_json: String) -> Result<String, AperireFfiError> {
    guard_ffi(|| {
        aperire_sync::merge::compute_sync_merge_plan_json(&request_json).map_err(Into::into)
    })
}

#[uniffi::export]
pub fn s3_aws_uri_encode_ffi(input: String) -> String {
    aperire_sync::cloud::aws_uri_encode(&input)
}

#[uniffi::export]
#[allow(clippy::too_many_arguments)]
pub fn s3_compute_sigv4_authorization_ffi(
    access_key_id: String,
    secret_access_key: String,
    region: String,
    method: String,
    canonical_uri: String,
    canonical_query: String,
    host_header: String,
    payload_hash: String,
    amz_date: String,
    date_stamp: String,
    extra_headers: Vec<FfiKeyValue>,
) -> String {
    let pairs: Vec<(String, String)> = extra_headers
        .into_iter()
        .map(|kv| (kv.key, kv.value))
        .collect();
    aperire_sync::cloud::compute_s3_sigv4_authorization(
        &access_key_id,
        &secret_access_key,
        &region,
        &method,
        &canonical_uri,
        &canonical_query,
        &host_header,
        &payload_hash,
        &amz_date,
        &date_stamp,
        &pairs,
    )
}

#[uniffi::export]
pub fn parse_s3_list_objects_v2_xml_ffi(
    xml: String,
) -> Result<FfiS3ListObjectsV2Page, AperireFfiError> {
    guard_ffi(|| {
        let page = aperire_sync::cloud::parse_s3_list_objects_v2_xml(&xml);
        Ok(FfiS3ListObjectsV2Page {
            objects: page
                .objects
                .into_iter()
                .map(|o| FfiS3ObjectSummary {
                    key: o.key,
                    size: o.size,
                    last_modified_millis: o.last_modified_millis,
                })
                .collect(),
            common_prefixes: page.common_prefixes,
            is_truncated: page.is_truncated,
            next_continuation_token: page.next_continuation_token,
        })
    })
}

#[uniffi::export]
pub fn parse_webdav_propfind_xml_ffi(
    xml: String,
    base_url_encoded_path: String,
    requested_path_from_base: String,
) -> Result<Vec<FfiWebDavFileEntry>, AperireFfiError> {
    guard_ffi(|| {
        let entries = aperire_sync::cloud::parse_webdav_propfind_xml(
            &xml,
            &base_url_encoded_path,
            &requested_path_from_base,
        );
        Ok(entries
            .into_iter()
            .map(|e| FfiWebDavFileEntry {
                id_or_path: e.id_or_path,
                name: e.name,
                is_directory: e.is_directory,
                size: e.size,
                last_modified_millis: e.last_modified_millis,
                display_path: e.display_path,
            })
            .collect())
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ffi_guard_converts_panic_into_error() {
        let err = guard_ffi::<(), _>(|| panic!("boom")).unwrap_err();
        assert!(matches!(err, AperireFfiError::InternalPanic { detail } if detail == "boom"));
    }

    #[test]
    fn asset_stream_handle_chunks_and_closes_cleanly() {
        let handle = AssetStreamHandle::from_bytes(b"aperire-stream".to_vec());
        assert_eq!(handle.remaining_bytes().unwrap(), 14);
        assert_eq!(handle.next_chunk(7).unwrap(), b"aperire");
        assert_eq!(handle.next_chunk(16).unwrap(), b"-stream");
        assert!(handle.next_chunk(16).unwrap().is_empty());
        handle.release();
        assert_eq!(handle.remaining_bytes().unwrap(), 0);
    }
}
