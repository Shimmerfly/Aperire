use crate::model::AperireError;
use crate::parser::archive::BookArchive;
use crate::parser::epub::archive::EpubArchive;
use crate::parser::html_dom::HtmlDom;
use crate::parser::path_math::{
    normalize_language_tag, normalize_path, resolve_relative, safe_decode_url,
};
use crate::parser::xml_tree::{XmlNode, decode_html_entities, parse_xml};
use regex::Regex;
use std::collections::{HashMap, HashSet};
use std::sync::LazyLock;
use uuid::Uuid;

const DEFAULT_CONTAINER_PATH: &str = "META-INF/container.xml";

static UUID_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        .expect("valid UUID regex")
});
static SIGNED_FLOAT_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"-?\d+(?:\.\d+)?\b").expect("valid float regex"));
static HTML_TAG_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"<[^>]+>").expect("valid HTML tag regex"));
static EXCESS_NL_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\n{3,}").expect("valid newline regex"));
static DECORATIVE_IMG_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"(?i)(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet|decoration|spacer)")
        .expect("valid decorative image regex")
});
static CSS_URL_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#"(?i)url\(['"]?([^'")]+)['"]?\)"#).expect("valid CSS URL regex"));
static CALIBRE_LINK_KEY_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#""([^"\\]*(?:\\.[^"\\]*)*)"\s*:"#).expect("valid Calibre key regex")
});
static BRACKETED_ROLE_PREFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—/]?\s*(.+)$")
        .expect("valid bracketed role prefix regex")
});
static UNBRACKETED_ROLE_PREFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^([^:：\-—]+?)\s*[:：]\s*(.+)$").expect("valid unbracketed role prefix regex")
});
static SPACE_ROLE_PREFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^([^\s:：]+)\s+([^\s].+)$").expect("valid space role prefix regex")
});
static BRACKETED_ROLE_SUFFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*$",
    )
    .expect("valid bracketed role suffix regex")
});
static UNBRACKETED_ROLE_SUFFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(.+?)\s+([^\s]+)\s*$").expect("valid unbracketed role suffix regex")
});
static NATIONALITY_PREFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(?:\[|\(|【|（|〔|〈|《)\s*([日美英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—]?\s*(.+)$")
        .expect("valid nationality prefix regex")
});
static NATIONALITY_SUFFIX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([日美英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*(?:\]|\)|】|）|〕|〉|》)$")
        .expect("valid nationality suffix regex")
});
static CREATOR_GROUP_DELIM_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\s*(?:/|／|;|；)\s*").expect("valid creator group regex"));
static CREATOR_ITEM_DELIM_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"\s*(?:、|\s+&\s+|\s+＆\s+|\s+and\s+|\s+with\s+)\s*")
        .expect("valid creator item regex")
});

#[derive(Debug, Clone)]
pub struct EpubManifestItem {
    pub id: String,
    pub href: String,
    pub full_path: String,
    pub media_type: String,
    pub properties: String,
}

#[derive(Debug, Clone)]
pub struct EpubPackageInfo {
    pub title: String,
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub description: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f32>,
    pub book_uuid: String,
    pub cover_path: Option<String>,
    pub opf_dir: String,
    pub manifest: Vec<EpubManifestItem>,
    pub manifest_by_id: HashMap<String, usize>,
    pub spine: Vec<String>,
    pub original_title: Option<String>,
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
    pub file_as_title: Option<String>,
    pub file_as_author: Option<String>,
    pub spine_toc_id: Option<String>,
}

impl EpubPackageInfo {
    pub fn find_manifest_by_id(&self, id: &str) -> Option<&EpubManifestItem> {
        if let Some(&idx) = self.manifest_by_id.get(id) {
            return Some(&self.manifest[idx]);
        }
        self.manifest
            .iter()
            .find(|item| item.id.eq_ignore_ascii_case(id))
    }
}

pub fn locate_opf_path(archive: &EpubArchive) -> Option<String> {
    archive
        .opf_path_cache
        .get_or_init(|| locate_opf_path_uncached(archive))
        .clone()
}

fn locate_opf_path_uncached(archive: &EpubArchive) -> Option<String> {
    let container_xml = archive
        .read_text_or_none(DEFAULT_CONTAINER_PATH)
        .or_else(|| {
            archive
                .find_first_entry(|p| p.eq_ignore_ascii_case(DEFAULT_CONTAINER_PATH))
                .map(ToOwned::to_owned)
                .and_then(|p| archive.read_text_or_none(&p))
        });

    if let Some(xml) = container_xml {
        let doc = parse_xml(&xml);
        let mut rootfiles = Vec::new();
        doc.find_all_local("rootfile", &mut rootfiles);
        rootfiles.sort_by_key(|rf| {
            if rf
                .attr("media-type")
                .is_some_and(|m| m.eq_ignore_ascii_case("application/oebps-package+xml"))
            {
                0
            } else {
                1
            }
        });
        for rf in rootfiles {
            let raw_full = rf.attr("full-path").map(str::trim).unwrap_or("");
            if raw_full.is_empty() {
                continue;
            }
            let cleaned = safe_decode_url(raw_full.replace('\\', "/").trim_start_matches('/'));
            let norm = normalize_path(&cleaned);
            if let Some(resolved) = archive.resolve_entry_path(&norm) {
                return Some(resolved.to_owned());
            }
        }
    }

    archive
        .find_first_entry(|p| {
            p.rsplit_once('.')
                .is_some_and(|(_, ext)| ext.eq_ignore_ascii_case("opf"))
        })
        .map(ToOwned::to_owned)
}

pub fn parse_package(
    archive: &EpubArchive,
    fallback_title: &str,
) -> Result<EpubPackageInfo, AperireError> {
    if fallback_title.is_empty()
        && let Some(cached) = archive.package_cache.get()
    {
        return cached
            .clone()
            .ok_or_else(|| AperireError::CorruptedContent("EPUB package parse failed".to_owned()));
    }
    let result = parse_package_uncached(archive, fallback_title);
    if fallback_title.is_empty() {
        let _ = archive.package_cache.set(result.as_ref().ok().cloned());
    }
    result
}

fn parse_package_uncached(
    archive: &EpubArchive,
    fallback_title: &str,
) -> Result<EpubPackageInfo, AperireError> {
    if archive.has_unsupported_drm() {
        return Err(AperireError::DrmProtected(fallback_title.to_owned()));
    }
    let opf_path = locate_opf_path(archive).ok_or_else(|| {
        AperireError::CorruptedContent("Invalid EPUB: package document (.opf) not found".to_owned())
    })?;
    let opf_dir = match opf_path.rsplit_once('/') {
        Some((dir, _)) => format!("{dir}/"),
        None => String::new(),
    };
    let opf_xml = archive.read_text_lenient(&opf_path)?;
    let doc = parse_xml(&opf_xml);

    let package_el = doc.find_first_local("package");
    let unique_id_ref = package_el
        .and_then(|p| p.attr("unique-identifier"))
        .map(str::trim)
        .filter(|s| !s.is_empty());
    let metadata_el = package_el
        .and_then(|p| p.first_child_local("metadata"))
        .or_else(|| doc.find_first_local("metadata"));

    let mut titles = Vec::new();
    let mut metas = Vec::new();
    let mut creators = Vec::new();
    let mut contributors = Vec::new();
    let mut identifiers = Vec::new();
    let mut dates = Vec::new();
    let mut subjects = Vec::new();
    let mut description_el: Option<&XmlNode> = None;
    let mut publisher_el: Option<&XmlNode> = None;
    let mut extent_el: Option<&XmlNode> = None;
    let mut type_el: Option<&XmlNode> = None;
    let mut language_el: Option<&XmlNode> = None;
    let mut rights_el: Option<&XmlNode> = None;
    let mut source_el: Option<&XmlNode> = None;
    let mut related_link_href: Option<String> = None;

    if let Some(meta_root) = metadata_el {
        collect_metadata_nodes(
            meta_root,
            &mut titles,
            &mut metas,
            &mut creators,
            &mut contributors,
            &mut identifiers,
            &mut dates,
            &mut subjects,
            &mut description_el,
            &mut publisher_el,
            &mut extent_el,
            &mut type_el,
            &mut language_el,
            &mut rights_el,
            &mut source_el,
            &mut related_link_href,
        );
    }

    let raw_unique_id = resolve_raw_unique_id(unique_id_ref, &identifiers);
    archive.set_publication_unique_identifier(raw_unique_id.as_deref());

    let refining_metas = extract_refining_metas(&metas);
    let (main_title, subtitle, original_title, file_as_title) =
        extract_titles(&titles, &metas, &refining_metas, fallback_title);
    let (author, authors, illustrator, illustrators, translator, translators, file_as_author) =
        extract_creators(&creators, &contributors, &metas, &refining_metas);
    let description = description_el.and_then(|el| {
        let has_elem_kids = el.element_children().next().is_some();
        let raw = if has_elem_kids {
            el.inner_xml()
        } else {
            el.text()
        };
        clean_description(&raw)
    });
    let (series, series_position) = extract_series(&metas, &refining_metas);
    let publisher = publisher_el
        .and_then(|el| clean_text(&el.text()))
        .or_else(|| find_clean_meta_value(&metas, &["dcterms:publisher", "publisher"], false));
    let publish_date = extract_publish_date(&dates, &metas);
    let source_url = related_link_href
        .or_else(|| {
            let mut links = Vec::new();
            doc.find_all_local("link", &mut links);
            links
                .into_iter()
                .find(|l| {
                    l.attr("rel")
                        .is_some_and(|r| r.eq_ignore_ascii_case("related"))
                })
                .and_then(|l| l.attr("href"))
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned)
        })
        .or_else(|| source_el.and_then(|el| clean_text(&el.text())));

    let (manifest, manifest_by_id) = parse_manifest(&doc, &opf_dir);
    let spine_el = package_el
        .and_then(|p| p.first_child_local("spine"))
        .or_else(|| doc.find_first_local("spine"));
    let (spine, spine_dir, spine_toc_id) = extract_spine(spine_el, &manifest, &manifest_by_id);

    let subject_list = extract_subject_list(&subjects);
    let subjects_joined = (!subject_list.is_empty()).then(|| subject_list.join(", "));
    let cover_path = find_cover_path(&doc, &manifest, &manifest_by_id, archive, &opf_dir, &metas);
    let page_progression_direction = spine_dir.or_else(|| {
        find_raw_meta_value(&metas, &["page-progression-direction"], true)
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty())
    });
    let primary_writing_mode = find_raw_meta_value(&metas, &["primary-writing-mode"], true)
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty());

    Ok(EpubPackageInfo {
        title: main_title,
        author,
        authors,
        description,
        series,
        series_position,
        book_uuid: extract_book_uuid(unique_id_ref, &identifiers),
        cover_path,
        opf_dir,
        manifest,
        manifest_by_id,
        spine,
        original_title,
        subtitle,
        illustrator,
        illustrators,
        translator,
        translators,
        publisher,
        publish_date,
        extent: extent_el.and_then(|el| clean_text(&el.text())),
        publication_type: type_el.and_then(|el| clean_text(&el.text())),
        source_url,
        isbn: extract_isbn(&identifiers, &metas),
        language: language_el
            .and_then(|el| clean_text(&el.text()))
            .and_then(|s| normalize_language_tag(Some(&s))),
        subjects: subjects_joined,
        subject_list,
        rights: rights_el.and_then(|el| clean_text(&el.text())),
        page_progression_direction,
        primary_writing_mode,
        file_as_title,
        file_as_author,
        spine_toc_id,
    })
}

#[allow(clippy::too_many_arguments)]
fn collect_metadata_nodes<'a>(
    node: &'a XmlNode,
    titles: &mut Vec<&'a XmlNode>,
    metas: &mut Vec<&'a XmlNode>,
    creators: &mut Vec<&'a XmlNode>,
    contributors: &mut Vec<&'a XmlNode>,
    identifiers: &mut Vec<&'a XmlNode>,
    dates: &mut Vec<&'a XmlNode>,
    subjects: &mut Vec<&'a XmlNode>,
    description_el: &mut Option<&'a XmlNode>,
    publisher_el: &mut Option<&'a XmlNode>,
    extent_el: &mut Option<&'a XmlNode>,
    type_el: &mut Option<&'a XmlNode>,
    language_el: &mut Option<&'a XmlNode>,
    rights_el: &mut Option<&'a XmlNode>,
    source_el: &mut Option<&'a XmlNode>,
    related_link_href: &mut Option<String>,
) {
    for child in node.element_children() {
        match child.local_name().to_ascii_lowercase().as_str() {
            "title" => titles.push(child),
            "meta" => metas.push(child),
            "creator" => creators.push(child),
            "contributor" => contributors.push(child),
            "identifier" => identifiers.push(child),
            "date" => dates.push(child),
            "subject" => subjects.push(child),
            "description" if description_el.is_none() => *description_el = Some(child),
            "publisher" if publisher_el.is_none() => *publisher_el = Some(child),
            "extent" if extent_el.is_none() => *extent_el = Some(child),
            "type" if type_el.is_none() => *type_el = Some(child),
            "language" if language_el.is_none() => *language_el = Some(child),
            "rights" if rights_el.is_none() => *rights_el = Some(child),
            "source" if source_el.is_none() => *source_el = Some(child),
            "link"
                if related_link_href.is_none()
                    && child
                        .attr("rel")
                        .is_some_and(|r| r.eq_ignore_ascii_case("related")) =>
            {
                *related_link_href = child
                    .attr("href")
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(ToOwned::to_owned);
            }
            _ => {}
        }
        collect_metadata_nodes(
            child,
            titles,
            metas,
            creators,
            contributors,
            identifiers,
            dates,
            subjects,
            description_el,
            publisher_el,
            extent_el,
            type_el,
            language_el,
            rights_el,
            source_el,
            related_link_href,
        );
    }
}

fn resolve_raw_unique_id(unique_id_ref: Option<&str>, identifiers: &[&XmlNode]) -> Option<String> {
    let matched = unique_id_ref.and_then(|ur| {
        identifiers
            .iter()
            .find(|el| el.attr("id").is_some_and(|i| i.eq_ignore_ascii_case(ur)))
            .map(|el| el.text().trim().to_owned())
            .filter(|s| !s.is_empty())
    });
    matched.or_else(|| {
        identifiers
            .first()
            .map(|el| el.text().trim().to_owned())
            .filter(|s| !s.is_empty())
    })
}

fn extract_refining_metas(metas: &[&XmlNode]) -> HashMap<String, HashMap<String, String>> {
    let mut map: HashMap<String, HashMap<String, String>> = HashMap::new();
    for meta in metas {
        let refines = meta
            .attr("refines")
            .map(|s| s.trim().trim_start_matches('#'))
            .unwrap_or("");
        let prop = meta
            .attr("property")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        if !refines.is_empty() && !prop.is_empty() {
            map.entry(refines.to_owned())
                .or_default()
                .insert(prop, meta.text().trim().to_owned());
        }
    }
    map
}

fn extract_titles(
    titles: &[&XmlNode],
    metas: &[&XmlNode],
    refining: &HashMap<String, HashMap<String, String>>,
    fallback_title: &str,
) -> (String, Option<String>, Option<String>, Option<String>) {
    let mut main_cand: Option<(String, i32)> = None;
    let mut subtitle: Option<String> = None;
    let mut orig_title: Option<String> = None;
    let mut file_as: Option<String> = None;
    let mut unrefined: Vec<(String, i32)> = Vec::new();

    for (idx, el) in titles.iter().enumerate() {
        let id = el.attr("id").map(str::trim).unwrap_or("");
        let id_lower = id.to_ascii_lowercase();
        let Some(clean) = clean_text(&el.text()) else {
            continue;
        };
        let refines = (!id.is_empty()).then(|| refining.get(id)).flatten();
        let title_type = refines
            .and_then(|r| r.get("title-type"))
            .map(|s| s.to_ascii_lowercase());
        let display_seq = refines
            .and_then(|r| r.get("display-seq"))
            .and_then(|s| s.parse::<i32>().ok())
            .unwrap_or((idx + 1) as i32);
        let fa = refines.and_then(|r| r.get("file-as")).cloned().or_else(|| {
            el.attr_by_local("file-as")
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(ToOwned::to_owned)
        });

        if title_type.as_deref() == Some("main") {
            if main_cand.as_ref().is_none_or(|(_, seq)| display_seq < *seq) {
                main_cand = Some((clean, display_seq));
                if fa.is_some() {
                    file_as = fa;
                }
            }
        } else if title_type.as_deref() == Some("subtitle") {
            if subtitle.is_none() {
                subtitle = Some(clean);
            }
        } else if matches!(
            title_type.as_deref(),
            Some(
                "expanded"
                    | "alternative"
                    | "original"
                    | "alt"
                    | "collection"
                    | "edition"
                    | "short"
            )
        ) {
            if orig_title.is_none() {
                orig_title = Some(clean);
            }
        } else if matches!(
            id_lower.as_str(),
            "title-main" | "main-title" | "title_main" | "main_title"
        ) {
            if main_cand.is_none() {
                main_cand = Some((clean, 0));
                if fa.is_some() {
                    file_as = fa;
                }
            }
        } else if matches!(
            id_lower.as_str(),
            "title-sub" | "subtitle" | "sub-title" | "title_sub" | "sub_title"
        ) {
            if subtitle.is_none() {
                subtitle = Some(clean);
            }
        } else if matches!(
            id_lower.as_str(),
            "title-orig"
                | "original-title"
                | "title_orig"
                | "original_title"
                | "title-alt"
                | "alt-title"
        ) {
            if orig_title.is_none() {
                orig_title = Some(clean);
            }
        } else {
            unrefined.push((clean, display_seq));
            if file_as.is_none() && fa.is_some() {
                file_as = fa;
            }
        }
    }

    if subtitle.is_none() {
        subtitle = find_clean_meta_value(metas, &["subtitle", "marcrel:sub"], false);
    }
    if orig_title.is_none() {
        orig_title = find_clean_meta_value(
            metas,
            &[
                "dcterms:alternative",
                "original-title",
                "calibre:original_title",
            ],
            false,
        );
    }
    if file_as.is_none() {
        file_as = find_clean_meta_value(metas, &["calibre:title_sort", "title-sort"], true);
    }

    let resolved_main = main_cand
        .map(|(t, _)| t)
        .or_else(|| {
            unrefined
                .into_iter()
                .min_by_key(|(_, seq)| *seq)
                .map(|(t, _)| t)
        })
        .or_else(|| titles.first().and_then(|el| clean_text(&el.text())))
        .unwrap_or_else(|| fallback_title.to_owned());

    (resolved_main, subtitle, orig_title, file_as)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum CreatorRole {
    Author,
    Illustrator,
    Translator,
    Editor,
    OtherNonAuthor,
}

struct CreatorCandidate {
    name: String,
    role: CreatorRole,
    display_seq: i32,
    file_as: Option<String>,
}

#[allow(clippy::type_complexity)]
fn extract_creators(
    creators: &[&XmlNode],
    contributors: &[&XmlNode],
    metas: &[&XmlNode],
    refining: &HashMap<String, HashMap<String, String>>,
) -> (
    Option<String>,
    Vec<String>,
    Option<String>,
    Vec<String>,
    Option<String>,
    Vec<String>,
    Option<String>,
) {
    let mut candidates = Vec::with_capacity(creators.len() + contributors.len());
    for (idx, el) in creators.iter().enumerate() {
        parse_creator_element(
            el,
            CreatorRole::Author,
            idx as i32,
            refining,
            &mut candidates,
        );
    }
    for (idx, el) in contributors.iter().enumerate() {
        parse_creator_element(
            el,
            CreatorRole::OtherNonAuthor,
            1000 + idx as i32,
            refining,
            &mut candidates,
        );
    }
    let mut meta_c_idx = creators.len() as i32;
    let mut meta_contrib_idx = contributors.len() as i32;
    for meta in metas {
        if let Some(prop) = meta.attr("property") {
            if prop.eq_ignore_ascii_case("dcterms:creator") {
                parse_creator_element(
                    meta,
                    CreatorRole::Author,
                    meta_c_idx,
                    refining,
                    &mut candidates,
                );
                meta_c_idx += 1;
            } else if prop.eq_ignore_ascii_case("dcterms:contributor") {
                parse_creator_element(
                    meta,
                    CreatorRole::OtherNonAuthor,
                    1000 + meta_contrib_idx,
                    refining,
                    &mut candidates,
                );
                meta_contrib_idx += 1;
            }
        }
    }

    if !candidates
        .iter()
        .any(|c| c.role == CreatorRole::Illustrator)
        && let Some(val) = metas
            .iter()
            .find(|m| {
                m.attr("name")
                    .is_some_and(|n| n.eq_ignore_ascii_case("calibre:illustrator"))
            })
            .and_then(|m| m.attr("content"))
            .and_then(clean_creator_text)
    {
        candidates.push(CreatorCandidate {
            name: val,
            role: CreatorRole::Illustrator,
            display_seq: 2000,
            file_as: None,
        });
    }

    if !candidates.iter().any(|c| c.role == CreatorRole::Author)
        && let Some(content) = metas
            .iter()
            .find(|m| {
                m.attr("name")
                    .is_some_and(|n| n.eq_ignore_ascii_case("calibre:author_link_map"))
            })
            .and_then(|m| m.attr("content"))
    {
        for (idx, caps) in CALIBRE_LINK_KEY_RE.captures_iter(content).enumerate() {
            let raw = caps[1].replace(r#"\""#, "\"").replace(r"\\", "\\");
            if let Some(name) = clean_creator_text(&raw) {
                candidates.push(CreatorCandidate {
                    name,
                    role: CreatorRole::Author,
                    display_seq: 3000 + idx as i32,
                    file_as: None,
                });
            }
        }
    }

    candidates.sort_by_key(|c| c.display_seq);

    let author_list = collect_role_names(&candidates, CreatorRole::Author);
    let illust_list = collect_role_names(&candidates, CreatorRole::Illustrator);
    let trans_list = collect_role_names(&candidates, CreatorRole::Translator);
    let author = (!author_list.is_empty()).then(|| author_list.join(" / "));
    let illustrator = (!illust_list.is_empty()).then(|| illust_list.join(" / "));
    let translator = (!trans_list.is_empty()).then(|| trans_list.join(" / "));

    let mut file_as_seen = HashSet::new();
    let mut file_as_items = Vec::new();
    for c in candidates.iter().filter(|c| c.role == CreatorRole::Author) {
        if let Some(fa) = c.file_as.as_deref().and_then(clean_creator_text)
            && file_as_seen.insert(fa.clone())
        {
            file_as_items.push(fa);
        }
    }
    let file_as_author = if !file_as_items.is_empty() {
        Some(file_as_items.join(" / "))
    } else {
        metas
            .iter()
            .find(|m| {
                m.attr("name")
                    .is_some_and(|n| n.eq_ignore_ascii_case("calibre:author_sort"))
            })
            .and_then(|m| m.attr("content"))
            .and_then(clean_creator_text)
    };

    (
        author,
        author_list,
        illustrator,
        illust_list,
        translator,
        trans_list,
        file_as_author,
    )
}

fn collect_role_names(sorted: &[CreatorCandidate], role: CreatorRole) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for c in sorted {
        if c.role == role && seen.insert(c.name.clone()) {
            out.push(c.name.clone());
        }
    }
    out
}

fn parse_creator_element(
    el: &XmlNode,
    default_role: CreatorRole,
    element_idx: i32,
    refining: &HashMap<String, HashMap<String, String>>,
    out: &mut Vec<CreatorCandidate>,
) {
    let Some(raw_text) = clean_creator_text(&el.text()) else {
        return;
    };
    let id = el.attr("id").map(str::trim).unwrap_or("");
    let refines = (!id.is_empty()).then(|| refining.get(id)).flatten();
    let base_seq = refines
        .and_then(|r| r.get("display-seq"))
        .and_then(|s| s.parse::<i32>().ok())
        .unwrap_or(element_idx * 10);

    let refined_role = refines.and_then(|r| r.get("role")).map(String::as_str);
    let attr_role = el.attr_by_local("role");
    let id_hint = infer_role_from_id(id);
    let elem_role = refined_role
        .or(attr_role)
        .or(id_hint)
        .and_then(map_role_keyword);
    let file_as = refines
        .and_then(|r| r.get("file-as"))
        .cloned()
        .or_else(|| el.attr_by_local("file-as").map(ToOwned::to_owned));

    for (g_idx, group) in CREATOR_GROUP_DELIM_RE
        .split(&raw_text)
        .filter(|s| !s.trim().is_empty())
        .enumerate()
    {
        let (group_no_prefix, group_prefix_role) = strip_prefix_role(group);
        let sub_items = split_sub_items(&group_no_prefix);
        for (i_idx, item) in sub_items.into_iter().enumerate() {
            let (clean_name, in_string_role) = strip_roles(&item);
            let sanitized = strip_nationality(&clean_name);
            if sanitized.trim().is_empty() {
                continue;
            }
            let final_role = in_string_role
                .or(group_prefix_role)
                .or(elem_role)
                .unwrap_or(default_role);
            out.push(CreatorCandidate {
                name: sanitized,
                role: final_role,
                display_seq: base_seq + (g_idx as i32) * 2 + i_idx as i32,
                file_as: file_as.clone(),
            });
        }
    }
}

fn infer_role_from_id(id: &str) -> Option<&'static str> {
    if id.is_empty() {
        return None;
    }
    let lower = id.to_ascii_lowercase();
    if lower.contains("ill") || lower.contains("art") {
        Some("ill")
    } else if lower.contains("trl") || lower.contains("trans") {
        Some("trl")
    } else if lower.contains("edt") {
        Some("edt")
    } else if lower.contains("aut") {
        Some("aut")
    } else {
        None
    }
}

fn split_sub_items(text: &str) -> Vec<String> {
    let mut out = Vec::new();
    for item in CREATOR_ITEM_DELIM_RE
        .split(text)
        .filter(|s| !s.trim().is_empty())
    {
        if !item.contains(',') {
            out.push(item.to_owned());
            continue;
        }
        let parts: Vec<&str> = item
            .split(',')
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .collect();
        if parts.len() <= 1 {
            out.push(item.to_owned());
        } else if parts.len() > 2
            || has_role_decoration(parts[0])
            || has_role_decoration(parts[1])
            || contains_cjk(parts[0])
            || contains_cjk(parts[1])
            || (parts[0].contains(' ') && parts[1].contains(' '))
        {
            out.extend(parts.into_iter().map(ToOwned::to_owned));
        } else {
            out.push(item.to_owned());
        }
    }
    out
}

fn contains_cjk(s: &str) -> bool {
    s.chars()
        .any(|c| ('\u{4E00}'..='\u{9FA5}').contains(&c) || ('\u{3040}'..='\u{30FF}').contains(&c))
}

fn has_role_decoration(text: &str) -> bool {
    let (after, prefix_role) = strip_prefix_role(text);
    prefix_role.is_some() || strip_suffix_role(&after).1.is_some()
}

fn strip_roles(text: &str) -> (String, Option<CreatorRole>) {
    let (after_prefix, prefix_role) = strip_prefix_role(text);
    let (clean_name, suffix_role) = strip_suffix_role(&after_prefix);
    (
        clean_creator_text(&clean_name).unwrap_or_default(),
        suffix_role.or(prefix_role),
    )
}

fn strip_prefix_role(text: &str) -> (String, Option<CreatorRole>) {
    let trimmed = text.trim();
    if let Some(caps) = BRACKETED_ROLE_PREFIX_RE.captures(trimmed)
        && let Some(role) = map_role_keyword(&caps[1])
        && !caps[2].trim().is_empty()
    {
        return (caps[2].trim().to_owned(), Some(role));
    }
    if let Some(caps) = UNBRACKETED_ROLE_PREFIX_RE.captures(trimmed)
        && let Some(role) = map_role_keyword(&caps[1])
        && !caps[2].trim().is_empty()
    {
        return (caps[2].trim().to_owned(), Some(role));
    }
    if let Some(caps) = SPACE_ROLE_PREFIX_RE.captures(trimmed) {
        let first = caps[1].trim();
        let rem = caps[2].trim();
        if is_unambiguous_cjk_prefix(first)
            && !rem.is_empty()
            && let Some(role) = map_role_keyword(first)
        {
            return (rem.to_owned(), Some(role));
        }
    }
    (trimmed.to_owned(), None)
}

fn strip_suffix_role(text: &str) -> (String, Option<CreatorRole>) {
    let trimmed = text.trim();
    if let Some(caps) = BRACKETED_ROLE_SUFFIX_RE.captures(trimmed)
        && let Some(role) = map_role_keyword(&caps[2])
        && !caps[1].trim().is_empty()
    {
        return (caps[1].trim().to_owned(), Some(role));
    }
    if let Some(caps) = UNBRACKETED_ROLE_SUFFIX_RE.captures(trimmed) {
        let name = caps[1].trim();
        let role_word = caps[2].trim();
        if (is_unambiguous_cjk_prefix(role_word)
            || matches!(role_word, "文" | "装帧" | "装画" | "编" | "编辑"))
            && !name.is_empty()
            && let Some(role) = map_role_keyword(role_word)
        {
            return (name.to_owned(), Some(role));
        }
    }
    (trimmed.to_owned(), None)
}

fn strip_nationality(text: &str) -> String {
    let mut cur = text.trim().to_owned();
    if let Some(caps) = NATIONALITY_PREFIX_RE.captures(&cur) {
        cur = caps[2].trim().to_owned();
    }
    if let Some(caps) = NATIONALITY_SUFFIX_RE.captures(&cur) {
        cur = caps[1].trim().to_owned();
    }
    clean_creator_text(&cur).unwrap_or_default()
}

fn is_unambiguous_cjk_prefix(s: &str) -> bool {
    matches!(
        s,
        "著" | "著者"
            | "作者"
            | "原作"
            | "原案"
            | "企画原案"
            | "原著"
            | "作画"
            | "漫画"
            | "插画"
            | "插图"
            | "绘"
            | "画"
            | "絵"
            | "挿絵"
            | "イラスト"
            | "装丁"
            | "装幀"
            | "ブックデザイン"
            | "角色原案"
            | "人物原案"
            | "キャラクター原案"
            | "キャラ原案"
            | "キャラクターデザイン"
            | "翻译"
            | "译者"
            | "译"
            | "訳"
            | "翻訳"
            | "訳者"
            | "编者"
            | "主编"
            | "校对"
            | "录入"
            | "整理"
            | "监修"
            | "編集"
            | "編者"
            | "校正"
            | "監修"
    )
}

fn map_role_keyword(raw: &str) -> Option<CreatorRole> {
    let key = raw.trim().to_lowercase();
    Some(match key.as_str() {
        "aut" | "author" | "writer" | "cre" | "cmp" | "lyr" | "wat" | "wpr" | "著" | "著者"
        | "作者" | "文" | "原作" | "原著" | "原案" | "企画原案" | "作" | "脚本" | "シナリオ"
        | "撰" | "撰者" | "著述" | "story" | "text" | "novel" | "novel by" | "written by"
        | "words by" | "original story" => CreatorRole::Author,

        "ill"
        | "art"
        | "artist"
        | "illustrator"
        | "illustration"
        | "illustrations"
        | "illustrated by"
        | "clr"
        | "colorist"
        | "cov"
        | "cover"
        | "cover art"
        | "cover artist"
        | "cover designer"
        | "插画"
        | "插图"
        | "绘"
        | "画"
        | "絵"
        | "作画"
        | "漫画"
        | "イラスト"
        | "イラストレーター"
        | "挿絵"
        | "装帧"
        | "装画"
        | "装丁"
        | "装幀"
        | "ブックデザイン"
        | "book design"
        | "角色原案"
        | "人物原案"
        | "キャラクター原案"
        | "キャラ原案"
        | "キャラクターデザイン"
        | "图"
        | "绘图"
        | "插绘"
        | "美工"
        | "drawings"
        | "art by" => CreatorRole::Illustrator,

        "trl" | "trans" | "translator" | "translation" | "translated by" | "翻译" | "译者"
        | "译" | "訳" | "翻訳" | "訳者" | "译作" | "翻" => CreatorRole::Translator,

        "edt" | "editor" | "edc" | "pbd" | "edited by" | "com" | "compiler" | "编者" | "主编"
        | "编" | "编辑" | "校对" | "整理" | "录入" | "监修" | "总编" | "选编" | "编撰" | "编集"
        | "校订" | "校勘" | "編集" | "編者" | "校正" | "監修" => CreatorRole::Editor,

        "aft" | "aui" | "pbl" | "pub" | "publisher" | "bkp" | "ctg" | "dsr" | "mrk" | "prt"
        | "ann" | "cmm" | "pfr" | "prg" | "出版社" | "出版" | "后记" | "解说" | "序言" | "序"
        | "跋" | "制作" | "排版" | "出品" | "策划" | "发行" => {
            CreatorRole::OtherNonAuthor
        }

        _ => return None,
    })
}

fn extract_series(
    metas: &[&XmlNode],
    refining: &HashMap<String, HashMap<String, String>>,
) -> (Option<String>, Option<f32>) {
    let collection_els: Vec<&XmlNode> = metas
        .iter()
        .copied()
        .filter(|m| {
            m.attr("property")
                .is_some_and(|p| p.eq_ignore_ascii_case("belongs-to-collection"))
        })
        .collect();
    let series_el = collection_els
        .iter()
        .copied()
        .find(|el| {
            let id = el.attr("id").map(str::trim).unwrap_or("");
            let ctype = (!id.is_empty())
                .then(|| refining.get(id).and_then(|r| r.get("collection-type")))
                .flatten()
                .map(|s| s.to_ascii_lowercase());
            ctype.is_none() || ctype.as_deref() == Some("series")
        })
        .or_else(|| collection_els.first().copied());

    if let Some(el) = series_el {
        let raw_text = el.text();
        let val = if raw_text.trim().is_empty() {
            el.attr("content").unwrap_or("")
        } else {
            &raw_text
        };
        if let Some(name) = clean_text(val) {
            let id = el.attr("id").map(str::trim).unwrap_or("");
            let pos = (!id.is_empty())
                .then(|| refining.get(id).and_then(|r| r.get("group-position")))
                .flatten()
                .and_then(|s| parse_series_position(s));
            return (Some(name), pos);
        }
    }

    if let Some(cal_series) = find_clean_meta_value(metas, &["calibre:series"], true) {
        let cal_pos = find_raw_meta_value(metas, &["calibre:series_index"], true)
            .and_then(|s| parse_series_position(&s));
        return (Some(cal_series), cal_pos);
    }

    if let Some(sigil_series) =
        find_clean_meta_value(metas, &["series", "series-name", "series_name"], true)
    {
        let sigil_pos = find_raw_meta_value(metas, &["series_index", "series-index"], true)
            .and_then(|s| parse_series_position(&s));
        return (Some(sigil_series), sigil_pos);
    }

    (None, None)
}

fn parse_series_position(raw: &str) -> Option<f32> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    if let Ok(v) = trimmed.parse::<f32>() {
        return (v >= 0.0).then_some(v);
    }
    SIGNED_FLOAT_RE
        .find(trimmed)
        .and_then(|m| m.as_str().parse::<f32>().ok())
        .filter(|&v| v >= 0.0)
}

fn extract_book_uuid(unique_id_ref: Option<&str>, identifiers: &[&XmlNode]) -> String {
    let mut candidate: Option<String> = unique_id_ref.and_then(|ur| {
        identifiers
            .iter()
            .find(|el| el.attr("id").is_some_and(|i| i.eq_ignore_ascii_case(ur)))
            .map(|el| el.text().trim().to_owned())
            .filter(|s| !s.is_empty())
    });
    if candidate.is_none() {
        let all: Vec<String> = identifiers
            .iter()
            .map(|el| el.text().trim().to_owned())
            .filter(|s| !s.is_empty())
            .collect();
        candidate = all
            .iter()
            .find(|s| UUID_RE.is_match(s))
            .or_else(|| all.iter().find(|s| s.to_ascii_lowercase().contains("isbn")))
            .or_else(|| all.first())
            .cloned();
    }
    if let Some(ref c) = candidate
        && let Some(m) = UUID_RE.find(c)
    {
        return m.as_str().to_ascii_lowercase();
    }
    candidate
        .as_deref()
        .and_then(sanitize_identifier)
        .unwrap_or_else(|| Uuid::new_v4().to_string())
        .to_ascii_lowercase()
}

fn extract_isbn(identifiers: &[&XmlNode], metas: &[&XmlNode]) -> Option<String> {
    if let Some(direct) = identifiers
        .iter()
        .find(|el| {
            el.attr("id")
                .is_some_and(|i| i.eq_ignore_ascii_case("isbn"))
                || el
                    .attr_by_local("scheme")
                    .is_some_and(|s| s.eq_ignore_ascii_case("isbn"))
        })
        .and_then(|el| clean_text(&el.text()))
    {
        return sanitize_identifier(&direct);
    }
    for el in identifiers {
        let text = el.text();
        if text.to_ascii_lowercase().contains("isbn") {
            return sanitize_identifier(&text);
        }
    }
    find_clean_meta_value(metas, &["bibo:isbn", "isbn"], false)
        .as_deref()
        .and_then(sanitize_identifier)
}

fn sanitize_identifier(raw: &str) -> Option<String> {
    let mut clean = raw.trim();
    if clean.is_empty() {
        return None;
    }
    for prefix in ["urn:uuid:", "urn:isbn:", "uuid:", "isbn:", "urn:"] {
        if clean.len() >= prefix.len() && clean[..prefix.len()].eq_ignore_ascii_case(prefix) {
            clean = clean[prefix.len()..].trim();
        }
    }
    let filtered: String = clean
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-' | '.'))
        .collect();
    (!filtered.is_empty()).then_some(filtered)
}

fn extract_publish_date(dates: &[&XmlNode], metas: &[&XmlNode]) -> Option<String> {
    for event in ["publication", "original-publication", "creation"] {
        if let Some(matched) = dates
            .iter()
            .find(|el| {
                el.attr_by_local("event")
                    .is_some_and(|ev| ev.trim().eq_ignore_ascii_case(event))
            })
            .and_then(|el| clean_text(&el.text()))
        {
            return Some(matched);
        }
    }
    if let Some(without_mod) = dates
        .iter()
        .find(|el| {
            let ev = el.attr_by_local("event").map(str::trim).unwrap_or("");
            ev.is_empty()
                || (!ev.eq_ignore_ascii_case("modification") && !ev.eq_ignore_ascii_case("update"))
        })
        .and_then(|el| clean_text(&el.text()))
    {
        return Some(without_mod);
    }
    find_clean_meta_value(
        metas,
        &["dcterms:issued", "dcterms:date", "dcterms:created"],
        false,
    )
    .or_else(|| dates.first().and_then(|el| clean_text(&el.text())))
}

fn extract_subject_list(subjects: &[&XmlNode]) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for el in subjects {
        let Some(text) = clean_text(&el.text()) else {
            continue;
        };
        for part in text.split([',', ';', '、']) {
            if let Some(clean) = clean_text(part)
                && seen.insert(clean.clone())
            {
                out.push(clean);
            }
        }
    }
    out
}

fn parse_manifest(doc: &XmlNode, opf_dir: &str) -> (Vec<EpubManifestItem>, HashMap<String, usize>) {
    let mut items = Vec::new();
    let mut by_id = HashMap::new();
    let mut raw_items = Vec::new();
    if let Some(manifest_el) = doc.find_first_local("manifest") {
        manifest_el.find_all_local("item", &mut raw_items);
    } else {
        doc.find_all_local("item", &mut raw_items);
    }
    for el in raw_items {
        let id = el.attr("id").map(str::trim).unwrap_or("");
        let href = el.attr("href").map(str::trim).unwrap_or("");
        if id.is_empty() || href.is_empty() {
            continue;
        }
        let decoded = safe_decode_url(href.replace('\\', "/").trim_start_matches('/'));
        let full_path = normalize_path(&resolve_relative(opf_dir, &decoded));
        let idx = items.len();
        items.push(EpubManifestItem {
            id: id.to_owned(),
            href: href.to_owned(),
            full_path,
            media_type: el
                .attr("media-type")
                .map(str::trim)
                .unwrap_or("")
                .to_owned(),
            properties: el
                .attr("properties")
                .map(str::trim)
                .unwrap_or("")
                .to_owned(),
        });
        by_id.insert(id.to_owned(), idx);
    }
    (items, by_id)
}

fn extract_spine(
    spine_el: Option<&XmlNode>,
    manifest: &[EpubManifestItem],
    by_id: &HashMap<String, usize>,
) -> (Vec<String>, Option<String>, Option<String>) {
    let Some(spine_el) = spine_el else {
        return (Vec::new(), None, None);
    };
    let direction = spine_el
        .attr("page-progression-direction")
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty());
    let toc_id = spine_el
        .attr("toc")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned);

    let mut spine_paths = Vec::new();
    for child in spine_el.children_by_local("itemref") {
        let idref = child.attr("idref").map(str::trim).unwrap_or("");
        if idref.is_empty() {
            continue;
        }
        let item = by_id
            .get(idref)
            .map(|&i| &manifest[i])
            .or_else(|| manifest.iter().find(|m| m.id.eq_ignore_ascii_case(idref)));
        if let Some(it) = item {
            spine_paths.push(it.full_path.clone());
        }
    }
    (spine_paths, direction, toc_id)
}

fn find_cover_path(
    doc: &XmlNode,
    manifest: &[EpubManifestItem],
    by_id: &HashMap<String, usize>,
    archive: &EpubArchive,
    opf_dir: &str,
    metas: &[&XmlNode],
) -> Option<String> {
    // Tier 1: EPUB 3 properties="cover-image"
    if let Some(item) = manifest.iter().find(|it| {
        it.properties
            .split_whitespace()
            .any(|p| p.eq_ignore_ascii_case("cover-image"))
    }) && let Some(path) = resolve_cover_manifest_item(item, archive, manifest)
    {
        return Some(path);
    }

    // Tier 2: <meta name="cover" content="item-id">
    let cover_meta_id = metas
        .iter()
        .find(|m| {
            m.attr("name")
                .is_some_and(|n| n.trim().eq_ignore_ascii_case("cover"))
                || m.attr("property")
                    .is_some_and(|p| p.trim().eq_ignore_ascii_case("cover"))
        })
        .map(|m| {
            let c = m.attr("content").map(str::trim).unwrap_or("");
            if !c.is_empty() {
                c.to_owned()
            } else {
                m.text().trim().to_owned()
            }
        })
        .filter(|s| !s.is_empty());

    if let Some(ref cid) = cover_meta_id {
        let item = by_id
            .get(cid.as_str())
            .map(|&i| &manifest[i])
            .or_else(|| manifest.iter().find(|it| it.id.eq_ignore_ascii_case(cid)));
        if let Some(it) = item
            && let Some(path) = resolve_cover_manifest_item(it, archive, manifest)
        {
            return Some(path);
        }
    }

    // Tier 3: <guide><reference type="cover" href="...">
    let mut refs = Vec::new();
    doc.find_all_local("reference", &mut refs);
    if let Some(href) = refs
        .into_iter()
        .find(|r| {
            let rtype = r
                .attr("type")
                .map(|s| s.trim().to_ascii_lowercase())
                .unwrap_or_default();
            let rtitle = r.attr("title").map(str::trim).unwrap_or("");
            rtype == "cover"
                || rtype == "other.reader-start-page"
                || rtype == "other.ms-coverimage-standard"
                || rtype.contains("cover")
                || rtitle.eq_ignore_ascii_case("cover")
                || rtitle == "表紙"
                || rtitle == "封面"
        })
        .and_then(|r| r.attr("href"))
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        let clean = safe_decode_url(href.replace('\\', "/").trim_start_matches('/'));
        let base = clean.split(['#', '?']).next().unwrap_or("");
        let resolved_ref = normalize_path(&resolve_relative(opf_dir, base));
        let manifest_item = manifest
            .iter()
            .find(|it| it.full_path.eq_ignore_ascii_case(&resolved_ref));
        let is_img = manifest_item.map_or_else(
            || is_raster_image_ext(&resolved_ref),
            |it| is_raster_image(&it.media_type, &it.full_path),
        );
        if is_img {
            return Some(
                archive
                    .resolve_entry_path(&resolved_ref)
                    .unwrap_or(&resolved_ref)
                    .to_owned(),
            );
        }
        if let Some(path) = extract_image_from_cover_html(archive, &resolved_ref, manifest) {
            return Some(path);
        }
    }

    // Tier 4: Heuristics
    let image_items: Vec<&EpubManifestItem> = manifest
        .iter()
        .filter(|it| is_raster_image(&it.media_type, &it.full_path))
        .collect();
    let non_dec: Vec<&EpubManifestItem> = image_items
        .iter()
        .copied()
        .filter(|it| {
            !DECORATIVE_IMG_RE.is_match(&it.id)
                && !DECORATIVE_IMG_RE.is_match(&it.href)
                && !DECORATIVE_IMG_RE.is_match(&it.full_path)
        })
        .collect();

    let named = non_dec
        .iter()
        .copied()
        .find(|it| {
            it.id.to_ascii_lowercase().contains("cover")
                || it.href.to_ascii_lowercase().contains("cover")
        })
        .or_else(|| {
            non_dec.iter().copied().find(|it| {
                let id_l = it.id.to_ascii_lowercase();
                let href_l = it.href.to_ascii_lowercase();
                id_l.contains("jacket")
                    || href_l.contains("jacket")
                    || id_l.contains("titlepage")
                    || href_l.contains("titlepage")
                    || id_l.contains("title-page")
                    || href_l.contains("title-page")
                    || it.id.contains("表紙")
                    || it.href.contains("表紙")
            })
        })
        .or_else(|| {
            non_dec.iter().copied().find(|it| {
                let fname = it
                    .href
                    .rsplit_once('/')
                    .map_or(it.href.as_str(), |(_, f)| f);
                let fl = fname.to_ascii_lowercase();
                fl.contains("front")
                    || fl.contains("000")
                    || fl.contains("001")
                    || fl.starts_with("01.")
                    || fl.starts_with("p001")
                    || fl.starts_with("p-001")
            })
        });
    if let Some(it) = named {
        return Some(
            archive
                .resolve_entry_path(&it.full_path)
                .unwrap_or(&it.full_path)
                .to_owned(),
        );
    }

    if let Some(first_ref) = doc
        .find_first_local("itemref")
        .and_then(|r| r.attr("idref"))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        && let Some(first_item) = by_id.get(first_ref).map(|&i| &manifest[i]).or_else(|| {
            manifest
                .iter()
                .find(|it| it.id.eq_ignore_ascii_case(first_ref))
        })
    {
        if non_dec.iter().any(|it| it.id == first_item.id) {
            return Some(
                archive
                    .resolve_entry_path(&first_item.full_path)
                    .unwrap_or(&first_item.full_path)
                    .to_owned(),
            );
        }
        if is_html_resource(&first_item.media_type, &first_item.href)
            && let Some(p) = extract_image_from_cover_html(archive, &first_item.full_path, manifest)
        {
            return Some(p);
        }
    }

    let fallback = non_dec
        .first()
        .copied()
        .or_else(|| image_items.first().copied())
        .or_else(|| {
            manifest.iter().find(|it| {
                is_svg_image(&it.media_type, &it.full_path)
                    && !DECORATIVE_IMG_RE.is_match(&it.id)
                    && !DECORATIVE_IMG_RE.is_match(&it.href)
            })
        });
    fallback.map(|it| {
        archive
            .resolve_entry_path(&it.full_path)
            .unwrap_or(&it.full_path)
            .to_owned()
    })
}

fn resolve_cover_manifest_item(
    item: &EpubManifestItem,
    archive: &EpubArchive,
    manifest: &[EpubManifestItem],
) -> Option<String> {
    if is_raster_image(&item.media_type, &item.full_path)
        || is_svg_image(&item.media_type, &item.full_path)
    {
        Some(
            archive
                .resolve_entry_path(&item.full_path)
                .unwrap_or(&item.full_path)
                .to_owned(),
        )
    } else if is_html_resource(&item.media_type, &item.href) {
        extract_image_from_cover_html(archive, &item.full_path, manifest)
    } else {
        None
    }
}

fn extract_image_from_cover_html(
    archive: &EpubArchive,
    html_path: &str,
    manifest: &[EpubManifestItem],
) -> Option<String> {
    let resolved_html = archive.resolve_entry_path(html_path).unwrap_or(html_path);
    let content = archive.read_text_or_none(resolved_html)?;
    if content.trim().is_empty() {
        return None;
    }
    let html_dir = match html_path.rsplit_once('/') {
        Some((d, _)) => format!("{d}/"),
        None => String::new(),
    };
    let dom = HtmlDom::parse_document(&content);
    let mut candidate_urls = Vec::new();
    let mut seen = HashSet::new();

    for id in 0..dom.nodes.len() {
        let Some(tag) = dom.tag_name(id) else {
            continue;
        };
        if tag == "img"
            && let Some(src) = dom.attr(id, "src").map(str::trim)
            && !src.is_empty()
            && !DECORATIVE_IMG_RE.is_match(src)
            && seen.insert(src.to_owned())
        {
            candidate_urls.push(src.to_owned());
        } else if tag == "image" {
            let href = dom
                .attr(id, "href")
                .or_else(|| dom.attr(id, "xlink:href"))
                .map(str::trim)
                .unwrap_or("");
            if !href.is_empty() && !DECORATIVE_IMG_RE.is_match(href) && seen.insert(href.to_owned())
            {
                candidate_urls.push(href.to_owned());
            }
        }
    }
    if candidate_urls.is_empty() {
        for id in 0..dom.nodes.len() {
            if let Some(style) = dom.attr(id, "style")
                && let Some(caps) = CSS_URL_RE.captures(style)
            {
                let url = caps[1].trim();
                if !url.is_empty()
                    && !DECORATIVE_IMG_RE.is_match(url)
                    && seen.insert(url.to_owned())
                {
                    candidate_urls.push(url.to_owned());
                }
            }
        }
    }

    for raw_url in candidate_urls {
        let clean = safe_decode_url(raw_url.replace('\\', "/").trim_start_matches('/'));
        let base = clean.split(['#', '?']).next().unwrap_or("");
        let resolved = normalize_path(&resolve_relative(&html_dir, base));
        if let Some(item) = manifest
            .iter()
            .find(|it| it.full_path.eq_ignore_ascii_case(&resolved))
        {
            return Some(
                archive
                    .resolve_entry_path(&item.full_path)
                    .unwrap_or(&item.full_path)
                    .to_owned(),
            );
        }
        if let Some(found) = archive.resolve_entry_path(&resolved) {
            return Some(found.to_owned());
        }
        if is_raster_image_ext(&resolved) {
            return Some(resolved);
        }
    }
    None
}

fn is_raster_image(media_type: &str, path: &str) -> bool {
    if media_type.len() >= 6 && media_type[..6].eq_ignore_ascii_case("image/") {
        !media_type.to_ascii_lowercase().contains("svg")
    } else {
        is_raster_image_ext(path)
    }
}

fn is_raster_image_ext(path: &str) -> bool {
    let ext = path
        .rsplit_once('.')
        .map_or("", |(_, e)| e)
        .to_ascii_lowercase();
    matches!(
        ext.as_str(),
        "jpg" | "jpeg" | "png" | "webp" | "gif" | "avif"
    )
}

fn is_svg_image(media_type: &str, path: &str) -> bool {
    media_type.to_ascii_lowercase().contains("svg")
        || path
            .rsplit_once('.')
            .is_some_and(|(_, e)| e.eq_ignore_ascii_case("svg"))
}

fn is_html_resource(media_type: &str, path: &str) -> bool {
    let mt = media_type.to_ascii_lowercase();
    mt.contains("xhtml")
        || mt.contains("html")
        || mt.contains("xml")
        || matches!(
            path.rsplit_once('.')
                .map_or("", |(_, e)| e)
                .to_ascii_lowercase()
                .as_str(),
            "xhtml" | "html" | "htm" | "xml"
        )
}

fn find_raw_meta_value(metas: &[&XmlNode], keys: &[&str], prefer_content: bool) -> Option<String> {
    let el = metas.iter().copied().find(|m| {
        let prop = m.attr("property").unwrap_or("");
        let name = m.attr("name").unwrap_or("");
        keys.iter()
            .any(|k| prop.eq_ignore_ascii_case(k) || name.eq_ignore_ascii_case(k))
    })?;
    let text = el.text();
    let content = el.attr("content").unwrap_or("");
    let chosen = if prefer_content {
        if !content.is_empty() { content } else { &text }
    } else if !text.is_empty() {
        &text
    } else {
        content
    };
    (!chosen.is_empty()).then(|| chosen.to_owned())
}

fn find_clean_meta_value(
    metas: &[&XmlNode],
    keys: &[&str],
    prefer_content: bool,
) -> Option<String> {
    find_raw_meta_value(metas, keys, prefer_content).and_then(|v| clean_text(&v))
}

fn clean_text(raw: &str) -> Option<String> {
    if raw.trim().is_empty() {
        return None;
    }
    let unescaped = decode_html_entities(raw);
    let stripped_cow;
    let stripped: &str = if unescaped.contains('<') && unescaped.contains('>') {
        stripped_cow = HTML_TAG_RE.replace_all(&unescaped, "");
        stripped_cow.as_ref()
    } else {
        unescaped.as_ref()
    };
    let collapsed = stripped.split_whitespace().collect::<Vec<_>>().join(" ");
    (!collapsed.is_empty()).then_some(collapsed)
}

fn clean_creator_text(raw: &str) -> Option<String> {
    let base = clean_text(raw)?;
    let trimmed = base.trim_matches(|c: char| {
        c.is_whitespace()
            || matches!(
                c,
                ',' | '，' | '、' | '/' | '／' | ';' | '；' | ':' | '：' | '-' | '—' | '_'
            )
    });
    (!trimmed.is_empty()).then(|| trimmed.to_owned())
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ExtractedCreators {
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub illustrator: Option<String>,
    pub illustrators: Vec<String>,
    pub translator: Option<String>,
    pub translators: Vec<String>,
}

pub fn extract_creators_from_names(raw_names: &[String]) -> ExtractedCreators {
    let nodes: Vec<XmlNode> = raw_names
        .iter()
        .map(|name| XmlNode {
            raw_name: "dc:creator".to_owned(),
            attrs: Vec::new(),
            children: vec![crate::parser::xml_tree::XmlChild::Text(name.clone())],
        })
        .collect();
    let refs: Vec<&XmlNode> = nodes.iter().collect();
    let refining = HashMap::new();
    let (author, authors, illustrator, illustrators, translator, translators, _) =
        extract_creators(&refs, &[], &[], &refining);
    ExtractedCreators {
        author,
        authors,
        illustrator,
        illustrators,
        translator,
        translators,
    }
}

pub fn clean_description(raw_html: &str) -> Option<String> {
    if raw_html.trim().is_empty() {
        return None;
    }
    let mut text = raw_html.trim().to_owned();
    if text.contains("&lt;") || text.contains("&gt;") {
        text = decode_html_entities(&text).into_owned();
    }
    if !text.contains('<') && !text.contains('&') {
        return Some(text);
    }
    let dom = HtmlDom::parse_fragment(&text);
    let mut out = String::new();
    collect_description_text(&dom, dom.document, &mut out);
    let unescaped = decode_html_entities(&out);
    let lines = unescaped
        .lines()
        .map(str::trim)
        .collect::<Vec<_>>()
        .join("\n");
    let normalized = EXCESS_NL_RE.replace_all(&lines, "\n\n").trim().to_owned();
    (!normalized.is_empty()).then_some(normalized)
}

fn collect_description_text(dom: &HtmlDom, id: usize, out: &mut String) {
    match &dom.nodes[id].kind {
        crate::parser::html_dom::NodeKind::Text(t) => out.push_str(t),
        crate::parser::html_dom::NodeKind::Element { name, .. } => {
            let tag = name.local.as_ref();
            if tag == "script" || tag == "style" {
                return;
            }
            let is_block = matches!(
                tag,
                "p" | "div" | "li" | "tr" | "h1" | "h2" | "h3" | "h4" | "h5" | "h6" | "blockquote"
            );
            if is_block {
                out.push('\n');
            }
            for &c in &dom.nodes[id].children {
                collect_description_text(dom, c, out);
            }
            if tag == "br" {
                out.push('\n');
            }
        }
        _ => {
            for &c in &dom.nodes[id].children {
                collect_description_text(dom, c, out);
            }
        }
    }
}
