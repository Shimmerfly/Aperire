use crate::model::{AperireError, BookFormat, Chapter, ParsedBook, TocNode};
use crate::parser::archive::BookArchive;
use crate::parser::epub::archive::EpubArchive;
use crate::parser::epub::metadata::{EpubManifestItem, EpubPackageInfo, parse_package};
use crate::parser::html_dom::HtmlDom;
use crate::parser::path_math::{normalize_path, resolve_relative, safe_decode_url};
use crate::parser::pipeline::normalize_raw_chapter_html;
use crate::parser::word_counter::{count_html, count_html_utf8_bytes};
use crate::parser::xml_tree::{XmlNode, decode_html_entities, parse_xml};
use rayon::prelude::*;
use regex::Regex;
use std::collections::{HashMap, HashSet};
use std::path::Path;
use std::sync::LazyLock;

const HEADING_SNIFF_MAX_BYTES: usize = 8192;
const MAX_MERGED_SLICE_COUNT: usize = 8;
const MAX_MERGED_CHAPTER_BYTES: i64 = 96 * 1024;
const MAX_HEADING_LENGTH: usize = 60;

static HEADING_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?is)<h[12]\b[^>]*>(.*?)</h[12]>").expect("valid heading regex"));
static HTML_TAG_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"<[^>]+>").expect("valid HTML tag regex"));

#[derive(Debug, Clone)]
pub struct EpubTocItem {
    pub title: String,
    pub href: String,
    pub children: Vec<EpubTocItem>,
}

pub fn parse_epub_file(path: &Path, fallback_title: &str) -> Result<ParsedBook, AperireError> {
    let archive = EpubArchive::open_file(path)?;
    parse_epub(&archive, fallback_title)
}

pub fn read_epub_cover_bytes(
    archive: &EpubArchive,
    cover_path_override: Option<&str>,
) -> Option<Vec<u8>> {
    let path = cover_path_override
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
        .or_else(|| {
            archive
                .cover_path_cache
                .get_or_init(|| {
                    parse_package(archive, "")
                        .ok()
                        .and_then(|pkg| pkg.cover_path)
                })
                .clone()
        })?;
    let bytes = archive.read_bytes_or_none(&path)?;
    (!bytes.is_empty()).then_some(bytes)
}

pub fn parse_epub(archive: &EpubArchive, fallback_title: &str) -> Result<ParsedBook, AperireError> {
    let pkg = parse_package(archive, fallback_title)?;
    if archive.cover_path_cache.get().is_none() {
        let _ = archive.cover_path_cache.set(pkg.cover_path.clone());
    }
    let (chapters, word_count, toc_tree) = build_chapters(&pkg, archive);

    Ok(ParsedBook {
        title: if pkg.title.is_empty() {
            fallback_title.to_owned()
        } else {
            pkg.title
        },
        format: BookFormat::Epub.extension().to_owned(),
        charset: "UTF-8".to_owned(),
        author: pkg.author,
        authors: pkg.authors,
        description: pkg.description,
        series: pkg.series,
        series_position: pkg.series_position,
        book_uuid: (!pkg.book_uuid.is_empty()).then_some(pkg.book_uuid),
        word_count,
        cover_path: pkg.cover_path,
        original_title: pkg.original_title,
        title_sort: pkg.file_as_title,
        author_sort: pkg.file_as_author,
        subtitle: pkg.subtitle,
        illustrator: pkg.illustrator,
        illustrators: pkg.illustrators,
        translator: pkg.translator,
        translators: pkg.translators,
        publisher: pkg.publisher,
        publish_date: pkg.publish_date,
        extent: pkg.extent,
        publication_type: pkg.publication_type,
        source_url: pkg.source_url,
        isbn: pkg.isbn,
        language: pkg.language,
        subjects: pkg.subjects,
        subject_list: pkg.subject_list,
        rights: pkg.rights,
        page_progression_direction: pkg.page_progression_direction,
        primary_writing_mode: pkg.primary_writing_mode,
        chapters,
        toc_tree,
    })
}

pub fn sniff_html_heading(html: &str, book_title: &str) -> Option<String> {
    let caps = HEADING_RE.captures(html)?;
    let raw = caps.get(1)?.as_str();
    let stripped = HTML_TAG_RE.replace_all(raw, "");
    let plain = decode_html_entities(&stripped).trim().to_owned();
    if !plain.is_empty()
        && plain.chars().count() <= MAX_HEADING_LENGTH
        && !plain.eq_ignore_ascii_case(book_title)
    {
        Some(plain)
    } else {
        None
    }
}

fn parse_toc(archive: &EpubArchive, pkg: &EpubPackageInfo) -> Vec<EpubTocItem> {
    if let Some(nav_item) = pkg
        .manifest
        .iter()
        .find(|it| it.properties.to_ascii_lowercase().contains("nav"))
        && archive.has_entry(&nav_item.full_path)
    {
        let items = extract_toc_from_nav(archive, nav_item);
        if !items.is_empty() {
            return items;
        }
    }

    let ncx_item = pkg
        .spine_toc_id
        .as_deref()
        .and_then(|id| pkg.find_manifest_by_id(id))
        .or_else(|| {
            pkg.manifest.iter().find(|it| {
                it.media_type
                    .eq_ignore_ascii_case("application/x-dtbncx+xml")
                    || it.id.eq_ignore_ascii_case("ncx")
                    || it
                        .full_path
                        .rsplit_once('.')
                        .is_some_and(|(_, e)| e.eq_ignore_ascii_case("ncx"))
            })
        });
    if let Some(ncx) = ncx_item
        && archive.has_entry(&ncx.full_path)
    {
        let items = extract_toc_from_ncx(archive, &ncx.full_path);
        if !items.is_empty() {
            return items;
        }
    }

    if let Some(fallback_ncx) = archive.find_first_entry(|p| {
        p.rsplit_once('.')
            .is_some_and(|(_, e)| e.eq_ignore_ascii_case("ncx"))
    }) {
        let items = extract_toc_from_ncx(archive, fallback_ncx);
        if !items.is_empty() {
            return items;
        }
    }

    Vec::new()
}

fn flatten_toc(items: &[EpubTocItem]) -> Vec<EpubTocItem> {
    let mut out = Vec::new();
    fn collect(item: &EpubTocItem, parent_href: Option<&str>, out: &mut Vec<EpubTocItem>) {
        let has_href = !item.href.is_empty();
        let is_dup = has_href
            && parent_href.is_some_and(|ph| {
                !ph.is_empty()
                    && (ph.eq_ignore_ascii_case(&item.href)
                        || (!ph.contains('#')
                            && !item.href.contains('#')
                            && normalize_path(ph)
                                .eq_ignore_ascii_case(&normalize_path(&item.href))))
            });
        if has_href && !is_dup {
            out.push(item.clone());
        }
        let next_parent = if has_href && !is_dup {
            Some(item.href.as_str())
        } else {
            parent_href
        };
        for child in &item.children {
            collect(child, next_parent, out);
        }
    }
    for item in items {
        collect(item, None, &mut out);
    }
    out
}

struct SpineItemMeta {
    path: String,
    heading: Option<String>,
    is_cover: bool,
    byte_size: i64,
    word_count: i64,
    toc_items: Vec<EpubTocItem>,
}

struct ChapterDraft {
    title: String,
    spine_paths: Vec<String>,
    byte_length: i64,
    word_count: i64,
}

impl ChapterDraft {
    fn to_chapter(&self, index: i32) -> Chapter {
        let first_path = self.spine_paths.first().map(String::as_str).unwrap_or("");
        let anchor_id = first_path
            .split_once('#')
            .map(|(_, a)| a)
            .filter(|a| !a.is_empty())
            .map(ToOwned::to_owned);
        Chapter {
            index,
            title: self.title.clone(),
            start_byte_offset: 0,
            byte_length: self.byte_length,
            resource_path: Some(self.spine_paths.join("|")),
            char_count: self.word_count,
            anchor_id,
        }
    }
}

fn build_chapters(
    pkg: &EpubPackageInfo,
    archive: &EpubArchive,
) -> (Vec<Chapter>, i64, Vec<TocNode>) {
    let toc_tree = parse_toc(archive, pkg);
    let flat_toc = flatten_toc(&toc_tree);
    let book_title = pkg.title.trim();

    let mut toc_by_spine: HashMap<String, Vec<EpubTocItem>> = HashMap::new();
    for item in &flat_toc {
        let file_path = archive.extract_entry_path(&item.href);
        toc_by_spine
            .entry(file_path.to_lowercase())
            .or_default()
            .push(item.clone());
    }

    let valid_spine: Vec<String> = pkg
        .spine
        .iter()
        .filter(|p| archive.has_entry(&normalize_path(p)))
        .cloned()
        .collect();
    let effective_spine = if !valid_spine.is_empty() {
        valid_spine
    } else if !pkg.spine.is_empty() {
        pkg.spine.clone()
    } else {
        discover_fallback_html_spine(archive, pkg)
    };

    let compute_spine_meta = |(idx, entry_path): (usize, &String)| -> SpineItemMeta {
        let norm_path = normalize_path(entry_path);
        let byte_size = archive.get_entry_size(&norm_path) as i64;
        let toc_items = toc_by_spine
            .get(&norm_path.to_lowercase())
            .cloned()
            .unwrap_or_default();
        let is_cover = idx == 0
            && (norm_path.to_ascii_lowercase().contains("cover")
                || pkg.cover_path.as_deref().is_some_and(|cp| {
                    let fname = cp.rsplit_once('/').map_or(cp, |(_, f)| f);
                    !fname.is_empty() && norm_path.to_lowercase().contains(&fname.to_lowercase())
                }));
        let needs_heading = flat_toc.is_empty() || toc_items.is_empty();

        let mut exact_words = 0i64;
        let mut heading: Option<String> = None;
        if archive.has_entry(&norm_path)
            && let Ok(raw_bytes) = archive.read_bytes_uncached(&norm_path)
        {
            if let Some(count) = count_html_utf8_bytes(&raw_bytes) {
                exact_words = count;
                if needs_heading && !raw_bytes.is_empty() {
                    let lim = raw_bytes.len().min(HEADING_SNIFF_MAX_BYTES);
                    let valid = crate::parser::charset::trim_incomplete_utf8_trailing_bytes(
                        &raw_bytes[..lim],
                    );
                    if let Ok(snippet) = std::str::from_utf8(&raw_bytes[..valid]) {
                        heading = sniff_html_heading(snippet, book_title);
                    }
                }
            } else if let Ok(decoded) =
                crate::parser::epub::archive::decode_epub_bytes_pub(&norm_path, &raw_bytes)
            {
                exact_words = count_html(&decoded);
                if needs_heading {
                    let snippet: String = decoded.chars().take(HEADING_SNIFF_MAX_BYTES).collect();
                    heading = sniff_html_heading(&snippet, book_title);
                }
            }
        }
        SpineItemMeta {
            path: norm_path,
            heading,
            is_cover,
            byte_size,
            word_count: exact_words,
            toc_items,
        }
    };

    let spine_metas: Vec<SpineItemMeta> = if effective_spine.len() >= 8 {
        effective_spine
            .par_iter()
            .enumerate()
            .map(compute_spine_meta)
            .collect()
    } else {
        effective_spine
            .iter()
            .enumerate()
            .map(compute_spine_meta)
            .collect()
    };
    let total_word_count: i64 = spine_metas.iter().map(|m| m.word_count).sum();

    let chapters = assemble_logical_chapters(&spine_metas, &flat_toc);
    let normalized_toc = normalize_toc_tree(&toc_tree);
    let final_toc = if !normalized_toc.is_empty() {
        let lookup = ChapterIndexLookup::new(&chapters);
        build_toc_tree(&normalized_toc, &chapters, 0, "toc", &lookup)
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

    (chapters, total_word_count, final_toc)
}

fn assemble_logical_chapters(
    spine_metas: &[SpineItemMeta],
    flat_toc: &[EpubTocItem],
) -> Vec<Chapter> {
    let mut chapters = Vec::new();
    if flat_toc.is_empty() {
        for meta in spine_metas {
            let title = meta
                .heading
                .as_deref()
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned)
                .unwrap_or_else(|| {
                    if meta.is_cover {
                        "封面".to_owned()
                    } else {
                        format!("第 {} 节", chapters.len() + 1)
                    }
                });
            let idx = chapters.len() as i32;
            chapters.push(Chapter {
                index: idx,
                title,
                start_byte_offset: 0,
                byte_length: meta.byte_size,
                resource_path: Some(meta.path.clone()),
                char_count: meta.word_count,
                anchor_id: None,
            });
        }
    } else {
        let mut current_draft: Option<ChapterDraft> = None;
        for meta in spine_metas {
            if meta.toc_items.len() > 1 {
                if let Some(d) = current_draft.take() {
                    let idx = chapters.len() as i32;
                    chapters.push(d.to_chapter(idx));
                }
                let primary_title = meta
                    .toc_items
                    .iter()
                    .find(|it| !it.href.contains('#') && !it.title.is_empty())
                    .or_else(|| meta.toc_items.iter().find(|it| !it.title.is_empty()))
                    .map(|it| it.title.clone())
                    .unwrap_or_else(|| format!("第 {} 节", chapters.len() + 1));
                let idx = chapters.len() as i32;
                chapters.push(Chapter {
                    index: idx,
                    title: primary_title,
                    start_byte_offset: 0,
                    byte_length: meta.byte_size,
                    resource_path: Some(meta.path.clone()),
                    char_count: meta.word_count,
                    anchor_id: None,
                });
            } else if meta.toc_items.len() == 1 {
                if let Some(d) = current_draft.take() {
                    let idx = chapters.len() as i32;
                    chapters.push(d.to_chapter(idx));
                }
                let item = &meta.toc_items[0];
                current_draft = Some(ChapterDraft {
                    title: if item.title.is_empty() {
                        format!("第 {} 节", chapters.len() + 1)
                    } else {
                        item.title.clone()
                    },
                    spine_paths: vec![if item.href.is_empty() {
                        meta.path.clone()
                    } else {
                        item.href.clone()
                    }],
                    byte_length: meta.byte_size,
                    word_count: meta.word_count,
                });
            } else {
                let can_merge = current_draft.as_ref().is_some_and(|d| {
                    d.spine_paths.len() < MAX_MERGED_SLICE_COUNT
                        && (d.byte_length + meta.byte_size) <= MAX_MERGED_CHAPTER_BYTES
                });
                if can_merge && let Some(d) = current_draft.as_mut() {
                    d.spine_paths.push(meta.path.clone());
                    d.byte_length += meta.byte_size;
                    d.word_count += meta.word_count;
                } else {
                    if let Some(d) = current_draft.take() {
                        let idx = chapters.len() as i32;
                        chapters.push(d.to_chapter(idx));
                    }
                    let title = if meta.is_cover {
                        "封面".to_owned()
                    } else if let Some(h) = meta.heading.as_deref().filter(|s| !s.is_empty()) {
                        h.to_owned()
                    } else if chapters.is_empty() {
                        "序言".to_owned()
                    } else {
                        format!("第 {} 节", chapters.len() + 1)
                    };
                    current_draft = Some(ChapterDraft {
                        title,
                        spine_paths: vec![meta.path.clone()],
                        byte_length: meta.byte_size,
                        word_count: meta.word_count,
                    });
                }
            }
        }
        if let Some(d) = current_draft {
            let idx = chapters.len() as i32;
            chapters.push(d.to_chapter(idx));
        }
    }

    if chapters.is_empty() && !flat_toc.is_empty() {
        let mut base_counts: HashMap<String, usize> = HashMap::new();
        for item in flat_toc {
            let base =
                normalize_path(item.href.split(['|', '#']).next().unwrap_or("")).to_lowercase();
            if !base.is_empty() {
                *base_counts.entry(base).or_insert(0) += 1;
            }
        }
        let mut seen = HashSet::new();
        for item in flat_toc {
            let first = item.href.split('|').next().unwrap_or(&item.href);
            let base = normalize_path(first.split('#').next().unwrap_or(first)).to_lowercase();
            if !base.is_empty() && !seen.insert(base.clone()) {
                continue;
            }
            let is_multi = base_counts.get(&base).copied().unwrap_or(0) > 1;
            let idx = chapters.len() as i32;
            let res_path = if is_multi {
                first.split('#').next().unwrap_or(first).to_owned()
            } else {
                item.href.clone()
            };
            let anchor_id = if is_multi {
                None
            } else {
                first
                    .split_once('#')
                    .map(|(_, a)| a)
                    .filter(|a| !a.is_empty())
                    .map(ToOwned::to_owned)
            };
            chapters.push(Chapter {
                index: idx,
                title: item.title.clone(),
                start_byte_offset: 0,
                byte_length: 0,
                resource_path: Some(res_path),
                char_count: 0,
                anchor_id,
            });
        }
    }

    chapters
}

fn normalize_toc_tree(items: &[EpubTocItem]) -> Vec<EpubTocItem> {
    if items.is_empty() {
        return Vec::new();
    }
    let mut normalized = Vec::with_capacity(items.len());
    let mut current_cat: Option<EpubTocItem> = None;
    let mut cat_children: Vec<EpubTocItem> = Vec::new();

    let flush = |cat: &mut Option<EpubTocItem>,
                 children: &mut Vec<EpubTocItem>,
                 out: &mut Vec<EpubTocItem>| {
        if let Some(mut c) = cat.take() {
            c.children = if children.is_empty() {
                Vec::new()
            } else {
                normalize_toc_tree(children)
            };
            children.clear();
            out.push(c);
        }
    };

    for item in items {
        if item.href.is_empty() && item.children.is_empty() {
            flush(&mut current_cat, &mut cat_children, &mut normalized);
            current_cat = Some(item.clone());
        } else if current_cat.is_some() {
            cat_children.push(item.clone());
        } else {
            let mut copy = item.clone();
            if !copy.children.is_empty() {
                copy.children = normalize_toc_tree(&copy.children);
            }
            normalized.push(copy);
        }
    }
    flush(&mut current_cat, &mut cat_children, &mut normalized);
    normalized
}

struct ChapterIndexLookup {
    exact_map: HashMap<String, usize>,
    base_map: HashMap<String, usize>,
}

impl ChapterIndexLookup {
    fn new(chapters: &[Chapter]) -> Self {
        let mut exact_map = HashMap::new();
        let mut base_map = HashMap::new();
        for (ci, ch) in chapters.iter().enumerate() {
            for path in ch.resource_paths() {
                if let Some((before, raw_anchor)) = path.split_once('#') {
                    let norm_base = normalize_path(&safe_decode_url(before)).to_lowercase();
                    let ch_anchor = safe_decode_url(raw_anchor).trim().to_owned();
                    exact_map
                        .entry(format!("{norm_base}#{}", ch_anchor.to_lowercase()))
                        .or_insert(ci);
                    base_map.entry(norm_base).or_insert(ci);
                } else {
                    let norm_base = normalize_path(&safe_decode_url(path)).to_lowercase();
                    base_map.entry(norm_base).or_insert(ci);
                }
            }
        }
        Self {
            exact_map,
            base_map,
        }
    }

    fn find(&self, href: &str) -> Option<usize> {
        if href.is_empty() {
            return None;
        }
        let before = href.split(['#', '?']).next().unwrap_or("");
        let norm_base = normalize_path(&safe_decode_url(before)).to_lowercase();
        if let Some((_, after_hash)) = href.split_once('#') {
            let anchor = safe_decode_url(after_hash.split('?').next().unwrap_or(""))
                .trim()
                .to_lowercase();
            if !anchor.is_empty()
                && let Some(&ci) = self.exact_map.get(&format!("{norm_base}#{anchor}"))
            {
                return Some(ci);
            }
        }
        if !norm_base.is_empty() {
            self.base_map.get(&norm_base).copied()
        } else {
            None
        }
    }
}

fn build_toc_tree(
    items: &[EpubTocItem],
    chapters: &[Chapter],
    level: i32,
    id_prefix: &str,
    lookup: &ChapterIndexLookup,
) -> Vec<TocNode> {
    items
        .iter()
        .enumerate()
        .map(|(idx, item)| {
            let node_id = format!("{id_prefix}_{level}_{idx}");
            let target_ch = if !item.href.is_empty() {
                lookup.find(&item.href).map(|i| &chapters[i])
            } else {
                None
            };
            let explicit_anchor = item
                .href
                .split_once('#')
                .map(|(_, a)| a)
                .filter(|a| !a.is_empty())
                .map(ToOwned::to_owned);
            let anchor = explicit_anchor
                .or_else(|| target_ch.and_then(|c| c.anchor_id.clone()))
                .or_else(|| {
                    target_ch.and_then(|c| {
                        let p = c.primary_resource_path();
                        p.split_once('#')
                            .map(|(_, a)| a)
                            .filter(|a| !a.is_empty())
                            .map(ToOwned::to_owned)
                    })
                });
            let children = if item.children.is_empty() {
                Vec::new()
            } else {
                build_toc_tree(&item.children, chapters, level + 1, &node_id, lookup)
            };
            TocNode {
                id: node_id,
                title: item.title.clone(),
                level,
                target_chapter_index: target_ch.map(|c| c.index),
                target_anchor: anchor,
                children,
            }
        })
        .collect()
}

fn extract_toc_from_nav(archive: &EpubArchive, nav_item: &EpubManifestItem) -> Vec<EpubTocItem> {
    let Ok(raw) = archive.read_text_lenient(&nav_item.full_path) else {
        return Vec::new();
    };
    let nav_base_dir = match nav_item.full_path.rsplit_once('/') {
        Some((d, _)) => format!("{d}/"),
        None => String::new(),
    };
    let dom = HtmlDom::parse_document(&normalize_raw_chapter_html(&raw));

    let mut nav_nodes = Vec::new();
    for id in 0..dom.nodes.len() {
        if dom.tag_name(id) == Some("nav") {
            nav_nodes.push(id);
        }
    }
    let toc_nav = nav_nodes
        .iter()
        .copied()
        .find(|&id| {
            dom.attrs(id).iter().any(|(k, v)| {
                let is_type = k.eq_ignore_ascii_case("type")
                    || k.rsplit_once(':')
                        .is_some_and(|(_, l)| l.eq_ignore_ascii_case("type"));
                is_type
                    && v.split_whitespace()
                        .any(|tok| tok.eq_ignore_ascii_case("toc"))
            }) || dom.has_class(id, "toc")
                || dom
                    .attr(id, "id")
                    .is_some_and(|i| i.eq_ignore_ascii_case("toc"))
        })
        .or_else(|| {
            nav_nodes.iter().copied().find(|&id| {
                dom.find_first_tag(id, "ol").is_some() || dom.find_first_tag(id, "ul").is_some()
            })
        })
        .or_else(|| nav_nodes.first().copied());

    let Some(toc_nav) = toc_nav else {
        return Vec::new();
    };
    let top_list = dom.nodes[toc_nav]
        .children
        .iter()
        .copied()
        .find(|&c| matches!(dom.tag_name(c), Some("ol" | "ul")))
        .or_else(|| dom.find_first_tag(toc_nav, "ol"))
        .or_else(|| dom.find_first_tag(toc_nav, "ul"));
    let Some(top_list) = top_list else {
        return Vec::new();
    };

    fn parse_list(
        dom: &HtmlDom,
        list_id: usize,
        archive: &EpubArchive,
        doc_path: &str,
        base_dir: &str,
    ) -> Vec<EpubTocItem> {
        let mut items = Vec::new();
        for &li in &dom.nodes[list_id].children {
            if dom.tag_name(li) != Some("li") {
                continue;
            }
            let direct_a = dom.nodes[li]
                .children
                .iter()
                .copied()
                .find(|&c| dom.tag_name(c) == Some("a"))
                .or_else(|| {
                    dom.nodes[li]
                        .children
                        .iter()
                        .copied()
                        .filter(|&c| dom.tag_name(c) == Some("span"))
                        .find_map(|sp| {
                            dom.nodes[sp]
                                .children
                                .iter()
                                .copied()
                                .find(|&c| dom.tag_name(c) == Some("a"))
                        })
                })
                .or_else(|| dom.find_first_tag(li, "a"));

            let title = direct_a
                .map(|a| dom.text_content(a).trim().to_owned())
                .or_else(|| {
                    dom.nodes[li]
                        .children
                        .iter()
                        .copied()
                        .find(|&c| matches!(dom.tag_name(c), Some("span" | "h1" | "h2" | "h3")))
                        .map(|el| dom.text_content(el).trim().to_owned())
                })
                .unwrap_or_default();
            let raw_href = direct_a
                .and_then(|a| dom.attr(a, "href"))
                .map(str::trim)
                .unwrap_or("");
            let sub_list = dom.nodes[li]
                .children
                .iter()
                .copied()
                .find(|&c| matches!(dom.tag_name(c), Some("ol" | "ul")))
                .or_else(|| dom.find_first_tag(li, "ol"))
                .or_else(|| dom.find_first_tag(li, "ul"));
            let sub_items = sub_list
                .map(|sl| parse_list(dom, sl, archive, doc_path, base_dir))
                .unwrap_or_default();

            if !title.is_empty() && !raw_href.is_empty() {
                let resolved = resolve_toc_href(archive, doc_path, base_dir, raw_href);
                items.push(EpubTocItem {
                    title,
                    href: resolved,
                    children: sub_items,
                });
            } else if !title.is_empty() {
                items.push(EpubTocItem {
                    title,
                    href: String::new(),
                    children: sub_items,
                });
            }
        }
        items
    }

    parse_list(&dom, top_list, archive, &nav_item.full_path, &nav_base_dir)
}

fn extract_toc_from_ncx(archive: &EpubArchive, ncx_path: &str) -> Vec<EpubTocItem> {
    let Ok(raw) = archive.read_text_lenient(ncx_path) else {
        return Vec::new();
    };
    let ncx_base_dir = match ncx_path.rsplit_once('/') {
        Some((d, _)) => format!("{d}/"),
        None => String::new(),
    };
    let doc = parse_xml(&raw);
    let Some(nav_map) = doc.find_first_local("navMap") else {
        return Vec::new();
    };

    fn parse_nav_point(
        np: &XmlNode,
        archive: &EpubArchive,
        doc_path: &str,
        base_dir: &str,
    ) -> Option<EpubTocItem> {
        let label = np
            .first_child_local("navLabel")
            .and_then(|nl| nl.first_child_local("text"))
            .map(|t| t.text().trim().to_owned())?;
        let raw_src = np
            .first_child_local("content")
            .and_then(|c| c.attr("src"))
            .map(str::trim)
            .unwrap_or("");
        let resolved_href = if !raw_src.is_empty() {
            resolve_toc_href(archive, doc_path, base_dir, raw_src)
        } else {
            String::new()
        };
        let sub_points: Vec<EpubTocItem> = np
            .children_by_local("navPoint")
            .filter_map(|child| parse_nav_point(child, archive, doc_path, base_dir))
            .collect();
        Some(EpubTocItem {
            title: label,
            href: resolved_href,
            children: sub_points,
        })
    }

    nav_map
        .children_by_local("navPoint")
        .filter_map(|np| parse_nav_point(np, archive, ncx_path, &ncx_base_dir))
        .collect()
}

fn resolve_toc_href(
    archive: &EpubArchive,
    doc_path: &str,
    base_dir: &str,
    raw_href: &str,
) -> String {
    let full_href = if raw_href.starts_with('#') {
        format!("{doc_path}{raw_href}")
    } else {
        resolve_relative(base_dir, &safe_decode_url(raw_href))
    };
    let (file_path, anchor) = archive.split_href(&full_href);
    match anchor {
        Some(a) if !a.is_empty() => format!("{file_path}#{a}"),
        _ => file_path,
    }
}

fn discover_fallback_html_spine(archive: &EpubArchive, pkg: &EpubPackageInfo) -> Vec<String> {
    let nav_paths: HashSet<String> = pkg
        .manifest
        .iter()
        .filter(|it| it.properties.to_ascii_lowercase().contains("nav"))
        .map(|it| it.full_path.to_lowercase())
        .collect();
    let mut paths: Vec<String> = archive
        .list_entries()
        .iter()
        .filter(|p| {
            let ext = p
                .rsplit_once('.')
                .map_or("", |(_, e)| e)
                .to_ascii_lowercase();
            matches!(ext.as_str(), "xhtml" | "html" | "htm")
                && !nav_paths.contains(&p.to_lowercase())
        })
        .cloned()
        .collect();
    paths.sort_by_key(|a| a.to_lowercase());
    paths
}
