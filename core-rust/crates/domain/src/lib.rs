pub mod library;

use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use thiserror::Error;

pub const CORE_PROTOCOL_VERSION: u32 = 1;

pub struct ParserVersions;

impl ParserVersions {
    pub const EPUB: u32 = 1;
    pub const MOBI: u32 = 1;
    pub const FB2: u32 = 1;
    pub const TXT: u32 = 1;
    pub const REMOTE_CHAPTER_SANITIZER: u32 = 1;

    pub fn current_for_format(format: &str) -> u32 {
        match format.trim().to_ascii_lowercase().as_str() {
            "epub" => Self::EPUB,
            "mobi" | "azw3" | "azw" => Self::MOBI,
            "fb2" | "fb2.zip" => Self::FB2,
            "txt" => Self::TXT,
            _ => 0,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum BookFormat {
    Epub,
    Mobi,
    Azw3,
    Azw,
    Fb2,
    Txt,
}

impl BookFormat {
    pub fn extension(self) -> &'static str {
        match self {
            Self::Epub => "epub",
            Self::Mobi => "mobi",
            Self::Azw3 => "azw3",
            Self::Azw => "azw",
            Self::Fb2 => "fb2",
            Self::Txt => "txt",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum FontClassification {
    Serif,
    SansSerif,
    Monospace,
    Script,
    Display,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ParsedFontMetadata {
    pub family_name: Option<String>,
    pub full_name: Option<String>,
    pub classification: Option<FontClassification>,
    pub is_variable: bool,
    pub min_weight: u32,
    pub max_weight: u32,
    pub native_weight: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Chapter {
    pub index: i32,
    pub title: String,
    pub start_byte_offset: i64,
    pub byte_length: i64,
    pub resource_path: Option<String>,
    pub char_count: i64,
    pub anchor_id: Option<String>,
}

impl Chapter {
    pub fn resource_paths(&self) -> Vec<&str> {
        let Some(raw) = self.resource_path.as_deref() else {
            return Vec::new();
        };
        raw.split('|')
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .collect()
    }

    pub fn primary_resource_path(&self) -> String {
        self.resource_paths()
            .into_iter()
            .next()
            .map(ToOwned::to_owned)
            .unwrap_or_else(|| format!("chapter_{}.html", self.index))
    }

    pub fn is_cover(&self) -> bool {
        if self.index != 0 {
            return false;
        }
        has_cover_marker(&self.title)
            || self
                .resource_paths()
                .into_iter()
                .any(|p| has_cover_marker(p.split('#').next().unwrap_or(p)))
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TocNode {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub level: i32,
    #[serde(default)]
    pub target_chapter_index: Option<i32>,
    #[serde(default)]
    pub target_anchor: Option<String>,
    #[serde(default)]
    pub children: Vec<TocNode>,
}

impl TocNode {
    pub fn find_ancestors(&self, target_index: i32) -> Option<Vec<String>> {
        let mut path = Vec::with_capacity(4);
        if self.collect_ancestors(target_index, &mut path) {
            Some(path)
        } else {
            None
        }
    }

    fn collect_ancestors(&self, target_index: i32, path: &mut Vec<String>) -> bool {
        if !self.children.is_empty() {
            path.push(self.id.clone());
            for child in &self.children {
                if child.collect_ancestors(target_index, path) {
                    return true;
                }
            }
            path.pop();
        }
        self.target_chapter_index == Some(target_index)
    }
}

pub fn collect_chapter_anchors(nodes: &[TocNode], chapter_index: i32) -> Vec<String> {
    let mut result = Vec::new();
    let mut seen = HashSet::new();
    collect_chapter_anchors_walk(nodes, chapter_index, &mut seen, &mut result);
    result
}

fn collect_chapter_anchors_walk(
    nodes: &[TocNode],
    chapter_index: i32,
    seen: &mut HashSet<String>,
    out: &mut Vec<String>,
) {
    for node in nodes {
        if node.target_chapter_index == Some(chapter_index)
            && let Some(anchor) = node.target_anchor.as_deref().map(str::trim)
            && !anchor.is_empty()
            && seen.insert(anchor.to_lowercase())
        {
            out.push(anchor.to_owned());
        }
        if !node.children.is_empty() {
            collect_chapter_anchors_walk(&node.children, chapter_index, seen, out);
        }
    }
}

pub fn resolve_active_toc_node<'a>(
    nodes: &'a [TocNode],
    chapter_index: i32,
    active_anchor_id: Option<&str>,
) -> Option<&'a TocNode> {
    let normalized_anchor = active_anchor_id.map(str::trim).filter(|s| !s.is_empty());
    let mut root_candidate: Option<&'a TocNode> = None;
    let mut first_candidate: Option<&'a TocNode> = None;

    fn walk<'a>(
        nodes: &'a [TocNode],
        chapter_index: i32,
        normalized_anchor: Option<&str>,
        root_candidate: &mut Option<&'a TocNode>,
        first_candidate: &mut Option<&'a TocNode>,
    ) -> Option<&'a TocNode> {
        for node in nodes {
            if node.target_chapter_index == Some(chapter_index) {
                if first_candidate.is_none() {
                    *first_candidate = Some(node);
                }
                let node_anchor = node
                    .target_anchor
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty());
                if let (Some(wanted), Some(actual)) = (normalized_anchor, node_anchor)
                    && actual.eq_ignore_ascii_case(wanted)
                {
                    return Some(node);
                }
                if root_candidate.is_none() && node_anchor.is_none() {
                    *root_candidate = Some(node);
                }
            }
            if !node.children.is_empty()
                && let Some(found) = walk(
                    &node.children,
                    chapter_index,
                    normalized_anchor,
                    root_candidate,
                    first_candidate,
                )
            {
                return Some(found);
            }
        }
        None
    }

    walk(
        nodes,
        chapter_index,
        normalized_anchor,
        &mut root_candidate,
        &mut first_candidate,
    )
    .or(root_candidate)
    .or(first_candidate)
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ParsedBook {
    pub title: String,
    pub format: String,
    pub charset: String,
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub description: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f32>,
    #[serde(default)]
    pub book_uuid: Option<String>,
    pub word_count: i64,
    pub cover_path: Option<String>,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub title_sort: Option<String>,
    #[serde(default)]
    pub author_sort: Option<String>,
    #[serde(default)]
    pub subtitle: Option<String>,
    #[serde(default)]
    pub illustrator: Option<String>,
    #[serde(default)]
    pub illustrators: Vec<String>,
    #[serde(default)]
    pub translator: Option<String>,
    #[serde(default)]
    pub translators: Vec<String>,
    pub publisher: Option<String>,
    pub publish_date: Option<String>,
    #[serde(default)]
    pub extent: Option<String>,
    #[serde(default)]
    pub publication_type: Option<String>,
    #[serde(default)]
    pub source_url: Option<String>,
    pub isbn: Option<String>,
    pub language: Option<String>,
    pub subjects: Option<String>,
    #[serde(default)]
    pub subject_list: Vec<String>,
    #[serde(default)]
    pub rights: Option<String>,
    pub page_progression_direction: Option<String>,
    pub primary_writing_mode: Option<String>,
    pub chapters: Vec<Chapter>,
    pub toc_tree: Vec<TocNode>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChapterBundlePayload {
    pub chapter_index: i32,
    pub external_css_urls: Vec<String>,
    pub inline_css: String,
    pub body_classes: Vec<String>,
    pub section_html: String,
    pub is_fixed_layout: bool,
    pub viewport_width: i32,
    pub viewport_height: i32,
}

#[derive(Debug, Error)]
pub enum AperireError {
    #[error("unsupported format: {0}")]
    UnsupportedFormat(String),
    #[error("drm protected content: {0}")]
    DrmProtected(String),
    #[error("corrupted archive or document: {0}")]
    CorruptedContent(String),
    #[error("entry not found: {0}")]
    EntryNotFound(String),
    #[error("io failure: {0}")]
    Io(String),
    #[error("cancelled")]
    Cancelled,
}

const CJK_COVER_MARKERS: [&str; 3] = ["封面", "表紙", "表纸"];

fn has_cover_marker(text: &str) -> bool {
    if text.is_empty() {
        return false;
    }
    if CJK_COVER_MARKERS.iter().any(|m| text.contains(m)) {
        return true;
    }
    let bytes = text.as_bytes();
    let needle = b"cover";
    if bytes.len() < needle.len() {
        return false;
    }
    for i in 0..=bytes.len() - needle.len() {
        if bytes[i..i + needle.len()].eq_ignore_ascii_case(needle) {
            let left_ok = i == 0 || !bytes[i - 1].is_ascii_alphabetic();
            let right_idx = i + needle.len();
            let right_ok = right_idx == bytes.len() || !bytes[right_idx].is_ascii_alphabetic();
            if left_ok && right_ok {
                return true;
            }
        }
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn chapter_cover_marker_enforces_ascii_word_boundaries() {
        let cover = Chapter {
            index: 0,
            title: "Cover Page".into(),
            start_byte_offset: 0,
            byte_length: 0,
            resource_path: Some("text/ch0.xhtml".into()),
            char_count: 0,
            anchor_id: None,
        };
        assert!(cover.is_cover());

        let discovery = Chapter {
            index: 0,
            title: "Discovery".into(),
            start_byte_offset: 0,
            byte_length: 0,
            resource_path: Some("text/discover.xhtml".into()),
            char_count: 0,
            anchor_id: None,
        };
        assert!(!discovery.is_cover());
    }

    #[test]
    fn toc_anchor_collection_and_resolution_match_multi_anchor_contract() {
        let toc = vec![TocNode {
            id: "np2".into(),
            title: "第二章".into(),
            level: 0,
            target_chapter_index: Some(1),
            target_anchor: Some("sec1".into()),
            children: vec![
                TocNode {
                    id: "np2a".into(),
                    title: "第一节".into(),
                    level: 1,
                    target_chapter_index: Some(1),
                    target_anchor: Some("SEC1".into()),
                    children: vec![],
                },
                TocNode {
                    id: "np2b".into(),
                    title: "第二节".into(),
                    level: 1,
                    target_chapter_index: Some(1),
                    target_anchor: Some("sec2".into()),
                    children: vec![],
                },
            ],
        }];

        assert_eq!(collect_chapter_anchors(&toc, 1), vec!["sec1", "sec2"]);
        assert_eq!(
            resolve_active_toc_node(&toc, 1, Some("sec2")).map(|n| n.id.as_str()),
            Some("np2b")
        );
        assert_eq!(
            resolve_active_toc_node(&toc, 1, None).map(|n| n.id.as_str()),
            Some("np2")
        );
    }
}
