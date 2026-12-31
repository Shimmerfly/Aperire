use aperire_core::model::{FontClassification, TocNode};
use serde::Deserialize;
use sha2::{Digest, Sha256};
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenBookSnapshot {
    schema_version: u32,
    fixture: String,
    fixture_sha256: String,
    metadata: GoldenBookMetadata,
    chapters: Vec<GoldenChapter>,
    toc_tree: Vec<TocNode>,
    bundles: Vec<GoldenChapterBundle>,
    cover_bytes_sha256: Option<String>,
    #[serde(default)]
    snippets: Vec<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenBookMetadata {
    title: String,
    format: String,
    charset: String,
    author: Option<String>,
    #[serde(default)]
    authors: Vec<String>,
    description: Option<String>,
    series: Option<String>,
    series_position: Option<f32>,
    word_count: i64,
    cover_path: Option<String>,
    publisher: Option<String>,
    publish_date: Option<String>,
    isbn: Option<String>,
    language: Option<String>,
    subjects: Option<String>,
    page_progression_direction: Option<String>,
    primary_writing_mode: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenChapter {
    index: i32,
    title: String,
    start_byte_offset: i64,
    byte_length: i64,
    resource_path: Option<String>,
    char_count: i64,
    anchor_id: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenChapterBundle {
    chapter_index: i32,
    #[serde(default)]
    external_css_urls: Vec<String>,
    #[serde(default)]
    inline_css: String,
    #[serde(default)]
    body_classes: Vec<String>,
    section_html: String,
    section_html_sha256: String,
    normalized_html_sha256: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenFontSnapshot {
    schema_version: u32,
    fixture: String,
    fixture_sha256: String,
    family_name: Option<String>,
    full_name: Option<String>,
    classification: Option<FontClassification>,
    is_variable: bool,
    min_weight: u32,
    max_weight: u32,
    native_weight: u32,
}

fn tests_root() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .join("tests")
}

fn sha256_hex(bytes: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    format!("{:x}", hasher.finalize())
}

fn normalize_html_whitespace(html: &str) -> String {
    let mut collapsed = String::with_capacity(html.len());
    let mut prev_ws = false;
    for ch in html.chars() {
        if ch.is_whitespace() {
            if !prev_ws {
                collapsed.push(' ');
                prev_ws = true;
            }
        } else {
            collapsed.push(ch);
            prev_ws = false;
        }
    }
    collapsed.trim().replace("> <", "><")
}

#[test]
fn golden_corpus_integrity_and_schema_contract() {
    let root = tests_root();
    let golden_dir = root.join("golden");
    let expected_books = [
        "epub_multi_slice_toc.json",
        "epub_resilience_edge.json",
        "mobi6_standard.json",
        "fb2_rich_structure.json",
        "txt_utf8_chapters.json",
        "txt_gb18030_legacy.json",
        "txt_utf16le_0x0a.json",
    ];

    for file_name in expected_books {
        let json_path = golden_dir.join(file_name);
        let raw = fs::read_to_string(&json_path)
            .unwrap_or_else(|e| panic!("failed to read {}: {e}", json_path.display()));
        let snapshot: GoldenBookSnapshot = serde_json::from_str(&raw)
            .unwrap_or_else(|e| panic!("invalid golden book JSON {}: {e}", json_path.display()));

        assert_eq!(
            snapshot.schema_version, 1,
            "unexpected schemaVersion in {file_name}"
        );
        assert!(
            !snapshot.metadata.title.is_empty(),
            "empty title in {file_name}"
        );
        assert!(
            !snapshot.metadata.format.is_empty(),
            "empty format in {file_name}"
        );
        assert!(
            !snapshot.metadata.charset.is_empty(),
            "empty charset in {file_name}"
        );
        assert!(!snapshot.chapters.is_empty(), "no chapters in {file_name}");
        assert_eq!(
            snapshot.chapters.len(),
            snapshot.bundles.len(),
            "chapter/bundle count mismatch in {file_name}"
        );

        let fixture_path = root.join(&snapshot.fixture);
        let fixture_bytes = fs::read(&fixture_path)
            .unwrap_or_else(|e| panic!("missing fixture {}: {e}", fixture_path.display()));
        assert_eq!(
            sha256_hex(&fixture_bytes),
            snapshot.fixture_sha256,
            "fixture sha256 mismatch for {file_name}"
        );

        for (ch, bundle) in snapshot.chapters.iter().zip(&snapshot.bundles) {
            assert_eq!(ch.index, bundle.chapter_index);
            assert!(!ch.title.is_empty());
            assert_eq!(
                sha256_hex(bundle.section_html.as_bytes()),
                bundle.section_html_sha256
            );
            assert_eq!(
                sha256_hex(normalize_html_whitespace(&bundle.section_html).as_bytes()),
                bundle.normalized_html_sha256
            );
        }

        if snapshot.metadata.format == "txt" {
            assert_eq!(snapshot.snippets.len(), snapshot.chapters.len());
            let parsed =
                aperire_core::parser::txt::parse_txt_file(&fixture_path, &snapshot.metadata.title)
                    .unwrap_or_else(|e| panic!("rust txt parse failed for {file_name}: {e}"));
            assert_eq!(
                parsed.charset, snapshot.metadata.charset,
                "charset mismatch in {file_name}"
            );
            assert_eq!(
                parsed.word_count, snapshot.metadata.word_count,
                "word_count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.chapters.len(),
                snapshot.chapters.len(),
                "chapter count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.toc_tree, snapshot.toc_tree,
                "toc_tree mismatch in {file_name}"
            );

            let file_src =
                aperire_core::parser::FileSource::from_file(fs::File::open(&fixture_path).unwrap())
                    .unwrap();
            for ((actual_ch, expected_ch), (bundle, expected_snippet)) in parsed
                .chapters
                .iter()
                .zip(&snapshot.chapters)
                .zip(snapshot.bundles.iter().zip(&snapshot.snippets))
            {
                assert_eq!(
                    actual_ch.index, expected_ch.index,
                    "index mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.title, expected_ch.title,
                    "title mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.start_byte_offset, expected_ch.start_byte_offset,
                    "offset mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.byte_length, expected_ch.byte_length,
                    "byteLength mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.resource_path, expected_ch.resource_path,
                    "resourcePath mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.char_count, expected_ch.char_count,
                    "charCount mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.anchor_id, expected_ch.anchor_id,
                    "anchorId mismatch in {file_name}"
                );

                let actual_bundle = aperire_core::parser::txt::load_chapter_bundle(
                    &file_src,
                    &parsed.charset,
                    actual_ch.index,
                    &actual_ch.title,
                    actual_ch.start_byte_offset,
                    actual_ch.byte_length,
                )
                .unwrap();
                assert_eq!(
                    actual_bundle.section_html, bundle.section_html,
                    "sectionHtml mismatch in {file_name} ch{}",
                    actual_ch.index
                );
                assert_eq!(
                    sha256_hex(actual_bundle.section_html.as_bytes()),
                    bundle.section_html_sha256
                );

                let actual_snippet = aperire_core::parser::txt::load_chapter_snippet(
                    &file_src,
                    &parsed.charset,
                    &actual_ch.title,
                    actual_ch.start_byte_offset,
                    actual_ch.byte_length,
                    32,
                )
                .unwrap();
                assert_eq!(
                    &actual_snippet, expected_snippet,
                    "snippet mismatch in {file_name} ch{}",
                    actual_ch.index
                );
            }
        }
        if snapshot.metadata.format == "epub" {
            let archive =
                aperire_core::parser::epub::archive::EpubArchive::open_file(&fixture_path)
                    .unwrap_or_else(|e| panic!("rust epub open failed for {file_name}: {e}"));
            let parsed =
                aperire_core::parser::epub::toc::parse_epub(&archive, &snapshot.metadata.title)
                    .unwrap_or_else(|e| panic!("rust epub parse failed for {file_name}: {e}"));
            assert_eq!(
                parsed.title, snapshot.metadata.title,
                "title mismatch in {file_name}"
            );
            assert_eq!(
                parsed.author, snapshot.metadata.author,
                "author mismatch in {file_name}"
            );
            assert_eq!(
                parsed.authors, snapshot.metadata.authors,
                "authors mismatch in {file_name}"
            );
            assert_eq!(
                parsed.description, snapshot.metadata.description,
                "description mismatch in {file_name}"
            );
            assert_eq!(
                parsed.series, snapshot.metadata.series,
                "series mismatch in {file_name}"
            );
            assert_eq!(
                parsed.series_position, snapshot.metadata.series_position,
                "series_position mismatch in {file_name}"
            );
            assert_eq!(
                parsed.word_count, snapshot.metadata.word_count,
                "word_count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.cover_path, snapshot.metadata.cover_path,
                "cover_path mismatch in {file_name}"
            );
            assert_eq!(
                parsed.publisher, snapshot.metadata.publisher,
                "publisher mismatch in {file_name}"
            );
            assert_eq!(
                parsed.publish_date, snapshot.metadata.publish_date,
                "publish_date mismatch in {file_name}"
            );
            assert_eq!(
                parsed.isbn, snapshot.metadata.isbn,
                "isbn mismatch in {file_name}"
            );
            assert_eq!(
                parsed.language, snapshot.metadata.language,
                "language mismatch in {file_name}"
            );
            assert_eq!(
                parsed.subjects, snapshot.metadata.subjects,
                "subjects mismatch in {file_name}"
            );
            assert_eq!(
                parsed.page_progression_direction, snapshot.metadata.page_progression_direction,
                "ppd mismatch in {file_name}"
            );
            assert_eq!(
                parsed.primary_writing_mode, snapshot.metadata.primary_writing_mode,
                "writing_mode mismatch in {file_name}"
            );
            assert_eq!(
                parsed.chapters.len(),
                snapshot.chapters.len(),
                "chapter count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.toc_tree, snapshot.toc_tree,
                "toc_tree mismatch in {file_name}"
            );

            if let Some(ref expected_cover_sha) = snapshot.cover_bytes_sha256 {
                let cp = parsed.cover_path.as_deref().expect("missing cover_path");
                let cover_bytes =
                    aperire_core::parser::archive::BookArchive::read_bytes(&archive, cp).unwrap();
                assert_eq!(
                    &sha256_hex(&cover_bytes),
                    expected_cover_sha,
                    "cover sha mismatch in {file_name}"
                );
            }

            let pipeline = aperire_core::parser::pipeline::ChapterPipeline::new();
            for ((actual_ch, expected_ch), expected_bundle) in parsed
                .chapters
                .iter()
                .zip(&snapshot.chapters)
                .zip(&snapshot.bundles)
            {
                assert_eq!(
                    actual_ch.index, expected_ch.index,
                    "index mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.title, expected_ch.title,
                    "title mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.resource_path, expected_ch.resource_path,
                    "resourcePath mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.char_count, expected_ch.char_count,
                    "charCount mismatch in {file_name}"
                );
                assert_eq!(
                    actual_ch.anchor_id, expected_ch.anchor_id,
                    "anchorId mismatch in {file_name}"
                );

                let actual_bundle = pipeline
                    .process_chapter_bundle(
                        &archive,
                        &actual_ch.primary_resource_path(),
                        &parsed.chapters,
                        Some(actual_ch),
                        "/books/golden-book/",
                    )
                    .unwrap_or_else(|e| {
                        panic!("bundle failed for {file_name} ch{}: {e}", actual_ch.index)
                    });
                assert_eq!(
                    actual_bundle.external_css_urls, expected_bundle.external_css_urls,
                    "css urls mismatch in {file_name} ch{}",
                    actual_ch.index
                );
                assert_eq!(
                    actual_bundle.inline_css, expected_bundle.inline_css,
                    "inline css mismatch in {file_name} ch{}",
                    actual_ch.index
                );
                assert_eq!(
                    actual_bundle.body_classes, expected_bundle.body_classes,
                    "body classes mismatch in {file_name} ch{}",
                    actual_ch.index
                );
                assert_eq!(
                    normalize_html_whitespace(&actual_bundle.section_html),
                    normalize_html_whitespace(&expected_bundle.section_html),
                    "normalized sectionHtml mismatch in {file_name} ch{}",
                    actual_ch.index
                );
            }
        }
        if snapshot.metadata.format == "fb2" {
            let archive = aperire_core::parser::fb2::Fb2Archive::open_file(&fixture_path)
                .unwrap_or_else(|e| panic!("rust fb2 open failed for {file_name}: {e}"));
            let parsed = archive.parse_book(&snapshot.metadata.title);
            assert_eq!(
                parsed.title, snapshot.metadata.title,
                "title mismatch in {file_name}"
            );
            assert_eq!(
                parsed.author, snapshot.metadata.author,
                "author mismatch in {file_name}"
            );
            assert_eq!(
                parsed.authors, snapshot.metadata.authors,
                "authors mismatch in {file_name}"
            );
            assert_eq!(
                parsed.description, snapshot.metadata.description,
                "description mismatch in {file_name}"
            );
            assert_eq!(
                parsed.series, snapshot.metadata.series,
                "series mismatch in {file_name}"
            );
            assert_eq!(
                parsed.series_position, snapshot.metadata.series_position,
                "series_position mismatch in {file_name}"
            );
            assert_eq!(
                parsed.word_count, snapshot.metadata.word_count,
                "word_count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.cover_path, snapshot.metadata.cover_path,
                "cover_path mismatch in {file_name}"
            );
            assert_eq!(
                parsed.publisher, snapshot.metadata.publisher,
                "publisher mismatch in {file_name}"
            );
            assert_eq!(
                parsed.publish_date, snapshot.metadata.publish_date,
                "publish_date mismatch in {file_name}"
            );
            assert_eq!(
                parsed.isbn, snapshot.metadata.isbn,
                "isbn mismatch in {file_name}"
            );
            assert_eq!(
                parsed.language, snapshot.metadata.language,
                "language mismatch in {file_name}"
            );
            assert_eq!(
                parsed.subjects, snapshot.metadata.subjects,
                "subjects mismatch in {file_name}"
            );
            assert_eq!(
                parsed.chapters.len(),
                snapshot.chapters.len(),
                "chapter count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.toc_tree, snapshot.toc_tree,
                "toc_tree mismatch in {file_name}"
            );

            if let Some(ref expected_cover_sha) = snapshot.cover_bytes_sha256 {
                let cover_bytes = archive.read_cover_bytes().expect("missing fb2 cover bytes");
                assert_eq!(
                    &sha256_hex(&cover_bytes),
                    expected_cover_sha,
                    "cover sha mismatch in {file_name}"
                );
            }

            let pipeline = aperire_core::parser::pipeline::ChapterPipeline::new();
            for ((actual_ch, expected_ch), expected_bundle) in parsed
                .chapters
                .iter()
                .zip(&snapshot.chapters)
                .zip(&snapshot.bundles)
            {
                assert_eq!(actual_ch.index, expected_ch.index);
                assert_eq!(actual_ch.title, expected_ch.title);
                assert_eq!(actual_ch.resource_path, expected_ch.resource_path);
                assert_eq!(actual_ch.char_count, expected_ch.char_count);

                let actual_bundle = pipeline
                    .process_chapter_bundle(
                        &archive,
                        &actual_ch.primary_resource_path(),
                        &parsed.chapters,
                        Some(actual_ch),
                        "/books/golden-book/",
                    )
                    .unwrap_or_else(|e| panic!("fb2 bundle failed ch{}: {e}", actual_ch.index));
                assert_eq!(
                    actual_bundle.external_css_urls,
                    expected_bundle.external_css_urls
                );
                assert_eq!(
                    normalize_html_whitespace(&actual_bundle.section_html),
                    normalize_html_whitespace(&expected_bundle.section_html),
                    "normalized fb2 sectionHtml mismatch ch{}",
                    actual_ch.index
                );
            }
        }

        if snapshot.metadata.format == "mobi" {
            let archive =
                aperire_core::parser::mobi::archive::MobiArchive::open_file(&fixture_path)
                    .unwrap_or_else(|e| panic!("rust mobi open failed for {file_name}: {e}"));
            let parsed = archive.parse_book(&snapshot.metadata.title, Some("mobi"));
            assert_eq!(
                parsed.title, snapshot.metadata.title,
                "title mismatch in {file_name}"
            );
            assert_eq!(
                parsed.author, snapshot.metadata.author,
                "author mismatch in {file_name}"
            );
            assert_eq!(
                parsed.authors, snapshot.metadata.authors,
                "authors mismatch in {file_name}"
            );
            assert_eq!(
                parsed.description, snapshot.metadata.description,
                "description mismatch in {file_name}"
            );
            assert_eq!(
                parsed.word_count, snapshot.metadata.word_count,
                "word_count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.cover_path, snapshot.metadata.cover_path,
                "cover_path mismatch in {file_name}"
            );
            assert_eq!(
                parsed.publisher, snapshot.metadata.publisher,
                "publisher mismatch in {file_name}"
            );
            assert_eq!(
                parsed.isbn, snapshot.metadata.isbn,
                "isbn mismatch in {file_name}"
            );
            assert_eq!(
                parsed.language, snapshot.metadata.language,
                "language mismatch in {file_name}"
            );
            assert_eq!(
                parsed.chapters.len(),
                snapshot.chapters.len(),
                "chapter count mismatch in {file_name}"
            );
            assert_eq!(
                parsed.toc_tree, snapshot.toc_tree,
                "toc_tree mismatch in {file_name}"
            );

            if let Some(ref expected_cover_sha) = snapshot.cover_bytes_sha256 {
                let cp = parsed
                    .cover_path
                    .as_deref()
                    .expect("missing mobi cover_path");
                let cover_bytes =
                    aperire_core::parser::archive::BookArchive::read_bytes(&archive, cp).unwrap();
                assert_eq!(
                    &sha256_hex(&cover_bytes),
                    expected_cover_sha,
                    "cover sha mismatch in {file_name}"
                );
            }

            let pipeline = aperire_core::parser::pipeline::ChapterPipeline::new();
            for ((actual_ch, expected_ch), expected_bundle) in parsed
                .chapters
                .iter()
                .zip(&snapshot.chapters)
                .zip(&snapshot.bundles)
            {
                assert_eq!(actual_ch.index, expected_ch.index);
                assert_eq!(actual_ch.title, expected_ch.title);
                assert_eq!(actual_ch.resource_path, expected_ch.resource_path);
                assert_eq!(actual_ch.char_count, expected_ch.char_count);

                let actual_bundle = pipeline
                    .process_chapter_bundle(
                        &archive,
                        &actual_ch.primary_resource_path(),
                        &parsed.chapters,
                        Some(actual_ch),
                        "/books/golden-book/",
                    )
                    .unwrap_or_else(|e| panic!("mobi bundle failed ch{}: {e}", actual_ch.index));
                assert_eq!(
                    normalize_html_whitespace(&actual_bundle.section_html),
                    normalize_html_whitespace(&expected_bundle.section_html),
                    "normalized mobi sectionHtml mismatch ch{}",
                    actual_ch.index
                );
            }
        }
        let _ = (&snapshot.toc_tree, &snapshot.cover_bytes_sha256);
    }

    let font_json = fs::read_to_string(golden_dir.join("font_variable_serif.json"))
        .expect("missing font_variable_serif.json");
    let font: GoldenFontSnapshot =
        serde_json::from_str(&font_json).expect("invalid font golden JSON");
    assert_eq!(font.schema_version, 1);
    assert_eq!(font.family_name.as_deref(), Some("AperireSerif"));
    assert_eq!(font.full_name.as_deref(), Some("AperireSerif Variable"));
    assert_eq!(font.classification, Some(FontClassification::Serif));
    assert!(font.is_variable);
    assert_eq!(
        (font.min_weight, font.max_weight, font.native_weight),
        (100, 900, 500)
    );

    let font_bytes = fs::read(root.join(&font.fixture)).expect("missing font fixture");
    assert_eq!(sha256_hex(&font_bytes), font.fixture_sha256);

    let parsed_font =
        aperire_core::parser::opentype::parse_opentype_file(&root.join(&font.fixture));
    assert_eq!(parsed_font.family_name, font.family_name);
    assert_eq!(parsed_font.full_name, font.full_name);
    assert_eq!(parsed_font.classification, font.classification);
    assert_eq!(parsed_font.is_variable, font.is_variable);
    assert_eq!(parsed_font.min_weight, font.min_weight);
    assert_eq!(parsed_font.max_weight, font.max_weight);
    assert_eq!(parsed_font.native_weight, font.native_weight);
}
