use crate::model::ChapterBundlePayload;
use crate::parser::chinese::{ChineseConversionMode, convert_chinese_html};
use crate::parser::contains_ascii_ci;
use crate::parser::html_dom::{HtmlDom, NodeId, NodeKind, collect_dom_blocks};
use serde::Serialize;
use std::borrow::Cow;

pub const APRB_MAGIC: &[u8; 4] = b"APRB";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct BundleCapabilities {
    pub pre_annotated: bool,
    pub has_inline_colors: bool,
    pub has_footnote_candidates: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct WireBundleMeta<'a> {
    chapter_index: i32,
    external_css_urls: &'a [String],
    inline_css: &'a str,
    body_classes: &'a [String],
    is_fixed_layout: bool,
    viewport_width: i32,
    viewport_height: i32,
    pre_annotated: bool,
    has_inline_colors: bool,
    has_footnote_candidates: bool,
    has_stylesheet_colors: bool,
}

#[inline]
pub fn detect_stylesheet_colors(external_css_urls: &[String], inline_css: &str) -> bool {
    if !external_css_urls.is_empty() {
        return true;
    }
    if inline_css.is_empty() {
        return false;
    }
    let bytes = inline_css.as_bytes();
    contains_ascii_ci(bytes, b"color") || contains_ascii_ci(bytes, b"background")
}

pub fn encode_bundle_wire(
    payload: &ChapterBundlePayload,
    caps: BundleCapabilities,
    conversion_mode: ChineseConversionMode,
) -> Vec<u8> {
    let html_cow: Cow<'_, str> =
        if conversion_mode == ChineseConversionMode::None || payload.section_html.is_empty() {
            Cow::Borrowed(&payload.section_html)
        } else {
            Cow::Owned(convert_chinese_html(&payload.section_html, conversion_mode))
        };

    let has_stylesheet_colors =
        detect_stylesheet_colors(&payload.external_css_urls, &payload.inline_css);

    let meta = WireBundleMeta {
        chapter_index: payload.chapter_index,
        external_css_urls: &payload.external_css_urls,
        inline_css: &payload.inline_css,
        body_classes: &payload.body_classes,
        is_fixed_layout: payload.is_fixed_layout,
        viewport_width: payload.viewport_width,
        viewport_height: payload.viewport_height,
        pre_annotated: caps.pre_annotated,
        has_inline_colors: caps.has_inline_colors,
        has_footnote_candidates: caps.has_footnote_candidates,
        has_stylesheet_colors,
    };

    let meta_bytes = serde_json::to_vec(&meta).unwrap_or_default();
    let meta_len = u32::try_from(meta_bytes.len()).unwrap_or(u32::MAX);
    let html_bytes = html_cow.as_bytes();

    let mut out = Vec::with_capacity(8 + meta_bytes.len() + html_bytes.len());
    out.extend_from_slice(APRB_MAGIC);
    out.extend_from_slice(&meta_len.to_le_bytes());
    out.extend_from_slice(&meta_bytes);
    out.extend_from_slice(html_bytes);
    out
}

pub fn annotate_and_inspect_stage_dom(
    dom: &mut HtmlDom,
    section_id: NodeId,
    is_fixed_layout: bool,
) -> BundleCapabilities {
    let pre_annotated = if is_fixed_layout {
        false
    } else {
        annotate_blank_and_leading_spaces(dom, section_id);
        true
    };
    let blocks = collect_dom_blocks(dom, section_id);
    for block_id in blocks {
        dom.add_class(block_id, "mr-b");
    }
    dom.set_attr(section_id, "data-mr-blocks", "1".to_owned());

    let (has_inline_colors, has_footnote_candidates) =
        inspect_and_decorate_stage_dom(dom, section_id);
    BundleCapabilities {
        pre_annotated,
        has_inline_colors,
        has_footnote_candidates,
    }
}

#[inline]
fn is_blank_or_zero_width_char(c: char) -> bool {
    c.is_whitespace()
        || matches!(
            c,
            '\u{00A0}' | '\u{1680}' | '\u{2000}'
                ..='\u{200D}'
                    | '\u{2028}'
                    | '\u{2029}'
                    | '\u{202F}'
                    | '\u{205F}'
                    | '\u{3000}'
                    | '\u{FEFF}'
        )
}

#[inline]
fn is_leading_ws_char(c: char) -> bool {
    c.is_whitespace()
        || matches!(
            c,
            '\u{00A0}' | '\u{1680}' | '\u{2000}'
                ..='\u{200B}' | '\u{202F}' | '\u{205F}' | '\u{3000}' | '\u{FEFF}'
        )
}

#[inline]
fn is_effectively_blank_str(text: &str) -> bool {
    text.chars().all(is_blank_or_zero_width_char)
}

fn is_non_text_media_tag(tag: &str) -> bool {
    matches!(
        tag,
        "img"
            | "svg"
            | "hr"
            | "table"
            | "video"
            | "audio"
            | "canvas"
            | "iframe"
            | "object"
            | "embed"
            | "input"
            | "button"
            | "select"
            | "textarea"
    )
}

fn is_block_descendant_tag(tag: &str) -> bool {
    matches!(
        tag,
        "p" | "div"
            | "h1"
            | "h2"
            | "h3"
            | "h4"
            | "h5"
            | "h6"
            | "ul"
            | "ol"
            | "dl"
            | "blockquote"
            | "pre"
            | "table"
            | "figure"
            | "section"
            | "article"
            | "main"
            | "aside"
            | "nav"
            | "header"
            | "footer"
            | "hr"
    )
}

fn subtree_has_visible_text(dom: &HtmlDom, root: NodeId) -> bool {
    let mut stack = vec![root];
    while let Some(id) = stack.pop() {
        match &dom.nodes[id].kind {
            NodeKind::Text(t) => {
                if !is_effectively_blank_str(t) {
                    return true;
                }
            }
            _ => {
                for &c in &dom.nodes[id].children {
                    stack.push(c);
                }
            }
        }
    }
    false
}

fn has_descendant_matching<F: Fn(&str) -> bool>(dom: &HtmlDom, root: NodeId, pred: F) -> bool {
    let mut stack: Vec<NodeId> = dom.nodes[root].children.clone();
    while let Some(id) = stack.pop() {
        if let Some(tag) = dom.tag_name(id)
            && pred(tag)
        {
            return true;
        }
        for &c in &dom.nodes[id].children {
            stack.push(c);
        }
    }
    false
}

fn annotate_blank_and_leading_spaces(dom: &mut HtmlDom, section_id: NodeId) {
    let mut blank_targets: Vec<NodeId> = Vec::new();
    let mut leading_targets: Vec<NodeId> = Vec::new();
    let mut br_candidates: Vec<(NodeId, NodeId)> = Vec::new();
    let mut pre_blank_targets: Vec<NodeId> = Vec::new();

    // (node_id, in_protected_container, in_pre_or_code, in_blank_line)
    let mut stack: Vec<(NodeId, bool, bool, bool)> = Vec::with_capacity(64);
    for &c in dom.nodes[section_id].children.iter().rev() {
        stack.push((c, false, false, false));
    }

    while let Some((id, in_protected, in_pre_code, in_blank)) = stack.pop() {
        let Some(tag) = dom.tag_name(id) else {
            continue;
        };
        let is_protected_el = in_protected
            || matches!(tag, "figure" | "pre" | "code" | "table")
            || dom.has_class(id, "mr-image-container")
            || dom.has_class(id, "mr-chapter");
        let is_pre_code_el = in_pre_code || matches!(tag, "pre" | "code");
        let mut is_blank_el = in_blank || dom.has_class(id, "mr-blank-line");

        if matches!(tag, "p" | "div") && !is_protected_el {
            let has_text = subtree_has_visible_text(dom, id);
            if !has_text {
                let has_media = has_descendant_matching(dom, id, is_non_text_media_tag);
                let div_has_block =
                    tag == "div" && has_descendant_matching(dom, id, is_block_descendant_tag);
                if !has_media && !div_has_block {
                    blank_targets.push(id);
                    is_blank_el = true;
                }
            } else if !is_blank_el {
                let div_has_block =
                    tag == "div" && has_descendant_matching(dom, id, is_block_descendant_tag);
                if !div_has_block {
                    leading_targets.push(id);
                }
            }
        } else if tag == "br" && !is_pre_code_el && !is_blank_el {
            if let Some(parent) = dom.nodes[id].parent {
                br_candidates.push((id, parent));
            }
        }

        for &c in dom.nodes[id].children.iter().rev() {
            stack.push((c, is_protected_el, is_pre_code_el, is_blank_el));
        }
    }

    for &id in &blank_targets {
        dom.add_class(id, "mr-blank-line");
    }

    for &blank_id in &blank_targets {
        let Some(parent_id) = dom.nodes[blank_id].parent else {
            continue;
        };
        let siblings = &dom.nodes[parent_id].children;
        let Some(pos) = siblings.iter().position(|&c| c == blank_id) else {
            continue;
        };
        if let Some(prev) = find_significant_sibling(dom, siblings, pos, false)
            && matches!(dom.tag_name(prev), Some("p" | "div"))
            && !dom.has_class(prev, "mr-blank-line")
        {
            pre_blank_targets.push(prev);
        }
    }
    for id in pre_blank_targets {
        dom.add_class(id, "mr-pre-blank");
    }

    for (br_id, parent_id) in br_candidates {
        let siblings = &dom.nodes[parent_id].children;
        let Some(pos) = siblings.iter().position(|&c| c == br_id) else {
            continue;
        };
        let prev = find_significant_sibling(dom, siblings, pos, false);
        let next = find_significant_sibling(dom, siblings, pos, true);
        let prev_is_br = prev.is_some_and(|p| dom.tag_name(p) == Some("br"));
        if prev_is_br || (prev.is_some() && next.is_none()) {
            dom.add_class(br_id, "mr-redundant-br");
        }
    }

    for id in leading_targets {
        wrap_leading_whitespace_in_block(dom, id);
    }
}

fn find_significant_sibling(
    dom: &HtmlDom,
    siblings: &[NodeId],
    pos: usize,
    forward: bool,
) -> Option<NodeId> {
    if forward {
        for &sib in siblings.iter().skip(pos + 1) {
            if !is_insignificant_node(dom, sib) {
                return Some(sib);
            }
        }
    } else {
        for &sib in siblings[..pos].iter().rev() {
            if !is_insignificant_node(dom, sib) {
                return Some(sib);
            }
        }
    }
    None
}

fn is_insignificant_node(dom: &HtmlDom, id: NodeId) -> bool {
    match &dom.nodes[id].kind {
        NodeKind::Comment(_) => true,
        NodeKind::Text(t) => is_effectively_blank_str(t),
        _ => false,
    }
}

fn wrap_leading_whitespace_in_block(dom: &mut HtmlDom, container: NodeId) -> bool {
    let children = dom.nodes[container].children.clone();
    for child in children {
        match &dom.nodes[child].kind {
            NodeKind::Comment(_) => continue,
            NodeKind::Text(raw) => {
                if raw.is_empty() {
                    continue;
                }
                let leading_len: usize = raw
                    .char_indices()
                    .take_while(|&(_, ch)| is_leading_ws_char(ch))
                    .last()
                    .map_or(0, |(idx, ch)| idx + ch.len_utf8());
                if leading_len == 0 {
                    return true;
                }
                let raw_len = raw.len();
                let Some(pos) = dom.nodes[container]
                    .children
                    .iter()
                    .position(|&c| c == child)
                else {
                    return true;
                };

                let span = dom.create_element("span");
                dom.set_attr(span, "class", "mr-leading-space".to_owned());

                if leading_len < raw_len {
                    let leading_str = match &mut dom.nodes[child].kind {
                        NodeKind::Text(t) => {
                            let rest = t.split_off(leading_len);
                            std::mem::replace(t, rest)
                        }
                        _ => unreachable!(),
                    };
                    let lead_text = dom.create_text(leading_str);
                    dom.append_child(span, lead_text);
                    dom.nodes[span].parent = Some(container);
                    dom.nodes[container].children.insert(pos, span);
                    return true;
                }

                dom.nodes[container].children[pos] = span;
                dom.nodes[span].parent = Some(container);
                dom.nodes[child].parent = Some(span);
                dom.nodes[span].children.push(child);
                continue;
            }
            NodeKind::Element { .. } => {
                let tag = dom.tag_name(child).unwrap_or("");
                if matches!(tag, "script" | "style" | "rt" | "rp")
                    || dom.has_class(child, "mr-leading-space")
                {
                    continue;
                }
                if matches!(
                    tag,
                    "br" | "img" | "svg" | "hr" | "table" | "video" | "audio" | "canvas" | "iframe"
                ) {
                    return true;
                }
                if wrap_leading_whitespace_in_block(dom, child) {
                    return true;
                }
            }
            NodeKind::Document => continue,
        }
    }
    false
}

fn has_non_block_mr_class(dom: &HtmlDom, id: NodeId) -> bool {
    let Some(class_attr) = dom.attr(id, "class") else {
        return false;
    };
    class_attr.split_whitespace().any(|tok| {
        tok.starts_with("mr-")
            && tok != "mr-b"
            && tok != "mr-pre-blank"
            && tok != "mr-leaf-div"
            && tok != "mr-img-only"
    })
}

fn is_leaf_div_forbidden_tag(tag: &str) -> bool {
    matches!(
        tag,
        "p" | "div"
            | "h1"
            | "h2"
            | "h3"
            | "h4"
            | "h5"
            | "h6"
            | "ul"
            | "ol"
            | "table"
            | "blockquote"
            | "pre"
            | "figure"
            | "section"
            | "article"
            | "img"
    )
}

fn single_significant_element_child(dom: &HtmlDom, id: NodeId) -> Option<NodeId> {
    let mut found: Option<NodeId> = None;
    for &c in &dom.nodes[id].children {
        if is_insignificant_node(dom, c) {
            continue;
        }
        if matches!(dom.nodes[c].kind, NodeKind::Element { .. }) && found.is_none() {
            found = Some(c);
        } else {
            return None;
        }
    }
    found
}

fn is_img_only_container(dom: &HtmlDom, id: NodeId) -> bool {
    let Some(sole) = single_significant_element_child(dom, id) else {
        return false;
    };
    match dom.tag_name(sole) {
        Some("img") => true,
        Some("a") => single_significant_element_child(dom, sole)
            .is_some_and(|inner| dom.tag_name(inner) == Some("img")),
        _ => false,
    }
}

fn inspect_and_decorate_stage_dom(dom: &mut HtmlDom, section_id: NodeId) -> (bool, bool) {
    let mut has_inline_colors = false;
    let mut has_footnote_candidates = false;
    let mut media_links: Vec<NodeId> = Vec::new();
    let mut async_imgs: Vec<NodeId> = Vec::new();
    let mut leaf_divs: Vec<NodeId> = Vec::new();
    let mut img_only_containers: Vec<NodeId> = Vec::new();

    let mut stack: Vec<(NodeId, bool)> = vec![(section_id, false)];
    while let Some((id, in_svg)) = stack.pop() {
        let Some(tag) = dom.tag_name(id) else {
            continue;
        };
        let next_in_svg = in_svg || tag == "svg";

        if !has_inline_colors && !next_in_svg {
            if tag == "font" && dom.has_attr(id, "color") {
                has_inline_colors = true;
            } else if let Some(style) = dom.attr(id, "style") {
                let bytes = style.as_bytes();
                if contains_ascii_ci(bytes, b"color") || contains_ascii_ci(bytes, b"background") {
                    has_inline_colors = true;
                }
            }
        }

        if !has_footnote_candidates && is_footnote_candidate_element(dom, id, tag) {
            has_footnote_candidates = true;
        }

        if !next_in_svg {
            if tag == "img" && !dom.has_attr(id, "decoding") {
                async_imgs.push(id);
            } else if tag == "a" && has_descendant_matching(dom, id, |t| t == "img" || t == "svg") {
                media_links.push(id);
            } else if matches!(tag, "p" | "div") {
                if is_img_only_container(dom, id) {
                    img_only_containers.push(id);
                } else if tag == "div"
                    && !has_non_block_mr_class(dom, id)
                    && !has_descendant_matching(dom, id, is_leaf_div_forbidden_tag)
                {
                    leaf_divs.push(id);
                }
            }
        }

        for &c in &dom.nodes[id].children {
            stack.push((c, next_in_svg));
        }
    }

    for id in async_imgs {
        dom.set_attr(id, "decoding", "async".to_owned());
    }
    for id in media_links {
        dom.add_class(id, "mr-media-link");
    }
    for id in leaf_divs {
        dom.add_class(id, "mr-leaf-div");
    }
    for id in img_only_containers {
        dom.add_class(id, "mr-img-only");
    }

    (has_inline_colors, has_footnote_candidates)
}

fn is_footnote_candidate_element(dom: &HtmlDom, id: NodeId, tag: &str) -> bool {
    if tag == "a" && dom.has_attr(id, "href") {
        return true;
    }
    for (k, v) in dom.attrs(id) {
        if k.eq_ignore_ascii_case("zy-footnote")
            || k.eq_ignore_ascii_case("data-wr-footernote")
            || k.eq_ignore_ascii_case("data-footnote")
            || k.eq_ignore_ascii_case("data-note")
        {
            return true;
        }
        if k.eq_ignore_ascii_case("class") {
            let bytes = v.as_bytes();
            if (tag == "a" && contains_ascii_ci(bytes, b"duokan-footnote"))
                || contains_ascii_ci(bytes, b"qqreader-footnote")
                || contains_ascii_ci(bytes, b"wr-footnote")
                || contains_ascii_ci(bytes, b"zhangyue-footnote")
                || contains_ascii_ci(bytes, b"epub-footnote")
                || contains_ascii_ci(bytes, b"reader_footer_note")
                || contains_ascii_ci(bytes, b"js_readerfooternote")
            {
                return true;
            }
        }
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    fn decode_wire_for_test(bytes: &[u8]) -> (serde_json::Value, String) {
        assert!(bytes.len() >= 8);
        assert_eq!(&bytes[..4], APRB_MAGIC);
        let meta_len = u32::from_le_bytes(bytes[4..8].try_into().unwrap()) as usize;
        assert!(bytes.len() >= 8 + meta_len);
        let meta: serde_json::Value = serde_json::from_slice(&bytes[8..8 + meta_len]).unwrap();
        let html = String::from_utf8(bytes[8 + meta_len..].to_vec()).unwrap();
        (meta, html)
    }

    #[test]
    fn wire_round_trip_preserves_raw_html_and_applies_chinese_conversion() {
        let payload = ChapterBundlePayload {
            chapter_index: 3,
            external_css_urls: vec!["/books/u/style.css".to_owned()],
            inline_css: "p { margin: 0; }".to_owned(),
            body_classes: vec!["chapter-body".to_owned()],
            section_html: "<section class=\"mr-chapter\"><p>閱讀器「測試」\n換行</p></section>"
                .to_owned(),
            is_fixed_layout: false,
            viewport_width: 0,
            viewport_height: 0,
        };
        let caps = BundleCapabilities {
            pre_annotated: true,
            has_inline_colors: false,
            has_footnote_candidates: true,
        };

        let raw_wire = encode_bundle_wire(&payload, caps, ChineseConversionMode::None);
        let (meta, html) = decode_wire_for_test(&raw_wire);
        assert_eq!(meta["chapterIndex"], 3);
        assert_eq!(meta["preAnnotated"], true);
        assert_eq!(meta["hasInlineColors"], false);
        assert_eq!(meta["hasFootnoteCandidates"], true);
        assert_eq!(meta["hasStylesheetColors"], true);
        assert_eq!(html, payload.section_html);

        let no_color_payload = ChapterBundlePayload {
            external_css_urls: Vec::new(),
            inline_css: "p { margin: 0; line-height: 1.6; }".to_owned(),
            ..payload.clone()
        };
        let (no_color_meta, _) = decode_wire_for_test(&encode_bundle_wire(
            &no_color_payload,
            caps,
            ChineseConversionMode::None,
        ));
        assert_eq!(no_color_meta["hasStylesheetColors"], false);

        let inline_color_payload = ChapterBundlePayload {
            external_css_urls: Vec::new(),
            inline_css: ".note { COLOR: #333; }".to_owned(),
            ..payload.clone()
        };
        let (inline_color_meta, _) = decode_wire_for_test(&encode_bundle_wire(
            &inline_color_payload,
            caps,
            ChineseConversionMode::None,
        ));
        assert_eq!(inline_color_meta["hasStylesheetColors"], true);

        let simp_wire = encode_bundle_wire(&payload, caps, ChineseConversionMode::ToSimplified);
        let (_, simp_html) = decode_wire_for_test(&simp_wire);
        assert!(simp_html.contains("阅读器"));
        assert!(simp_html.contains("测试"));
    }

    #[test]
    fn annotates_blank_lines_redundant_br_and_leading_whitespace_accurately() {
        let html = r#"<html><body><section class="mr-chapter" id="chapter-0">
            <p></p>
            <p>&nbsp;　</p>
            <p>　　<span>正文</span></p>
            <p><ruby>漢<rt>かん</rt></ruby>　字</p>
            <p>第一行<br><br>第二行<br></p>
            <div class="mr-image-container"><img src="a.jpg"></div>
            <div><p>nested</p></div>
            <pre><p> </p><br><br></pre>
            <p><img src="b.jpg"></p>
        </section></body></html>"#;
        let mut dom = HtmlDom::parse_document(html);
        let sec = dom.find_first_tag(dom.document, "section").unwrap();
        let caps = annotate_and_inspect_stage_dom(&mut dom, sec, false);
        assert!(caps.pre_annotated);
        assert!(!caps.has_inline_colors);
        assert!(!caps.has_footnote_candidates);

        let serialized = dom.serialize_node(sec);
        assert!(serialized.contains(r#"data-mr-blocks="1""#));
        assert!(serialized.contains(r#"<p class="mr-blank-line mr-b"></p>"#));
        assert!(serialized.contains(r#"<p class="mr-blank-line mr-b">&nbsp;　</p>"#));
        assert!(serialized.contains(
            r#"<p class="mr-b"><span class="mr-leading-space">　　</span><span>正文</span></p>"#
        ));
        assert!(
            serialized
                .contains(r#"<br><br class="mr-redundant-br">第二行<br class="mr-redundant-br">"#)
        );
        assert!(serialized.contains(r#"decoding="async""#));
        assert!(
            serialized.contains(
                r#"<p class="mr-b mr-img-only"><img src="b.jpg" class="mr-b" decoding="async"></p>"#
            ) || serialized.contains(
                r#"<p class="mr-img-only"><img src="b.jpg" class="mr-b" decoding="async"></p>"#
            ),
            "unexpected serialized html: {serialized}"
        );
        assert!(!serialized.contains(r#"mr-image-container mr-blank-line"#));
        assert!(!serialized.contains(r#"<pre class="mr-b"><p class="mr-blank-line">"#));
    }

    #[test]
    fn tags_leaf_div_and_pre_blank_classes_for_css_has_free_matching() {
        let html = r#"<html><body><section class="mr-chapter">
            <p>第一段</p>
            <p></p>
            <div>纯文本块</div>
            <div><p>容器块</p></div>
        </section></body></html>"#;
        let mut dom = HtmlDom::parse_document(html);
        let sec = dom.find_first_tag(dom.document, "section").unwrap();
        annotate_and_inspect_stage_dom(&mut dom, sec, false);
        let serialized = dom.serialize_node(sec);
        assert!(serialized.contains(r#"<p class="mr-pre-blank mr-b">第一段</p>"#));
        assert!(serialized.contains(r#"<div class="mr-b mr-leaf-div">纯文本块</div>"#));
        assert!(!serialized.contains(r#"<div class="mr-leaf-div"><p>"#));
    }

    #[test]
    fn tags_media_links_and_async_images_for_css_has_free_rendering() {
        let html = r##"<html><body><section class="mr-chapter"><p><a href="#big"><img src="a.jpg"></a><a href="#note">[1]</a></p></section></body></html>"##;
        let mut dom = HtmlDom::parse_document(html);
        let sec = dom.find_first_tag(dom.document, "section").unwrap();
        annotate_and_inspect_stage_dom(&mut dom, sec, false);
        let serialized = dom.serialize_node(sec);
        assert!(serialized.contains(r##"<a href="#big" class="mr-media-link"><img src="a.jpg" class="mr-b" decoding="async"></a>"##));
        assert!(serialized.contains(r##"<a href="#note">[1]</a>"##));
    }

    #[test]
    fn detects_inline_colors_and_footnote_candidates_excluding_svg() {
        let svg_only = r#"<html><body><section class="mr-chapter"><svg><rect style="color:red"></rect></svg><p>plain</p></section></body></html>"#;
        let mut dom = HtmlDom::parse_document(svg_only);
        let sec = dom.find_first_tag(dom.document, "section").unwrap();
        let caps = annotate_and_inspect_stage_dom(&mut dom, sec, false);
        assert!(!caps.has_inline_colors);
        assert!(!caps.has_footnote_candidates);

        let rich = r##"<html><body><section class="mr-chapter"><p style="COLOR: #333">hi <a href="#n1">[1]</a></p></section></body></html>"##;
        let mut dom2 = HtmlDom::parse_document(rich);
        let sec2 = dom2.find_first_tag(dom2.document, "section").unwrap();
        let caps2 = annotate_and_inspect_stage_dom(&mut dom2, sec2, false);
        assert!(caps2.has_inline_colors);
        assert!(caps2.has_footnote_candidates);
    }
}
