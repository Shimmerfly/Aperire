use crate::html::parse_ndl_opensearch_xml;
use aperire_parser::epub::metadata::{clean_description, extract_creators_from_names};
use regex::Regex;
use serde::Serialize;
use serde_json::Value;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::LazyLock;

const BANGUMI_REFERER: &str = "https://bgm.tv/";
const MAX_SUBJECT_TAGS: usize = 10;

static NDL_LIFESPAN_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r",?\s*\d{3,4}-\d{0,4}\s*$").unwrap());
static CJK_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"[\u{4e00}-\u{9fa5}\u{3040}-\u{30ff}]").unwrap());
static NDC_CODE_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^\d{3}(?:\.\d+)?$").unwrap());
static VOLUME_NUMBER_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\d+(?:\.\d+)?").unwrap());
static YMD_PARTS_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(\d{4})(?:-(\d{1,2})(?:-(\d{1,2}))?)?").unwrap());
static ISBN_PREFIX_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)^(?:urn:)?isbn\s*:?\s*").unwrap());

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OpenBdEnrichmentDto {
    pub description: Option<String>,
    pub cover_url: Option<String>,
    pub publish_date: Option<String>,
    pub series: Option<String>,
    pub publisher: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RemoteMetadataCandidateDto {
    pub id: String,
    pub source: String,
    pub display_title: String,
    pub subtitle_summary: Option<String>,
    pub thumbnail_url: Option<String>,
    pub full_cover_url: Option<String>,
    pub cover_referer: Option<String>,
    pub fields: BTreeMap<String, String>,
    pub needs_detail_enrichment: bool,
    pub enrichment_key: Option<String>,
}

pub fn parse_ndl_opensearch_candidates_json(xml: &str) -> String {
    if xml.trim().is_empty() {
        return "[]".to_owned();
    }
    let items = parse_ndl_opensearch_xml(xml);
    let mut out = Vec::new();
    for (index, item) in items.into_iter().enumerate() {
        let title = item.title.trim().to_owned();
        if title.is_empty() {
            continue;
        }
        let volume_text = item.volume.as_deref().map(str::trim).filter(|s| !s.is_empty());
        let resolved_title = match volume_text {
            Some(v) if !title.contains(v) => format!("{title} {v}"),
            _ => title,
        };
        let isbn = item
            .isbn_candidates
            .iter()
            .find_map(|raw| compact_isbn_digits(raw).filter(|d| d.len() == 10 || d.len() == 13));

        let mut fields = BTreeMap::new();
        fields.insert("title".to_owned(), resolved_title.clone());

        let cleaned_creators: Vec<String> = item
            .creators
            .iter()
            .filter_map(|raw| clean_ndl_creator_text(raw))
            .collect();
        if !cleaned_creators.is_empty() {
            let extracted = extract_creators_from_names(&cleaned_creators);
            if let Some(a) = extracted.author {
                fields.insert("author".to_owned(), a);
            }
            if let Some(i) = extracted.illustrator {
                fields.insert("illustrator".to_owned(), i);
            }
            if let Some(t) = extracted.translator {
                fields.insert("translator".to_owned(), t);
            }
        }
        if let Some(series) = item.series_title.filter(|s| !s.trim().is_empty()) {
            fields.insert("series".to_owned(), series);
        }
        if let Some(pos) = volume_text.and_then(extract_series_position_from_volume) {
            fields.insert("seriesPosition".to_owned(), pos);
        }
        if let Some(pub_name) = item.publisher.filter(|s| !s.trim().is_empty()) {
            fields.insert("publisher".to_owned(), pub_name);
        }
        if let Some(date) = item
            .issued
            .as_deref()
            .or(item.pub_date.as_deref())
            .and_then(normalize_ndl_date)
        {
            fields.insert("publishDate".to_owned(), date);
        }
        if let Some(ref code) = isbn {
            fields.insert("isbn".to_owned(), code.clone());
        }
        let lang = item
            .language
            .as_deref()
            .map(normalize_language_tag)
            .unwrap_or_else(|| "ja".to_owned());
        fields.insert("language".to_owned(), lang);
        if let Some(ext) = item.extent.filter(|s| !s.trim().is_empty()) {
            fields.insert("extent".to_owned(), ext);
        }
        let subjects = dedup_take_subjects(&item.subjects, true);
        if let Some(subj) = subjects {
            fields.insert("subjects".to_owned(), subj);
        }
        if let Some(ts) = item.title_transcription.filter(|s| !s.trim().is_empty()) {
            fields.insert("titleSort".to_owned(), ts);
        }
        if let Some(cs) = item.creator_transcription.filter(|s| !s.trim().is_empty()) {
            fields.insert("authorSort".to_owned(), cs);
        }
        if let Some(url) = item.link.as_deref().and_then(normalize_https_url) {
            fields.insert("sourceUrl".to_owned(), url);
        }

        let ndl_thumb = isbn
            .as_deref()
            .filter(|s| s.len() == 13)
            .map(|s| format!("https://ndlsearch.ndl.go.jp/thumbnail/{s}.jpg"));

        let summary = join_summary(&[
            fields.get("author").map(String::as_str),
            fields.get("publisher").map(String::as_str),
            fields.get("publishDate").map(String::as_str),
            isbn.as_deref(),
        ]);

        let id = format!(
            "ndl_{}_{}",
            isbn.as_deref()
                .map(str::to_owned)
                .unwrap_or_else(|| index.to_string()),
            java_string_hash(&resolved_title)
        );
        out.push(RemoteMetadataCandidateDto {
            id,
            source: "Ndl".to_owned(),
            display_title: resolved_title,
            subtitle_summary: summary,
            thumbnail_url: ndl_thumb.clone(),
            full_cover_url: ndl_thumb,
            cover_referer: None,
            fields,
            needs_detail_enrichment: isbn.is_some(),
            enrichment_key: isbn,
        });
    }
    serde_json::to_string(&out).unwrap_or_else(|_| "[]".to_owned())
}

pub fn parse_openbd_enrichment_json(json_text: &str) -> Option<String> {
    if json_text.trim().is_empty() {
        return None;
    }
    let root: Value = serde_json::from_str(json_text).ok()?;
    let entry = root.as_array()?.first()?.as_object()?;
    let summary = entry.get("summary").and_then(Value::as_object);
    let text_contents = entry
        .get("onix")
        .and_then(|o| o.get("CollateralDetail"))
        .and_then(|c| c.get("TextContent"))
        .and_then(Value::as_array);

    let mut ranked: Vec<(u8, &str)> = Vec::new();
    if let Some(arr) = text_contents {
        for item in arr {
            if let Some(obj) = item.as_object() {
                let rank = match obj.get("TextType").and_then(val_str) {
                    Some("03") => 0,
                    Some("02") => 1,
                    Some("01") => 2,
                    _ => 3,
                };
                if let Some(txt) = obj.get("Text").and_then(val_str) {
                    ranked.push((rank, txt));
                }
            }
        }
    }
    ranked.sort_by_key(|(r, _)| *r);
    let description = ranked.into_iter().find_map(|(_, txt)| clean_description(txt));

    let dto = OpenBdEnrichmentDto {
        description,
        cover_url: summary
            .and_then(|s| s.get("cover").and_then(val_str))
            .and_then(normalize_https_url),
        publish_date: summary
            .and_then(|s| s.get("pubdate").and_then(val_str))
            .and_then(normalize_compact_ymd_date),
        series: summary
            .and_then(|s| s.get("series").and_then(val_str))
            .map(str::to_owned),
        publisher: summary
            .and_then(|s| s.get("publisher").and_then(val_str))
            .map(str::to_owned),
    };
    if dto.description.is_none()
        && dto.cover_url.is_none()
        && dto.publish_date.is_none()
        && dto.series.is_none()
        && dto.publisher.is_none()
    {
        return None;
    }
    serde_json::to_string(&dto).ok()
}

pub fn parse_bangumi_search_json(json_text: &str) -> String {
    if json_text.trim().is_empty() {
        return "[]".to_owned();
    }
    let Ok(root) = serde_json::from_str::<Value>(json_text) else {
        return "[]".to_owned();
    };
    let Some(items) = root.get("data").and_then(Value::as_array) else {
        return "[]".to_owned();
    };
    let mut out = Vec::new();
    for item in items {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let Some(subject_id) = obj.get("id").and_then(Value::as_i64) else {
            continue;
        };
        let name_cn = obj.get("name_cn").and_then(val_str);
        let name_orig = obj.get("name").and_then(val_str);
        let Some(display_title) = name_cn.or(name_orig) else {
            continue;
        };
        let date = obj.get("date").and_then(val_str);
        let (thumb, full) = extract_bangumi_covers(obj.get("images").and_then(Value::as_object));

        let mut fields = BTreeMap::new();
        fields.insert("title".to_owned(), display_title.to_owned());
        if let (Some(cn), Some(orig)) = (name_cn, name_orig)
            && orig != cn
        {
            fields.insert("originalTitle".to_owned(), orig.to_owned());
        }
        if let Some(d) = date {
            fields.insert("publishDate".to_owned(), d.to_owned());
        }
        if let Some(sum) = obj.get("summary").and_then(val_str) {
            fields.insert("description".to_owned(), sum.to_owned());
        }
        if let Some(tags) = extract_bangumi_tags(obj) {
            fields.insert("subjects".to_owned(), tags);
        }
        fields.insert(
            "sourceUrl".to_owned(),
            format!("https://bgm.tv/subject/{subject_id}"),
        );

        let summary = join_summary(&[
            name_orig.filter(|o| *o != display_title),
            date,
        ]);

        out.push(RemoteMetadataCandidateDto {
            id: format!("bgm_{subject_id}"),
            source: "Bangumi".to_owned(),
            display_title: display_title.to_owned(),
            subtitle_summary: summary,
            thumbnail_url: thumb,
            full_cover_url: full,
            cover_referer: Some(BANGUMI_REFERER.to_owned()),
            fields,
            needs_detail_enrichment: true,
            enrichment_key: Some(subject_id.to_string()),
        });
    }
    serde_json::to_string(&out).unwrap_or_else(|_| "[]".to_owned())
}

pub fn parse_bangumi_subject_detail_json(json_text: &str) -> Option<String> {
    if json_text.trim().is_empty() {
        return None;
    }
    let root: Value = serde_json::from_str(json_text).ok()?;
    let obj = root.as_object()?;
    let subject_id = obj.get("id").and_then(Value::as_i64)?;
    let name_cn = obj.get("name_cn").and_then(val_str);
    let name_orig = obj.get("name").and_then(val_str);
    let display_title = name_cn.or(name_orig)?;
    let (thumb, full) = extract_bangumi_covers(obj.get("images").and_then(Value::as_object));
    let infobox = parse_bangumi_infobox(obj.get("infobox").and_then(Value::as_array));

    let mut fields = BTreeMap::new();
    fields.insert("title".to_owned(), display_title.to_owned());
    if let (Some(cn), Some(orig)) = (name_cn, name_orig)
        && orig != cn
    {
        fields.insert("originalTitle".to_owned(), orig.to_owned());
    }
    if let Some(a) = join_creators_list(&collect_infobox_creators(&infobox, &["作者", "原作", "著者"])) {
        fields.insert("author".to_owned(), a);
    }
    if let Some(i) = join_creators_list(&collect_infobox_creators(
        &infobox,
        &["插图", "插画", "作画", "绘制", "人物原案", "角色原案"],
    )) {
        fields.insert("illustrator".to_owned(), i);
    }
    if let Some(t) = join_creators_list(&collect_infobox_creators(&infobox, &["译者", "翻译"])) {
        fields.insert("translator".to_owned(), t);
    }
    if let Some(p) = first_infobox_val(&infobox, &["出版社", "发售出版社"]) {
        fields.insert("publisher".to_owned(), p);
    }
    if let Some(d) = first_infobox_val(&infobox, &["发售日", "出版日期"])
        .or_else(|| obj.get("date").and_then(val_str).map(str::to_owned))
    {
        fields.insert("publishDate".to_owned(), d);
    }
    if let Some(isbn) = first_infobox_val(&infobox, &["ISBN"]).and_then(|s| normalize_isbn(&s)) {
        fields.insert("isbn".to_owned(), isbn);
    }
    if let Some(ext) = first_infobox_val(&infobox, &["页数", "话数"]) {
        fields.insert("extent".to_owned(), ext);
    }
    if let Some(ser) = first_infobox_val(&infobox, &["所属系列", "系列", "文库"]) {
        fields.insert("series".to_owned(), ser);
    }
    if let Some(desc) = obj.get("summary").and_then(val_str) {
        fields.insert("description".to_owned(), desc.to_owned());
    }
    if let Some(tags) = extract_bangumi_tags(obj) {
        fields.insert("subjects".to_owned(), tags);
    }
    fields.insert(
        "sourceUrl".to_owned(),
        format!("https://bgm.tv/subject/{subject_id}"),
    );

    let summary = join_summary(&[
        fields.get("author").map(String::as_str),
        fields.get("publisher").map(String::as_str),
        fields.get("publishDate").map(String::as_str),
    ]);

    let dto = RemoteMetadataCandidateDto {
        id: format!("bgm_{subject_id}"),
        source: "Bangumi".to_owned(),
        display_title: display_title.to_owned(),
        subtitle_summary: summary,
        thumbnail_url: thumb,
        full_cover_url: full,
        cover_referer: Some(BANGUMI_REFERER.to_owned()),
        fields,
        needs_detail_enrichment: false,
        enrichment_key: None,
    };
    serde_json::to_string(&dto).ok()
}

pub fn parse_google_books_volumes_json(json_text: &str) -> String {
    if json_text.trim().is_empty() {
        return "[]".to_owned();
    }
    let Ok(root) = serde_json::from_str::<Value>(json_text) else {
        return "[]".to_owned();
    };
    let Some(items) = root.get("items").and_then(Value::as_array) else {
        return "[]".to_owned();
    };
    let mut out = Vec::new();
    for item in items {
        let Some(item_obj) = item.as_object() else {
            continue;
        };
        let Some(volume_id) = item_obj.get("id").and_then(val_str) else {
            continue;
        };
        let Some(info) = item_obj.get("volumeInfo").and_then(Value::as_object) else {
            continue;
        };
        let Some(title) = info.get("title").and_then(val_str) else {
            continue;
        };

        let mut fields = BTreeMap::new();
        fields.insert("title".to_owned(), title.to_owned());
        if let Some(sub) = info.get("subtitle").and_then(val_str) {
            fields.insert("subtitle".to_owned(), sub.to_owned());
        }
        let authors: Vec<String> = info
            .get("authors")
            .and_then(Value::as_array)
            .map(|arr| {
                arr.iter()
                    .filter_map(val_str)
                    .map(str::to_owned)
                    .collect()
            })
            .unwrap_or_default();
        if let Some(a) = join_creators_list(&authors) {
            fields.insert("author".to_owned(), a);
        }
        if let Some(p) = info.get("publisher").and_then(val_str) {
            fields.insert("publisher".to_owned(), p.to_owned());
        }
        if let Some(d) = info.get("publishedDate").and_then(val_str) {
            fields.insert("publishDate".to_owned(), d.to_owned());
        }
        if let Some(desc) = info
            .get("description")
            .and_then(val_str)
            .and_then(clean_description)
        {
            fields.insert("description".to_owned(), desc);
        }
        if let Some(isbn) = extract_google_books_isbn(
            info.get("industryIdentifiers").and_then(Value::as_array),
        ) {
            fields.insert("isbn".to_owned(), isbn);
        }
        if let Some(lang) = info.get("language").and_then(val_str) {
            fields.insert("language".to_owned(), normalize_language_tag(lang));
        }
        if let Some(pages) = info
            .get("pageCount")
            .and_then(Value::as_i64)
            .filter(|&p| p > 0)
        {
            fields.insert("extent".to_owned(), format!("{pages}p"));
        }
        let cats: Vec<String> = info
            .get("categories")
            .and_then(Value::as_array)
            .map(|arr| arr.iter().filter_map(val_str).map(str::to_owned).collect())
            .unwrap_or_default();
        if let Some(subj) = dedup_take_subjects(&cats, false) {
            fields.insert("subjects".to_owned(), subj);
        }
        if let Some(url) = info
            .get("canonicalVolumeLink")
            .and_then(val_str)
            .and_then(normalize_https_url)
            .or_else(|| {
                info.get("infoLink")
                    .and_then(val_str)
                    .and_then(normalize_https_url)
            })
        {
            fields.insert("sourceUrl".to_owned(), url);
        }

        let (thumb, full) =
            extract_google_books_covers(info.get("imageLinks").and_then(Value::as_object));
        let summary = join_summary(&[
            fields.get("author").map(String::as_str),
            fields.get("publisher").map(String::as_str),
            fields.get("publishDate").map(String::as_str),
            fields.get("isbn").map(String::as_str),
        ]);

        out.push(RemoteMetadataCandidateDto {
            id: format!("gbooks_{volume_id}"),
            source: "GoogleBooks".to_owned(),
            display_title: title.to_owned(),
            subtitle_summary: summary,
            thumbnail_url: thumb,
            full_cover_url: full,
            cover_referer: None,
            fields,
            needs_detail_enrichment: false,
            enrichment_key: None,
        });
    }
    serde_json::to_string(&out).unwrap_or_else(|_| "[]".to_owned())
}

fn val_str(v: &Value) -> Option<&str> {
    v.as_str().map(str::trim).filter(|s| !s.is_empty())
}

fn join_summary(parts: &[Option<&str>]) -> Option<String> {
    let items: Vec<&str> = parts
        .iter()
        .flatten()
        .copied()
        .filter(|s| !s.is_empty())
        .collect();
    (!items.is_empty()).then(|| items.join(" · "))
}

fn clean_ndl_creator_text(raw: &str) -> Option<String> {
    let mut text = NDL_LIFESPAN_RE.replace(raw.trim(), "").trim().to_owned();
    if text.is_empty() {
        return None;
    }
    let parts: Vec<&str> = text
        .split(',')
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect();
    if parts.len() == 2 && parts.iter().all(|p| CJK_RE.is_match(p)) {
        text = format!("{}{}", parts[0], parts[1]);
    }
    let trimmed = text.trim();
    (!trimmed.is_empty()).then(|| trimmed.to_owned())
}

fn extract_series_position_from_volume(raw: &str) -> Option<String> {
    let half_width: String = raw
        .chars()
        .map(|ch| {
            if ('０'..='９').contains(&ch) {
                char::from(b'0' + (ch as u32 - '０' as u32) as u8)
            } else {
                ch
            }
        })
        .collect();
    let parsed: f32 = VOLUME_NUMBER_RE.find(&half_width)?.as_str().parse().ok()?;
    if parsed < 0.0 {
        return None;
    }
    let int_val = parsed as i64;
    if (parsed - int_val as f32).abs() == 0.0 {
        Some(int_val.to_string())
    } else {
        Some(parsed.to_string())
    }
}

fn normalize_ndl_date(raw: &str) -> Option<String> {
    let trimmed = raw.trim().replace(['/', '.'], "-");
    if trimmed.is_empty() {
        return None;
    }
    let Some(caps) = YMD_PARTS_RE.captures(&trimmed) else {
        return Some(trimmed);
    };
    let mut out = caps.get(1)?.as_str().to_owned();
    if let Some(m) = caps.get(2) {
        out.push('-');
        if m.as_str().len() == 1 {
            out.push('0');
        }
        out.push_str(m.as_str());
    }
    if let Some(d) = caps.get(3) {
        out.push('-');
        if d.as_str().len() == 1 {
            out.push('0');
        }
        out.push_str(d.as_str());
    }
    Some(out)
}

fn normalize_compact_ymd_date(raw: &str) -> Option<String> {
    let digits: String = raw.chars().filter(|c| c.is_ascii_digit()).collect();
    match digits.len() {
        8 => Some(format!("{}-{}-{}", &digits[0..4], &digits[4..6], &digits[6..8])),
        6 => Some(format!("{}-{}", &digits[0..4], &digits[4..6])),
        4 => Some(digits),
        _ => normalize_ndl_date(raw),
    }
}

fn normalize_https_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.starts_with("//") {
        Some(format!("https:{trimmed}"))
    } else if trimmed.len() >= 8 && trimmed[..8].eq_ignore_ascii_case("https://") {
        Some(trimmed.to_owned())
    } else if trimmed.len() >= 7 && trimmed[..7].eq_ignore_ascii_case("http://") {
        Some(format!("https://{}", &trimmed[7..]))
    } else {
        None
    }
}

fn compact_isbn_digits(raw: &str) -> Option<String> {
    let without_prefix = ISBN_PREFIX_RE.replace(raw.trim(), "");
    let compact: String = without_prefix
        .chars()
        .filter(|c| c.is_ascii_digit() || *c == 'x' || *c == 'X')
        .map(|c| c.to_ascii_uppercase())
        .collect();
    (!compact.is_empty()).then_some(compact)
}

fn normalize_isbn(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    let without_prefix = ISBN_PREFIX_RE.replace(trimmed, "");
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
    Some(trimmed.to_owned())
}

fn normalize_language_tag(raw: &str) -> String {
    let lower = raw.trim().replace('_', "-").to_ascii_lowercase();
    match lower.as_str() {
        "jpn" | "jp" => "ja".to_owned(),
        "chi" | "zho" => "zh".to_owned(),
        "eng" => "en".to_owned(),
        "kor" => "ko".to_owned(),
        "fre" | "fra" => "fr".to_owned(),
        "ger" | "deu" => "de".to_owned(),
        "rus" => "ru".to_owned(),
        "spa" => "es".to_owned(),
        _ => lower,
    }
}

fn dedup_take_subjects(raw: &[String], filter_ndc: bool) -> Option<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        let trimmed = item.trim();
        if trimmed.is_empty() || (filter_ndc && NDC_CODE_RE.is_match(trimmed)) {
            continue;
        }
        if seen.insert(trimmed.to_owned()) {
            out.push(trimmed.to_owned());
            if out.len() >= MAX_SUBJECT_TAGS {
                break;
            }
        }
    }
    (!out.is_empty()).then(|| out.join(", "))
}

fn join_creators_list(raw: &[String]) -> Option<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        let trimmed = item.trim();
        if !trimmed.is_empty() && seen.insert(trimmed.to_lowercase()) {
            out.push(trimmed.to_owned());
        }
    }
    (!out.is_empty()).then(|| out.join(" / "))
}

fn extract_bangumi_covers(
    images: Option<&serde_json::Map<String, Value>>,
) -> (Option<String>, Option<String>) {
    let thumb = images
        .and_then(|m| m.get("common").and_then(val_str))
        .and_then(normalize_https_url)
        .or_else(|| {
            images
                .and_then(|m| m.get("medium").and_then(val_str))
                .and_then(normalize_https_url)
        });
    let full = images
        .and_then(|m| m.get("large").and_then(val_str))
        .and_then(normalize_https_url)
        .or_else(|| thumb.clone());
    (thumb, full)
}

fn extract_google_books_covers(
    images: Option<&serde_json::Map<String, Value>>,
) -> (Option<String>, Option<String>) {
    let thumb = images
        .and_then(|m| {
            m.get("thumbnail")
                .and_then(val_str)
                .or_else(|| m.get("smallThumbnail").and_then(val_str))
        })
        .and_then(|u| normalize_google_books_image_url(u, false));
    let full = images
        .and_then(|m| {
            m.get("extraLarge")
                .and_then(val_str)
                .or_else(|| m.get("large").and_then(val_str))
                .or_else(|| m.get("medium").and_then(val_str))
                .or_else(|| m.get("thumbnail").and_then(val_str))
        })
        .and_then(|u| normalize_google_books_image_url(u, true))
        .or_else(|| thumb.clone());
    (thumb, full)
}

fn normalize_google_books_image_url(raw: &str, high_res: bool) -> Option<String> {
    let https = normalize_https_url(&raw.replace("http://", "https://"))?;
    let without_curl = https
        .replace("&edge=curl", "")
        .replace("?edge=curl&", "?");
    if high_res {
        Some(
            without_curl
                .replace("zoom=1", "zoom=0")
                .replace("zoom=5", "zoom=0"),
        )
    } else {
        Some(without_curl)
    }
}

fn parse_bangumi_infobox(arr: Option<&Vec<Value>>) -> HashMap<String, Vec<String>> {
    let mut map: HashMap<String, Vec<String>> = HashMap::new();
    let Some(arr) = arr else {
        return map;
    };
    for entry in arr {
        let Some(obj) = entry.as_object() else {
            continue;
        };
        let Some(key) = obj.get("key").and_then(val_str) else {
            continue;
        };
        let Some(val) = obj.get("value") else {
            continue;
        };
        let list = map.entry(key.to_owned()).or_default();
        match val {
            Value::String(s) => {
                let t = s.trim();
                if !t.is_empty() {
                    list.push(t.to_owned());
                }
            }
            Value::Array(items) => {
                for item in items {
                    if let Some(v) = item.as_object().and_then(|o| o.get("v").and_then(val_str)) {
                        list.push(v.to_owned());
                    } else if let Some(s) = val_str(item) {
                        list.push(s.to_owned());
                    }
                }
            }
            _ => {}
        }
    }
    map
}

fn collect_infobox_creators(
    infobox: &HashMap<String, Vec<String>>,
    keys: &[&str],
) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for key in keys {
        if let Some(vals) = infobox.get(*key) {
            for raw in vals {
                for part in raw.split(['/', '／', ';', '；', '\n', '\r']) {
                    let trimmed = part.trim();
                    if !trimmed.is_empty() && seen.insert(trimmed.to_owned()) {
                        out.push(trimmed.to_owned());
                    }
                }
            }
        }
    }
    out
}

fn first_infobox_val(infobox: &HashMap<String, Vec<String>>, keys: &[&str]) -> Option<String> {
    for key in keys {
        if let Some(vals) = infobox.get(*key)
            && let Some(first) = vals.iter().find(|s| !s.trim().is_empty())
        {
            return Some(first.trim().to_owned());
        }
    }
    None
}

fn extract_bangumi_tags(obj: &serde_json::Map<String, Value>) -> Option<String> {
    let tags = obj.get("tags").and_then(Value::as_array)?;
    let names: Vec<String> = tags
        .iter()
        .filter_map(|t| t.as_object().and_then(|o| o.get("name").and_then(val_str)))
        .map(str::to_owned)
        .collect();
    dedup_take_subjects(&names, false)
}

fn extract_google_books_isbn(arr: Option<&Vec<Value>>) -> Option<String> {
    let arr = arr?;
    let mut isbn13: Option<&str> = None;
    let mut isbn10: Option<&str> = None;
    for entry in arr {
        let Some(obj) = entry.as_object() else {
            continue;
        };
        let t = obj.get("type").and_then(val_str).unwrap_or("");
        let id = obj.get("identifier").and_then(val_str);
        if t.eq_ignore_ascii_case("ISBN_13") && isbn13.is_none() {
            isbn13 = id;
        } else if t.eq_ignore_ascii_case("ISBN_10") && isbn10.is_none() {
            isbn10 = id;
        }
    }
    isbn13.or(isbn10).and_then(compact_isbn_digits)
}

fn java_string_hash(s: &str) -> i32 {
    let mut h: i32 = 0;
    for u in s.encode_utf16() {
        h = h.wrapping_mul(31).wrapping_add(i32::from(u));
    }
    h
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_openbd_bangumi_and_google_books_json() {
        let openbd = r#"[{"summary":{"cover":"http://ex.com/a.jpg","pubdate":"20240115","publisher":"Kadokawa"},"onix":{"CollateralDetail":{"TextContent":[{"TextType":"02","Text":"Short"},{"TextType":"03","Text":"<p>Full <b>Desc</b></p>"}]}}}]"#;
        let enriched = parse_openbd_enrichment_json(openbd).unwrap();
        assert!(enriched.contains("Full Desc"));
        assert!(enriched.contains("https://ex.com/a.jpg"));
        assert!(enriched.contains("2024-01-15"));

        let bgm = r#"{"id":42,"name":"orig","name_cn":"中文名","date":"2023-05-01","infobox":[{"key":"作者","value":"山田太郎"},{"key":"ISBN","value":"978-4-04-000001-1"}],"tags":[{"name":"轻小说"}]}"#;
        let detail = parse_bangumi_subject_detail_json(bgm).unwrap();
        assert!(detail.contains("bgm_42"));
        assert!(detail.contains("山田太郎"));
        assert!(detail.contains("9784040000011"));

        let gb = r#"{"items":[{"id":"vol1","volumeInfo":{"title":"Dune","authors":["Frank Herbert"],"industryIdentifiers":[{"type":"ISBN_13","identifier":"9780441172719"}],"imageLinks":{"thumbnail":"http://books.google.com/img?zoom=1&edge=curl"}}}]}"#;
        let vols = parse_google_books_volumes_json(gb);
        assert!(vols.contains("gbooks_vol1"));
        assert!(vols.contains("zoom=0"));
        assert!(!vols.contains("edge=curl"));
    }
}
