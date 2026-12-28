use aperire_domain::AperireError;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeSet, HashMap, HashSet};
use uuid::Uuid;

const CLOCK_DRIFT_WINDOW_MS: i64 = 60_000;
const SIGNIFICANT_PROGRESS_LAG_THRESHOLD: f32 = 0.05;
const COVERS_DIR: &str = "covers";
const COVER_IMAGE_EXTENSION: &str = "webp";
const CREATOR_SEPARATOR: &str = " / ";
const SUBJECT_SEPARATOR: &str = ", ";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BackupSnapshotSummary {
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

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookCreatorDto {
    pub name: String,
    #[serde(default = "default_author_role")]
    pub role: String,
}

fn default_author_role() -> String {
    "Author".to_owned()
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookMetadataPayloadDto {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub original_title: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub title_sort: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub author_sort: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub subtitle: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub authors: Option<Vec<String>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub illustrator: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub illustrators: Option<Vec<String>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub translator: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub translators: Option<Vec<String>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub extra_creators: Option<Vec<BookCreatorDto>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub publisher: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub publish_date: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub extent: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub publication_type: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub source_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub isbn: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub language: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub subjects: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub subject_list: Option<Vec<String>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub rights: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub page_progression_direction: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub primary_writing_mode: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub edited_fields: Option<Vec<String>>,
}

impl BookMetadataPayloadDto {
    fn is_empty(&self) -> bool {
        self.original_title.is_none()
            && self.title_sort.is_none()
            && self.author_sort.is_none()
            && self.subtitle.is_none()
            && self.authors.as_ref().is_none_or(Vec::is_empty)
            && self.illustrator.is_none()
            && self.illustrators.as_ref().is_none_or(Vec::is_empty)
            && self.translator.is_none()
            && self.translators.as_ref().is_none_or(Vec::is_empty)
            && self.extra_creators.as_ref().is_none_or(Vec::is_empty)
            && self.publisher.is_none()
            && self.publish_date.is_none()
            && self.extent.is_none()
            && self.publication_type.is_none()
            && self.source_url.is_none()
            && self.isbn.is_none()
            && self.language.is_none()
            && self.subjects.is_none()
            && self.subject_list.as_ref().is_none_or(Vec::is_empty)
            && self.rights.is_none()
            && self.page_progression_direction.is_none()
            && self.primary_writing_mode.is_none()
            && self.edited_fields.as_ref().is_none_or(Vec::is_empty)
    }

    fn normalized_or_none(&self) -> Option<Self> {
        let clean_authors = self
            .authors
            .as_deref()
            .map(normalize_name_list)
            .filter(|v| !v.is_empty());
        let clean_illustrators = self
            .illustrators
            .as_deref()
            .map(normalize_name_list)
            .filter(|v| !v.is_empty());
        let clean_translators = self
            .translators
            .as_deref()
            .map(normalize_name_list)
            .filter(|v| !v.is_empty());
        let clean_subjects = self
            .subject_list
            .as_deref()
            .map(normalize_name_list)
            .filter(|v| !v.is_empty());
        let clean_extra = self
            .extra_creators
            .as_deref()
            .map(normalize_extra_creators)
            .filter(|v| !v.is_empty());
        let clean_edited: Option<Vec<String>> = self.edited_fields.as_ref().and_then(|v| {
            let mut set = BTreeSet::new();
            for item in v {
                if !item.trim().is_empty() {
                    set.insert(item.clone());
                }
            }
            (!set.is_empty()).then(|| set.into_iter().collect())
        });

        let cleaned = Self {
            original_title: non_blank(self.original_title.as_deref()),
            title_sort: non_blank(self.title_sort.as_deref()),
            author_sort: non_blank(self.author_sort.as_deref()),
            subtitle: non_blank(self.subtitle.as_deref()),
            authors: clean_authors.clone(),
            illustrator: clean_illustrators
                .as_deref()
                .and_then(join_creators)
                .or_else(|| non_blank(self.illustrator.as_deref())),
            illustrators: clean_illustrators,
            translator: clean_translators
                .as_deref()
                .and_then(join_creators)
                .or_else(|| non_blank(self.translator.as_deref())),
            translators: clean_translators,
            extra_creators: clean_extra,
            publisher: non_blank(self.publisher.as_deref()),
            publish_date: non_blank(self.publish_date.as_deref()),
            extent: non_blank(self.extent.as_deref()),
            publication_type: non_blank(self.publication_type.as_deref()),
            source_url: non_blank(self.source_url.as_deref()),
            isbn: non_blank(self.isbn.as_deref()),
            language: non_blank(self.language.as_deref()),
            subjects: clean_subjects
                .as_deref()
                .and_then(join_subjects)
                .or_else(|| non_blank(self.subjects.as_deref())),
            subject_list: clean_subjects,
            rights: non_blank(self.rights.as_deref()),
            page_progression_direction: non_blank(self.page_progression_direction.as_deref()),
            primary_writing_mode: non_blank(self.primary_writing_mode.as_deref()),
            edited_fields: clean_edited,
        };
        (!cleaned.is_empty()).then_some(cleaned)
    }

    fn encode_or_none(&self) -> Option<String> {
        let cleaned = self.normalized_or_none()?;
        serde_json::to_string(&cleaned).ok()
    }

    fn decode_or_empty(raw_json: Option<&str>) -> Self {
        let Some(raw) = raw_json.filter(|s| !s.trim().is_empty()) else {
            return Self::default();
        };
        serde_json::from_str(raw).unwrap_or_default()
    }

    fn merge_with(
        &self,
        other: &Self,
        prefer_other: bool,
        self_legacy_author: Option<&str>,
        other_legacy_author: Option<&str>,
    ) -> Self {
        let winner = if prefer_other { other } else { self };
        let winner_edited: HashSet<&str> = winner
            .edited_fields
            .as_deref()
            .unwrap_or(&[])
            .iter()
            .map(String::as_str)
            .collect();

        let merged_authors = merge_string_list_field(
            "author",
            self.authors.as_deref(),
            self_legacy_author,
            other.authors.as_deref(),
            other_legacy_author,
            prefer_other,
            &winner_edited,
            split_creators,
        );
        let merged_illustrators = merge_string_list_field(
            "illustrator",
            self.illustrators.as_deref(),
            self.illustrator.as_deref(),
            other.illustrators.as_deref(),
            other.illustrator.as_deref(),
            prefer_other,
            &winner_edited,
            split_creators,
        );
        let merged_translators = merge_string_list_field(
            "translator",
            self.translators.as_deref(),
            self.translator.as_deref(),
            other.translators.as_deref(),
            other.translator.as_deref(),
            prefer_other,
            &winner_edited,
            split_creators,
        );
        let merged_subjects = merge_string_list_field(
            "subjects",
            self.subject_list.as_deref(),
            self.subjects.as_deref(),
            other.subject_list.as_deref(),
            other.subjects.as_deref(),
            prefer_other,
            &winner_edited,
            split_subjects,
        );

        let merged_edited_fields = if !winner_edited.is_empty() {
            let set: BTreeSet<String> = winner_edited.iter().map(|s| (*s).to_owned()).collect();
            (!set.is_empty()).then(|| set.into_iter().collect())
        } else {
            let mut set = BTreeSet::new();
            for item in self.edited_fields.as_deref().unwrap_or(&[]) {
                set.insert(item.clone());
            }
            for item in other.edited_fields.as_deref().unwrap_or(&[]) {
                set.insert(item.clone());
            }
            (!set.is_empty()).then(|| set.into_iter().collect())
        };

        let pick = |field: Option<&str>, a: Option<&str>, b: Option<&str>| {
            merge_text_field(field, a, b, prefer_other, &winner_edited)
        };

        Self {
            original_title: pick(
                Some("originalTitle"),
                self.original_title.as_deref(),
                other.original_title.as_deref(),
            ),
            title_sort: pick(
                Some("titleSort"),
                self.title_sort.as_deref(),
                other.title_sort.as_deref(),
            ),
            author_sort: pick(
                Some("authorSort"),
                self.author_sort.as_deref(),
                other.author_sort.as_deref(),
            ),
            subtitle: pick(
                Some("subtitle"),
                self.subtitle.as_deref(),
                other.subtitle.as_deref(),
            ),
            authors: merged_authors.clone(),
            illustrator: merged_illustrators.as_deref().and_then(join_creators),
            illustrators: merged_illustrators,
            translator: merged_translators.as_deref().and_then(join_creators),
            translators: merged_translators,
            extra_creators: merge_extra_creators_field(
                self.extra_creators.as_deref(),
                other.extra_creators.as_deref(),
                prefer_other,
                &winner_edited,
            ),
            publisher: pick(
                Some("publisher"),
                self.publisher.as_deref(),
                other.publisher.as_deref(),
            ),
            publish_date: pick(
                Some("publishDate"),
                self.publish_date.as_deref(),
                other.publish_date.as_deref(),
            ),
            extent: pick(
                Some("extent"),
                self.extent.as_deref(),
                other.extent.as_deref(),
            ),
            publication_type: pick(
                Some("publicationType"),
                self.publication_type.as_deref(),
                other.publication_type.as_deref(),
            ),
            source_url: pick(
                Some("sourceUrl"),
                self.source_url.as_deref(),
                other.source_url.as_deref(),
            ),
            isbn: pick(Some("isbn"), self.isbn.as_deref(), other.isbn.as_deref()),
            language: pick(
                Some("language"),
                self.language.as_deref(),
                other.language.as_deref(),
            ),
            subjects: merged_subjects.as_deref().and_then(join_subjects),
            subject_list: merged_subjects,
            rights: pick(
                Some("rights"),
                self.rights.as_deref(),
                other.rights.as_deref(),
            ),
            page_progression_direction: pick(
                None,
                self.page_progression_direction.as_deref(),
                other.page_progression_direction.as_deref(),
            ),
            primary_writing_mode: pick(
                None,
                self.primary_writing_mode.as_deref(),
                other.primary_writing_mode.as_deref(),
            ),
            edited_fields: merged_edited_fields,
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotPayloadRaw {
    #[serde(default = "default_schema_version")]
    schema_version: i32,
    #[serde(default)]
    device_id: String,
    #[serde(default)]
    device_name: String,
    #[serde(default)]
    updated_at: i64,
    #[serde(default)]
    books: Vec<SnapshotBookRecordRaw>,
    #[serde(default)]
    progress: Option<Vec<SnapshotProgressRecordRaw>>,
    #[serde(default)]
    history: Option<Vec<SnapshotHistoryRecordRaw>>,
    #[serde(default)]
    bookmarks: Option<Vec<SnapshotBookmarkRecordRaw>>,
    #[serde(default)]
    categories: Option<SnapshotCategoriesPayloadRaw>,
    #[serde(default)]
    settings: Option<serde_json::Value>,
    #[serde(default)]
    tombstones: Vec<TombstoneDto>,
}

fn default_schema_version() -> i32 {
    1
}

fn default_shelf_state() -> String {
    "ON_SHELF".to_owned()
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotBookRecordRaw {
    book_uuid: String,
    #[serde(default = "default_shelf_state")]
    shelf_state: String,
    #[serde(default)]
    shelf_state_updated_at: i64,
    title: String,
    #[serde(default)]
    author: Option<String>,
    #[serde(default)]
    authors: Option<Vec<String>>,
    #[serde(default)]
    series: Option<String>,
    #[serde(default)]
    series_position: Option<f32>,
    #[serde(default)]
    description: Option<String>,
    #[serde(default)]
    word_count: i64,
    #[serde(default)]
    total_chapters: i32,
    #[serde(default)]
    original_title: Option<String>,
    #[serde(default)]
    title_sort: Option<String>,
    #[serde(default)]
    author_sort: Option<String>,
    #[serde(default)]
    subtitle: Option<String>,
    #[serde(default)]
    illustrator: Option<String>,
    #[serde(default)]
    illustrators: Option<Vec<String>>,
    #[serde(default)]
    translator: Option<String>,
    #[serde(default)]
    translators: Option<Vec<String>>,
    #[serde(default)]
    extra_creators: Option<Vec<BookCreatorDto>>,
    #[serde(default)]
    publisher: Option<String>,
    #[serde(default)]
    publish_date: Option<String>,
    #[serde(default)]
    extent: Option<String>,
    #[serde(default)]
    publication_type: Option<String>,
    #[serde(default)]
    source_url: Option<String>,
    #[serde(default)]
    isbn: Option<String>,
    #[serde(default)]
    language: Option<String>,
    #[serde(default)]
    subjects: Option<String>,
    #[serde(default)]
    subject_list: Option<Vec<String>>,
    #[serde(default)]
    rights: Option<String>,
    #[serde(default)]
    page_progression_direction: Option<String>,
    #[serde(default)]
    primary_writing_mode: Option<String>,
    #[serde(default)]
    edited_metadata_fields: Option<Vec<String>>,
    #[serde(default)]
    cover_hash: Option<String>,
    #[serde(default)]
    cover_updated_at: i64,
    #[serde(default)]
    metadata_updated_at: i64,
    #[serde(default)]
    created_at: i64,
    #[serde(default)]
    last_read_at: i64,
    #[serde(default)]
    portable_source: Option<SnapshotPortableSourceRaw>,
    #[serde(default)]
    fingerprints: Vec<SnapshotFingerprintRaw>,
}

impl SnapshotBookRecordRaw {
    fn to_metadata_payload(&self) -> BookMetadataPayloadDto {
        BookMetadataPayloadDto {
            original_title: self.original_title.clone(),
            title_sort: self.title_sort.clone(),
            author_sort: self.author_sort.clone(),
            subtitle: self.subtitle.clone(),
            authors: self.authors.clone().filter(|v| !v.is_empty()),
            illustrator: self.illustrator.clone(),
            illustrators: self.illustrators.clone().filter(|v| !v.is_empty()),
            translator: self.translator.clone(),
            translators: self.translators.clone().filter(|v| !v.is_empty()),
            extra_creators: self.extra_creators.clone().filter(|v| !v.is_empty()),
            publisher: self.publisher.clone(),
            publish_date: self.publish_date.clone(),
            extent: self.extent.clone(),
            publication_type: self.publication_type.clone(),
            source_url: self.source_url.clone(),
            isbn: self.isbn.clone(),
            language: self.language.clone(),
            subjects: self.subjects.clone(),
            subject_list: self.subject_list.clone().filter(|v| !v.is_empty()),
            rights: self.rights.clone(),
            page_progression_direction: self.page_progression_direction.clone(),
            primary_writing_mode: self.primary_writing_mode.clone(),
            edited_fields: self.edited_metadata_fields.clone().filter(|v| !v.is_empty()),
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotPortableSourceRaw {
    origin_type: String,
    origin_uri: String,
    #[serde(default)]
    origin_display_path: Option<String>,
    #[serde(default)]
    origin_meta_json: Option<String>,
    #[serde(default)]
    original_file_name: String,
    #[serde(default)]
    file_size: i64,
    #[serde(default)]
    format: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotFingerprintRaw {
    file_hash: String,
    #[serde(default)]
    file_size: i64,
    #[serde(default)]
    format: Option<String>,
    #[serde(default)]
    recorded_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotProgressRecordRaw {
    book_uuid: String,
    #[serde(default)]
    resume_chapter_index: i32,
    #[serde(default)]
    resume_char_offset: i32,
    #[serde(default)]
    resume_chapter_progress: f32,
    #[serde(default)]
    resume_progress_percent: f32,
    #[serde(default)]
    read_chapter_index: i32,
    #[serde(default)]
    read_char_offset: i32,
    #[serde(default)]
    read_chapter_progress: f32,
    #[serde(default)]
    read_progress_percent: f32,
    #[serde(default)]
    updated_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotHistoryRecordRaw {
    book_uuid: String,
    started_at: i64,
    ended_at: i64,
    start_chapter_index: i32,
    end_chapter_index: i32,
    #[serde(default)]
    start_chapter_title: Option<String>,
    #[serde(default)]
    end_chapter_title: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotBookmarkRecordRaw {
    bookmark_uuid: String,
    book_uuid: String,
    chapter_index: i32,
    char_offset: i32,
    #[serde(default)]
    chapter_title: Option<String>,
    title: String,
    #[serde(default)]
    snippet: String,
    #[serde(default)]
    created_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotCategoriesPayloadRaw {
    #[serde(default)]
    categories: Vec<SnapshotCategoryItemDto>,
    #[serde(default)]
    book_bindings: Vec<SnapshotCategoryBindingRaw>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SnapshotCategoryItemDto {
    pub name: String,
    #[serde(default)]
    pub display_order: i32,
    #[serde(default)]
    pub created_at: i64,
    #[serde(default)]
    pub auto_rule_json: Option<String>,
    #[serde(default)]
    pub updated_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotCategoryBindingRaw {
    category_name: String,
    book_uuid: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TombstoneDto {
    pub book_uuid: String,
    pub purged_at: i64,
}

// ---------------------------------------------------------------------------
// Sans-IO Merge Request / Plan Protocol
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SyncMergeRequest {
    pub now: i64,
    pub tombstone_retention_ms: i64,
    pub include_covers: bool,
    pub merge_progress: bool,
    pub merge_bookmarks: bool,
    pub merge_categories: bool,
    pub merge_history: bool,
    #[serde(default)]
    pub available_local_cover_hashes: Vec<String>,
    #[serde(default)]
    pub local_books: Vec<LocalBookInput>,
    #[serde(default)]
    pub local_fingerprints: Vec<LocalFingerprintInput>,
    #[serde(default)]
    pub local_tombstones: Vec<TombstoneDto>,
    #[serde(default)]
    pub local_progress: Vec<LocalProgressInput>,
    #[serde(default)]
    pub local_bookmarks: Vec<LocalBookmarkInput>,
    #[serde(default)]
    pub local_history: Vec<LocalHistoryInput>,
    pub remote_snapshot_json: String,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalBookSourceInput {
    pub origin_type: String,
    #[serde(default)]
    pub origin_uri: Option<String>,
    #[serde(default)]
    pub origin_display_path: Option<String>,
    #[serde(default)]
    pub origin_meta_json: Option<String>,
    #[serde(default)]
    pub local_file_uri: Option<String>,
    #[serde(default)]
    pub original_file_name: String,
    #[serde(default)]
    pub file_hash: Option<String>,
    #[serde(default)]
    pub file_size: i64,
    #[serde(default)]
    pub format: Option<String>,
    #[serde(default)]
    pub attached_at: i64,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalBookInput {
    pub id: i64,
    pub book_uuid: String,
    pub shelf_state: String,
    pub shelf_state_updated_at: i64,
    pub title: String,
    #[serde(default)]
    pub author: Option<String>,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(default)]
    pub series: Option<String>,
    #[serde(default)]
    pub series_position: Option<f32>,
    #[serde(default)]
    pub cover_path: Option<String>,
    #[serde(default)]
    pub cover_hash: Option<String>,
    pub cover_updated_at: i64,
    pub cover_probe_state: String,
    pub word_count: i64,
    pub total_chapters: i32,
    #[serde(default)]
    pub metadata_json: Option<String>,
    pub metadata_updated_at: i64,
    pub created_at: i64,
    pub last_read_at: i64,
    #[serde(default)]
    pub source: Option<LocalBookSourceInput>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalFingerprintInput {
    pub book_id: i64,
    pub file_hash: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalProgressInput {
    pub book_id: i64,
    pub resume_chapter_index: i32,
    pub resume_char_offset: i32,
    pub resume_chapter_progress: f32,
    pub resume_progress_percent: f32,
    pub read_chapter_index: i32,
    pub read_char_offset: i32,
    pub read_chapter_progress: f32,
    pub read_progress_percent: f32,
    pub updated_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalBookmarkInput {
    pub bookmark_uuid: String,
    pub book_id: i64,
    pub chapter_index: i32,
    pub char_offset: i32,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalHistoryInput {
    pub book_id: i64,
    pub started_at: i64,
    pub ended_at: i64,
    #[serde(default)]
    pub start_chapter_title: Option<String>,
    #[serde(default)]
    pub end_chapter_title: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookTargetRef {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub local_book_id: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub inserted_book_uuid: Option<String>,
}

impl BookTargetRef {
    fn local(id: i64) -> Self {
        Self {
            local_book_id: Some(id),
            inserted_book_uuid: None,
        }
    }

    fn inserted(uuid: String) -> Self {
        Self {
            local_book_id: None,
            inserted_book_uuid: Some(uuid),
        }
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedBookUpdate {
    pub local_id: i64,
    pub book_uuid: String,
    pub shelf_state: String,
    pub shelf_state_updated_at: i64,
    pub title: String,
    pub author: Option<String>,
    pub description: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f32>,
    pub cover_path: Option<String>,
    pub cover_hash: Option<String>,
    pub cover_updated_at: i64,
    pub cover_probe_state: String,
    pub word_count: i64,
    pub total_chapters: i32,
    pub metadata_json: Option<String>,
    pub metadata_updated_at: i64,
    pub last_read_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedBookInsert {
    pub book_uuid: String,
    pub shelf_state: String,
    pub shelf_state_updated_at: i64,
    pub title: String,
    pub author: Option<String>,
    pub description: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f32>,
    pub cover_path: Option<String>,
    pub cover_hash: Option<String>,
    pub cover_updated_at: i64,
    pub cover_probe_state: String,
    pub word_count: i64,
    pub total_chapters: i32,
    pub metadata_json: Option<String>,
    pub metadata_updated_at: i64,
    pub created_at: i64,
    pub last_read_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedSourceUpsert {
    pub target: BookTargetRef,
    pub origin_type: String,
    pub origin_uri: String,
    pub origin_display_path: Option<String>,
    pub origin_meta_json: Option<String>,
    pub original_file_name: String,
    pub file_hash: Option<String>,
    pub file_size: i64,
    pub format: Option<String>,
    pub attached_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedFingerprintInsert {
    pub target: BookTargetRef,
    pub file_hash: String,
    pub file_size: i64,
    pub format: Option<String>,
    pub recorded_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedProgressSave {
    pub target: BookTargetRef,
    pub resume_chapter_index: i32,
    pub resume_char_offset: i32,
    pub resume_chapter_progress: f32,
    pub resume_progress_percent: f32,
    pub read_chapter_index: i32,
    pub read_char_offset: i32,
    pub read_chapter_progress: f32,
    pub read_progress_percent: f32,
    pub updated_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LastReadUpdate {
    pub target: BookTargetRef,
    pub last_read_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedBookmarkInsert {
    pub target: BookTargetRef,
    pub bookmark_uuid: String,
    pub chapter_index: i32,
    pub char_offset: i32,
    pub chapter_title: Option<String>,
    pub title: String,
    pub snippet: String,
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedCategoryBinding {
    pub target: BookTargetRef,
    pub category_name: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MergedHistoryUpsert {
    pub target: BookTargetRef,
    pub started_at: i64,
    pub ended_at: i64,
    pub start_chapter_index: i32,
    pub end_chapter_index: i32,
    pub start_chapter_title: Option<String>,
    pub end_chapter_title: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SyncMergeStats {
    pub restored_book_count: i32,
    pub on_shelf_book_count: i32,
    pub archived_book_count: i32,
    pub restored_cover_count: i32,
    pub purged_book_count: i32,
    pub restored_bookmark_count: i32,
    pub restored_history_count: i32,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SyncMergePlan {
    pub upserted_tombstones: Vec<TombstoneDto>,
    pub deleted_local_book_ids: Vec<i64>,
    pub updated_books: Vec<MergedBookUpdate>,
    pub inserted_books: Vec<MergedBookInsert>,
    pub upserted_sources: Vec<MergedSourceUpsert>,
    pub inserted_fingerprints: Vec<MergedFingerprintInsert>,
    pub saved_progress: Vec<MergedProgressSave>,
    pub last_read_updates: Vec<LastReadUpdate>,
    pub inserted_bookmarks: Vec<MergedBookmarkInsert>,
    pub merged_categories: Vec<SnapshotCategoryItemDto>,
    pub category_bindings: Vec<MergedCategoryBinding>,
    pub upserted_history: Vec<MergedHistoryUpsert>,
    pub stats: SyncMergeStats,
}

pub fn parse_snapshot_summary(snapshot_json: &str) -> Result<BackupSnapshotSummary, AperireError> {
    let payload: SnapshotPayloadRaw = serde_json::from_str(snapshot_json)
        .map_err(|e| AperireError::CorruptedContent(format!("invalid snapshot JSON: {e}")))?;
    let on_shelf = payload
        .books
        .iter()
        .filter(|b| b.shelf_state == "ON_SHELF")
        .count() as i32;
    let archived = payload
        .books
        .iter()
        .filter(|b| b.shelf_state == "ARCHIVED")
        .count() as i32;
    let cover_hashes: HashSet<&str> = payload
        .books
        .iter()
        .filter_map(|b| b.cover_hash.as_deref().filter(|h| is_valid_cover_hash(h)))
        .collect();
    let device_name = if payload.device_name.trim().is_empty() {
        payload.device_id
    } else {
        payload.device_name
    };
    Ok(BackupSnapshotSummary {
        version: payload.schema_version,
        device_name,
        export_time: payload.updated_at,
        progress_count: payload.progress.as_ref().map_or(0, Vec::len) as i32,
        bookmark_count: payload.bookmarks.as_ref().map_or(0, Vec::len) as i32,
        category_count: payload
            .categories
            .as_ref()
            .map_or(0, |c| c.categories.len()) as i32,
        history_count: payload.history.as_ref().map_or(0, Vec::len) as i32,
        has_settings: payload.settings.is_some(),
        book_count: payload.books.len() as i32,
        on_shelf_book_count: on_shelf,
        archived_book_count: archived,
        cover_count: cover_hashes.len() as i32,
    })
}

pub fn compute_sync_merge_plan_json(request_json: &str) -> Result<String, AperireError> {
    let req: SyncMergeRequest = serde_json::from_str(request_json)
        .map_err(|e| AperireError::CorruptedContent(format!("invalid sync merge request: {e}")))?;
    let plan = compute_sync_merge_plan(req)?;
    serde_json::to_string(&plan)
        .map_err(|e| AperireError::CorruptedContent(format!("failed to encode merge plan: {e}")))
}

#[derive(Debug, Clone)]
struct WorkingBook {
    target: BookTargetRef,
    book_uuid: String,
    shelf_state: String,
    shelf_state_updated_at: i64,
    title: String,
    author: Option<String>,
    description: Option<String>,
    series: Option<String>,
    series_position: Option<f32>,
    cover_path: Option<String>,
    cover_hash: Option<String>,
    cover_updated_at: i64,
    cover_probe_state: String,
    word_count: i64,
    total_chapters: i32,
    metadata_json: Option<String>,
    metadata_updated_at: i64,
    created_at: i64,
    last_read_at: i64,
    source: Option<LocalBookSourceInput>,
    is_inserted: bool,
    dirty_update: bool,
}

impl WorkingBook {
    fn from_local(b: LocalBookInput) -> Self {
        Self {
            target: BookTargetRef::local(b.id),
            book_uuid: b.book_uuid,
            shelf_state: b.shelf_state,
            shelf_state_updated_at: b.shelf_state_updated_at,
            title: b.title,
            author: b.author,
            description: b.description,
            series: b.series,
            series_position: b.series_position,
            cover_path: b.cover_path,
            cover_hash: b.cover_hash,
            cover_updated_at: b.cover_updated_at,
            cover_probe_state: b.cover_probe_state,
            word_count: b.word_count,
            total_chapters: b.total_chapters,
            metadata_json: b.metadata_json,
            metadata_updated_at: b.metadata_updated_at,
            created_at: b.created_at,
            last_read_at: b.last_read_at,
            source: b.source,
            is_inserted: false,
            dirty_update: false,
        }
    }
}

pub fn compute_sync_merge_plan(req: SyncMergeRequest) -> Result<SyncMergePlan, AperireError> {
    let payload: SnapshotPayloadRaw = serde_json::from_str(&req.remote_snapshot_json)
        .map_err(|e| AperireError::CorruptedContent(format!("invalid remote snapshot JSON: {e}")))?;

    let retention_cutoff = req.now.saturating_sub(req.tombstone_retention_ms);
    let mut tombstone_map: HashMap<String, i64> = req
        .local_tombstones
        .into_iter()
        .filter(|t| !t.book_uuid.trim().is_empty() && t.purged_at >= retention_cutoff)
        .map(|t| (t.book_uuid, t.purged_at))
        .collect();

    let mut upserted_tombstones = Vec::new();
    for remote_t in &payload.tombstones {
        if remote_t.book_uuid.trim().is_empty() {
            continue;
        }
        let existing = tombstone_map.get(&remote_t.book_uuid).copied();
        if existing.is_some_and(|e| e >= remote_t.purged_at) {
            continue;
        }
        tombstone_map.insert(remote_t.book_uuid.clone(), remote_t.purged_at);
        upserted_tombstones.push(remote_t.clone());
    }

    let mut deleted_local_book_ids = Vec::new();
    let mut deleted_set = HashSet::new();
    for local in &req.local_books {
        if let Some(&purged_at) = tombstone_map.get(&local.book_uuid) {
            let local_activity = local
                .last_read_at
                .max(local.metadata_updated_at)
                .max(local.shelf_state_updated_at)
                .max(local.created_at);
            if purged_at > local_activity {
                deleted_local_book_ids.push(local.id);
                deleted_set.insert(local.id);
            }
        }
    }

    let available_covers: HashSet<String> = req.available_local_cover_hashes.into_iter().collect();

    let mut working_books: Vec<WorkingBook> = Vec::with_capacity(req.local_books.len() + payload.books.len());
    let mut idx_by_local_id: HashMap<i64, usize> = HashMap::new();
    let mut idx_by_uuid: HashMap<String, usize> = HashMap::new();
    let mut idx_by_hash: HashMap<String, usize> = HashMap::new();
    let mut existing_fp_keys: HashSet<(BookTargetRef, String)> = HashSet::new();

    for local in req.local_books {
        if deleted_set.contains(&local.id) {
            continue;
        }
        let slot = working_books.len();
        idx_by_local_id.insert(local.id, slot);
        if !local.book_uuid.trim().is_empty() {
            idx_by_uuid.insert(local.book_uuid.clone(), slot);
        }
        if let Some(hash) = local
            .source
            .as_ref()
            .and_then(|s| s.file_hash.as_deref())
            .filter(|h| !h.trim().is_empty())
        {
            idx_by_hash.entry(hash.to_owned()).or_insert(slot);
        }
        working_books.push(WorkingBook::from_local(local));
    }

    for fp in req.local_fingerprints {
        if fp.file_hash.trim().is_empty() {
            continue;
        }
        if let Some(&slot) = idx_by_local_id.get(&fp.book_id) {
            idx_by_hash.entry(fp.file_hash.clone()).or_insert(slot);
            existing_fp_keys.insert((BookTargetRef::local(fp.book_id), fp.file_hash));
        }
    }

    let mut resolved_slot_by_remote_uuid: HashMap<String, usize> = HashMap::new();
    let mut upserted_sources_by_target: HashMap<BookTargetRef, usize> = HashMap::new();
    let mut upserted_sources: Vec<MergedSourceUpsert> = Vec::new();
    let mut inserted_fingerprints: Vec<MergedFingerprintInsert> = Vec::new();
    let mut applied_cover_hashes: HashSet<String> = HashSet::new();
    let mut stats = SyncMergeStats {
        purged_book_count: deleted_local_book_ids.len() as i32,
        ..Default::default()
    };

    for remote in &payload.books {
        if remote.book_uuid.trim().is_empty() || is_suppressed_by_tombstone(remote, &tombstone_map) {
            continue;
        }

        let matched_slot = idx_by_uuid.get(&remote.book_uuid).copied().or_else(|| {
            remote
                .fingerprints
                .iter()
                .find_map(|fp| idx_by_hash.get(&fp.file_hash).copied())
        });

        if let Some(slot) = matched_slot {
            let applied_cover = merge_into_existing_book(
                &mut working_books[slot],
                remote,
                req.include_covers,
                &available_covers,
                req.now,
                &mut idx_by_uuid,
                slot,
                &mut upserted_sources,
                &mut upserted_sources_by_target,
                &mut idx_by_hash,
                &mut existing_fp_keys,
                &mut inserted_fingerprints,
            );
            resolved_slot_by_remote_uuid.insert(remote.book_uuid.clone(), slot);
            if let Some(hash) = applied_cover
                && applied_cover_hashes.insert(hash)
            {
                stats.restored_cover_count += 1;
            }
        } else {
            let slot = working_books.len();
            let (new_book, applied_cover) = build_inserted_book(
                remote,
                req.include_covers,
                &available_covers,
                req.now,
                &mut upserted_sources,
                &mut upserted_sources_by_target,
                &mut idx_by_hash,
                slot,
                &mut existing_fp_keys,
                &mut inserted_fingerprints,
            );
            stats.restored_book_count += 1;
            if new_book.shelf_state == "ON_SHELF" {
                stats.on_shelf_book_count += 1;
            } else {
                stats.archived_book_count += 1;
            }
            if let Some(hash) = applied_cover
                && applied_cover_hashes.insert(hash)
            {
                stats.restored_cover_count += 1;
            }
            idx_by_uuid.insert(new_book.book_uuid.clone(), slot);
            resolved_slot_by_remote_uuid.insert(remote.book_uuid.clone(), slot);
            working_books.push(new_book);
        }
    }

    for (uuid, &slot) in &idx_by_uuid {
        resolved_slot_by_remote_uuid.entry(uuid.clone()).or_insert(slot);
    }

    let mut updated_books = Vec::new();
    let mut inserted_books = Vec::new();
    for wb in &working_books {
        if wb.is_inserted {
            inserted_books.push(MergedBookInsert {
                book_uuid: wb.book_uuid.clone(),
                shelf_state: wb.shelf_state.clone(),
                shelf_state_updated_at: wb.shelf_state_updated_at,
                title: wb.title.clone(),
                author: wb.author.clone(),
                description: wb.description.clone(),
                series: wb.series.clone(),
                series_position: wb.series_position,
                cover_path: wb.cover_path.clone(),
                cover_hash: wb.cover_hash.clone(),
                cover_updated_at: wb.cover_updated_at,
                cover_probe_state: wb.cover_probe_state.clone(),
                word_count: wb.word_count,
                total_chapters: wb.total_chapters,
                metadata_json: wb.metadata_json.clone(),
                metadata_updated_at: wb.metadata_updated_at,
                created_at: wb.created_at,
                last_read_at: wb.last_read_at,
            });
        } else if wb.dirty_update
            && let Some(local_id) = wb.target.local_book_id
        {
            updated_books.push(MergedBookUpdate {
                local_id,
                book_uuid: wb.book_uuid.clone(),
                shelf_state: wb.shelf_state.clone(),
                shelf_state_updated_at: wb.shelf_state_updated_at,
                title: wb.title.clone(),
                author: wb.author.clone(),
                description: wb.description.clone(),
                series: wb.series.clone(),
                series_position: wb.series_position,
                cover_path: wb.cover_path.clone(),
                cover_hash: wb.cover_hash.clone(),
                cover_updated_at: wb.cover_updated_at,
                cover_probe_state: wb.cover_probe_state.clone(),
                word_count: wb.word_count,
                total_chapters: wb.total_chapters,
                metadata_json: wb.metadata_json.clone(),
                metadata_updated_at: wb.metadata_updated_at,
                last_read_at: wb.last_read_at,
            });
        }
    }

    // Progress merge
    let mut saved_progress = Vec::new();
    let mut last_read_updates = Vec::new();
    if req.merge_progress
        && let Some(records) = payload.progress.as_deref()
    {
        let local_progress_by_id: HashMap<i64, &LocalProgressInput> = req
            .local_progress
            .iter()
            .map(|p| (p.book_id, p))
            .collect();
        let mut last_read_by_target: HashMap<BookTargetRef, i64> = HashMap::new();

        for record in records {
            let Some(&slot) = resolved_slot_by_remote_uuid.get(&record.book_uuid) else {
                continue;
            };
            let wb = &working_books[slot];
            let local_progress = wb
                .target
                .local_book_id
                .and_then(|id| local_progress_by_id.get(&id).copied());
            let local_last_read = wb
                .last_read_at
                .max(local_progress.map_or(0, |p| p.updated_at));

            let time_delta = record.updated_at - local_last_read;
            let local_anchor_percent = local_progress.map_or(0.0, |p| p.resume_progress_percent);
            let is_within_clock_drift = local_progress.is_some()
                && time_delta >= 1
                && time_delta <= CLOCK_DRIFT_WINDOW_MS;
            let is_remote_significantly_behind = local_progress.is_some()
                && (local_anchor_percent - record.resume_progress_percent)
                    >= SIGNIFICANT_PROGRESS_LAG_THRESHOLD;
            let should_overwrite_resume = local_progress.is_none()
                || (record.updated_at > local_last_read
                    && !(is_within_clock_drift && is_remote_significantly_behind));

            let use_remote_read_pos = local_progress.is_none_or(|lp| {
                is_remote_read_position_ahead(lp, record)
            });
            let local_read_percent = local_progress.map_or(0.0, |p| p.read_progress_percent);
            let merged_read_percent = if should_overwrite_resume {
                local_read_percent
                    .max(record.read_progress_percent)
                    .max(record.resume_progress_percent)
            } else {
                local_read_percent.max(record.read_progress_percent)
            };
            let should_advance_read_only = local_progress.is_some()
                && (use_remote_read_pos || merged_read_percent > local_read_percent);

            if !should_overwrite_resume && !should_advance_read_only {
                continue;
            }

            let lp = local_progress;
            saved_progress.push(MergedProgressSave {
                target: wb.target.clone(),
                resume_chapter_index: if should_overwrite_resume {
                    record.resume_chapter_index
                } else {
                    lp.map_or(0, |p| p.resume_chapter_index)
                },
                resume_char_offset: if should_overwrite_resume {
                    record.resume_char_offset
                } else {
                    lp.map_or(0, |p| p.resume_char_offset)
                },
                resume_chapter_progress: if should_overwrite_resume {
                    record.resume_chapter_progress
                } else {
                    lp.map_or(0.0, |p| p.resume_chapter_progress)
                },
                resume_progress_percent: if should_overwrite_resume {
                    record.resume_progress_percent
                } else {
                    lp.map_or(0.0, |p| p.resume_progress_percent)
                },
                read_chapter_index: if use_remote_read_pos {
                    record.read_chapter_index
                } else {
                    lp.map_or(0, |p| p.read_chapter_index)
                },
                read_char_offset: if use_remote_read_pos {
                    record.read_char_offset
                } else {
                    lp.map_or(0, |p| p.read_char_offset)
                },
                read_chapter_progress: if use_remote_read_pos {
                    record.read_chapter_progress
                } else {
                    lp.map_or(0.0, |p| p.read_chapter_progress)
                },
                read_progress_percent: merged_read_percent,
                updated_at: if should_overwrite_resume {
                    record.updated_at
                } else {
                    lp.map_or(0, |p| p.updated_at)
                },
            });

            if should_overwrite_resume && record.updated_at > wb.last_read_at {
                last_read_by_target.insert(wb.target.clone(), record.updated_at);
            }
        }

        for (target, last_read_at) in last_read_by_target {
            last_read_updates.push(LastReadUpdate {
                target,
                last_read_at,
            });
        }
    }

    // Bookmarks merge
    let mut inserted_bookmarks = Vec::new();
    if req.merge_bookmarks
        && let Some(records) = payload.bookmarks.as_deref()
    {
        let mut existing_uuids: HashSet<String> = req
            .local_bookmarks
            .iter()
            .filter(|b| !b.bookmark_uuid.trim().is_empty())
            .map(|b| b.bookmark_uuid.clone())
            .collect();
        let mut existing_pos: HashSet<(BookTargetRef, i32, i32)> = req
            .local_bookmarks
            .iter()
            .map(|b| (BookTargetRef::local(b.book_id), b.chapter_index, b.char_offset))
            .collect();

        for item in records {
            let Some(&slot) = resolved_slot_by_remote_uuid.get(&item.book_uuid) else {
                continue;
            };
            let target = working_books[slot].target.clone();
            let pos_key = (target.clone(), item.chapter_index, item.char_offset);
            if (!item.bookmark_uuid.trim().is_empty() && existing_uuids.contains(&item.bookmark_uuid))
                || existing_pos.contains(&pos_key)
            {
                continue;
            }
            let uuid = if item.bookmark_uuid.trim().is_empty() {
                Uuid::new_v4().to_string()
            } else {
                item.bookmark_uuid.clone()
            };
            existing_uuids.insert(uuid.clone());
            existing_pos.insert(pos_key);
            inserted_bookmarks.push(MergedBookmarkInsert {
                target,
                bookmark_uuid: uuid,
                chapter_index: item.chapter_index,
                char_offset: item.char_offset,
                chapter_title: item.chapter_title.clone(),
                title: item.title.clone(),
                snippet: item.snippet.clone(),
                created_at: item.created_at,
            });
        }
        stats.restored_bookmark_count = inserted_bookmarks.len() as i32;
    }

    // Categories merge
    let mut merged_categories = Vec::new();
    let mut category_bindings = Vec::new();
    if req.merge_categories
        && let Some(cat_payload) = payload.categories
    {
        merged_categories = cat_payload.categories;
        for binding in cat_payload.book_bindings {
            let Some(&slot) = resolved_slot_by_remote_uuid.get(&binding.book_uuid) else {
                continue;
            };
            let sanitized = binding
                .category_name
                .replace(['\n', '\r'], "")
                .trim()
                .to_owned();
            if sanitized.is_empty() {
                continue;
            }
            category_bindings.push(MergedCategoryBinding {
                target: working_books[slot].target.clone(),
                category_name: sanitized,
            });
        }
    }

    // History merge
    let mut upserted_history = Vec::new();
    if req.merge_history
        && let Some(records) = payload.history.as_deref()
    {
        let existing_by_key: HashMap<(i64, i64), &LocalHistoryInput> = req
            .local_history
            .iter()
            .map(|h| ((h.book_id, h.started_at), h))
            .collect();

        for record in records {
            let Some(&slot) = resolved_slot_by_remote_uuid.get(&record.book_uuid) else {
                continue;
            };
            let target = working_books[slot].target.clone();
            let existing = target
                .local_book_id
                .and_then(|id| existing_by_key.get(&(id, record.started_at)).copied());
            if let Some(ex) = existing {
                let advances_end = record.ended_at > ex.ended_at;
                let fills_start_title = ex
                    .start_chapter_title
                    .as_deref()
                    .is_none_or(|s| s.trim().is_empty())
                    && record
                        .start_chapter_title
                        .as_deref()
                        .is_some_and(|s| !s.trim().is_empty());
                let fills_end_title = ex
                    .end_chapter_title
                    .as_deref()
                    .is_none_or(|s| s.trim().is_empty())
                    && record
                        .end_chapter_title
                        .as_deref()
                        .is_some_and(|s| !s.trim().is_empty());
                if !advances_end && !fills_start_title && !fills_end_title {
                    continue;
                }
            } else {
                stats.restored_history_count += 1;
            }
            upserted_history.push(MergedHistoryUpsert {
                target,
                started_at: record.started_at,
                ended_at: record.ended_at,
                start_chapter_index: record.start_chapter_index,
                end_chapter_index: record.end_chapter_index,
                start_chapter_title: record.start_chapter_title.clone(),
                end_chapter_title: record.end_chapter_title.clone(),
            });
        }
    }

    Ok(SyncMergePlan {
        upserted_tombstones,
        deleted_local_book_ids,
        updated_books,
        inserted_books,
        upserted_sources,
        inserted_fingerprints,
        saved_progress,
        last_read_updates,
        inserted_bookmarks,
        merged_categories,
        category_bindings,
        upserted_history,
        stats,
    })
}

#[allow(clippy::too_many_arguments)]
fn merge_into_existing_book(
    book: &mut WorkingBook,
    remote: &SnapshotBookRecordRaw,
    include_covers: bool,
    available_covers: &HashSet<String>,
    now: i64,
    idx_by_uuid: &mut HashMap<String, usize>,
    slot: usize,
    upserted_sources: &mut Vec<MergedSourceUpsert>,
    upserted_sources_by_target: &mut HashMap<BookTargetRef, usize>,
    idx_by_hash: &mut HashMap<String, usize>,
    existing_fp_keys: &mut HashSet<(BookTargetRef, String)>,
    inserted_fingerprints: &mut Vec<MergedFingerprintInsert>,
) -> Option<String> {
    let old_uuid = book.book_uuid.clone();
    let canonical_uuid = if book.book_uuid != remote.book_uuid {
        choose_canonical_uuid(&book.book_uuid, book.created_at, &remote.book_uuid, remote.created_at)
    } else {
        book.book_uuid.clone()
    };
    let (merged_shelf_state, merged_shelf_updated_at) = resolve_shelf_state(book, remote);
    let cover = resolve_merged_cover(book, remote, include_covers, available_covers);

    let prefer_remote = remote.metadata_updated_at > book.metadata_updated_at;
    let local_meta = BookMetadataPayloadDto::decode_or_empty(book.metadata_json.as_deref());
    let remote_meta = remote.to_metadata_payload();
    let winner_edited: HashSet<&str> = if prefer_remote {
        remote_meta
            .edited_fields
            .as_deref()
            .unwrap_or(&[])
            .iter()
            .map(String::as_str)
            .collect()
    } else {
        local_meta
            .edited_fields
            .as_deref()
            .unwrap_or(&[])
            .iter()
            .map(String::as_str)
            .collect()
    };

    let next_title = if prefer_remote {
        non_blank(Some(&remote.title)).unwrap_or_else(|| book.title.clone())
    } else {
        non_blank(Some(&book.title)).unwrap_or_else(|| remote.title.clone())
    };
    let next_series = merge_text_field(
        Some("series"),
        book.series.as_deref(),
        remote.series.as_deref(),
        prefer_remote,
        &winner_edited,
    );
    let next_series_pos = if next_series.as_deref().is_none_or(|s| s.trim().is_empty()) {
        None
    } else if winner_edited.contains("seriesPosition") {
        if prefer_remote {
            remote.series_position
        } else {
            book.series_position
        }
    } else if prefer_remote {
        remote.series_position.or(book.series_position)
    } else {
        book.series_position.or(remote.series_position)
    };
    let merged_meta = local_meta.merge_with(
        &remote_meta,
        prefer_remote,
        book.author.as_deref(),
        remote.author.as_deref(),
    );
    let merged_metadata_json = merged_meta.encode_or_none();
    let next_author = merged_meta
        .authors
        .as_deref()
        .and_then(join_creators)
        .or_else(|| {
            merge_text_field(
                Some("author"),
                book.author.as_deref(),
                remote.author.as_deref(),
                prefer_remote,
                &winner_edited,
            )
        });
    let next_description = merge_text_field(
        Some("description"),
        book.description.as_deref(),
        remote.description.as_deref(),
        prefer_remote,
        &winner_edited,
    );
    let next_word_count = book.word_count.max(remote.word_count);
    let next_total_chapters = book.total_chapters.max(remote.total_chapters);
    let next_metadata_updated_at = book.metadata_updated_at.max(remote.metadata_updated_at);
    let next_last_read_at = book.last_read_at.max(remote.last_read_at);

    let changed = book.book_uuid != canonical_uuid
        || book.shelf_state != merged_shelf_state
        || book.shelf_state_updated_at != merged_shelf_updated_at
        || book.title != next_title
        || book.author != next_author
        || book.description != next_description
        || book.series != next_series
        || book.series_position != next_series_pos
        || book.cover_hash != cover.cover_hash
        || book.cover_path != cover.cover_path
        || book.cover_updated_at != cover.cover_updated_at
        || book.cover_probe_state != cover.cover_probe_state
        || book.word_count != next_word_count
        || book.total_chapters != next_total_chapters
        || book.metadata_json != merged_metadata_json
        || book.metadata_updated_at != next_metadata_updated_at
        || book.last_read_at != next_last_read_at;

    if changed {
        if canonical_uuid != old_uuid {
            idx_by_uuid.remove(&old_uuid);
        }
        book.book_uuid = canonical_uuid.clone();
        book.shelf_state = merged_shelf_state;
        book.shelf_state_updated_at = merged_shelf_updated_at;
        book.title = next_title;
        book.author = next_author;
        book.description = next_description;
        book.series = next_series;
        book.series_position = next_series_pos;
        book.cover_hash = cover.cover_hash.clone();
        book.cover_path = cover.cover_path;
        book.cover_updated_at = cover.cover_updated_at;
        book.cover_probe_state = cover.cover_probe_state;
        book.word_count = next_word_count;
        book.total_chapters = next_total_chapters;
        book.metadata_json = merged_metadata_json;
        book.metadata_updated_at = next_metadata_updated_at;
        book.last_read_at = next_last_read_at;
        book.dirty_update = true;
    }

    idx_by_uuid.insert(canonical_uuid, slot);
    queue_portable_source_if_eligible(
        &mut book.source,
        &book.target,
        remote,
        now,
        upserted_sources,
        upserted_sources_by_target,
    );
    queue_remote_fingerprints(
        &book.target,
        &remote.fingerprints,
        now,
        slot,
        idx_by_hash,
        existing_fp_keys,
        inserted_fingerprints,
    );

    cover.applied_new_cover.then_some(cover.cover_hash).flatten()
}

#[allow(clippy::too_many_arguments)]
fn build_inserted_book(
    remote: &SnapshotBookRecordRaw,
    include_covers: bool,
    available_covers: &HashSet<String>,
    now: i64,
    upserted_sources: &mut Vec<MergedSourceUpsert>,
    upserted_sources_by_target: &mut HashMap<BookTargetRef, usize>,
    idx_by_hash: &mut HashMap<String, usize>,
    slot: usize,
    existing_fp_keys: &mut HashSet<(BookTargetRef, String)>,
    inserted_fingerprints: &mut Vec<MergedFingerprintInsert>,
) -> (WorkingBook, Option<String>) {
    let cover_hash = if include_covers {
        remote
            .cover_hash
            .as_deref()
            .filter(|h| is_valid_cover_hash(h))
            .map(str::to_owned)
    } else {
        None
    };
    let local_cover_path = cover_hash
        .as_deref()
        .and_then(|h| resolve_available_cover_rel_path(h, available_covers));
    let cover_probe_state = if local_cover_path.is_some() {
        "READY".to_owned()
    } else if cover_hash.is_some() {
        "UNPROBED".to_owned()
    } else {
        "MISSING".to_owned()
    };

    let fallback_title = remote
        .portable_source
        .as_ref()
        .map(|s| strip_book_extension(&s.original_file_name))
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| remote.book_uuid.chars().take(8).collect());
    let created_at = if remote.created_at > 0 {
        remote.created_at
    } else {
        now
    };
    let shelf_updated_at = if remote.shelf_state_updated_at > 0 {
        remote.shelf_state_updated_at
    } else {
        created_at
    };
    let title = if remote.title.trim().is_empty() {
        fallback_title
    } else {
        remote.title.clone()
    };

    let target = BookTargetRef::inserted(remote.book_uuid.clone());
    let mut source = None;
    queue_portable_source_if_eligible(
        &mut source,
        &target,
        remote,
        now,
        upserted_sources,
        upserted_sources_by_target,
    );
    queue_remote_fingerprints(
        &target,
        &remote.fingerprints,
        now,
        slot,
        idx_by_hash,
        existing_fp_keys,
        inserted_fingerprints,
    );

    let applied_cover = local_cover_path.as_ref().and(cover_hash.clone());
    let wb = WorkingBook {
        target,
        book_uuid: remote.book_uuid.clone(),
        shelf_state: remote.shelf_state.clone(),
        shelf_state_updated_at: shelf_updated_at,
        title,
        author: remote.author.clone(),
        description: remote.description.clone(),
        series: remote.series.clone(),
        series_position: remote.series_position,
        cover_path: local_cover_path,
        cover_hash,
        cover_updated_at: remote.cover_updated_at,
        cover_probe_state,
        word_count: remote.word_count.max(0),
        total_chapters: remote.total_chapters.max(0),
        metadata_json: remote.to_metadata_payload().encode_or_none(),
        metadata_updated_at: if remote.metadata_updated_at > 0 {
            remote.metadata_updated_at
        } else {
            now
        },
        created_at,
        last_read_at: remote.last_read_at,
        source,
        is_inserted: true,
        dirty_update: false,
    };
    (wb, applied_cover)
}

fn queue_portable_source_if_eligible(
    existing_source: &mut Option<LocalBookSourceInput>,
    target: &BookTargetRef,
    remote: &SnapshotBookRecordRaw,
    now: i64,
    upserted_sources: &mut Vec<MergedSourceUpsert>,
    upserted_sources_by_target: &mut HashMap<BookTargetRef, usize>,
) {
    let Some(remote_portable) = remote.portable_source.as_ref() else {
        return;
    };
    if !is_remote_source_origin(&remote_portable.origin_type) {
        return;
    }
    if existing_source
        .as_ref()
        .and_then(|s| s.local_file_uri.as_deref())
        .is_some_and(|u| !u.trim().is_empty())
    {
        return;
    }
    let next_file_hash = remote.fingerprints.first().map(|f| f.file_hash.clone());
    let next_source = LocalBookSourceInput {
        origin_type: remote_portable.origin_type.clone(),
        origin_uri: Some(remote_portable.origin_uri.clone()),
        origin_display_path: remote_portable.origin_display_path.clone(),
        origin_meta_json: remote_portable.origin_meta_json.clone(),
        local_file_uri: None,
        original_file_name: remote_portable.original_file_name.clone(),
        file_hash: next_file_hash.clone(),
        file_size: remote_portable.file_size,
        format: remote_portable.format.clone(),
        attached_at: now,
    };
    if let Some(ex) = existing_source.as_ref() {
        let mut cmp = next_source.clone();
        cmp.attached_at = ex.attached_at;
        if ex == &cmp {
            return;
        }
    }
    *existing_source = Some(next_source);
    let upsert = MergedSourceUpsert {
        target: target.clone(),
        origin_type: remote_portable.origin_type.clone(),
        origin_uri: remote_portable.origin_uri.clone(),
        origin_display_path: remote_portable.origin_display_path.clone(),
        origin_meta_json: remote_portable.origin_meta_json.clone(),
        original_file_name: remote_portable.original_file_name.clone(),
        file_hash: next_file_hash,
        file_size: remote_portable.file_size,
        format: remote_portable.format.clone(),
        attached_at: now,
    };
    if let Some(&existing_idx) = upserted_sources_by_target.get(target) {
        upserted_sources[existing_idx] = upsert;
    } else {
        let idx = upserted_sources.len();
        upserted_sources_by_target.insert(target.clone(), idx);
        upserted_sources.push(upsert);
    }
}

fn queue_remote_fingerprints(
    target: &BookTargetRef,
    fingerprints: &[SnapshotFingerprintRaw],
    now: i64,
    slot: usize,
    idx_by_hash: &mut HashMap<String, usize>,
    existing_fp_keys: &mut HashSet<(BookTargetRef, String)>,
    inserted_fingerprints: &mut Vec<MergedFingerprintInsert>,
) {
    for fp in fingerprints {
        if fp.file_hash.trim().is_empty() {
            continue;
        }
        idx_by_hash.insert(fp.file_hash.clone(), slot);
        if existing_fp_keys.insert((target.clone(), fp.file_hash.clone())) {
            inserted_fingerprints.push(MergedFingerprintInsert {
                target: target.clone(),
                file_hash: fp.file_hash.clone(),
                file_size: fp.file_size,
                format: fp.format.clone(),
                recorded_at: if fp.recorded_at > 0 { fp.recorded_at } else { now },
            });
        }
    }
}

struct ResolvedCoverMerge {
    cover_hash: Option<String>,
    cover_path: Option<String>,
    cover_updated_at: i64,
    cover_probe_state: String,
    applied_new_cover: bool,
}

fn resolve_merged_cover(
    local: &WorkingBook,
    remote: &SnapshotBookRecordRaw,
    include_covers: bool,
    available_covers: &HashSet<String>,
) -> ResolvedCoverMerge {
    if !include_covers {
        return ResolvedCoverMerge {
            cover_hash: local.cover_hash.clone(),
            cover_path: local.cover_path.clone(),
            cover_updated_at: local.cover_updated_at,
            cover_probe_state: local.cover_probe_state.clone(),
            applied_new_cover: false,
        };
    }
    let remote_hash = remote
        .cover_hash
        .as_deref()
        .filter(|h| is_valid_cover_hash(h));
    let local_hash = local
        .cover_hash
        .as_deref()
        .filter(|h| is_valid_cover_hash(h));
    let use_remote = remote_hash.is_some()
        && (local_hash.is_none() || remote.cover_updated_at > local.cover_updated_at);
    let winning_hash = if use_remote {
        remote_hash
    } else {
        local_hash.or(remote_hash)
    };
    let winning_updated_at = local.cover_updated_at.max(remote.cover_updated_at);
    let Some(hash) = winning_hash else {
        return ResolvedCoverMerge {
            cover_hash: None,
            cover_path: local.cover_path.clone(),
            cover_updated_at: winning_updated_at,
            cover_probe_state: local.cover_probe_state.clone(),
            applied_new_cover: false,
        };
    };
    if let Some(available_path) = resolve_available_cover_rel_path(hash, available_covers) {
        let applied_new = local.cover_path.as_deref() != Some(available_path.as_str())
            || local.cover_probe_state != "READY";
        ResolvedCoverMerge {
            cover_hash: Some(hash.to_owned()),
            cover_path: Some(available_path),
            cover_updated_at: winning_updated_at,
            cover_probe_state: "READY".to_owned(),
            applied_new_cover: applied_new,
        }
    } else {
        ResolvedCoverMerge {
            cover_hash: Some(hash.to_owned()),
            cover_path: None,
            cover_updated_at: winning_updated_at,
            cover_probe_state: "UNPROBED".to_owned(),
            applied_new_cover: false,
        }
    }
}

fn is_suppressed_by_tombstone(
    remote: &SnapshotBookRecordRaw,
    tombstones: &HashMap<String, i64>,
) -> bool {
    let Some(&purged_at) = tombstones.get(&remote.book_uuid) else {
        return false;
    };
    let remote_activity = remote
        .last_read_at
        .max(remote.metadata_updated_at)
        .max(remote.shelf_state_updated_at)
        .max(remote.created_at);
    purged_at > remote_activity
}

fn choose_canonical_uuid(
    local_uuid: &str,
    local_created_at: i64,
    remote_uuid: &str,
    remote_created_at: i64,
) -> String {
    if local_uuid.trim().is_empty() {
        return remote_uuid.to_owned();
    }
    if remote_uuid.trim().is_empty() {
        return local_uuid.to_owned();
    }
    if remote_created_at >= 1 && remote_created_at < local_created_at {
        remote_uuid.to_owned()
    } else if local_created_at >= 1 && local_created_at < remote_created_at {
        local_uuid.to_owned()
    } else if remote_uuid < local_uuid {
        remote_uuid.to_owned()
    } else {
        local_uuid.to_owned()
    }
}

fn resolve_shelf_state(local: &WorkingBook, remote: &SnapshotBookRecordRaw) -> (String, i64) {
    let local_updated = local.shelf_state_updated_at.max(local.created_at);
    let remote_updated = remote.shelf_state_updated_at.max(remote.created_at);
    if remote_updated > local_updated {
        (remote.shelf_state.clone(), remote_updated)
    } else {
        (local.shelf_state.clone(), local_updated)
    }
}

fn is_remote_read_position_ahead(
    local: &LocalProgressInput,
    remote: &SnapshotProgressRecordRaw,
) -> bool {
    if remote.read_chapter_index != local.read_chapter_index {
        return remote.read_chapter_index > local.read_chapter_index;
    }
    if remote.read_chapter_progress != local.read_chapter_progress {
        return remote.read_chapter_progress > local.read_chapter_progress;
    }
    remote.read_char_offset > local.read_char_offset
}

fn is_valid_cover_hash(hash: &str) -> bool {
    let len = hash.len();
    (8..=64).contains(&len) && hash.bytes().all(|b| b.is_ascii_hexdigit())
}

fn resolve_available_cover_rel_path(
    cover_hash: &str,
    available_covers: &HashSet<String>,
) -> Option<String> {
    if !is_valid_cover_hash(cover_hash) || !available_covers.contains(cover_hash) {
        return None;
    }
    Some(format!("{COVERS_DIR}/{cover_hash}.{COVER_IMAGE_EXTENSION}"))
}

fn is_remote_source_origin(origin_type: &str) -> bool {
    matches!(
        origin_type,
        "WEBDAV" | "S3" | "GOOGLE_DRIVE" | "ONEDRIVE" | "ONLINE_PLUGIN"
    )
}

fn strip_book_extension(file_name: &str) -> String {
    let trimmed = file_name.trim();
    if trimmed.len() > 8 && trimmed[trimmed.len() - 8..].eq_ignore_ascii_case(".fb2.zip") {
        let stripped = &trimmed[..trimmed.len() - 8];
        return if stripped.trim().is_empty() {
            trimmed.to_owned()
        } else {
            stripped.to_owned()
        };
    }
    let Some(last_dot) = trimmed.rfind('.') else {
        return trimmed.to_owned();
    };
    if last_dot == 0 {
        return trimmed.to_owned();
    }
    if last_dot == trimmed.len() - 1 {
        let stripped = &trimmed[..last_dot];
        return if stripped.trim().is_empty() {
            trimmed.to_owned()
        } else {
            stripped.to_owned()
        };
    }
    let ext = trimmed[last_dot + 1..].to_ascii_lowercase();
    if matches!(
        ext.as_str(),
        "epub" | "mobi" | "azw3" | "azw" | "fb2" | "txt" | "zip" | "pdf"
    ) {
        let stripped = &trimmed[..last_dot];
        if !stripped.trim().is_empty() {
            return stripped.to_owned();
        }
    }
    trimmed.to_owned()
}

fn non_blank(val: Option<&str>) -> Option<String> {
    val.filter(|s| !s.trim().is_empty()).map(str::to_owned)
}

fn clean_single_line(raw: &str) -> Option<String> {
    let mut out = String::with_capacity(raw.len());
    let mut prev_space = false;
    for ch in raw.chars() {
        if ch == '\r' || ch == '\n' || ch == '\t' || ch == ' ' {
            if !prev_space && !out.is_empty() {
                out.push(' ');
                prev_space = true;
            }
        } else {
            out.push(ch);
            prev_space = false;
        }
    }
    let trimmed = out.trim();
    (!trimmed.is_empty()).then(|| trimmed.to_owned())
}

fn normalize_name_list(raw: &[String]) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        if let Some(cleaned) = clean_single_line(item) {
            let key = cleaned.to_lowercase();
            if seen.insert(key) {
                out.push(cleaned);
            }
        }
    }
    out
}

fn normalize_extra_creators(raw: &[BookCreatorDto]) -> Vec<BookCreatorDto> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        if matches!(item.role.as_str(), "Author" | "Illustrator" | "Translator") {
            continue;
        }
        if let Some(name) = clean_single_line(&item.name) {
            let key = format!("{}|{}", item.role, name.to_lowercase());
            if seen.insert(key) {
                out.push(BookCreatorDto {
                    name,
                    role: item.role.clone(),
                });
            }
        }
    }
    out
}

fn split_creators(raw: Option<&str>) -> Vec<String> {
    let Some(s) = raw.filter(|v| !v.trim().is_empty()) else {
        return Vec::new();
    };
    let parts: Vec<String> = s
        .split(['/', '／', ';', '；', '\n', '\r'])
        .map(str::to_owned)
        .collect();
    normalize_name_list(&parts)
}

fn split_subjects(raw: Option<&str>) -> Vec<String> {
    let Some(s) = raw.filter(|v| !v.trim().is_empty()) else {
        return Vec::new();
    };
    let parts: Vec<String> = s
        .split([',', '，', '、', ';', '；', '|', '｜', '\n', '\r'])
        .map(str::to_owned)
        .collect();
    normalize_name_list(&parts)
}

fn join_creators(list: &[String]) -> Option<String> {
    let normalized = normalize_name_list(list);
    (!normalized.is_empty()).then(|| normalized.join(CREATOR_SEPARATOR))
}

fn join_subjects(list: &[String]) -> Option<String> {
    let normalized = normalize_name_list(list);
    (!normalized.is_empty()).then(|| normalized.join(SUBJECT_SEPARATOR))
}

fn merge_text_field(
    field: Option<&str>,
    primary: Option<&str>,
    fallback: Option<&str>,
    prefer_other: bool,
    winner_edited: &HashSet<&str>,
) -> Option<String> {
    let a = non_blank(primary);
    let b = non_blank(fallback);
    if let Some(f) = field
        && winner_edited.contains(f)
    {
        return if prefer_other { b } else { a };
    }
    if prefer_other {
        b.or(a)
    } else {
        a.or(b)
    }
}

#[allow(clippy::too_many_arguments)]
fn merge_string_list_field(
    field: &str,
    primary_list: Option<&[String]>,
    primary_legacy: Option<&str>,
    other_list: Option<&[String]>,
    other_legacy: Option<&str>,
    prefer_other: bool,
    winner_edited: &HashSet<&str>,
    fallback_splitter: fn(Option<&str>) -> Vec<String>,
) -> Option<Vec<String>> {
    let a = resolve_merged_list(primary_list, primary_legacy, fallback_splitter);
    let b = resolve_merged_list(other_list, other_legacy, fallback_splitter);
    if winner_edited.contains(field) {
        return if prefer_other { b } else { a };
    }
    if prefer_other {
        b.or(a)
    } else {
        a.or(b)
    }
}

fn resolve_merged_list(
    structured: Option<&[String]>,
    legacy: Option<&str>,
    fallback_splitter: fn(Option<&str>) -> Vec<String>,
) -> Option<Vec<String>> {
    let norm = structured
        .map(normalize_name_list)
        .filter(|v| !v.is_empty());
    norm.or_else(|| {
        let split = fallback_splitter(legacy);
        (!split.is_empty()).then_some(split)
    })
}

fn merge_extra_creators_field(
    primary: Option<&[BookCreatorDto]>,
    fallback: Option<&[BookCreatorDto]>,
    prefer_other: bool,
    winner_edited: &HashSet<&str>,
) -> Option<Vec<BookCreatorDto>> {
    let a = primary.map(normalize_extra_creators).filter(|v| !v.is_empty());
    let b = fallback
        .map(normalize_extra_creators)
        .filter(|v| !v.is_empty());
    if winner_edited.contains("extraCreators") {
        return if prefer_other { b } else { a };
    }
    if prefer_other {
        b.or(a)
    } else {
        a.or(b)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_snapshot_summary_counts_books_covers_and_records() {
        let json = r#"{
            "schemaVersion": 1,
            "deviceId": "Pixel",
            "deviceName": "Pixel 11",
            "updatedAt": 1700000000000,
            "books": [
                {"bookUuid": "u1", "shelfState": "ON_SHELF", "title": "A", "coverHash": "abcdef0123456789"},
                {"bookUuid": "u2", "shelfState": "ARCHIVED", "title": "B", "coverHash": "abcdef0123456789"}
            ],
            "progress": [{"bookUuid": "u1", "resumeChapterIndex": 1}],
            "bookmarks": [{"bookmarkUuid": "bm1", "bookUuid": "u1", "chapterIndex": 1, "charOffset": 5, "title": "t"}],
            "history": [{"bookUuid": "u1", "startedAt": 100, "endedAt": 200, "startChapterIndex": 0, "endChapterIndex": 1}],
            "categories": {"categories": [{"name": "Sci-Fi"}], "bookBindings": []},
            "settings": {"updatedAt": 1}
        }"#;
        let summary = parse_snapshot_summary(json).unwrap();
        assert_eq!(summary.book_count, 2);
        assert_eq!(summary.on_shelf_book_count, 1);
        assert_eq!(summary.archived_book_count, 1);
        assert_eq!(summary.cover_count, 1);
        assert_eq!(summary.progress_count, 1);
        assert_eq!(summary.bookmark_count, 1);
        assert_eq!(summary.category_count, 1);
        assert_eq!(summary.history_count, 1);
        assert!(summary.has_settings);
    }

    #[test]
    fn merge_plan_matches_by_fingerprint_respects_edited_clear_and_clock_drift_guard() {
        let req = SyncMergeRequest {
            now: 200_000,
            tombstone_retention_ms: 90 * 24 * 3600 * 1000,
            include_covers: true,
            merge_progress: true,
            merge_bookmarks: true,
            merge_categories: true,
            merge_history: true,
            available_local_cover_hashes: vec!["1122334455667788".to_owned()],
            local_books: vec![LocalBookInput {
                id: 7,
                book_uuid: "uuid-local-newer".to_owned(),
                shelf_state: "ON_SHELF".to_owned(),
                shelf_state_updated_at: 100,
                title: "Old Title".to_owned(),
                author: Some("Author A".to_owned()),
                description: Some("Old Desc".to_owned()),
                series: Some("Series X".to_owned()),
                series_position: Some(1.0),
                cover_path: None,
                cover_hash: None,
                cover_updated_at: 0,
                cover_probe_state: "MISSING".to_owned(),
                word_count: 1000,
                total_chapters: 10,
                metadata_json: None,
                metadata_updated_at: 100,
                created_at: 500,
                last_read_at: 100_000,
                source: None,
            }],
            local_fingerprints: vec![LocalFingerprintInput {
                book_id: 7,
                file_hash: "sha256-same-file".to_owned(),
            }],
            local_tombstones: vec![],
            local_progress: vec![LocalProgressInput {
                book_id: 7,
                resume_chapter_index: 5,
                resume_char_offset: 100,
                resume_chapter_progress: 0.5,
                resume_progress_percent: 0.50,
                read_chapter_index: 5,
                read_char_offset: 100,
                read_chapter_progress: 0.5,
                read_progress_percent: 0.50,
                updated_at: 100_000,
            }],
            local_bookmarks: vec![LocalBookmarkInput {
                bookmark_uuid: "bm-1".to_owned(),
                book_id: 7,
                chapter_index: 1,
                char_offset: 20,
            }],
            local_history: vec![],
            remote_snapshot_json: r#"{
                "schemaVersion": 1,
                "updatedAt": 150000,
                "books": [
                    {
                        "bookUuid": "uuid-remote-older",
                        "shelfState": "ARCHIVED",
                        "shelfStateUpdatedAt": 600,
                        "title": "New Title",
                        "author": "Author A",
                        "description": null,
                        "editedMetadataFields": ["description"],
                        "coverHash": "1122334455667788",
                        "coverUpdatedAt": 300,
                        "metadataUpdatedAt": 500,
                        "createdAt": 100,
                        "lastReadAt": 120000,
                        "fingerprints": [{"fileHash": "sha256-same-file", "fileSize": 4096}]
                    }
                ],
                "progress": [
                    {
                        "bookUuid": "uuid-remote-older",
                        "resumeChapterIndex": 2,
                        "resumeCharOffset": 10,
                        "resumeChapterProgress": 0.1,
                        "resumeProgressPercent": 0.20,
                        "readChapterIndex": 2,
                        "readCharOffset": 10,
                        "readChapterProgress": 0.1,
                        "readProgressPercent": 0.20,
                        "updatedAt": 125000
                    }
                ],
                "bookmarks": [
                    {"bookmarkUuid": "bm-1", "bookUuid": "uuid-remote-older", "chapterIndex": 1, "charOffset": 20, "title": "dup"},
                    {"bookmarkUuid": "bm-2", "bookUuid": "uuid-remote-older", "chapterIndex": 3, "charOffset": 5, "title": "new"}
                ]
            }"#
            .to_owned(),
        };

        let plan = compute_sync_merge_plan(req).unwrap();
        assert_eq!(plan.updated_books.len(), 1);
        let updated = &plan.updated_books[0];
        assert_eq!(updated.local_id, 7);
        // Remote had smaller createdAt (100 < 500), so its UUID wins canonical selection
        assert_eq!(updated.book_uuid, "uuid-remote-older");
        assert_eq!(updated.shelf_state, "ARCHIVED");
        assert_eq!(updated.title, "New Title");
        // Remote explicitly cleared description via editedMetadataFields
        assert_eq!(updated.description, None);
        assert_eq!(updated.cover_probe_state, "READY");
        assert_eq!(plan.stats.restored_cover_count, 1);
        // Remote progress updatedAt=125000 vs local_last_read=120000 (5s within 60s drift window) and 0.50 - 0.20 >= 0.05 => blocked!
        assert!(plan.saved_progress.is_empty());
        // Duplicate bookmark filtered, new one accepted
        assert_eq!(plan.inserted_bookmarks.len(), 1);
        assert_eq!(plan.inserted_bookmarks[0].bookmark_uuid, "bm-2");
    }
}
