use crate::model::{AperireError, Chapter, ChapterBundlePayload};
use crate::parser::archive::{BookArchive, BookIllustration};
use crate::parser::bundle_wire::{annotate_and_inspect_stage_dom, encode_bundle_wire};
use crate::parser::chinese::ChineseConversionMode;
use crate::parser::contains_ascii_ci;
use crate::parser::html_dom::{HtmlDom, NodeId, NodeKind, collect_dom_blocks};
use crate::parser::image_header::parse_image_dimensions;
use crate::parser::path_math::{
    encode_path_segments, normalize_language_tag, normalize_path, resolve_relative, safe_decode_url,
};
use rayon::prelude::*;
use regex::{Captures, Regex};
use std::borrow::Cow;
use std::collections::{HashMap, HashSet};
use std::sync::{LazyLock, Mutex};

const MIN_ILLUSTRATION_DIMENSION: i32 = 120;
const MIN_ILLUSTRATION_AREA: i64 = 36_000;
const MAX_ILLUSTRATION_ASPECT_RATIO: f32 = 5.5;
const MAX_REPEATED_CHAPTER_OCCURRENCES: usize = 3;
const MAX_INLINED_CSS_BYTES: usize = 64 * 1024;
const MAX_CSS_CACHE_ENTRIES: usize = 32;

const DISALLOWED_TAGS: &[&str] = &[
    "script",
    "iframe",
    "frame",
    "frameset",
    "object",
    "embed",
    "applet",
    "base",
    "meta",
    "form",
    "input",
    "button",
    "textarea",
    "select",
    "foreignobject",
    "animate",
    "animatemotion",
    "animatetransform",
    "set",
];
const RESERVED_BODY_CLASSES: &[&str] = &[
    "paged-mode",
    "scroll-mode",
    "writing-horizontal",
    "writing-vertical-rl",
    "progression-ltr",
    "progression-rtl",
    "dark-mode",
    "hide-scrollbar",
];
const NON_VOID_HTML_TAGS: &[&str] = &[
    "title",
    "script",
    "style",
    "div",
    "p",
    "span",
    "a",
    "section",
    "article",
    "aside",
    "header",
    "footer",
    "nav",
    "main",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "ul",
    "ol",
    "li",
    "dl",
    "dt",
    "dd",
    "table",
    "thead",
    "tbody",
    "tfoot",
    "tr",
    "td",
    "th",
    "blockquote",
    "pre",
    "code",
    "em",
    "strong",
    "b",
    "i",
    "u",
    "s",
    "sub",
    "sup",
    "ruby",
    "rt",
    "rp",
    "figure",
    "figcaption",
    "iframe",
    "object",
    "textarea",
    "select",
    "button",
    "label",
    "canvas",
    "video",
    "audio",
];

static SAFE_DATA_IMAGE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"(?i)^data:image/(png|jpeg|jpg|gif|webp|avif|bmp|svg\+xml);base64,[A-Za-z0-9+/=\s]+$",
    )
    .expect("valid data image regex")
});
static SAFE_DATA_FONT_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)^data:(font/(woff2?|ttf|otf)|application/(font-woff2?|x-font-ttf|vnd\.ms-opentype));base64,[A-Za-z0-9+/=\s]+$")
        .expect("valid data font regex")
});
static CSS_IMPORT_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)@import\s+(?:url\(\s*['"]?([^'")]+)['"]?\s*\)|['"]([^'"]+)['"])[^;]*;?"#)
        .expect("valid CSS import regex")
});
static CSS_URL_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)url\(\s*(['"]?)([^'")]+?)['"]?\s*\)"#).expect("valid CSS URL regex")
});
static CHARSET_DIRECTIVE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)@charset\s+["'][^"']*["'];?"#).expect("valid charset directive regex")
});
static VIEWPORT_W_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)\bwidth\s*=\s*(\d+)").expect("valid viewport width regex"));
static VIEWPORT_H_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)\bheight\s*=\s*(\d+)").expect("valid viewport height regex"));
static SVG_IMAGE_WRAPPER_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r#"(?is)<svg\b[^>]*>\s*(?:<(?:title|desc)\b[^>]*>[\s\S]*?</(?:title|desc)>\s*)*(?:<g\b[^>]*>\s*)?<image\b[^>]*?(?:xlink:href|href)=(["'][^"']+?["'])[^>]*?/?>\s*(?:</image>\s*)?(?:</g>\s*)?</svg>"#,
    )
    .expect("valid SVG image wrapper regex")
});
static DECORATIVE_TOKEN_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)\b(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet)\b")
        .expect("valid decorative token regex")
});
static FOOTNOTE_ICON_CLASS_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"(?i)(?:^|[\s_-])(?:duokan-footnote|qqreader-footnote|wr-footnote|zhangyue-footnote|epub-footnote|reader_footer_note|js_readerFooterNote|footnote-icon|footnote-img|noteref|biblioref|glossref)(?:$|[\s_-])",
    )
    .expect("valid footnote icon class regex")
});

pub struct ChapterPipeline {
    dims_cache: Mutex<HashMap<String, (u32, u32)>>,
    css_cache: Mutex<HashMap<String, Option<String>>>,
}

impl Default for ChapterPipeline {
    fn default() -> Self {
        Self::new()
    }
}

impl ChapterPipeline {
    pub fn new() -> Self {
        Self {
            dims_cache: Mutex::new(HashMap::new()),
            css_cache: Mutex::new(HashMap::new()),
        }
    }

    pub fn clear_cache(&self) {
        if let Ok(mut g) = self.dims_cache.lock() {
            g.clear();
        }
        if let Ok(mut g) = self.css_cache.lock() {
            g.clear();
        }
    }

    pub fn process_chapter_bundle(
        &self,
        archive: &dyn BookArchive,
        target_path: &str,
        chapters: &[Chapter],
        resolved_chapter: Option<&Chapter>,
        resource_prefix: &str,
    ) -> Result<ChapterBundlePayload, AperireError> {
        let (dom, section_id, chapter_index, pass) = self.build_stage_dom(
            archive,
            target_path,
            chapters,
            resolved_chapter,
            resource_prefix,
        )?;
        Ok(build_bundle_payload(&dom, section_id, chapter_index, &pass))
    }

    pub fn process_chapter_bundle_wire(
        &self,
        archive: &dyn BookArchive,
        target_path: &str,
        chapters: &[Chapter],
        resolved_chapter: Option<&Chapter>,
        resource_prefix: &str,
        conversion_mode: ChineseConversionMode,
    ) -> Result<Vec<u8>, AperireError> {
        let (mut dom, section_id, chapter_index, pass) = self.build_stage_dom(
            archive,
            target_path,
            chapters,
            resolved_chapter,
            resource_prefix,
        )?;
        let is_fixed_layout = pass
            .fixed_viewport
            .is_some_and(|(vp_w, vp_h)| vp_w > 0 && vp_h > 0);
        let caps = annotate_and_inspect_stage_dom(&mut dom, section_id, is_fixed_layout);
        let mut payload = build_bundle_payload(&dom, section_id, chapter_index, &pass);
        self.try_inline_external_stylesheets(archive, resource_prefix, &mut payload);
        Ok(encode_bundle_wire(&payload, caps, conversion_mode))
    }

    fn try_inline_external_stylesheets(
        &self,
        archive: &dyn BookArchive,
        resource_prefix: &str,
        payload: &mut ChapterBundlePayload,
    ) {
        if payload.external_css_urls.is_empty() {
            return;
        }
        let norm_prefix = normalize_resource_prefix(resource_prefix);
        let mut inlined_chunks: Vec<String> = Vec::with_capacity(payload.external_css_urls.len());

        for url in &payload.external_css_urls {
            let Some(css) = self.resolve_inlinable_stylesheet(archive, url, &norm_prefix) else {
                // Keep all external CSS links intact if any stylesheet cannot be safely inlined,
                // preserving exact multi-stylesheet cascade order.
                return;
            };
            if !css.is_empty() {
                inlined_chunks.push(css);
            }
        }

        if !payload.inline_css.is_empty() {
            inlined_chunks.push(std::mem::take(&mut payload.inline_css));
        }
        payload.inline_css = inlined_chunks.join("\n");
        payload.external_css_urls.clear();
    }

    fn resolve_inlinable_stylesheet(
        &self,
        archive: &dyn BookArchive,
        url: &str,
        norm_prefix: &str,
    ) -> Option<String> {
        let stripped = if norm_prefix != "/" {
            url.strip_prefix(norm_prefix)?
        } else {
            url.strip_prefix('/').unwrap_or(url)
        };
        let path_part = stripped.split(['#', '?']).next().unwrap_or("");
        let entry_path = normalize_path(&safe_decode_url(path_part));
        if entry_path.is_empty() || !archive.has_entry(&entry_path) {
            return None;
        }

        let cache_key = format!("{norm_prefix}|{entry_path}");
        if let Ok(cache) = self.css_cache.lock()
            && let Some(cached) = cache.get(&cache_key)
        {
            return cached.clone();
        }

        let raw_css = archive.read_text_lenient(&entry_path).ok()?;
        let computed = if raw_css.len() > MAX_INLINED_CSS_BYTES {
            None
        } else {
            let sanitized = sanitize_css(&raw_css);
            if contains_ascii_ci(sanitized.as_bytes(), b"@import") {
                None
            } else {
                let css_base_dir = entry_path.rsplit_once('/').map_or("", |(dir, _)| dir);
                let mut rebased = if contains_ascii_ci(sanitized.as_bytes(), b"url(") {
                    rebase_css_urls(&sanitized, css_base_dir, norm_prefix)
                } else {
                    sanitized
                };
                if norm_prefix != "/" && contains_ascii_ci(rebased.as_bytes(), b"url(") {
                    rebased = rebase_root_absolute_css_urls(&rebased, norm_prefix);
                }
                let cleaned = CHARSET_DIRECTIVE_RE.replace_all(&rebased, "");
                Some(cleaned.trim().to_owned())
            }
        };

        if let Ok(mut cache) = self.css_cache.lock() {
            if cache.len() >= MAX_CSS_CACHE_ENTRIES {
                cache.clear();
            }
            cache.insert(cache_key, computed.clone());
        }
        computed
    }

    fn build_stage_dom(
        &self,
        archive: &dyn BookArchive,
        target_path: &str,
        chapters: &[Chapter],
        resolved_chapter: Option<&Chapter>,
        resource_prefix: &str,
    ) -> Result<(HtmlDom, NodeId, i32, SinglePassResult), AperireError> {
        let norm_prefix = normalize_resource_prefix(resource_prefix);
        let normalized_target = archive.extract_entry_path(target_path);
        let target_chapter = resolved_chapter
            .or_else(|| find_matching_chapter(target_path, &normalized_target, chapters));
        let chapter_index = target_chapter.map_or(0, |c| c.index);
        let chapter_title = target_chapter.map_or("", |c| c.title.as_str());

        let split_paths: Vec<String> = target_chapter
            .map(|ch| {
                ch.resource_paths()
                    .into_iter()
                    .map(|p| archive.extract_entry_path(p))
                    .filter(|p| archive.has_entry(p))
                    .collect()
            })
            .unwrap_or_default();

        let (mut dom, pass) = if split_paths.len() > 1 {
            self.merge_split_parts(
                archive,
                &split_paths,
                chapter_index,
                chapter_title,
                &norm_prefix,
                true,
            )?
        } else {
            let raw_html = archive.read_text_lenient(&normalized_target)?;
            let normalized = normalize_raw_chapter_html_cow(&raw_html);
            let mut parsed = HtmlDom::parse_document(&normalized);
            let single = self.process_single_pass(
                &mut parsed,
                &normalized_target,
                Some(archive),
                chapter_index,
                chapter_title,
                true,
                true,
                true,
                true,
                &norm_prefix,
                0,
                false,
            );
            (parsed, single)
        };

        let is_single_illust = pass.illustrations.len() == 1 && !pass.has_visible_text;
        let section_id = ensure_stage_section(&mut dom, chapter_index, is_single_illust);
        Ok((dom, section_id, chapter_index, pass))
    }

    pub fn harvest_chapter_illustrations(
        &self,
        archive: &dyn BookArchive,
        chapter: &Chapter,
    ) -> Vec<BookIllustration> {
        let split_paths: Vec<String> = chapter
            .resource_paths()
            .into_iter()
            .map(|p| archive.extract_entry_path(p))
            .filter(|p| archive.has_entry(p))
            .collect();
        let target_paths = if !split_paths.is_empty() {
            split_paths
        } else {
            let primary = archive.extract_entry_path(&chapter.primary_resource_path());
            if !primary.is_empty() && archive.has_entry(&primary) {
                vec![primary]
            } else {
                Vec::new()
            }
        };
        if target_paths.is_empty() {
            return Vec::new();
        }
        let raw_parts: Vec<(String, Option<String>)> = target_paths
            .into_iter()
            .map(|p| {
                let html = archive.read_text_lenient(&p).ok();
                (p, html)
            })
            .collect();
        let has_img: Vec<bool> = raw_parts
            .iter()
            .map(|(_, h)| {
                h.as_deref().is_some_and(|s| {
                    contains_ascii_ci(s.as_bytes(), b"<img")
                        || contains_ascii_ci(s.as_bytes(), b"<image")
                })
            })
            .collect();
        let Some(last_img_idx) = has_img.iter().rposition(|&v| v) else {
            return Vec::new();
        };

        let mut all = Vec::new();
        let mut block_offset = 0i32;
        for (i, (path, raw_html)) in raw_parts.iter().take(last_img_idx + 1).enumerate() {
            let Some(raw) = raw_html.as_deref() else {
                continue;
            };
            if has_img[i] || i < last_img_idx {
                let normalized = normalize_raw_chapter_html_cow(raw);
                let mut dom = HtmlDom::parse_document(&normalized);
                if has_img[i] {
                    let pass = self.process_single_pass(
                        &mut dom,
                        path,
                        Some(archive),
                        chapter.index,
                        &chapter.title,
                        false,
                        true,
                        true,
                        false,
                        "/",
                        block_offset,
                        i < last_img_idx,
                    );
                    all.extend(pass.illustrations);
                    block_offset += pass.dom_block_count;
                } else if let Some(body) = dom.body() {
                    block_offset += collect_dom_blocks(&dom, body).len() as i32;
                }
            }
        }
        all
    }

    pub fn harvest_book_illustrations(
        &self,
        archive: &dyn BookArchive,
        chapters: &[Chapter],
        cover_path: Option<&str>,
    ) -> Vec<BookIllustration> {
        if chapters.is_empty() {
            return Vec::new();
        }
        let per_chapter: Vec<Vec<BookIllustration>> = if chapters.len() >= 4 {
            chapters
                .par_iter()
                .map(|ch| self.harvest_chapter_illustrations(archive, ch))
                .collect()
        } else {
            chapters
                .iter()
                .map(|ch| self.harvest_chapter_illustrations(archive, ch))
                .collect()
        };
        aggregate_book_illustrations(&per_chapter, cover_path)
    }

    fn merge_split_parts(
        &self,
        archive: &dyn BookArchive,
        split_paths: &[String],
        chapter_index: i32,
        chapter_title: &str,
        resource_prefix: &str,
        collect_illustrations: bool,
    ) -> Result<(HtmlDom, SinglePassResult), AperireError> {
        let first_path = &split_paths[0];
        let first_raw = archive.read_text_lenient(first_path)?;
        let mut primary_dom = HtmlDom::parse_document(&normalize_raw_chapter_html_cow(&first_raw));
        let first_pass = self.process_single_pass(
            &mut primary_dom,
            first_path,
            Some(archive),
            chapter_index,
            chapter_title,
            true,
            true,
            collect_illustrations,
            true,
            resource_prefix,
            0,
            collect_illustrations,
        );

        let mut has_visible_text = first_pass.has_visible_text;
        let mut block_offset = first_pass.dom_block_count;
        let mut all_illustrations = first_pass.illustrations;
        let mut external_css_urls = first_pass.external_css_urls;
        let mut external_css_set: HashSet<String> = external_css_urls.iter().cloned().collect();
        let mut inline_css_chunks = first_pass.inline_css_chunks;

        let primary_body = primary_dom.body().unwrap_or(primary_dom.document);
        let primary_lang = resolve_document_language(&primary_dom, primary_body);
        let primary_dir = resolve_document_dir(&primary_dom, primary_body);

        for (i, part_path) in split_paths.iter().enumerate().skip(1) {
            let Ok(part_raw) = archive.read_text_lenient(part_path) else {
                continue;
            };
            let mut part_dom = HtmlDom::parse_document(&normalize_raw_chapter_html_cow(&part_raw));
            let part_pass = self.process_single_pass(
                &mut part_dom,
                part_path,
                Some(archive),
                chapter_index,
                chapter_title,
                true,
                true,
                collect_illustrations,
                true,
                resource_prefix,
                block_offset,
                collect_illustrations && i + 1 < split_paths.len(),
            );
            if part_pass.has_visible_text {
                has_visible_text = true;
            }
            block_offset += part_pass.dom_block_count;
            all_illustrations.extend(part_pass.illustrations);
            for css_url in part_pass.external_css_urls {
                if external_css_set.insert(css_url.clone()) {
                    external_css_urls.push(css_url);
                }
            }
            inline_css_chunks.extend(part_pass.inline_css_chunks);

            scope_split_part_ids(&mut part_dom, &format!("part{i}_"));

            let part_body = part_dom.body().unwrap_or(part_dom.document);
            let part_lang = resolve_document_language(&part_dom, part_body)
                .filter(|l| Some(l.as_str()) != primary_lang.as_deref());
            let part_dir = resolve_document_dir(&part_dom, part_body)
                .filter(|d| Some(d.as_str()) != primary_dir.as_deref());

            let target_parent = if part_lang.is_some() || part_dir.is_some() {
                let wrapper = primary_dom.create_element("div");
                if let Some(l) = part_lang {
                    primary_dom.set_attr(wrapper, "lang", l);
                }
                if let Some(d) = part_dir {
                    primary_dom.set_attr(wrapper, "dir", d);
                }
                primary_dom.append_child(primary_body, wrapper);
                wrapper
            } else {
                primary_body
            };

            let kids = part_dom.nodes[part_body].children.clone();
            for kid in kids {
                let cloned = clone_subtree_into(&part_dom, kid, &mut primary_dom);
                primary_dom.append_child(target_parent, cloned);
            }
        }

        Ok((
            primary_dom,
            SinglePassResult {
                has_visible_text,
                illustrations: all_illustrations,
                external_css_urls,
                inline_css_chunks,
                fixed_viewport: None,
                dom_block_count: block_offset,
            },
        ))
    }

    #[allow(clippy::too_many_arguments)]
    fn process_single_pass(
        &self,
        dom: &mut HtmlDom,
        chapter_file_path: &str,
        archive: Option<&dyn BookArchive>,
        chapter_index: i32,
        chapter_title: &str,
        sanitize: bool,
        rebase_urls: bool,
        collect_illustrations: bool,
        hoist_styles: bool,
        resource_prefix: &str,
        initial_block_index: i32,
        compute_dom_block_count: bool,
    ) -> SinglePassResult {
        let norm_chapter = normalize_path(chapter_file_path);
        let base_dir = match norm_chapter.rsplit_once('/') {
            Some((d, _)) => format!("{d}/"),
            None => String::new(),
        };

        let mut has_visible_text = false;
        let mut collected_illusts: Vec<(BookIllustration, NodeId)> = Vec::new();
        let mut external_css_urls: Vec<String> = Vec::new();
        let mut external_css_set: HashSet<String> = HashSet::new();
        let mut inline_css_chunks: Vec<String> = Vec::new();
        let mut fixed_viewport: Option<(i32, i32)> = None;
        let mut nodes_to_remove: Vec<NodeId> = Vec::new();
        let mut styles_to_hoist: Vec<NodeId> = Vec::new();

        enum TagAction {
            Meta,
            Remove,
            NonStylesheetLink,
            Img,
            Style,
            Link,
            Anchor,
            Source,
            Image,
            Use,
            Video,
            AudioTrack,
            Other,
        }

        let body_id = dom.body();
        let mut stack: Vec<(NodeId, bool)> = vec![(dom.document, false)];
        while let Some((id, in_body)) = stack.pop() {
            let action = match &dom.nodes[id].kind {
                NodeKind::Text(t) => {
                    if collect_illustrations && !has_visible_text && in_body && !t.trim().is_empty()
                    {
                        has_visible_text = true;
                    }
                    continue;
                }
                NodeKind::Comment(_) => continue,
                NodeKind::Document => {
                    for &c in dom.nodes[id].children.iter().rev() {
                        stack.push((c, in_body));
                    }
                    continue;
                }
                NodeKind::Element { name, .. } => {
                    let tag: &str = name.local.as_ref();
                    if tag == "meta" {
                        TagAction::Meta
                    } else if tag == "link" {
                        let is_ss = dom
                            .attr(id, "rel")
                            .is_some_and(|r| r.trim().eq_ignore_ascii_case("stylesheet"));
                        if sanitize && !is_ss {
                            TagAction::NonStylesheetLink
                        } else {
                            TagAction::Link
                        }
                    } else if DISALLOWED_TAGS.contains(&tag) {
                        TagAction::Remove
                    } else if tag == "img" {
                        TagAction::Img
                    } else if tag == "style" {
                        TagAction::Style
                    } else if tag == "a" || tag == "area" {
                        TagAction::Anchor
                    } else if tag == "source" {
                        TagAction::Source
                    } else if tag == "image" {
                        TagAction::Image
                    } else if tag == "use" {
                        TagAction::Use
                    } else if tag == "video" {
                        TagAction::Video
                    } else if tag == "audio" || tag == "track" {
                        TagAction::AudioTrack
                    } else {
                        TagAction::Other
                    }
                }
            };

            if sanitize {
                match action {
                    TagAction::Meta => {
                        if fixed_viewport.is_none()
                            && dom
                                .attr(id, "name")
                                .is_some_and(|n| n.eq_ignore_ascii_case("viewport"))
                            && let Some(content) = dom.attr(id, "content")
                        {
                            fixed_viewport = parse_viewport_content(content);
                        }
                        nodes_to_remove.push(id);
                        continue;
                    }
                    TagAction::Remove | TagAction::NonStylesheetLink => {
                        nodes_to_remove.push(id);
                        continue;
                    }
                    _ => {
                        sanitize_and_rebase_attrs(dom, id, rebase_urls, &base_dir, resource_prefix);
                    }
                }
            } else if rebase_urls
                && let Some(style) = dom.attr(id, "style")
                && contains_ascii_ci(style.as_bytes(), b"url(")
            {
                let rebased = rebase_css_urls(style, &base_dir, resource_prefix);
                dom.set_attr(id, "style", rebased);
            }

            let next_in_body = in_body || Some(id) == body_id;

            match action {
                TagAction::Img => {
                    self.handle_img_element(
                        dom,
                        id,
                        &base_dir,
                        resource_prefix,
                        archive,
                        chapter_index,
                        chapter_title,
                        rebase_urls,
                        sanitize && rebase_urls,
                        collect_illustrations,
                        &mut collected_illusts,
                    );
                }
                TagAction::Style => {
                    let mut css = dom.text_content(id);
                    if sanitize {
                        css = sanitize_css(&css);
                    }
                    if rebase_urls && contains_ascii_ci(css.as_bytes(), b"url(") {
                        css = rebase_css_urls(&css, &base_dir, resource_prefix);
                    }
                    if sanitize || rebase_urls {
                        dom.clear_children(id);
                        let txt_node = dom.create_text(css.clone());
                        dom.append_child(id, txt_node);
                    }
                    let cleaned_inline = CHARSET_DIRECTIVE_RE.replace_all(&css, "");
                    if !cleaned_inline.trim().is_empty() {
                        inline_css_chunks.push(cleaned_inline.trim().to_owned());
                    }
                    if chapter_index >= 0 {
                        dom.set_attr(id, "data-chapter-index", chapter_index.to_string());
                    }
                    if hoist_styles && in_body {
                        styles_to_hoist.push(id);
                    }
                    continue;
                }
                TagAction::Link => {
                    let is_stylesheet = dom
                        .attr(id, "rel")
                        .is_some_and(|r| r.trim().eq_ignore_ascii_case("stylesheet"));
                    if rebase_urls && (is_stylesheet || dom.has_attr(id, "href")) {
                        rebase_attr(dom, id, "href", &base_dir, resource_prefix);
                    }
                    if is_stylesheet {
                        if let Some(href) = dom.attr(id, "href").map(str::trim)
                            && is_safe_local_stylesheet_url(href)
                            && external_css_set.insert(href.to_owned())
                        {
                            external_css_urls.push(href.to_owned());
                        }
                        if chapter_index >= 0 {
                            dom.set_attr(id, "data-chapter-index", chapter_index.to_string());
                        }
                        if hoist_styles && in_body {
                            styles_to_hoist.push(id);
                        }
                    }
                }
                TagAction::Anchor if rebase_urls => {
                    rebase_navigation_href(dom, id, &base_dir, resource_prefix);
                }
                TagAction::Source if rebase_urls => {
                    rebase_attr(dom, id, "src", &base_dir, resource_prefix);
                    if !sanitize {
                        rebase_srcset(dom, id, &base_dir, resource_prefix);
                    }
                }
                TagAction::Image if rebase_urls => {
                    self.handle_svg_image_element(
                        dom,
                        id,
                        &base_dir,
                        resource_prefix,
                        archive,
                        chapter_index,
                        chapter_title,
                        collect_illustrations,
                        &mut collected_illusts,
                    );
                }
                TagAction::Use if rebase_urls => {
                    rebase_attr(dom, id, "href", &base_dir, resource_prefix);
                    rebase_attr(dom, id, "xlink:href", &base_dir, resource_prefix);
                    if !dom.has_attr(id, "href")
                        && let Some(xl) = dom.attr(id, "xlink:href").map(ToOwned::to_owned)
                    {
                        dom.set_attr(id, "href", xl);
                    }
                }
                TagAction::Video if rebase_urls => {
                    rebase_attr(dom, id, "src", &base_dir, resource_prefix);
                    rebase_attr(dom, id, "poster", &base_dir, resource_prefix);
                }
                TagAction::AudioTrack if rebase_urls => {
                    rebase_attr(dom, id, "src", &base_dir, resource_prefix);
                }
                _ => {}
            }

            for &c in dom.nodes[id].children.iter().rev() {
                stack.push((c, next_in_body));
            }
        }

        for id in nodes_to_remove {
            dom.detach(id);
        }
        if !styles_to_hoist.is_empty()
            && let Some(head_id) = dom.head()
        {
            for id in styles_to_hoist {
                dom.append_child(head_id, id);
            }
        }

        let needs_blocks = !collected_illusts.is_empty() || compute_dom_block_count;
        let dom_blocks = if needs_blocks {
            dom.body()
                .map(|b| collect_dom_blocks(dom, b))
                .unwrap_or_default()
        } else {
            Vec::new()
        };
        let dom_block_count = dom_blocks.len() as i32;

        let illustrations = if collected_illusts.is_empty() {
            Vec::new()
        } else {
            let mut block_idx_map: HashMap<NodeId, i32> = HashMap::with_capacity(dom_blocks.len());
            for (idx, &nid) in dom_blocks.iter().enumerate() {
                block_idx_map.insert(nid, idx as i32);
            }
            collected_illusts
                .into_iter()
                .enumerate()
                .map(|(ordinal, (mut illust, el_id))| {
                    let resolved_idx = block_idx_map
                        .get(&el_id)
                        .copied()
                        .or_else(|| {
                            let mut cur = dom.nodes[el_id].parent;
                            while let Some(p) = cur {
                                if let Some(&bi) = block_idx_map.get(&p) {
                                    return Some(bi);
                                }
                                cur = dom.nodes[p].parent;
                            }
                            None
                        })
                        .unwrap_or(ordinal as i32);
                    illust.block_index = initial_block_index + resolved_idx;
                    illust
                })
                .collect()
        };

        SinglePassResult {
            has_visible_text,
            illustrations,
            external_css_urls,
            inline_css_chunks,
            fixed_viewport,
            dom_block_count,
        }
    }

    #[allow(clippy::too_many_arguments)]
    fn handle_img_element(
        &self,
        dom: &mut HtmlDom,
        id: NodeId,
        base_dir: &str,
        norm_prefix: &str,
        archive: Option<&dyn BookArchive>,
        chapter_index: i32,
        chapter_title: &str,
        rebase_urls: bool,
        already_rebased_srcset: bool,
        collect_illustrations: bool,
        out_illusts: &mut Vec<(BookIllustration, NodeId)>,
    ) {
        if !dom.has_attr(id, "decoding") {
            dom.set_attr(id, "decoding", "async".to_owned());
        }
        let resolved_path = resolve_and_rebase_img_src(dom, id, base_dir, norm_prefix, rebase_urls);
        if rebase_urls && !already_rebased_srcset {
            rebase_srcset(dom, id, base_dir, norm_prefix);
        }

        let (w, h) = self.resolve_img_dimensions(dom, id, archive, resolved_path.as_deref());
        if collect_illustrations
            && archive.is_some()
            && let Some(ref rp) = resolved_path
            && !rp.is_empty()
        {
            maybe_collect_img_illustration(
                dom,
                id,
                rp,
                w,
                h,
                chapter_index,
                chapter_title,
                out_illusts,
            );
        }
        classify_image_container(dom, id, w, h);
    }

    #[allow(clippy::too_many_arguments)]
    fn handle_svg_image_element(
        &self,
        dom: &mut HtmlDom,
        id: NodeId,
        base_dir: &str,
        norm_prefix: &str,
        archive: Option<&dyn BookArchive>,
        chapter_index: i32,
        chapter_title: &str,
        collect_illustrations: bool,
        out_illusts: &mut Vec<(BookIllustration, NodeId)>,
    ) {
        let raw_href = dom
            .attr(id, "href")
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .or_else(|| {
                dom.attr(id, "xlink:href")
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
            })
            .unwrap_or("")
            .to_owned();

        let resolved_path = if let Some(rest) = raw_href.strip_prefix(norm_prefix) {
            let tail = rest.split(['#', '?']).next().unwrap_or("");
            Some(normalize_path(&safe_decode_url(tail)))
        } else if !raw_href.is_empty() && is_relative_resource_url(&raw_href) {
            let base = raw_href.split(['#', '?']).next().unwrap_or("");
            let resolved = resolve_relative(base_dir, &safe_decode_url(base));
            let encoded = format!("{norm_prefix}{}", encode_path_segments(&resolved));
            dom.set_attr(id, "href", encoded.clone());
            if dom.has_attr(id, "xlink:href") {
                dom.set_attr(id, "xlink:href", encoded);
            }
            Some(resolved)
        } else {
            if !dom.has_attr(id, "href")
                && let Some(xl) = dom.attr(id, "xlink:href").map(|s| s.trim().to_owned())
                && !xl.is_empty()
            {
                dom.set_attr(id, "href", xl);
            }
            None
        };

        if !collect_illustrations {
            return;
        }
        let (Some(archive), Some(rp)) = (archive, resolved_path) else {
            return;
        };
        let dims = self.resolve_archive_image_dimensions(archive, &rp);
        let w = dims.map(|(w, _)| w as i32).unwrap_or_else(|| {
            dom.attr(id, "width")
                .and_then(|s| s.parse::<f32>().ok())
                .map_or(0, |v| v as i32)
        });
        let h = dims.map(|(_, h)| h as i32).unwrap_or_else(|| {
            dom.attr(id, "height")
                .and_then(|s| s.parse::<f32>().ok())
                .map_or(0, |v| v as i32)
        });
        if !is_qualifying_illustration(w, h) {
            return;
        }
        let mut anchor_id = id;
        let mut cur = dom.nodes[id].parent;
        while let Some(p) = cur {
            if dom.tag_name(p) == Some("svg") {
                anchor_id = p;
                break;
            }
            cur = dom.nodes[p].parent;
        }
        out_illusts.push((
            BookIllustration {
                path: rp,
                chapter_index,
                chapter_title: chapter_title.to_owned(),
                alt: None,
                width: w,
                height: h,
                block_index: 0,
            },
            anchor_id,
        ));
    }

    fn resolve_img_dimensions(
        &self,
        dom: &mut HtmlDom,
        id: NodeId,
        archive: Option<&dyn BookArchive>,
        resolved_path: Option<&str>,
    ) -> (i32, i32) {
        let raw_w = dom
            .attr(id, "width")
            .map(str::trim)
            .unwrap_or("")
            .to_owned();
        let raw_h = dom
            .attr(id, "height")
            .map(str::trim)
            .unwrap_or("")
            .to_owned();
        let attr_w = raw_w.parse::<i32>().unwrap_or(0);
        let attr_h = raw_h.parse::<i32>().unwrap_or(0);
        if attr_w > 0 && attr_h > 0 {
            return (attr_w, attr_h);
        }
        let (Some(archive), Some(rp)) = (archive, resolved_path) else {
            return (attr_w, attr_h);
        };
        if rp.is_empty() {
            return (attr_w, attr_h);
        }
        let Some((w, h)) = self.resolve_archive_image_dimensions(archive, rp) else {
            return (attr_w, attr_h);
        };
        let (wi, hi) = (w as i32, h as i32);
        if wi <= 0 || hi <= 0 {
            return (attr_w, attr_h);
        }
        if raw_w.is_empty() && raw_h.is_empty() {
            dom.set_attr(id, "width", wi.to_string());
            dom.set_attr(id, "height", hi.to_string());
        } else {
            append_aspect_ratio_style(dom, id, wi, hi);
        }
        (wi, hi)
    }

    pub(crate) fn resolve_archive_image_dimensions(
        &self,
        archive: &dyn BookArchive,
        image_path: &str,
    ) -> Option<(u32, u32)> {
        let norm = normalize_path(image_path);
        if norm.is_empty() {
            return None;
        }
        if let Ok(cache) = self.dims_cache.lock()
            && let Some(&hit) = cache.get(&norm)
        {
            return Some(hit);
        }
        let ext = norm.rsplit_once('.').map_or("", |(_, e)| e);
        let fast_limit = if ext.eq_ignore_ascii_case("png")
            || ext.eq_ignore_ascii_case("gif")
            || ext.eq_ignore_ascii_case("webp")
            || ext.eq_ignore_ascii_case("svg")
        {
            4 * 1024
        } else {
            64 * 1024
        };
        let first_prefix = archive.read_bytes_prefix(&norm, fast_limit)?;
        let dims = parse_image_dimensions(&first_prefix, ext).or_else(|| {
            if first_prefix.len() < fast_limit || fast_limit >= 256 * 1024 {
                return None;
            }
            let extended = archive.read_bytes_prefix(&norm, 256 * 1024)?;
            parse_image_dimensions(&extended, ext)
        })?;
        if dims.0 > 0
            && dims.1 > 0
            && let Ok(mut cache) = self.dims_cache.lock()
        {
            if cache.len() >= 512 {
                cache.clear();
            }
            cache.insert(norm, dims);
        }
        Some(dims)
    }
}

struct SinglePassResult {
    has_visible_text: bool,
    illustrations: Vec<BookIllustration>,
    external_css_urls: Vec<String>,
    inline_css_chunks: Vec<String>,
    fixed_viewport: Option<(i32, i32)>,
    dom_block_count: i32,
}

pub fn normalize_raw_chapter_html(html: &str) -> String {
    normalize_raw_chapter_html_cow(html).into_owned()
}

pub(crate) fn normalize_raw_chapter_html_cow(html: &str) -> Cow<'_, str> {
    let mut s = html.strip_prefix('\u{FEFF}').unwrap_or(html);
    let trimmed_start = s.trim_start();
    if trimmed_start.len() >= 5
        && trimmed_start.as_bytes()[..5].eq_ignore_ascii_case(b"<?xml")
        && let Some(end_idx) = s.find("?>")
    {
        s = &s[end_idx + 2..];
    }
    let expanded = if s.contains("/>") {
        expand_self_closing_non_void_tags_cow(s)
    } else {
        Cow::Borrowed(s)
    };
    if contains_ascii_ci(expanded.as_bytes(), b"<svg") {
        match SVG_IMAGE_WRAPPER_RE.replace_all(&expanded, |caps: &Captures| {
            format!(
                r#"<img src={} class="viewport-img" decoding="async" loading="eager" alt="" />"#,
                &caps[1]
            )
        }) {
            Cow::Borrowed(_) => expanded,
            Cow::Owned(replaced) => Cow::Owned(replaced),
        }
    } else {
        expanded
    }
}

fn expand_self_closing_non_void_tags_cow(html: &str) -> Cow<'_, str> {
    let bytes = html.as_bytes();
    let len = bytes.len();
    let mut out: Option<String> = None;
    let mut last_append = 0usize;
    let mut i = 0usize;

    while i + 3 < len {
        let Some(rel_lt) = memchr::memchr(b'<', &bytes[i..]) else {
            break;
        };
        let lt = i + rel_lt;
        if lt + 2 >= len || !bytes[lt + 1].is_ascii_alphabetic() {
            i = lt + 1;
            continue;
        }
        let mut name_end = lt + 2;
        while name_end < len && bytes[name_end].is_ascii_alphanumeric() {
            name_end += 1;
        }
        let sep = bytes.get(name_end).copied().unwrap_or(0);
        let is_boundary = sep.is_ascii_whitespace() || sep == b'/' || sep == b'>';
        let tag_name = &html[lt + 1..name_end];
        if !is_boundary
            || !NON_VOID_HTML_TAGS
                .iter()
                .any(|t| t.eq_ignore_ascii_case(tag_name))
        {
            i = name_end;
            continue;
        }
        let Some(gt) = find_tag_close_bracket(bytes, name_end) else {
            i = name_end;
            continue;
        };
        if gt > name_end && bytes[gt - 1] == b'/' {
            let mut attr_end = gt - 1;
            while attr_end > name_end && bytes[attr_end - 1].is_ascii_whitespace() {
                attr_end -= 1;
            }
            let buf = out.get_or_insert_with(|| String::with_capacity(len + 64));
            buf.push_str(&html[last_append..attr_end]);
            buf.push_str("></");
            buf.push_str(tag_name);
            buf.push('>');
            last_append = gt + 1;
        }
        i = gt + 1;
    }

    match out {
        None => Cow::Borrowed(html),
        Some(mut buf) => {
            if last_append < len {
                buf.push_str(&html[last_append..]);
            }
            Cow::Owned(buf)
        }
    }
}

fn find_tag_close_bracket(bytes: &[u8], start: usize) -> Option<usize> {
    let mut j = start;
    let mut quote = 0u8;
    while j < bytes.len() {
        let b = bytes[j];
        if quote != 0 {
            if b == quote {
                quote = 0;
            }
        } else if b == b'"' || b == b'\'' {
            quote = b;
        } else if b == b'>' {
            return Some(j);
        } else if b == b'<' {
            return None;
        }
        j += 1;
    }
    None
}

pub fn sanitize_css(css: &str) -> String {
    if css.is_empty() {
        return String::new();
    }
    let bytes = css.as_bytes();
    if !contains_ascii_ci(bytes, b"url(") && !contains_ascii_ci(bytes, b"@import") {
        return css.to_owned();
    }
    let stage1: std::borrow::Cow<'_, str> = if contains_ascii_ci(css.as_bytes(), b"@import") {
        CSS_IMPORT_RE.replace_all(css, |caps: &Captures| {
            let target = caps
                .get(1)
                .or_else(|| caps.get(2))
                .map_or("", |m| m.as_str().trim());
            if is_safe_resource_url(target) {
                caps[0].to_owned()
            } else {
                String::new()
            }
        })
    } else {
        std::borrow::Cow::Borrowed(css)
    };
    if contains_ascii_ci(stage1.as_bytes(), b"url(") {
        CSS_URL_RE
            .replace_all(stage1.as_ref(), |caps: &Captures| {
                if is_safe_resource_url(caps[2].trim()) {
                    caps[0].to_owned()
                } else {
                    r#"url("")"#.to_owned()
                }
            })
            .into_owned()
    } else {
        stage1.into_owned()
    }
}

pub fn rebase_root_absolute_css_urls(css: &str, resource_prefix: &str) -> String {
    if css.is_empty() {
        return String::new();
    }
    let norm_prefix = normalize_resource_prefix(resource_prefix);
    if norm_prefix == "/" {
        return css.to_owned();
    }
    let stage1: std::borrow::Cow<'_, str> = if contains_ascii_ci(css.as_bytes(), b"@import") {
        CSS_IMPORT_RE.replace_all(css, |caps: &Captures| {
            let raw_url = caps
                .get(1)
                .or_else(|| caps.get(2))
                .map_or("", |m| m.as_str().trim());
            if is_rebasable_root_css_url(raw_url, &norm_prefix) {
                let replacement = format!("{norm_prefix}{}", raw_url.trim_start_matches('/'));
                caps[0].replacen(raw_url, &replacement, 1)
            } else {
                caps[0].to_owned()
            }
        })
    } else {
        std::borrow::Cow::Borrowed(css)
    };
    if contains_ascii_ci(stage1.as_bytes(), b"url(") {
        CSS_URL_RE
            .replace_all(stage1.as_ref(), |caps: &Captures| {
                let quote = &caps[1];
                let raw_url = caps[2].trim();
                if is_rebasable_root_css_url(raw_url, &norm_prefix) {
                    format!(
                        "url({quote}{norm_prefix}{}{quote})",
                        raw_url.trim_start_matches('/')
                    )
                } else {
                    caps[0].to_owned()
                }
            })
            .into_owned()
    } else {
        stage1.into_owned()
    }
}

pub fn aggregate_book_illustrations(
    chapter_illustrations: &[Vec<BookIllustration>],
    cover_path: Option<&str>,
) -> Vec<BookIllustration> {
    let norm_cover = cover_path.map(|c| normalize_path(c).to_lowercase());
    let mut occurrences: HashMap<String, usize> = HashMap::new();
    for ch_list in chapter_illustrations {
        let unique: HashSet<String> = ch_list.iter().map(|i| i.path.to_lowercase()).collect();
        for p in unique {
            *occurrences.entry(p).or_insert(0) += 1;
        }
    }
    let mut added = HashSet::new();
    let mut result = Vec::new();
    for ch_list in chapter_illustrations {
        for illust in ch_list {
            let key = illust.path.to_lowercase();
            let is_cover = norm_cover.as_deref() == Some(key.as_str());
            let is_repeated = !is_cover
                && occurrences.get(&key).copied().unwrap_or(0) >= MAX_REPEATED_CHAPTER_OCCURRENCES;
            if added.insert(key) && !is_repeated {
                result.push(illust.clone());
            }
        }
    }
    result
}

pub fn is_qualifying_illustration(width: i32, height: i32) -> bool {
    if width < MIN_ILLUSTRATION_DIMENSION || height < MIN_ILLUSTRATION_DIMENSION {
        return false;
    }
    if i64::from(width) * i64::from(height) < MIN_ILLUSTRATION_AREA {
        return false;
    }
    let max_d = width.max(height) as f32;
    let min_d = width.min(height) as f32;
    max_d / min_d <= MAX_ILLUSTRATION_ASPECT_RATIO
}

pub fn is_safe_resource_url(raw_url: &str) -> bool {
    let norm = normalize_url_for_scheme_check(raw_url);
    let s = norm.as_ref();
    if s.is_empty() {
        return false;
    }
    if s.starts_with('#') {
        return true;
    }
    if SAFE_DATA_IMAGE_RE.is_match(s) || SAFE_DATA_FONT_RE.is_match(s) {
        return true;
    }
    !has_disallowed_scheme(s)
}

pub fn is_safe_navigation_href(raw_url: &str) -> bool {
    let norm = normalize_url_for_scheme_check(raw_url);
    let s = norm.as_ref();
    if s.is_empty() {
        return false;
    }
    if s.starts_with('#') {
        return true;
    }
    match scheme_prefix_end(s) {
        None => !s.starts_with("//"),
        Some(end) => {
            let scheme = &s.as_bytes()[..end - 1];
            scheme.eq_ignore_ascii_case(b"http")
                || scheme.eq_ignore_ascii_case(b"https")
                || scheme.eq_ignore_ascii_case(b"mailto")
        }
    }
}

fn scheme_prefix_end(s: &str) -> Option<usize> {
    let bytes = s.as_bytes();
    if bytes.first().is_none_or(|b| !b.is_ascii_alphabetic()) {
        return None;
    }
    let mut i = 1usize;
    while i < bytes.len() {
        let b = bytes[i];
        if b == b':' {
            return Some(i + 1);
        }
        if !b.is_ascii_alphanumeric() && b != b'+' && b != b'-' && b != b'.' {
            return None;
        }
        i += 1;
    }
    None
}

pub fn extract_html_blocks(raw_html: &str, is_fragment: bool) -> Vec<String> {
    if raw_html.trim().is_empty() {
        return Vec::new();
    }
    let normalized = normalize_raw_chapter_html_cow(raw_html);
    let dom = if is_fragment {
        HtmlDom::parse_fragment(&normalized)
    } else {
        HtmlDom::parse_document(&normalized)
    };
    let root = dom.body().unwrap_or(dom.document);
    let mut out = Vec::new();
    crate::parser::html_dom::extract_blocks_from_root(&dom, root, &mut out);
    out
}

pub fn extract_html_visible_snippet(raw_html: &str, max_chars: usize, is_fragment: bool) -> String {
    if raw_html.trim().is_empty() || max_chars == 0 {
        return String::new();
    }
    let normalized = normalize_raw_chapter_html_cow(raw_html);
    let dom = if is_fragment {
        HtmlDom::parse_fragment(&normalized)
    } else {
        HtmlDom::parse_document(&normalized)
    };
    crate::parser::html_dom::extract_visible_snippet_from_dom(&dom, max_chars)
}

pub(crate) fn extract_blocks_from_raw_html_parts(
    raw_html_parts: &[String],
    conversion_mode: crate::parser::chinese::ChineseConversionMode,
) -> Vec<String> {
    let mut blocks = Vec::new();
    for html in raw_html_parts {
        if html.trim().is_empty() {
            continue;
        }
        let normalized = normalize_raw_chapter_html_cow(html);
        let dom = HtmlDom::parse_document(&normalized);
        let root = dom.body().unwrap_or(dom.document);
        crate::parser::html_dom::extract_blocks_from_root(&dom, root, &mut blocks);
    }
    if conversion_mode == crate::parser::chinese::ChineseConversionMode::None {
        blocks
    } else {
        blocks
            .into_iter()
            .map(|b| crate::parser::chinese::convert_chinese_text(&b, conversion_mode))
            .collect()
    }
}

pub fn extract_archive_chapter_blocks(
    archive: &dyn BookArchive,
    chapter: &Chapter,
    conversion_mode: crate::parser::chinese::ChineseConversionMode,
) -> Vec<String> {
    let paths = chapter.resource_paths();
    if paths.is_empty() {
        return Vec::new();
    }
    let mut raw_parts = Vec::with_capacity(paths.len());
    for raw_path in paths {
        let path = archive.extract_entry_path(raw_path);
        if path.is_empty() || !archive.has_entry(&path) {
            continue;
        }
        if let Ok(h) = archive.read_text_lenient(&path)
            && !h.trim().is_empty()
        {
            raw_parts.push(h);
        }
    }
    extract_blocks_from_raw_html_parts(&raw_parts, conversion_mode)
}

pub fn extract_archive_chapter_snippet(
    archive: &dyn BookArchive,
    resource_paths: &[String],
    max_chars: usize,
) -> String {
    if resource_paths.is_empty() || max_chars == 0 {
        return String::new();
    }
    let mut out = String::new();
    let mut out_chars = 0usize;
    for raw_path in resource_paths {
        if out_chars >= max_chars {
            break;
        }
        let path = archive.extract_entry_path(raw_path);
        if path.is_empty() || !archive.has_entry(&path) {
            continue;
        }
        let html = match archive.read_text_prefix(&path, 64 * 1024) {
            Ok(h) if !h.trim().is_empty() => h,
            _ => continue,
        };
        let remaining = max_chars.saturating_sub(out_chars);
        let piece = extract_html_visible_snippet(&html, remaining, false);
        if !piece.is_empty() {
            if !out.is_empty() {
                out.push(' ');
                out_chars += 1;
            }
            out_chars += piece.chars().count();
            out.push_str(&piece);
        }
    }
    out.chars()
        .take(max_chars)
        .collect::<String>()
        .trim()
        .to_owned()
}

fn normalize_url_for_scheme_check(raw_url: &str) -> std::borrow::Cow<'_, str> {
    let bytes = raw_url.as_bytes();
    let has_junk = raw_url.is_ascii() && bytes.iter().any(|&b| b <= 0x20)
        || !raw_url.is_ascii()
            && raw_url
                .chars()
                .any(|c| c.is_whitespace() || (c as u32) < 0x20);
    if !has_junk {
        return std::borrow::Cow::Borrowed(raw_url);
    }
    let filtered: String = raw_url
        .chars()
        .filter(|c| !c.is_whitespace() && (*c as u32) >= 0x20)
        .collect();
    std::borrow::Cow::Owned(filtered)
}

fn has_disallowed_scheme(norm: &str) -> bool {
    norm.starts_with("//") || scheme_prefix_end(norm).is_some()
}

fn is_rebasable_root_css_url(raw_url: &str, norm_prefix: &str) -> bool {
    raw_url.starts_with('/')
        && !raw_url.starts_with("//")
        && !(raw_url.len() >= norm_prefix.len()
            && raw_url[..norm_prefix.len()].eq_ignore_ascii_case(norm_prefix))
}

fn normalize_resource_prefix(prefix: &str) -> String {
    let trimmed = prefix.trim();
    if trimmed.is_empty() || trimmed == "/" {
        return "/".to_owned();
    }
    let with_lead = if trimmed.starts_with('/') {
        trimmed.to_owned()
    } else {
        format!("/{trimmed}")
    };
    if with_lead.ends_with('/') {
        with_lead
    } else {
        format!("{with_lead}/")
    }
}

fn find_matching_chapter<'a>(
    target_path: &str,
    normalized_target: &str,
    chapters: &'a [Chapter],
) -> Option<&'a Chapter> {
    if chapters.is_empty() {
        return None;
    }
    let norm_target = normalize_path(target_path);
    if let Some(ch) = chapters
        .iter()
        .find(|ch| normalize_path(&ch.primary_resource_path()).eq_ignore_ascii_case(&norm_target))
    {
        return Some(ch);
    }
    chapters.iter().find(|ch| {
        let prim_base = ch.primary_resource_path();
        let prim_base = prim_base.split('#').next().unwrap_or(&prim_base);
        normalize_path(prim_base).eq_ignore_ascii_case(normalized_target)
            || ch.resource_paths().into_iter().any(|p| {
                normalize_path(p.split('#').next().unwrap_or(p))
                    .eq_ignore_ascii_case(normalized_target)
            })
    })
}

fn parse_viewport_content(content: &str) -> Option<(i32, i32)> {
    let w = VIEWPORT_W_RE.captures(content)?[1].parse::<i32>().ok()?;
    let h = VIEWPORT_H_RE.captures(content)?[1].parse::<i32>().ok()?;
    ((100..=8192).contains(&w) && (100..=8192).contains(&h)).then_some((w, h))
}

fn is_safe_local_stylesheet_url(url: &str) -> bool {
    let trimmed = url.trim();
    !trimmed.is_empty()
        && !trimmed.starts_with("//")
        && !trimmed.contains("..")
        && trimmed.starts_with('/')
        && !has_disallowed_scheme(&normalize_url_for_scheme_check(trimmed))
}

fn is_relative_resource_url(url: &str) -> bool {
    let t = url.trim();
    if t.is_empty() || t.starts_with('/') || t.starts_with('#') {
        return false;
    }
    let lower = t.to_ascii_lowercase();
    !(lower.starts_with("http://")
        || lower.starts_with("https://")
        || lower.starts_with("data:")
        || lower.starts_with("blob:")
        || lower.starts_with("javascript:"))
}

fn sanitize_and_rebase_attrs(
    dom: &mut HtmlDom,
    id: NodeId,
    rebase_urls: bool,
    base_dir: &str,
    norm_prefix: &str,
) {
    if !dom.has_attr(id, "lang") && !dom.has_attr(id, "xml:lang") {
        let is_anchor = dom.tag_name(id).is_some_and(|t| t == "a" || t == "area");
        let mut updates: Vec<(String, String)> = Vec::new();
        dom.attrs_mut(id).retain_mut(|(k, v)| {
            let kb = k.as_bytes();
            if kb.starts_with(b"on")
                || k.eq_ignore_ascii_case("srcdoc")
                || k.eq_ignore_ascii_case("formaction")
            {
                return false;
            }
            if (k.eq_ignore_ascii_case("src")
                || k.eq_ignore_ascii_case("poster")
                || k.eq_ignore_ascii_case("data")
                || k.eq_ignore_ascii_case("background"))
                && !is_safe_resource_url(v)
            {
                return false;
            }
            if k.eq_ignore_ascii_case("href") || k.eq_ignore_ascii_case("xlink:href") {
                let ok = if is_anchor {
                    is_safe_navigation_href(v)
                } else {
                    is_safe_resource_url(v)
                };
                if !ok {
                    return false;
                }
            }
            if k.eq_ignore_ascii_case("srcset") {
                let cleaned = transform_srcset(v, true, rebase_urls, base_dir, norm_prefix);
                if cleaned.is_empty() {
                    return false;
                }
                if cleaned != *v {
                    updates.push((k.clone(), cleaned));
                }
            } else if k.eq_ignore_ascii_case("style") {
                if !contains_ascii_ci(v.as_bytes(), b"url(")
                    && !contains_ascii_ci(v.as_bytes(), b"@import")
                    && !v.starts_with(' ')
                    && !v.ends_with(' ')
                    && !v.contains('\n')
                {
                    return true;
                }
                let mut cleaned = sanitize_css(v);
                if rebase_urls && contains_ascii_ci(cleaned.as_bytes(), b"url(") {
                    cleaned = rebase_css_urls(&cleaned, base_dir, norm_prefix);
                }
                if cleaned.trim().is_empty() {
                    return false;
                }
                if cleaned != *v {
                    updates.push((k.clone(), cleaned));
                }
            }
            true
        });
        if !updates.is_empty() {
            let attrs = dom.attrs_mut(id);
            for (uk, uv) in updates {
                if let Some((_, existing)) = attrs.iter_mut().find(|(k, _)| k == &uk) {
                    *existing = uv;
                }
            }
        }
        return;
    }

    let snapshot = dom.attrs(id).to_vec();
    let mut to_remove: Vec<String> = Vec::new();
    let mut to_update: Vec<(String, String)> = Vec::new();
    let is_anchor = dom.tag_name(id).is_some_and(|t| t == "a" || t == "area");
    for (k, v) in snapshot {
        let remove = k.as_bytes().starts_with(b"on")
            || k.eq_ignore_ascii_case("srcdoc")
            || k.eq_ignore_ascii_case("formaction")
            || ((k.eq_ignore_ascii_case("src")
                || k.eq_ignore_ascii_case("poster")
                || k.eq_ignore_ascii_case("data")
                || k.eq_ignore_ascii_case("background"))
                && !is_safe_resource_url(&v))
            || ((k.eq_ignore_ascii_case("href") || k.eq_ignore_ascii_case("xlink:href"))
                && !(if is_anchor {
                    is_safe_navigation_href(&v)
                } else {
                    is_safe_resource_url(&v)
                }));
        if remove {
            to_remove.push(k);
        } else if k.eq_ignore_ascii_case("srcset") {
            let cleaned = transform_srcset(&v, true, rebase_urls, base_dir, norm_prefix);
            if cleaned.is_empty() {
                to_remove.push(k);
            } else if cleaned != v {
                to_update.push((k, cleaned));
            }
        } else if k.eq_ignore_ascii_case("style") {
            let mut cleaned = sanitize_css(&v);
            if rebase_urls && contains_ascii_ci(cleaned.as_bytes(), b"url(") {
                cleaned = rebase_css_urls(&cleaned, base_dir, norm_prefix);
            }
            if cleaned.trim().is_empty() {
                to_remove.push(k);
            } else if cleaned != v {
                to_update.push((k, cleaned));
            }
        }
    }
    for k in to_remove {
        dom.remove_attr(id, &k);
    }
    for (k, v) in to_update {
        dom.set_attr(id, &k, v);
    }
    let has_lang = dom.has_attr(id, "lang");
    let has_xml_lang = dom.has_attr(id, "xml:lang");
    if has_lang || has_xml_lang {
        let norm = dom
            .attr(id, "lang")
            .and_then(|s| normalize_language_tag(Some(s)))
            .or_else(|| {
                dom.attr(id, "xml:lang")
                    .and_then(|s| normalize_language_tag(Some(s)))
            });
        if let Some(n) = norm {
            if dom.attr(id, "lang") != Some(n.as_str()) {
                dom.set_attr(id, "lang", n);
            }
        } else if has_lang {
            dom.remove_attr(id, "lang");
        }
    }
}

fn rebase_navigation_href(dom: &mut HtmlDom, id: NodeId, base_dir: &str, norm_prefix: &str) {
    let Some(val) = dom.attr(id, "href").map(|s| s.trim().to_owned()) else {
        return;
    };
    if val.is_empty() || val.starts_with('#') || !is_relative_resource_url(&val) {
        return;
    }
    let path_part = val.split(['#', '?']).next().unwrap_or("");
    let suffix = &val[path_part.len()..];
    let resolved = resolve_relative(base_dir, &safe_decode_url(path_part));
    dom.set_attr(
        id,
        "href",
        format!("{norm_prefix}{}{suffix}", encode_path_segments(&resolved)),
    );
}

fn rebase_attr(dom: &mut HtmlDom, id: NodeId, attr: &str, base_dir: &str, norm_prefix: &str) {
    let Some(val) = dom.attr(id, attr).map(|s| s.trim().to_owned()) else {
        return;
    };
    if !val.is_empty() && is_relative_resource_url(&val) {
        let path_part = val.split(['#', '?']).next().unwrap_or("");
        let suffix = &val[path_part.len()..];
        let resolved = resolve_relative(base_dir, &safe_decode_url(path_part));
        dom.set_attr(
            id,
            attr,
            format!("{norm_prefix}{}{suffix}", encode_path_segments(&resolved)),
        );
    }
}

fn rebase_srcset(dom: &mut HtmlDom, id: NodeId, base_dir: &str, norm_prefix: &str) {
    let Some(srcset) = dom.attr(id, "srcset").map(|s| s.trim().to_owned()) else {
        return;
    };
    if srcset.is_empty() {
        return;
    }
    let next = transform_srcset(&srcset, false, true, base_dir, norm_prefix);
    dom.set_attr(id, "srcset", next);
}

fn transform_srcset(
    srcset: &str,
    sanitize: bool,
    rebase: bool,
    base_dir: &str,
    norm_prefix: &str,
) -> String {
    srcset
        .split(',')
        .filter_map(|part| {
            let trimmed = part.trim();
            if trimmed.is_empty() {
                return None;
            }
            let space_idx = trimmed.find(char::is_whitespace);
            let url = space_idx.map_or(trimmed, |i| &trimmed[..i]);
            if sanitize && !is_safe_resource_url(url) {
                return None;
            }
            if rebase && is_relative_resource_url(url) {
                let desc = space_idx.map_or("", |i| &trimmed[i..]);
                let base = url.split(['#', '?']).next().unwrap_or("");
                let resolved = resolve_relative(base_dir, &safe_decode_url(base));
                Some(format!(
                    "{norm_prefix}{}{desc}",
                    encode_path_segments(&resolved)
                ))
            } else if sanitize {
                Some(trimmed.to_owned())
            } else {
                Some(part.to_owned())
            }
        })
        .collect::<Vec<_>>()
        .join(", ")
}

fn rebase_css_urls(css: &str, base_dir: &str, norm_prefix: &str) -> String {
    CSS_URL_RE
        .replace_all(css, |caps: &Captures| {
            let quote = &caps[1];
            let raw_url = caps[2].trim();
            if is_relative_resource_url(raw_url) {
                let path_part = raw_url.split(['#', '?']).next().unwrap_or("");
                let suffix = &raw_url[path_part.len()..];
                let resolved = resolve_relative(base_dir, &safe_decode_url(path_part));
                format!(
                    "url({quote}{norm_prefix}{}{suffix}{quote})",
                    encode_path_segments(&resolved)
                )
            } else {
                caps[0].to_owned()
            }
        })
        .into_owned()
}

fn resolve_and_rebase_img_src(
    dom: &mut HtmlDom,
    id: NodeId,
    base_dir: &str,
    norm_prefix: &str,
    rebase_urls: bool,
) -> Option<String> {
    let src = dom.attr(id, "src").map(str::trim).unwrap_or("").to_owned();
    if let Some(rest) = src.strip_prefix(norm_prefix) {
        let tail = rest.split(['#', '?']).next().unwrap_or("");
        Some(normalize_path(&safe_decode_url(tail)))
    } else if let Some(rest) = src.strip_prefix('/') {
        let tail = rest.split(['#', '?']).next().unwrap_or("");
        let decoded = normalize_path(&safe_decode_url(tail));
        if rebase_urls && norm_prefix != "/" {
            dom.set_attr(
                id,
                "src",
                format!("{norm_prefix}{}", encode_path_segments(&decoded)),
            );
        }
        Some(decoded)
    } else if rebase_urls && is_relative_resource_url(&src) {
        let base = src.split(['#', '?']).next().unwrap_or("");
        let suffix = &src[base.len()..];
        let resolved = resolve_relative(base_dir, &safe_decode_url(base));
        dom.set_attr(
            id,
            "src",
            format!("{norm_prefix}{}{suffix}", encode_path_segments(&resolved)),
        );
        Some(resolved)
    } else if rebase_urls {
        None
    } else {
        let base = src.split(['#', '?']).next().unwrap_or("");
        Some(normalize_path(&safe_decode_url(base)))
    }
}

fn append_aspect_ratio_style(dom: &mut HtmlDom, id: NodeId, w: i32, h: i32) {
    let existing = dom
        .attr(id, "style")
        .map(str::trim)
        .unwrap_or("")
        .to_owned();
    if existing.to_ascii_lowercase().contains("aspect-ratio") {
        return;
    }
    let ratio = format!("aspect-ratio: {w} / {h};");
    let next = if existing.is_empty() {
        ratio
    } else if existing.ends_with(';') {
        format!("{existing} {ratio}")
    } else {
        format!("{existing}; {ratio}")
    };
    dom.set_attr(id, "style", next);
}

fn is_footnote_icon_element(dom: &HtmlDom, id: NodeId) -> bool {
    if dom.has_attr(id, "zy-footnote") {
        return true;
    }
    if let Some(cls) = dom.attr(id, "class")
        && FOOTNOTE_ICON_CLASS_RE.is_match(cls)
    {
        return true;
    }
    let Some(parent) = dom.nodes[id].parent else {
        return false;
    };
    if let Some(pcls) = dom.attr(parent, "class")
        && FOOTNOTE_ICON_CLASS_RE.is_match(pcls)
    {
        return true;
    }
    if dom.tag_name(parent) == Some("a") {
        let et = dom
            .attr(parent, "epub:type")
            .unwrap_or("")
            .to_ascii_lowercase();
        let role = dom.attr(parent, "role").unwrap_or("");
        if et.contains("noteref")
            || et.contains("biblioref")
            || et.contains("glossref")
            || role.eq_ignore_ascii_case("doc-noteref")
            || role.eq_ignore_ascii_case("doc-biblioref")
            || role.eq_ignore_ascii_case("doc-glossref")
        {
            return true;
        }
    }
    false
}

#[allow(clippy::too_many_arguments)]
fn maybe_collect_img_illustration(
    dom: &HtmlDom,
    id: NodeId,
    resolved_path: &str,
    w: i32,
    h: i32,
    chapter_index: i32,
    chapter_title: &str,
    out: &mut Vec<(BookIllustration, NodeId)>,
) {
    if is_footnote_icon_element(dom, id) || !is_qualifying_illustration(w, h) {
        return;
    }
    let parent_cls = dom.nodes[id]
        .parent
        .and_then(|p| dom.attr(p, "class"))
        .unwrap_or("");
    let own_cls = dom.attr(id, "class").unwrap_or("");
    if !parent_cls.is_empty() || !own_cls.is_empty() {
        let combined = if parent_cls.is_empty() || own_cls.is_empty() {
            format!("{own_cls}{parent_cls}")
        } else {
            format!("{own_cls} {parent_cls}")
        };
        if DECORATIVE_TOKEN_RE.is_match(&combined) {
            return;
        }
    }
    let raw_alt = dom
        .attr(id, "alt")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned);
    let alt = raw_alt.or_else(|| {
        let mut cur = dom.nodes[id].parent;
        while let Some(p) = cur {
            if dom.tag_name(p) == Some("figure") {
                return dom
                    .find_first_tag(p, "figcaption")
                    .map(|fc| dom.text_content(fc).trim().to_owned())
                    .filter(|s| !s.is_empty());
            }
            cur = dom.nodes[p].parent;
        }
        None
    });
    out.push((
        BookIllustration {
            path: resolved_path.to_owned(),
            chapter_index,
            chapter_title: chapter_title.to_owned(),
            alt,
            width: w,
            height: h,
            block_index: 0,
        },
        id,
    ));
}

fn classify_image_container(dom: &mut HtmlDom, id: NodeId, w: i32, h: i32) {
    if is_footnote_icon_element(dom, id) {
        dom.add_class(id, "mr-inline-img");
        dom.add_class(id, "mr-footnote-icon");
        return;
    }
    let Some(parent) = dom.nodes[id].parent else {
        return;
    };
    let is_single_child =
        dom.element_children_count(parent) == 1 && !dom.has_non_ws_own_text(parent);
    let Some(parent_tag) = dom.tag_name(parent) else {
        return;
    };

    if parent_tag == "figure" {
        dom.add_class(id, "mr-block-img");
        dom.add_class(parent, "mr-image-container");
    } else if is_single_child && matches!(parent_tag, "p" | "div") {
        dom.add_class(parent, "mr-image-container");
        dom.add_class(id, "mr-block-img");
    } else if parent_tag == "a" && is_single_child {
        if let Some(gp) = dom.nodes[parent].parent {
            let gp_single = dom.element_children_count(gp) == 1 && !dom.has_non_ws_own_text(gp);
            if gp_single && matches!(dom.tag_name(gp), Some("p" | "div" | "figure")) {
                dom.add_class(gp, "mr-image-container");
                dom.add_class(id, "mr-block-img");
            }
        }
    } else if matches!(
        parent_tag,
        "p" | "span" | "h1" | "h2" | "h3" | "h4" | "h5" | "h6" | "li" | "td" | "th"
    ) {
        let is_small = (1..=120).contains(&w) || (1..=120).contains(&h);
        let is_unknown = w <= 0 && h <= 0;
        if is_small || is_unknown {
            dom.add_class(id, "mr-inline-img");
        }
    }
}

fn scope_split_part_ids(dom: &mut HtmlDom, prefix: &str) {
    let mut local_ids = HashSet::new();
    for id in 0..dom.nodes.len() {
        if let Some(el_id) = dom.attr(id, "id").filter(|s| !s.is_empty()) {
            local_ids.insert(el_id.to_owned());
        }
    }
    if local_ids.is_empty() {
        return;
    }
    for id in 0..dom.nodes.len() {
        if let Some(el_id) = dom.attr(id, "id").map(ToOwned::to_owned) {
            dom.set_attr(id, "id", format!("{prefix}{el_id}"));
        }
        for attr in ["href", "xlink:href"] {
            if let Some(val) = dom.attr(id, attr).map(ToOwned::to_owned)
                && let Some(frag) = val.strip_prefix('#')
                && local_ids.contains(frag)
            {
                dom.set_attr(id, attr, format!("#{prefix}{frag}"));
            }
        }
        for attr in [
            "fill",
            "stroke",
            "clip-path",
            "filter",
            "marker-start",
            "marker-mid",
            "marker-end",
        ] {
            if let Some(val) = dom.attr(id, attr).map(ToOwned::to_owned)
                && let Some(rest) = val.strip_prefix("url(#")
            {
                let target_id = rest.split(')').next().unwrap_or("");
                if local_ids.contains(target_id) {
                    dom.set_attr(
                        id,
                        attr,
                        val.replacen("url(#", &format!("url(#{prefix}"), 1),
                    );
                }
            }
        }
    }
}

fn clone_subtree_into(src: &HtmlDom, src_id: NodeId, dst: &mut HtmlDom) -> NodeId {
    let new_id = dst.nodes.len();
    let kind = src.nodes[src_id].kind.clone();
    dst.nodes.push(crate::parser::html_dom::DomNode {
        parent: None,
        children: Vec::new(),
        kind,
    });
    for &child in &src.nodes[src_id].children {
        let cloned_child = clone_subtree_into(src, child, dst);
        dst.append_child(new_id, cloned_child);
    }
    new_id
}

fn ensure_stage_section(dom: &mut HtmlDom, chapter_index: i32, is_single_illust: bool) -> NodeId {
    let body = dom.body().unwrap_or(dom.document);
    let inherited_lang = resolve_document_language(dom, body);
    let inherited_dir = resolve_document_dir(dom, body);

    let existing = find_mr_chapter_section(dom, body);
    if let Some(sec) = existing {
        dom.set_attr(sec, "id", format!("chapter-{chapter_index}"));
        dom.set_attr(sec, "data-chapter-index", chapter_index.to_string());
        if is_single_illust {
            dom.add_class(sec, "mr-single-illustration-chapter");
        }
        if let Some(lang) = extract_norm_lang(dom, sec).or(inherited_lang) {
            dom.set_attr(sec, "lang", lang);
        }
        if let Some(dir) = extract_norm_dir(dom, sec).or(inherited_dir) {
            dom.set_attr(sec, "dir", dir);
        }
        return sec;
    }

    let sec = dom.create_element("section");
    let body_class = dom
        .attr(body, "class")
        .map(str::trim)
        .unwrap_or("")
        .to_owned();
    let single_cls = if is_single_illust {
        " mr-single-illustration-chapter"
    } else {
        ""
    };
    let cls = if !body_class.is_empty() {
        format!("mr-chapter {body_class}{single_cls}")
    } else {
        format!("mr-chapter{single_cls}")
    };
    dom.set_attr(sec, "class", cls);
    dom.set_attr(sec, "id", format!("chapter-{chapter_index}"));
    dom.set_attr(sec, "data-chapter-index", chapter_index.to_string());
    if let Some(lang) = inherited_lang {
        dom.set_attr(sec, "lang", lang);
    }
    if let Some(dir) = inherited_dir {
        dom.set_attr(sec, "dir", dir);
    }

    let kids = dom.nodes[body].children.clone();
    for k in kids {
        dom.append_child(sec, k);
    }
    dom.append_child(body, sec);
    sec
}

fn find_mr_chapter_section(dom: &HtmlDom, root: NodeId) -> Option<NodeId> {
    let mut stack = vec![root];
    while let Some(id) = stack.pop() {
        if dom.tag_name(id) == Some("section") && dom.has_class(id, "mr-chapter") {
            return Some(id);
        }
        for &c in dom.nodes[id].children.iter().rev() {
            stack.push(c);
        }
    }
    None
}

fn resolve_document_language(dom: &HtmlDom, body: NodeId) -> Option<String> {
    extract_norm_lang(dom, body).or_else(|| dom.html_el().and_then(|h| extract_norm_lang(dom, h)))
}

fn extract_norm_lang(dom: &HtmlDom, id: NodeId) -> Option<String> {
    let raw = dom
        .attr(id, "lang")
        .filter(|s| !s.trim().is_empty())
        .or_else(|| dom.attr(id, "xml:lang"));
    normalize_language_tag(raw)
}

fn resolve_document_dir(dom: &HtmlDom, body: NodeId) -> Option<String> {
    extract_norm_dir(dom, body).or_else(|| dom.html_el().and_then(|h| extract_norm_dir(dom, h)))
}

fn extract_norm_dir(dom: &HtmlDom, id: NodeId) -> Option<String> {
    let d = dom.attr(id, "dir")?.trim().to_ascii_lowercase();
    matches!(d.as_str(), "ltr" | "rtl" | "auto").then_some(d)
}

fn build_bundle_payload(
    dom: &HtmlDom,
    section_id: NodeId,
    chapter_index: i32,
    pass: &SinglePassResult,
) -> ChapterBundlePayload {
    let body_classes = dom
        .body()
        .map(|b| {
            dom.class_names(b)
                .into_iter()
                .filter(|cls| !cls.starts_with("mr-") && !RESERVED_BODY_CLASSES.contains(cls))
                .map(ToOwned::to_owned)
                .collect()
        })
        .unwrap_or_default();
    let section_html = dom.serialize_node(section_id);
    let (vp_w, vp_h) = pass.fixed_viewport.unwrap_or((0, 0));
    ChapterBundlePayload {
        chapter_index,
        external_css_urls: pass.external_css_urls.clone(),
        inline_css: pass.inline_css_chunks.join("\n"),
        body_classes,
        section_html,
        is_fixed_layout: vp_w > 0 && vp_h > 0,
        viewport_width: vp_w,
        viewport_height: vp_h,
    }
}
