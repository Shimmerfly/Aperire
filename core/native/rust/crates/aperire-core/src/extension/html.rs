use sha2::{Digest, Sha256};

fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut out = String::with_capacity(64);
    for b in digest {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    out
}
use crate::model::{AperireError, ChapterBundlePayload};
use crate::parser::bundle_wire::{annotate_and_inspect_stage_dom, encode_bundle_wire};
use crate::parser::chinese::ChineseConversionMode;
use crate::parser::html_dom::{HtmlDom, NodeId, NodeKind};
use crate::parser::path_math::normalize_language_tag;
use crate::parser::xml_tree::parse_xml;
use regex::Regex;
use scraper::{ElementRef, Html, Selector};
use serde::Serialize;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::LazyLock;

pub const PROXY_IMAGE_PREFIX: &str = "ext-img/";

pub const SEMANTIC_INLINE_CSS: &str = ".emphasisDots {\n  font-style: normal;\n  text-emphasis-style: filled dot;\n  -webkit-text-emphasis-style: filled dot;\n}\nruby rt { font-size: 0.55em; }\n.chapter-group { opacity: 0.72; margin-block-end: 0.4em; }\n.chapter-title { margin-block-end: 1.4em; }\n.author-note { opacity: 0.85; margin-block: 1.2em; padding: 0.8em; }";

static DANGEROUS_CSS_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)url\s*\(|expression\s*\(|@import").expect("valid dangerous CSS regex")
});
static DANGEROUS_HREF_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)^\s*(?:javascript|vbscript|data):").expect("valid dangerous href regex")
});

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct HtmlElementSnapshot {
    tag: String,
    text: String,
    html: String,
    outer_html: String,
    attrs: BTreeMap<String, String>,
}

fn element_to_snapshot(el: ElementRef<'_>) -> HtmlElementSnapshot {
    let val = el.value();
    let tag = val.name().to_owned();
    let mut attrs = BTreeMap::new();
    for (k, v) in val.attrs() {
        attrs.insert(k.to_owned(), v.to_owned());
    }
    let text = if tag.eq_ignore_ascii_case("script") || tag.eq_ignore_ascii_case("style") {
        el.text().collect::<String>()
    } else {
        collapse_element_text(el)
    };
    HtmlElementSnapshot {
        tag,
        text,
        html: el.inner_html(),
        outer_html: el.html(),
        attrs,
    }
}

/// Mimics Jsoup's `Element.text()`: joins descendant text nodes with HTML ASCII whitespace normalized,
/// preserving CJK ideographic space (`\u{3000}`).
fn collapse_element_text(el: ElementRef<'_>) -> String {
    let mut out = String::new();
    let mut prev_ws = false;
    for part in el.text() {
        for ch in part.chars() {
            if matches!(ch, ' ' | '\t' | '\n' | '\r' | '\u{000C}') {
                if !prev_ws && !out.is_empty() {
                    out.push(' ');
                    prev_ws = true;
                }
            } else {
                out.push(ch);
                prev_ws = false;
            }
        }
    }
    if out.ends_with(' ') {
        out.pop();
    }
    out
}

pub fn select_all_json(html: &str, css_selector: &str) -> Result<String, AperireError> {
    let selector = Selector::parse(css_selector).map_err(|e| {
        AperireError::CorruptedContent(format!("Invalid CSS selector '{css_selector}': {e:?}"))
    })?;
    let doc = Html::parse_document(html);
    let snapshots: Vec<HtmlElementSnapshot> =
        doc.select(&selector).map(element_to_snapshot).collect();
    serde_json::to_string(&snapshots)
        .map_err(|e| AperireError::CorruptedContent(format!("JSON serialization error: {e}")))
}

pub fn select_first_json(html: &str, css_selector: &str) -> Result<String, AperireError> {
    let selector = Selector::parse(css_selector).map_err(|e| {
        AperireError::CorruptedContent(format!("Invalid CSS selector '{css_selector}': {e:?}"))
    })?;
    let doc = Html::parse_document(html);
    match doc.select(&selector).next() {
        Some(el) => serde_json::to_string(&element_to_snapshot(el))
            .map_err(|e| AperireError::CorruptedContent(format!("JSON serialization error: {e}"))),
        None => Ok("null".to_owned()),
    }
}

static BING_COVER_SELECTOR: LazyLock<Selector> =
    LazyLock::new(|| Selector::parse("a.iusc[m]").expect("valid selector"));

/// Extracts Bing Image Search `a.iusc[m]` JSON payloads without Jsoup.
pub fn extract_bing_cover_meta_json(html: &str) -> Vec<String> {
    let doc = Html::parse_document(html);
    doc.select(&BING_COVER_SELECTOR)
        .filter_map(|el| {
            el.value()
                .attr("m")
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned)
        })
        .collect()
}

// ---------------------------------------------------------------------------
// ExtensionHtmlBridge.cleanChapterHtml (Safelist + XHTML output)
// ---------------------------------------------------------------------------

#[inline]
fn is_safelist_tag(tag: &str) -> bool {
    matches!(
        tag,
        "p" | "br"
            | "hr"
            | "div"
            | "span"
            | "blockquote"
            | "h1"
            | "h2"
            | "h3"
            | "h4"
            | "h5"
            | "h6"
            | "ruby"
            | "rb"
            | "rt"
            | "rp"
            | "em"
            | "strong"
            | "i"
            | "b"
            | "u"
            | "s"
            | "del"
            | "sub"
            | "sup"
            | "ul"
            | "ol"
            | "li"
            | "figure"
            | "figcaption"
            | "img"
            | "a"
    )
}

#[inline]
fn is_drop_subtree_tag(tag: &str) -> bool {
    matches!(
        tag,
        "script"
            | "style"
            | "noscript"
            | "iframe"
            | "object"
            | "embed"
            | "applet"
            | "template"
            | "head"
    )
}

#[inline]
fn is_xhtml_void_tag(tag: &str) -> bool {
    matches!(tag, "br" | "hr" | "img")
}

#[inline]
fn is_http_or_https(val: &str) -> bool {
    let t = val.trim();
    t.len() >= 7
        && (t[..7].eq_ignore_ascii_case("http://")
            || (t.len() >= 8 && t[..8].eq_ignore_ascii_case("https://")))
}

pub fn clean_chapter_html(html: &str) -> String {
    let dom = HtmlDom::parse_fragment(html);
    let root = dom.body().unwrap_or(dom.document);
    let mut out = String::with_capacity(html.len());
    for &child in &dom.nodes[root].children {
        write_cleaned_xhtml(&dom, child, &mut out);
    }
    out.trim().to_owned()
}

fn write_cleaned_xhtml(dom: &HtmlDom, id: NodeId, out: &mut String) {
    match &dom.nodes[id].kind {
        NodeKind::Document => {
            for &c in &dom.nodes[id].children {
                write_cleaned_xhtml(dom, c, out);
            }
        }
        NodeKind::Comment(_) => {}
        NodeKind::Text(t) => escape_xhtml_text(t, out),
        NodeKind::Element { name, attrs } => {
            let tag = name.local.as_ref();
            if is_drop_subtree_tag(tag) {
                return;
            }
            if !is_safelist_tag(tag) {
                for &c in &dom.nodes[id].children {
                    write_cleaned_xhtml(dom, c, out);
                }
                return;
            }
            out.push('<');
            out.push_str(tag);
            for (k, v) in attrs {
                let lower_k = k.to_ascii_lowercase();
                let allowed = match lower_k.as_str() {
                    "class" | "lang" | "xml:lang" | "dir" => true,
                    "src" if tag == "img" => is_http_or_https(v),
                    "alt" | "width" | "height" if tag == "img" => true,
                    "href" if tag == "a" => is_http_or_https(v),
                    _ => false,
                };
                if allowed {
                    out.push(' ');
                    out.push_str(&lower_k);
                    out.push_str("=\"");
                    escape_xhtml_attr(v, out);
                    out.push('"');
                }
            }
            if is_xhtml_void_tag(tag) {
                out.push_str(" />");
            } else {
                out.push('>');
                for &c in &dom.nodes[id].children {
                    write_cleaned_xhtml(dom, c, out);
                }
                out.push_str("</");
                out.push_str(tag);
                out.push('>');
            }
        }
    }
}

fn escape_xhtml_text(text: &str, out: &mut String) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            _ => out.push(ch),
        }
    }
}

fn escape_xhtml_attr(text: &str, out: &mut String) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '"' => out.push_str("&quot;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            _ => out.push(ch),
        }
    }
}

// ---------------------------------------------------------------------------
// OnlineChapterBundleFormatter (replaces OnlineChapterBundleFormatter.kt Jsoup)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone)]
pub struct OnlineChapterInput {
    pub title: String,
    pub group_title: Option<String>,
    pub author_note_before: Option<String>,
    pub body_html: String,
    pub author_note_after: Option<String>,
    pub image_urls: Vec<String>,
}

#[derive(Debug, Clone)]
pub struct FormattedOnlineChapter {
    pub payload: ChapterBundlePayload,
    pub image_url_map: Vec<(String, String)>,
}

#[derive(Debug, Clone)]
pub struct FormattedOnlineChapterWire {
    pub wire_bytes: Vec<u8>,
    pub image_url_map: Vec<(String, String)>,
}

pub fn format_online_chapter_wire(
    input: &OnlineChapterInput,
    chapter_index: i32,
    resource_prefix: &str,
    conversion_mode: ChineseConversionMode,
) -> FormattedOnlineChapterWire {
    let mut formatted = format_online_chapter(input, chapter_index, resource_prefix);
    let mut dom = HtmlDom::parse_fragment(&formatted.payload.section_html);
    let caps = if let Some(section_id) = dom.find_first_tag(dom.document, "section") {
        let caps = annotate_and_inspect_stage_dom(&mut dom, section_id, false);
        formatted.payload.section_html = dom.serialize_node(section_id);
        caps
    } else {
        crate::parser::bundle_wire::BundleCapabilities::default()
    };
    let wire_bytes = encode_bundle_wire(&formatted.payload, caps, conversion_mode);
    FormattedOnlineChapterWire {
        wire_bytes,
        image_url_map: formatted.image_url_map,
    }
}

pub fn build_proxy_relative_path(remote_url: &str) -> String {
    let hash = sha256_hex(remote_url.as_bytes());
    let ext = guess_image_extension(remote_url);
    format!("{PROXY_IMAGE_PREFIX}{hash}.{ext}")
}

pub fn format_online_chapter(
    input: &OnlineChapterInput,
    chapter_index: i32,
    resource_prefix: &str,
) -> FormattedOnlineChapter {
    let norm_prefix = normalize_resource_prefix(resource_prefix);
    let mut image_url_map: Vec<(String, String)> = Vec::new();
    let mut image_url_seen: HashMap<String, usize> = HashMap::new();

    let mut out = String::with_capacity(input.body_html.len() + 256);
    out.push_str("<section class=\"mr-chapter\" id=\"chapter-");
    out.push_str(&chapter_index.to_string());
    out.push_str("\" data-chapter-index=\"");
    out.push_str(&chapter_index.to_string());
    out.push_str("\">");

    if let Some(group) = input
        .group_title
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        out.push_str("<p class=\"chapter-group\">");
        escape_html_text_fast(group, &mut out);
        out.push_str("</p>");
    }

    let title = input.title.trim();
    if !title.is_empty() {
        out.push_str("<h1 class=\"chapter-title\">");
        escape_html_text_fast(title, &mut out);
        out.push_str("</h1>");
    }

    if let Some(note) = input
        .author_note_before
        .as_deref()
        .filter(|s| !s.trim().is_empty())
    {
        out.push_str("<aside class=\"author-note\">");
        append_sanitized_fragment(note, &mut out, &mut |dom, img_id, url| {
            let rel = build_proxy_relative_path(url);
            if let Some(&idx) = image_url_seen.get(&rel) {
                image_url_map[idx].1 = url.to_owned();
            } else {
                image_url_seen.insert(rel.clone(), image_url_map.len());
                image_url_map.push((rel.clone(), url.to_owned()));
            }
            dom.set_attr(img_id, "src", format!("{norm_prefix}{rel}"));
            dom.set_attr(img_id, "decoding", "async".to_owned());
        });
        out.push_str("</aside>");
    }

    out.push_str("<div class=\"chapter-body\">");
    append_sanitized_fragment(&input.body_html, &mut out, &mut |dom, img_id, url| {
        let rel = build_proxy_relative_path(url);
        if let Some(&idx) = image_url_seen.get(&rel) {
            image_url_map[idx].1 = url.to_owned();
        } else {
            image_url_seen.insert(rel.clone(), image_url_map.len());
            image_url_map.push((rel.clone(), url.to_owned()));
        }
        dom.set_attr(img_id, "src", format!("{norm_prefix}{rel}"));
        dom.set_attr(img_id, "decoding", "async".to_owned());
    });
    out.push_str("</div>");

    if let Some(note) = input
        .author_note_after
        .as_deref()
        .filter(|s| !s.trim().is_empty())
    {
        out.push_str("<aside class=\"author-note\">");
        append_sanitized_fragment(note, &mut out, &mut |dom, img_id, url| {
            let rel = build_proxy_relative_path(url);
            if let Some(&idx) = image_url_seen.get(&rel) {
                image_url_map[idx].1 = url.to_owned();
            } else {
                image_url_seen.insert(rel.clone(), image_url_map.len());
                image_url_map.push((rel.clone(), url.to_owned()));
            }
            dom.set_attr(img_id, "src", format!("{norm_prefix}{rel}"));
            dom.set_attr(img_id, "decoding", "async".to_owned());
        });
        out.push_str("</aside>");
    }

    out.push_str("</section>");

    FormattedOnlineChapter {
        payload: ChapterBundlePayload {
            chapter_index,
            external_css_urls: Vec::new(),
            inline_css: SEMANTIC_INLINE_CSS.to_owned(),
            body_classes: Vec::new(),
            section_html: out,
            is_fixed_layout: false,
            viewport_width: 0,
            viewport_height: 0,
        },
        image_url_map,
    }
}

pub fn count_online_readable_chars(input: &OnlineChapterInput) -> i64 {
    let mut combined = String::with_capacity(input.body_html.len() + input.title.len() + 64);
    combined.push_str(&input.title);
    combined.push('\n');
    if let Some(note) = &input.author_note_before {
        combined.push_str(note);
        combined.push('\n');
    }
    combined.push_str(&input.body_html);
    if let Some(note) = &input.author_note_after {
        combined.push('\n');
        combined.push_str(note);
    }

    let dom = HtmlDom::parse_fragment(&combined);
    let root = dom.body().unwrap_or(dom.document);
    let mut count = 0i64;
    count_non_ws_chars_skip_ruby(&dom, root, &mut count);
    count.max(1)
}

fn count_non_ws_chars_skip_ruby(dom: &HtmlDom, id: NodeId, count: &mut i64) {
    match &dom.nodes[id].kind {
        NodeKind::Text(t) => {
            for ch in t.chars() {
                if !ch.is_whitespace() {
                    *count += 1;
                }
            }
        }
        NodeKind::Element { name, .. } => {
            if matches!(name.local.as_ref(), "script" | "style" | "rt" | "rp") {
                return;
            }
            for &c in &dom.nodes[id].children {
                count_non_ws_chars_skip_ruby(dom, c, count);
            }
        }
        NodeKind::Document => {
            for &c in &dom.nodes[id].children {
                count_non_ws_chars_skip_ruby(dom, c, count);
            }
        }
        NodeKind::Comment(_) => {}
    }
}

pub fn rewrite_html_images_for_epub(
    raw_html: &str,
    url_to_href: &HashMap<String, String>,
) -> String {
    let mut out = String::with_capacity(raw_html.len());
    append_sanitized_fragment(raw_html, &mut out, &mut |dom, img_id, url| {
        if let Some(href) = url_to_href.get(url) {
            dom.set_attr(
                img_id,
                "src",
                format!("../{}", href.trim_start_matches('/')),
            );
        } else {
            dom.detach(img_id);
        }
    });
    out
}

pub fn extract_remote_image_urls(input: &OnlineChapterInput) -> Vec<String> {
    let mut urls = Vec::new();
    let mut seen = HashSet::new();
    for raw in &input.image_urls {
        if let Some(norm) = normalize_http_url(raw)
            && seen.insert(norm.clone())
        {
            urls.push(norm);
        }
    }
    let mut combined = String::new();
    if let Some(b) = &input.author_note_before {
        combined.push_str(b);
    }
    combined.push_str(&input.body_html);
    if let Some(a) = &input.author_note_after {
        combined.push_str(a);
    }
    if combined.to_ascii_lowercase().contains("<img") {
        let dom = HtmlDom::parse_fragment(&combined);
        let root = dom.body().unwrap_or(dom.document);
        let mut stack = vec![root];
        while let Some(id) = stack.pop() {
            if dom.tag_name(id) == Some("img") {
                let raw = dom
                    .attr(id, "src")
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .or_else(|| {
                        dom.attr(id, "data-src")
                            .map(str::trim)
                            .filter(|s| !s.is_empty())
                    })
                    .or_else(|| {
                        dom.attr(id, "data-original")
                            .map(str::trim)
                            .filter(|s| !s.is_empty())
                    })
                    .unwrap_or("");
                if let Some(norm) = normalize_http_url(raw)
                    && seen.insert(norm.clone())
                {
                    urls.push(norm);
                }
            }
            for &c in dom.nodes[id].children.iter().rev() {
                stack.push(c);
            }
        }
    }
    urls
}

fn append_sanitized_fragment<F>(raw_html: &str, out: &mut String, on_remote_image: &mut F)
where
    F: FnMut(&mut HtmlDom, NodeId, &str),
{
    let mut dom = HtmlDom::parse_fragment(raw_html);
    let root = dom.body().unwrap_or(dom.document);
    let children = dom.nodes[root].children.clone();
    for child in children {
        write_sanitized_node(&mut dom, child, out, on_remote_image);
    }
}

fn write_sanitized_node<F>(dom: &mut HtmlDom, id: NodeId, out: &mut String, on_remote_image: &mut F)
where
    F: FnMut(&mut HtmlDom, NodeId, &str),
{
    match &dom.nodes[id].kind {
        NodeKind::Document => {
            let children = dom.nodes[id].children.clone();
            for child in children {
                write_sanitized_node(dom, child, out, on_remote_image);
            }
        }
        NodeKind::Comment(c) => {
            out.push_str("<!--");
            out.push_str(c);
            out.push_str("-->");
        }
        NodeKind::Text(t) => {
            let raw_parent = dom.nodes[id]
                .parent
                .and_then(|p| dom.tag_name(p))
                .is_some_and(|tag| {
                    matches!(tag, "style" | "script" | "xmp" | "noembed" | "noframes")
                });
            if raw_parent {
                out.push_str(t);
            } else {
                escape_sanitized_html_text(t, out);
            }
        }
        NodeKind::Element { name, .. } => {
            let tag_local = name.local.clone();
            let tag = tag_local.as_ref();
            if is_online_dangerous_tag(tag) {
                return;
            }
            let is_img = tag == "img";
            let raw_src = if is_img {
                find_img_raw_src(dom, id)
            } else {
                None
            };

            let mut explicit_lang: Option<String> = None;
            let mut xml_lang: Option<String> = None;
            if let NodeKind::Element { attrs, .. } = &mut dom.nodes[id].kind {
                attrs.retain(|(k, v)| {
                    if is_dangerous_online_attr(k, v) || (is_img && is_stripped_img_attr(k)) {
                        return false;
                    }
                    if k.eq_ignore_ascii_case("lang") {
                        explicit_lang = Some(v.clone());
                    } else if k.eq_ignore_ascii_case("xml:lang") {
                        xml_lang = Some(v.clone());
                    }
                    true
                });
            }
            if explicit_lang.is_some() || xml_lang.is_some() {
                let normalized = normalize_language_tag(explicit_lang.as_deref())
                    .or_else(|| normalize_language_tag(xml_lang.as_deref()));
                if let Some(norm) = normalized {
                    dom.set_attr(id, "lang", norm);
                } else if explicit_lang.is_some() {
                    dom.remove_attr(id, "lang");
                }
            }

            if let Some(raw_src) = raw_src {
                if let Some(norm) = normalize_http_url(&raw_src) {
                    on_remote_image(dom, id, &norm);
                    if dom.nodes[id].parent.is_none() {
                        return;
                    }
                } else if raw_src.len() >= 11 && raw_src[..11].eq_ignore_ascii_case("data:image/") {
                    dom.set_attr(id, "src", raw_src);
                    dom.set_attr(id, "decoding", "async".to_owned());
                } else {
                    return;
                }
            }

            let tag = tag_local.as_ref();
            out.push('<');
            out.push_str(tag);
            if let NodeKind::Element { attrs, .. } = &dom.nodes[id].kind {
                for (k, v) in attrs {
                    out.push(' ');
                    out.push_str(k);
                    out.push_str("=\"");
                    escape_sanitized_html_attr(v, out);
                    out.push('"');
                }
            }
            out.push('>');
            if !is_sanitized_void_tag(tag) {
                let children = dom.nodes[id].children.clone();
                for child in children {
                    write_sanitized_node(dom, child, out, on_remote_image);
                }
                out.push_str("</");
                out.push_str(tag);
                out.push('>');
            }
        }
    }
}

fn is_dangerous_online_attr(k: &str, v: &str) -> bool {
    let bytes = k.as_bytes();
    (bytes.len() >= 2 && bytes[..2].eq_ignore_ascii_case(b"on"))
        || k.eq_ignore_ascii_case("srcdoc")
        || k.eq_ignore_ascii_case("formaction")
        || ((k.eq_ignore_ascii_case("href") || k.eq_ignore_ascii_case("xlink:href"))
            && DANGEROUS_HREF_RE.is_match(v))
        || (k.eq_ignore_ascii_case("style") && DANGEROUS_CSS_RE.is_match(v))
}

fn is_stripped_img_attr(k: &str) -> bool {
    k.eq_ignore_ascii_case("srcset")
        || k.eq_ignore_ascii_case("loading")
        || k.eq_ignore_ascii_case("data-src")
        || k.eq_ignore_ascii_case("data-original")
}

fn find_img_raw_src(dom: &HtmlDom, id: NodeId) -> Option<String> {
    ["src", "data-src", "data-original"]
        .into_iter()
        .filter_map(|name| dom.attr(id, name))
        .map(str::trim)
        .find(|s| !s.is_empty())
        .map(str::to_owned)
        .or(Some(String::new()))
}

fn is_sanitized_void_tag(tag: &str) -> bool {
    matches!(
        tag,
        "area"
            | "base"
            | "br"
            | "col"
            | "embed"
            | "hr"
            | "img"
            | "input"
            | "link"
            | "meta"
            | "param"
            | "source"
            | "track"
            | "wbr"
    )
}

fn escape_sanitized_html_text(text: &str, out: &mut String) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '\u{00A0}' => out.push_str("&nbsp;"),
            _ => out.push(ch),
        }
    }
}

fn escape_sanitized_html_attr(text: &str, out: &mut String) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '"' => out.push_str("&quot;"),
            '\u{00A0}' => out.push_str("&nbsp;"),
            _ => out.push(ch),
        }
    }
}

#[inline]
fn is_online_dangerous_tag(tag: &str) -> bool {
    matches!(
        tag,
        "script"
            | "iframe"
            | "object"
            | "embed"
            | "form"
            | "input"
            | "button"
            | "textarea"
            | "select"
            | "style"
            | "link"
            | "meta"
            | "base"
            | "noscript"
            | "applet"
    )
}

fn normalize_http_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    if (trimmed.len() >= 8 && trimmed[..8].eq_ignore_ascii_case("https://"))
        || (trimmed.len() >= 7 && trimmed[..7].eq_ignore_ascii_case("http://"))
    {
        Some(trimmed.to_owned())
    } else if trimmed.starts_with("//") {
        Some(format!("https:{trimmed}"))
    } else {
        None
    }
}

fn normalize_resource_prefix(prefix: &str) -> String {
    let trimmed = prefix.trim();
    if trimmed.is_empty() || trimmed == "/" {
        return "/".to_owned();
    }
    let with_leading = if trimmed.starts_with('/') {
        trimmed.to_owned()
    } else {
        format!("/{trimmed}")
    };
    if with_leading.ends_with('/') {
        with_leading
    } else {
        format!("{with_leading}/")
    }
}

fn guess_image_extension(url: &str) -> &'static str {
    let path = url
        .split('?')
        .next()
        .unwrap_or(url)
        .split('#')
        .next()
        .unwrap_or(url)
        .to_ascii_lowercase();
    if path.ends_with(".png") {
        "png"
    } else if path.ends_with(".webp") {
        "webp"
    } else if path.ends_with(".gif") {
        "gif"
    } else if path.ends_with(".avif") {
        "avif"
    } else if path.ends_with(".svg") {
        "svg"
    } else {
        "jpg"
    }
}

fn escape_html_text_fast(text: &str, out: &mut String) {
    for ch in text.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            _ => out.push(ch),
        }
    }
}

// ---------------------------------------------------------------------------
// NDL OpenSearch XML parser (replaces BookMetadataResponseParsers Jsoup XML)
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct NdlXmlItem {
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

pub fn parse_ndl_opensearch_xml(xml: &str) -> Vec<NdlXmlItem> {
    if xml.trim().is_empty() {
        return Vec::new();
    }
    let root = parse_xml(xml);
    let mut items = Vec::new();
    let mut channels = Vec::new();
    root.find_all_local("channel", &mut channels);
    let mut item_nodes = Vec::new();
    for ch in channels {
        for c in ch.element_children() {
            if c.local_name().eq_ignore_ascii_case("item") {
                item_nodes.push(c);
            }
        }
    }
    if item_nodes.is_empty() {
        root.find_all_local("item", &mut item_nodes);
    }

    for item in item_nodes {
        let first_text = |exact_tag: &str| -> Option<String> {
            item.element_children()
                .find(|c| c.raw_name.eq_ignore_ascii_case(exact_tag))
                .map(|c| c.text().trim().to_owned())
                .filter(|s| !s.is_empty())
        };
        let all_texts = |exact_tag: &str| -> Vec<String> {
            item.element_children()
                .filter(|c| c.raw_name.eq_ignore_ascii_case(exact_tag))
                .map(|c| c.text().trim().to_owned())
                .filter(|s| !s.is_empty())
                .collect()
        };

        let Some(title) = first_text("dc:title").or_else(|| first_text("title")) else {
            continue;
        };
        let mut creators = all_texts("dc:creator");
        if creators.is_empty() {
            creators = all_texts("author");
        }
        let subjects = all_texts("dc:subject");
        let mut isbn_candidates = Vec::new();
        for c in item.element_children() {
            if (c.raw_name.eq_ignore_ascii_case("dc:identifier")
                || c.local_name().eq_ignore_ascii_case("identifier"))
                && c.attr("xsi:type")
                    .or_else(|| c.attr("type"))
                    .is_some_and(|t| t.to_ascii_uppercase().contains("ISBN"))
            {
                let val = c.text().trim().to_owned();
                if !val.is_empty() {
                    isbn_candidates.push(val);
                }
            }
        }

        items.push(NdlXmlItem {
            title,
            volume: first_text("dcndl:volume"),
            creators,
            subjects,
            series_title: first_text("dcndl:seriesTitle"),
            publisher: first_text("dc:publisher"),
            issued: first_text("dcterms:issued"),
            pub_date: first_text("pubDate"),
            language: first_text("dc:language"),
            extent: first_text("dc:extent"),
            title_transcription: first_text("dcndl:titleTranscription"),
            creator_transcription: first_text("dcndl:creatorTranscription"),
            link: first_text("link"),
            isbn_candidates,
        });
    }
    items
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn html_bridge_select_and_clean_match_contract() {
        let dirty = r#"<p style="color:red" onclick="alert(1)">彼女は<ruby><rb>星</rb><rt>ほし</rt></ruby>を見た。</p><p><em class="emphasisDots">重要</em><script>evil()</script></p>"#;
        let cleaned = clean_chapter_html(dirty);
        assert!(cleaned.contains("<ruby><rb>星</rb><rt>ほし</rt></ruby>"));
        assert!(cleaned.contains(r#"class="emphasisDots""#));
        assert!(!cleaned.contains("<script"));
        assert!(!cleaned.contains("onclick"));
        assert!(!cleaned.contains("style="));

        let first = select_first_json(r#"<div><a href="/works/1">Title</a></div>"#, "a").unwrap();
        assert!(first.contains(r#""text":"Title""#));
        assert!(first.contains(r#""href":"/works/1""#));

        let next_data = select_first_json(
            r#"<html><body><script id="__NEXT_DATA__" type="application/json">{"props":{"ok":true}}</script></body></html>"#,
            "script#__NEXT_DATA__",
        )
        .unwrap();
        assert!(next_data.contains(r#"\"props\":{\"ok\":true}"#));
        assert_eq!(
            select_first_json("<div></div>", ".missing").unwrap(),
            "null"
        );
    }

    #[test]
    fn online_chapter_formatter_sanitizes_and_rewrites_images() {
        let input = OnlineChapterInput {
            title: "第一話".to_owned(),
            group_title: Some("第一章".to_owned()),
            author_note_before: Some(r#"<p onclick="x()">前書き<script>bad()</script></p>"#.to_owned()),
            body_html: r#"<p><ruby>星屑<rt>ほしくず</rt></ruby></p><img data-src="https://cdn.example.com/a.png?v=1" srcset="bad" /><img src="javascript:alert(1)" />"#.to_owned(),
            author_note_after: None,
            image_urls: Vec::new(),
        };
        let formatted = format_online_chapter(&input, 2, "/uuid/");
        assert!(formatted.payload.section_html.contains(r#"id="chapter-2""#));
        assert!(
            formatted
                .payload
                .section_html
                .contains("<ruby>星屑<rt>ほしくず</rt></ruby>")
        );
        assert!(!formatted.payload.section_html.contains("script"));
        assert!(!formatted.payload.section_html.contains("onclick"));
        assert!(!formatted.payload.section_html.contains("srcset"));
        assert_eq!(formatted.image_url_map.len(), 1);
        assert!(formatted.image_url_map[0].0.starts_with("ext-img/"));
        assert!(formatted.image_url_map[0].0.ends_with(".png"));
        assert_eq!(
            count_online_readable_chars(&input),
            ("第一話".chars().count() + "前書き".chars().count() + "星屑".chars().count()) as i64
        );

        let wire =
            format_online_chapter_wire(&input, 2, "/uuid/", ChineseConversionMode::ToSimplified);
        assert!(wire.wire_bytes.starts_with(b"APRB"));
        let meta_len = u32::from_le_bytes(wire.wire_bytes[4..8].try_into().unwrap()) as usize;
        let meta: serde_json::Value =
            serde_json::from_slice(&wire.wire_bytes[8..8 + meta_len]).unwrap();
        let html = String::from_utf8(wire.wire_bytes[8 + meta_len..].to_vec()).unwrap();
        assert_eq!(meta["preAnnotated"], true);
        assert_eq!(meta["hasStylesheetColors"], false);
        assert_eq!(meta["hasInlineColors"], false);
        assert!(html.contains(r#"data-mr-blocks="1""#));
        assert_eq!(wire.image_url_map.len(), 1);
    }

    #[test]
    fn ndl_xml_and_bing_cover_extractors_work() {
        let xml = r#"<rss xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcndl="http://ndl.go.jp/dcndl/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
            <channel><item>
                <dc:title>銀河鉄道の夜</dc:title>
                <dcndl:volume>1</dcndl:volume>
                <dc:creator>宮沢賢治 著</dc:creator>
                <dc:identifier xsi:type="dcndl:ISBN">978-4-10-109205-8</dc:identifier>
            </item></channel>
        </rss>"#;
        let items = parse_ndl_opensearch_xml(xml);
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].title, "銀河鉄道の夜");
        assert_eq!(items[0].volume.as_deref(), Some("1"));
        assert_eq!(items[0].isbn_candidates, vec!["978-4-10-109205-8"]);

        let bing =
            r#"<html><body><a class="iusc" m='{"murl":"https://a.com/1.jpg"}'></a></body></html>"#;
        let metas = extract_bing_cover_meta_json(bing);
        assert_eq!(metas, vec![r#"{"murl":"https://a.com/1.jpg"}"#]);
    }

    #[test]
    fn sanitizer_skips_dangerous_subtrees_without_ghost_images() {
        let input = OnlineChapterInput {
            title: "T".to_owned(),
            group_title: None,
            author_note_before: None,
            body_html: concat!(
                r#"<form><img src="https://ghost.example/a.png"><p>inner</p></form>"#,
                r#"<noscript><img src="https://ghost.example/b.png"></noscript>"#,
                r#"<p onclick="x()" lang="zh-Hans-CN">A&nbsp;B<!--c--><br><span>ok</span><hr><img data-original="https://ok.example/c.png"></p>"#
            )
            .to_owned(),
            author_note_after: None,
            image_urls: Vec::new(),
        };
        let formatted = format_online_chapter(&input, 0, "/p/");
        let html = &formatted.payload.section_html;
        assert!(!html.contains("ghost.example"));
        assert!(!html.contains("inner"));
        assert!(!html.contains("<form"));
        assert!(
            html.contains(r#"<p lang="zh-Hans-CN">A&nbsp;B<!--c--><br><span>ok</span></p>"#),
            "{html}"
        );
        assert_eq!(formatted.image_url_map.len(), 1);
        assert_eq!(formatted.image_url_map[0].1, "https://ok.example/c.png");

        let rewritten = rewrite_html_images_for_epub(
            r#"<div><img src="https://keep.example/1.png"><img src="https://drop.example/2.png"></div>"#,
            &HashMap::from([(
                "https://keep.example/1.png".to_owned(),
                "img/1.png".to_owned(),
            )]),
        );
        assert_eq!(rewritten, r#"<div><img src="../img/1.png"></div>"#);
    }
}
