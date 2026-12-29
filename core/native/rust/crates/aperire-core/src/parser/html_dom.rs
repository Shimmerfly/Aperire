use html5ever::interface::tree_builder::{ElementFlags, NodeOrText, QuirksMode, TreeSink};
use html5ever::tendril::{StrTendril, TendrilSink};
use html5ever::{Attribute, LocalName, Namespace, QualName, namespace_url, ns};
use markup5ever::interface::ElemName;
use std::borrow::Cow;
use std::cell::{Cell, RefCell};
use std::sync::LazyLock;

static FALLBACK_ELEM_NAME: LazyLock<QualName> =
    LazyLock::new(|| QualName::new(None, ns!(html), LocalName::from("div")));

pub type NodeId = usize;

#[derive(Debug, Clone)]
pub enum NodeKind {
    Document,
    Element {
        name: QualName,
        attrs: Vec<(String, String)>,
    },
    Text(String),
    Comment(String),
}

#[derive(Debug, Clone)]
pub struct DomNode {
    pub parent: Option<NodeId>,
    pub children: Vec<NodeId>,
    pub kind: NodeKind,
}

#[derive(Debug, Clone)]
pub struct HtmlDom {
    pub nodes: Vec<DomNode>,
    pub document: NodeId,
}

impl HtmlDom {
    pub fn parse_document(html: &str) -> Self {
        let sink = ArenaSink::with_capacity((html.len() / 24).clamp(64, 16_384));
        let parser = html5ever::parse_document(sink, Default::default());
        parser.one(html)
    }

    pub fn parse_fragment(html: &str) -> Self {
        let sink = ArenaSink::with_capacity((html.len() / 24).clamp(32, 8_192));
        let ctx_name = QualName::new(None, ns!(html), LocalName::from("body"));
        let parser = html5ever::parse_fragment(sink, Default::default(), ctx_name, Vec::new());
        parser.one(html)
    }

    pub fn create_element(&mut self, tag: &str) -> NodeId {
        let id = self.nodes.len();
        self.nodes.push(DomNode {
            parent: None,
            children: Vec::new(),
            kind: NodeKind::Element {
                name: QualName::new(None, ns!(html), LocalName::from(tag)),
                attrs: Vec::new(),
            },
        });
        id
    }

    pub fn create_text(&mut self, text: String) -> NodeId {
        let id = self.nodes.len();
        self.nodes.push(DomNode {
            parent: None,
            children: Vec::new(),
            kind: NodeKind::Text(text),
        });
        id
    }

    pub fn detach(&mut self, child: NodeId) {
        if let Some(parent) = self.nodes[child].parent.take() {
            self.nodes[parent].children.retain(|&c| c != child);
        }
    }

    pub fn append_child(&mut self, parent: NodeId, child: NodeId) {
        self.detach(child);
        self.nodes[child].parent = Some(parent);
        self.nodes[parent].children.push(child);
    }

    pub fn clear_children(&mut self, parent: NodeId) {
        let kids = std::mem::take(&mut self.nodes[parent].children);
        for k in kids {
            self.nodes[k].parent = None;
        }
    }

    pub fn tag_name(&self, id: NodeId) -> Option<&str> {
        match &self.nodes[id].kind {
            NodeKind::Element { name, .. } => Some(name.local.as_ref()),
            _ => None,
        }
    }

    pub fn html_el(&self) -> Option<NodeId> {
        for &c in &self.nodes[self.document].children {
            if self.tag_name(c) == Some("html") {
                return Some(c);
            }
        }
        self.find_first_tag(self.document, "html")
    }

    pub fn head(&self) -> Option<NodeId> {
        if let Some(html) = self.html_el() {
            for &c in &self.nodes[html].children {
                if self.tag_name(c) == Some("head") {
                    return Some(c);
                }
            }
        }
        self.find_first_tag(self.document, "head")
    }

    pub fn body(&self) -> Option<NodeId> {
        if let Some(html) = self.html_el() {
            for &c in &self.nodes[html].children {
                if self.tag_name(c) == Some("body") {
                    return Some(c);
                }
            }
        }
        self.find_first_tag(self.document, "body")
            .or(self.html_el())
            .or(Some(self.document))
    }

    pub fn find_first_tag(&self, root: NodeId, tag: &str) -> Option<NodeId> {
        let mut stack = vec![root];
        while let Some(id) = stack.pop() {
            if self
                .tag_name(id)
                .is_some_and(|t| t.eq_ignore_ascii_case(tag))
            {
                return Some(id);
            }
            for &c in self.nodes[id].children.iter().rev() {
                stack.push(c);
            }
        }
        None
    }

    pub fn attrs(&self, id: NodeId) -> &[(String, String)] {
        match &self.nodes[id].kind {
            NodeKind::Element { attrs, .. } => attrs.as_slice(),
            _ => &[],
        }
    }

    pub fn attrs_mut(&mut self, id: NodeId) -> &mut Vec<(String, String)> {
        if let NodeKind::Element { attrs, .. } = &mut self.nodes[id].kind {
            attrs
        } else {
            unreachable!("attrs_mut called on non-element")
        }
    }

    pub fn attr(&self, id: NodeId, name: &str) -> Option<&str> {
        self.attrs(id)
            .iter()
            .find(|(k, _)| k.eq_ignore_ascii_case(name))
            .map(|(_, v)| v.as_str())
    }

    pub fn has_attr(&self, id: NodeId, name: &str) -> bool {
        self.attr(id, name).is_some()
    }

    pub fn set_attr(&mut self, id: NodeId, name: &str, value: String) {
        if let NodeKind::Element { attrs, .. } = &mut self.nodes[id].kind {
            if let Some((_, v)) = attrs.iter_mut().find(|(k, _)| k.eq_ignore_ascii_case(name)) {
                *v = value;
            } else {
                attrs.push((name.to_owned(), value));
            }
        }
    }

    pub fn remove_attr(&mut self, id: NodeId, name: &str) {
        if let NodeKind::Element { attrs, .. } = &mut self.nodes[id].kind {
            attrs.retain(|(k, _)| !k.eq_ignore_ascii_case(name));
        }
    }

    pub fn class_names(&self, id: NodeId) -> Vec<&str> {
        self.attr(id, "class")
            .map(|c| c.split_whitespace().filter(|s| !s.is_empty()).collect())
            .unwrap_or_default()
    }

    pub fn has_class(&self, id: NodeId, cls: &str) -> bool {
        self.class_names(id).contains(&cls)
    }

    pub fn add_class(&mut self, id: NodeId, cls: &str) {
        if cls.is_empty() || self.has_class(id, cls) {
            return;
        }
        let next = match self.attr(id, "class").map(str::trim) {
            Some(existing) if !existing.is_empty() => format!("{existing} {cls}"),
            _ => cls.to_owned(),
        };
        self.set_attr(id, "class", next);
    }

    pub fn own_text(&self, id: NodeId) -> String {
        let mut out = String::new();
        for &c in &self.nodes[id].children {
            if let NodeKind::Text(t) = &self.nodes[c].kind {
                out.push_str(t);
            }
        }
        out
    }

    pub fn has_non_ws_own_text(&self, id: NodeId) -> bool {
        self.nodes[id]
            .children
            .iter()
            .any(|&c| matches!(&self.nodes[c].kind, NodeKind::Text(t) if !t.trim().is_empty()))
    }

    pub fn element_children_count(&self, id: NodeId) -> usize {
        self.nodes[id]
            .children
            .iter()
            .filter(|&&c| matches!(self.nodes[c].kind, NodeKind::Element { .. }))
            .count()
    }

    pub fn text_content(&self, id: NodeId) -> String {
        let mut out = String::new();
        self.collect_text_recursive(id, &mut out);
        out
    }

    fn collect_text_recursive(&self, id: NodeId, out: &mut String) {
        match &self.nodes[id].kind {
            NodeKind::Text(t) => out.push_str(t),
            _ => {
                for &c in &self.nodes[id].children {
                    self.collect_text_recursive(c, out);
                }
            }
        }
    }

    pub fn serialize_node(&self, id: NodeId) -> String {
        let mut out = String::with_capacity((self.nodes.len() * 48).clamp(256, 256 * 1024));
        self.write_node(id, &mut out);
        out
    }

    pub fn serialize_inner(&self, id: NodeId) -> String {
        let mut out = String::with_capacity((self.nodes.len() * 48).clamp(256, 256 * 1024));
        for &c in &self.nodes[id].children {
            self.write_node(c, &mut out);
        }
        out
    }

    fn write_node(&self, id: NodeId, out: &mut String) {
        match &self.nodes[id].kind {
            NodeKind::Document => {
                for &c in &self.nodes[id].children {
                    self.write_node(c, out);
                }
            }
            NodeKind::Comment(c) => {
                out.push_str("<!--");
                out.push_str(c);
                out.push_str("-->");
            }
            NodeKind::Text(t) => {
                let raw_parent = self.nodes[id]
                    .parent
                    .and_then(|p| self.tag_name(p))
                    .is_some_and(|tag| {
                        matches!(tag, "style" | "script" | "xmp" | "noembed" | "noframes")
                    });
                if raw_parent {
                    out.push_str(t);
                } else {
                    escape_html_text(t, out);
                }
            }
            NodeKind::Element { name, attrs } => {
                let tag = name.local.as_ref();
                out.push('<');
                out.push_str(tag);
                for (k, v) in attrs {
                    out.push(' ');
                    out.push_str(k);
                    out.push_str("=\"");
                    escape_html_attr(v, out);
                    out.push('"');
                }
                out.push('>');
                if !is_void_html_tag(tag) {
                    for &c in &self.nodes[id].children {
                        self.write_node(c, out);
                    }
                    out.push_str("</");
                    out.push_str(tag);
                    out.push('>');
                }
            }
        }
    }
}

fn is_void_html_tag(tag: &str) -> bool {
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

fn escape_html_text(text: &str, out: &mut String) {
    let bytes = text.as_bytes();
    let len = bytes.len();
    let mut start = 0;
    let mut i = 0;
    while i < len {
        let b = bytes[i];
        let replacement = match b {
            b'&' => "&amp;",
            b'<' => "&lt;",
            b'>' => "&gt;",
            0xC2 if i + 1 < len && bytes[i + 1] == 0xA0 => {
                if start < i {
                    out.push_str(&text[start..i]);
                }
                out.push_str("&nbsp;");
                i += 2;
                start = i;
                continue;
            }
            _ => {
                i += 1;
                continue;
            }
        };
        if start < i {
            out.push_str(&text[start..i]);
        }
        out.push_str(replacement);
        i += 1;
        start = i;
    }
    if start < len {
        out.push_str(&text[start..]);
    }
}

fn escape_html_attr(text: &str, out: &mut String) {
    let bytes = text.as_bytes();
    let len = bytes.len();
    let mut start = 0;
    let mut i = 0;
    while i < len {
        let b = bytes[i];
        let replacement = match b {
            b'&' => "&amp;",
            b'"' => "&quot;",
            0xC2 if i + 1 < len && bytes[i + 1] == 0xA0 => {
                if start < i {
                    out.push_str(&text[start..i]);
                }
                out.push_str("&nbsp;");
                i += 2;
                start = i;
                continue;
            }
            _ => {
                i += 1;
                continue;
            }
        };
        if start < i {
            out.push_str(&text[start..i]);
        }
        out.push_str(replacement);
        i += 1;
        start = i;
    }
    if start < len {
        out.push_str(&text[start..]);
    }
}

struct ArenaSink {
    nodes: RefCell<Vec<DomNode>>,
    quirks: Cell<QuirksMode>,
}

impl ArenaSink {
    fn with_capacity(cap: usize) -> Self {
        let mut nodes = Vec::with_capacity(cap);
        nodes.push(DomNode {
            parent: None,
            children: Vec::new(),
            kind: NodeKind::Document,
        });
        Self {
            nodes: RefCell::new(nodes),
            quirks: Cell::new(QuirksMode::NoQuirks),
        }
    }

    fn push_node(&self, kind: NodeKind) -> NodeId {
        let mut nodes = self.nodes.borrow_mut();
        let id = nodes.len();
        nodes.push(DomNode {
            parent: None,
            children: Vec::new(),
            kind,
        });
        id
    }
}

#[derive(Debug)]
struct OwnedElemName(QualName);

impl ElemName for OwnedElemName {
    fn ns(&self) -> &Namespace {
        &self.0.ns
    }

    fn local_name(&self) -> &LocalName {
        &self.0.local
    }
}

impl TreeSink for ArenaSink {
    type Handle = NodeId;
    type Output = HtmlDom;
    type ElemName<'a>
        = OwnedElemName
    where
        Self: 'a;

    fn finish(self) -> Self::Output {
        HtmlDom {
            nodes: self.nodes.into_inner(),
            document: 0,
        }
    }

    fn parse_error(&self, _msg: Cow<'static, str>) {}

    fn get_document(&self) -> Self::Handle {
        0
    }

    fn elem_name<'a>(&'a self, target: &'a Self::Handle) -> Self::ElemName<'a> {
        let nodes = self.nodes.borrow();
        match nodes.get(*target).map(|n| &n.kind) {
            Some(NodeKind::Element { name, .. }) => OwnedElemName(name.clone()),
            _ => OwnedElemName(FALLBACK_ELEM_NAME.clone()),
        }
    }

    fn create_element(
        &self,
        name: QualName,
        attrs: Vec<Attribute>,
        _flags: ElementFlags,
    ) -> Self::Handle {
        let mapped = attrs
            .into_iter()
            .map(|a| {
                let key = match a.name.prefix {
                    Some(ref p) => format!("{}:{}", p.as_ref(), a.name.local.as_ref()),
                    None => a.name.local.as_ref().to_owned(),
                };
                (key, a.value.to_string())
            })
            .collect();
        self.push_node(NodeKind::Element {
            name,
            attrs: mapped,
        })
    }

    fn create_comment(&self, text: StrTendril) -> Self::Handle {
        self.push_node(NodeKind::Comment(text.to_string()))
    }

    fn create_pi(&self, _target: StrTendril, _data: StrTendril) -> Self::Handle {
        self.push_node(NodeKind::Comment(String::new()))
    }

    fn append(&self, parent: &Self::Handle, child: NodeOrText<Self::Handle>) {
        let mut nodes = self.nodes.borrow_mut();
        match child {
            NodeOrText::AppendText(text) => {
                if let Some(&last_id) = nodes[*parent].children.last()
                    && let NodeKind::Text(existing) = &mut nodes[last_id].kind
                {
                    existing.push_str(&text);
                    return;
                }
                let id = nodes.len();
                nodes.push(DomNode {
                    parent: Some(*parent),
                    children: Vec::new(),
                    kind: NodeKind::Text(text.to_string()),
                });
                nodes[*parent].children.push(id);
            }
            NodeOrText::AppendNode(id) => {
                if let Some(old_parent) = nodes[id].parent.take() {
                    nodes[old_parent].children.retain(|&c| c != id);
                }
                nodes[id].parent = Some(*parent);
                nodes[*parent].children.push(id);
            }
        }
    }

    fn append_based_on_parent_node(
        &self,
        element: &Self::Handle,
        prev_element: &Self::Handle,
        child: NodeOrText<Self::Handle>,
    ) {
        let has_parent = self.nodes.borrow()[*element].parent.is_some();
        if has_parent {
            self.append_before_sibling(element, child);
        } else {
            self.append(prev_element, child);
        }
    }

    fn append_doctype_to_document(
        &self,
        _name: StrTendril,
        _public_id: StrTendril,
        _system_id: StrTendril,
    ) {
    }

    fn get_template_contents(&self, target: &Self::Handle) -> Self::Handle {
        *target
    }

    fn same_node(&self, x: &Self::Handle, y: &Self::Handle) -> bool {
        x == y
    }

    fn set_quirks_mode(&self, mode: QuirksMode) {
        self.quirks.set(mode);
    }

    fn append_before_sibling(&self, sibling: &Self::Handle, new_node: NodeOrText<Self::Handle>) {
        let mut nodes = self.nodes.borrow_mut();
        let Some(parent) = nodes[*sibling].parent else {
            return;
        };
        let pos = nodes[parent]
            .children
            .iter()
            .position(|&c| c == *sibling)
            .unwrap_or(nodes[parent].children.len());
        match new_node {
            NodeOrText::AppendText(text) => {
                if pos > 0 {
                    let prev_id = nodes[parent].children[pos - 1];
                    if let NodeKind::Text(existing) = &mut nodes[prev_id].kind {
                        existing.push_str(&text);
                        return;
                    }
                }
                let id = nodes.len();
                nodes.push(DomNode {
                    parent: Some(parent),
                    children: Vec::new(),
                    kind: NodeKind::Text(text.to_string()),
                });
                nodes[parent].children.insert(pos, id);
            }
            NodeOrText::AppendNode(id) => {
                if let Some(old_parent) = nodes[id].parent.take() {
                    nodes[old_parent].children.retain(|&c| c != id);
                }
                let insert_pos = nodes[parent]
                    .children
                    .iter()
                    .position(|&c| c == *sibling)
                    .unwrap_or(nodes[parent].children.len());
                nodes[id].parent = Some(parent);
                nodes[parent].children.insert(insert_pos, id);
            }
        }
    }

    fn add_attrs_if_missing(&self, target: &Self::Handle, attrs: Vec<Attribute>) {
        let mut nodes = self.nodes.borrow_mut();
        if let NodeKind::Element {
            attrs: existing, ..
        } = &mut nodes[*target].kind
        {
            for a in attrs {
                let key = match a.name.prefix {
                    Some(ref p) => format!("{}:{}", p.as_ref(), a.name.local.as_ref()),
                    None => a.name.local.as_ref().to_owned(),
                };
                if !existing.iter().any(|(k, _)| k.eq_ignore_ascii_case(&key)) {
                    existing.push((key, a.value.to_string()));
                }
            }
        }
    }

    fn remove_from_parent(&self, target: &Self::Handle) {
        let mut nodes = self.nodes.borrow_mut();
        if let Some(parent) = nodes[*target].parent.take() {
            nodes[parent].children.retain(|&c| c != *target);
        }
    }

    fn reparent_children(&self, node: &Self::Handle, new_parent: &Self::Handle) {
        let mut nodes = self.nodes.borrow_mut();
        let kids = std::mem::take(&mut nodes[*node].children);
        for k in kids {
            nodes[k].parent = Some(*new_parent);
            nodes[*new_parent].children.push(k);
        }
    }
}

// --- HtmlBlockExtractor (100% mirror of HtmlBlockExtractor.kt & web-reader/src/utils.ts) ---

#[inline]
fn is_direct_block_tag(tag: &str) -> bool {
    matches!(
        tag,
        "p" | "h1"
            | "h2"
            | "h3"
            | "h4"
            | "h5"
            | "h6"
            | "blockquote"
            | "pre"
            | "li"
            | "td"
            | "th"
            | "dt"
            | "dd"
            | "figcaption"
            | "footer"
            | "address"
            | "figure"
            | "img"
    )
}

#[inline]
fn is_div_disqualifying_descendant(tag: &str) -> bool {
    is_direct_block_tag(tag) || matches!(tag, "div" | "svg")
}

#[inline]
fn is_div_block_class(cls: &str) -> bool {
    matches!(cls, "paragraph" | "image-wrapper" | "center" | "illust")
}

const SKIP_TEXT_TAGS: &[&str] = &["script", "style", "rt", "rp"];
const HTML_BLOCK_BREAK_TAGS: &[&str] = &[
    "address",
    "article",
    "aside",
    "blockquote",
    "br",
    "dd",
    "details",
    "dialog",
    "div",
    "dl",
    "dt",
    "fieldset",
    "figcaption",
    "figure",
    "footer",
    "form",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "header",
    "hgroup",
    "hr",
    "li",
    "main",
    "nav",
    "ol",
    "p",
    "pre",
    "section",
    "table",
    "tbody",
    "td",
    "tfoot",
    "th",
    "thead",
    "tr",
    "ul",
];

/// Collects all DOM block nodes in document order matching `HtmlBlockExtractor.BLOCK_SELECTOR`.
pub fn collect_dom_blocks(dom: &HtmlDom, root: NodeId) -> Vec<NodeId> {
    let n = dom.nodes.len();
    let mut has_div_disqualifier = vec![false; n];
    let mut has_image_desc = vec![false; n];
    let mut order = Vec::with_capacity(n);
    collect_preorder(dom, root, &mut order);

    // Bottom-up pass computes descendant flags in O(N).
    for &id in order.iter().rev() {
        let mut disq = false;
        let mut img_desc = false;
        for &c in &dom.nodes[id].children {
            if has_div_disqualifier[c] {
                disq = true;
            }
            if has_image_desc[c] {
                img_desc = true;
            }
            if let Some(tag) = dom.tag_name(c) {
                if is_div_disqualifying_descendant(tag) {
                    disq = true;
                }
                if tag == "image" {
                    img_desc = true;
                }
            }
        }
        has_div_disqualifier[id] = disq;
        has_image_desc[id] = img_desc;
    }

    let mut matched = Vec::with_capacity(order.len() / 3);
    for &id in &order {
        if id == root {
            continue;
        }
        let Some(tag) = dom.tag_name(id) else {
            continue;
        };
        let is_match = if is_direct_block_tag(tag) {
            true
        } else if tag == "div" {
            dom.attr(id, "class")
                .is_some_and(|c| c.split_whitespace().any(is_div_block_class))
                || !has_div_disqualifier[id]
        } else if tag == "svg" {
            has_image_desc[id]
        } else {
            false
        };
        if is_match {
            matched.push(id);
        }
    }
    matched
}

fn collect_preorder(dom: &HtmlDom, id: NodeId, out: &mut Vec<NodeId>) {
    out.push(id);
    for &c in &dom.nodes[id].children {
        collect_preorder(dom, c, out);
    }
}

pub fn extract_blocks_from_root(dom: &HtmlDom, root: NodeId, out: &mut Vec<String>) {
    let matched = collect_dom_blocks(dom, root);
    if matched.is_empty() {
        return;
    }
    let mut is_block = vec![false; dom.nodes.len()];
    for &id in &matched {
        is_block[id] = true;
    }
    for &id in &matched {
        let mut collector = BlockTextCollector::new(usize::MAX);
        collect_block_text(dom, id, id, &is_block, &mut collector);
        out.push(collector.out);
    }
}

pub fn extract_visible_snippet_from_dom(dom: &HtmlDom, max_chars: usize) -> String {
    if max_chars == 0 {
        return String::new();
    }
    let Some(body) = dom.body() else {
        return String::new();
    };
    let mut collector = BlockTextCollector::new(max_chars);
    collect_visible_text(dom, body, &mut collector);
    collector.out.trim_end().to_owned()
}

struct BlockTextCollector {
    out: String,
    char_len: usize,
    max_chars: usize,
    has_content: bool,
    pending_space: bool,
}

impl BlockTextCollector {
    fn new(max_chars: usize) -> Self {
        Self {
            out: String::with_capacity(max_chars.min(256)),
            char_len: 0,
            max_chars,
            has_content: false,
            pending_space: false,
        }
    }

    fn is_full(&self) -> bool {
        self.char_len >= self.max_chars
    }

    fn mark_separator(&mut self) {
        if self.has_content {
            self.pending_space = true;
        }
    }

    fn append_text(&mut self, text: &str) {
        for c in text.chars() {
            if self.is_full() {
                return;
            }
            if is_search_whitespace(c) {
                if self.has_content {
                    self.pending_space = true;
                }
                continue;
            }
            if self.pending_space {
                if self.char_len + 1 >= self.max_chars {
                    return;
                }
                self.out.push(' ');
                self.char_len += 1;
                self.pending_space = false;
            }
            self.has_content = true;
            self.out.push(c);
            self.char_len += 1;
        }
    }
}

fn is_search_whitespace(c: char) -> bool {
    c.is_whitespace() || matches!(c, '\u{00A0}' | '\u{200B}' | '\u{FEFF}' | '\u{3000}')
}

fn collect_block_text(
    dom: &HtmlDom,
    node: NodeId,
    root_block: NodeId,
    is_block: &[bool],
    collector: &mut BlockTextCollector,
) {
    for &c in &dom.nodes[node].children {
        match &dom.nodes[c].kind {
            NodeKind::Text(t) => collector.append_text(t),
            NodeKind::Element { name, .. } => {
                let tag = name.local.as_ref();
                let is_nested_block = c != root_block && is_block[c];
                if SKIP_TEXT_TAGS.contains(&tag) || is_nested_block {
                    continue;
                }
                if tag == "br" {
                    collector.mark_separator();
                } else {
                    collect_block_text(dom, c, root_block, is_block, collector);
                }
            }
            _ => {}
        }
    }
}

fn collect_visible_text(dom: &HtmlDom, node: NodeId, collector: &mut BlockTextCollector) {
    if collector.is_full() {
        return;
    }
    for &c in &dom.nodes[node].children {
        if collector.is_full() {
            return;
        }
        match &dom.nodes[c].kind {
            NodeKind::Text(t) => collector.append_text(t),
            NodeKind::Element { name, .. } => {
                let tag = name.local.as_ref();
                if SKIP_TEXT_TAGS.contains(&tag) {
                    continue;
                }
                let is_blk = HTML_BLOCK_BREAK_TAGS.contains(&tag);
                if tag == "br" || is_blk {
                    collector.mark_separator();
                }
                if tag != "br" {
                    collect_visible_text(dom, c, collector);
                    if is_blk {
                        collector.mark_separator();
                    }
                }
            }
            _ => {}
        }
    }
}
