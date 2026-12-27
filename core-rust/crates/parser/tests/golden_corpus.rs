use aperire_domain::{FontClassification, TocNode};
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
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenChapter {
    index: i32,
    title: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct GoldenChapterBundle {
    chapter_index: i32,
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

        assert_eq!(snapshot.schema_version, 1, "unexpected schemaVersion in {file_name}");
        assert!(!snapshot.metadata.title.is_empty(), "empty title in {file_name}");
        assert!(!snapshot.metadata.format.is_empty(), "empty format in {file_name}");
        assert!(!snapshot.metadata.charset.is_empty(), "empty charset in {file_name}");
        assert!(!snapshot.chapters.is_empty(), "no chapters in {file_name}");
        assert_eq!(snapshot.chapters.len(), snapshot.bundles.len(), "chapter/bundle count mismatch in {file_name}");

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
            assert_eq!(sha256_hex(bundle.section_html.as_bytes()), bundle.section_html_sha256);
            assert_eq!(
                sha256_hex(normalize_html_whitespace(&bundle.section_html).as_bytes()),
                bundle.normalized_html_sha256
            );
        }

        if snapshot.metadata.format == "txt" {
            assert_eq!(snapshot.snippets.len(), snapshot.chapters.len());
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
    assert_eq!((font.min_weight, font.max_weight, font.native_weight), (100, 900, 500));

    let font_bytes = fs::read(root.join(&font.fixture)).expect("missing font fixture");
    assert_eq!(sha256_hex(&font_bytes), font.fixture_sha256);
}
