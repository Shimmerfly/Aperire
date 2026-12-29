use crate::model::AperireError;
use crate::parser::zip_reader::ZipArchive;
use crate::parser::{FileSource, MemorySource, RandomAccessSource};
use crc32fast::Hasher as Crc32Hasher;
use flate2::Compression;
use flate2::write::DeflateEncoder;
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{BufWriter, Write};
use std::path::Path;
use std::sync::Arc;

pub const MANIFEST_ENTRY: &str = "manifest.json";
pub const SNAPSHOT_ENTRY: &str = "snapshot.json";
pub const COVERS_PREFIX: &str = "covers/";

const MAX_JSON_ENTRY_BYTES: usize = 32 * 1024 * 1024;
const MAX_COVER_ENTRY_BYTES: usize = 8 * 1024 * 1024;
const MAX_ARCHIVE_ENTRIES: usize = 10_000;
const MAX_TOTAL_EXTRACTED_BYTES: u64 = 512 * 1024 * 1024;

#[derive(Debug, Clone)]
pub struct ArchiveCoverEntry {
    pub cover_hash: String,
    pub bytes: Vec<u8>,
}

#[derive(Debug, Clone)]
pub struct ArchiveCoverFileRef {
    pub cover_hash: String,
    pub file_path: String,
}

#[derive(Debug, Clone)]
pub struct ReadAperireArchive {
    pub manifest_json: Option<String>,
    pub snapshot_json: String,
    pub extracted_cover_hashes: Vec<String>,
}

fn is_valid_cover_hash(hash: &str) -> bool {
    let len = hash.len();
    (8..=64).contains(&len) && hash.bytes().all(|b| b.is_ascii_hexdigit())
}

fn is_valid_cover_filename(file_name: &str) -> Option<&str> {
    let hash = file_name.strip_suffix(".webp")?;
    is_valid_cover_hash(hash).then_some(hash)
}

/// Streams a standard `.aperire` ZIP container directly to `output_path` without holding the entire
/// archive in memory. Covers are read one-by-one from disk (`cover_files`) or inline buffers.
pub fn write_aperire_archive_file(
    output_path: &Path,
    manifest_json: &str,
    snapshot_json: &str,
    cover_files: &[ArchiveCoverFileRef],
    inline_covers: &[ArchiveCoverEntry],
) -> Result<(), AperireError> {
    if let Some(parent) = output_path.parent() {
        fs::create_dir_all(parent).map_err(|e| AperireError::Io(e.to_string()))?;
    }
    let file = File::create(output_path).map_err(|e| AperireError::Io(e.to_string()))?;
    let mut writer = BufWriter::with_capacity(64 * 1024, file);
    let mut written: u64 = 0;
    let mut central_dir: Vec<u8> = Vec::new();
    let mut entry_count: u16 = 0;

    write_zip_entry_to(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        MANIFEST_ENTRY,
        manifest_json.as_bytes(),
        true,
    )?;
    write_zip_entry_to(
        &mut writer,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        SNAPSHOT_ENTRY,
        snapshot_json.as_bytes(),
        true,
    )?;

    let mut written_hashes: HashSet<&str> =
        HashSet::with_capacity(cover_files.len() + inline_covers.len());
    for cover in cover_files {
        if !is_valid_cover_hash(&cover.cover_hash)
            || !written_hashes.insert(cover.cover_hash.as_str())
        {
            continue;
        }
        let Ok(bytes) = fs::read(&cover.file_path) else {
            continue;
        };
        if bytes.is_empty() || bytes.len() > MAX_COVER_ENTRY_BYTES {
            continue;
        }
        let name = format!("{COVERS_PREFIX}{}.webp", cover.cover_hash);
        write_zip_entry_to(
            &mut writer,
            &mut written,
            &mut central_dir,
            &mut entry_count,
            &name,
            &bytes,
            false,
        )?;
    }

    for cover in inline_covers {
        if !is_valid_cover_hash(&cover.cover_hash)
            || cover.bytes.is_empty()
            || cover.bytes.len() > MAX_COVER_ENTRY_BYTES
            || !written_hashes.insert(cover.cover_hash.as_str())
        {
            continue;
        }
        let name = format!("{COVERS_PREFIX}{}.webp", cover.cover_hash);
        write_zip_entry_to(
            &mut writer,
            &mut written,
            &mut central_dir,
            &mut entry_count,
            &name,
            &cover.bytes,
            false,
        )?;
    }

    finish_zip_stream(&mut writer, written, &central_dir, entry_count)?;
    writer.flush().map_err(|e| AperireError::Io(e.to_string()))
}

/// Writes a standard `.aperire` ZIP container (`manifest.json` + `snapshot.json` DEFLATED,
/// `covers/{hash}.webp` STORED without re-compression).
pub fn write_aperire_archive_bytes(
    manifest_json: &str,
    snapshot_json: &str,
    covers: &[ArchiveCoverEntry],
) -> Result<Vec<u8>, AperireError> {
    let estimated = manifest_json.len()
        + snapshot_json.len() / 2
        + covers.iter().map(|c| c.bytes.len() + 128).sum::<usize>()
        + 1024;
    let mut out = Vec::with_capacity(estimated);
    let mut written: u64 = 0;
    let mut central_dir: Vec<u8> = Vec::new();
    let mut entry_count: u16 = 0;

    write_zip_entry_to(
        &mut out,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        MANIFEST_ENTRY,
        manifest_json.as_bytes(),
        true,
    )?;
    write_zip_entry_to(
        &mut out,
        &mut written,
        &mut central_dir,
        &mut entry_count,
        SNAPSHOT_ENTRY,
        snapshot_json.as_bytes(),
        true,
    )?;

    for cover in covers {
        if !is_valid_cover_hash(&cover.cover_hash)
            || cover.bytes.is_empty()
            || cover.bytes.len() > MAX_COVER_ENTRY_BYTES
        {
            continue;
        }
        let name = format!("{COVERS_PREFIX}{}.webp", cover.cover_hash);
        write_zip_entry_to(
            &mut out,
            &mut written,
            &mut central_dir,
            &mut entry_count,
            &name,
            &cover.bytes,
            false,
        )?;
    }

    finish_zip_stream(&mut out, written, &central_dir, entry_count)?;
    Ok(out)
}

fn finish_zip_stream<W: Write>(
    out: &mut W,
    cd_offset: u64,
    central_dir: &[u8],
    entry_count: u16,
) -> Result<(), AperireError> {
    let cd_offset_u32 = u32::try_from(cd_offset).map_err(|_| {
        AperireError::CorruptedContent("Archive exceeds 4GB standard ZIP limit".to_owned())
    })?;
    let cd_size_u32 = u32::try_from(central_dir.len()).map_err(|_| {
        AperireError::CorruptedContent("Archive central directory exceeds 4GB".to_owned())
    })?;
    let mut eocd = [0u8; 22];
    eocd[0..4].copy_from_slice(&0x0605_4b50u32.to_le_bytes());
    eocd[8..10].copy_from_slice(&entry_count.to_le_bytes());
    eocd[10..12].copy_from_slice(&entry_count.to_le_bytes());
    eocd[12..16].copy_from_slice(&cd_size_u32.to_le_bytes());
    eocd[16..20].copy_from_slice(&cd_offset_u32.to_le_bytes());

    out.write_all(central_dir)
        .and_then(|()| out.write_all(&eocd))
        .map_err(|e| AperireError::Io(e.to_string()))
}

fn write_zip_entry_to<W: Write>(
    out: &mut W,
    written: &mut u64,
    central_dir: &mut Vec<u8>,
    entry_count: &mut u16,
    name: &str,
    raw: &[u8],
    deflate: bool,
) -> Result<(), AperireError> {
    let mut hasher = Crc32Hasher::new();
    hasher.update(raw);
    let crc = hasher.finalize();

    let (method, compressed_owned): (u16, Option<Vec<u8>>) = if deflate {
        let mut enc = DeflateEncoder::new(Vec::with_capacity(raw.len() / 2), Compression::fast());
        enc.write_all(raw)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        let data = enc.finish().map_err(|e| AperireError::Io(e.to_string()))?;
        (8u16, Some(data))
    } else {
        (0u16, None)
    };
    let payload: &[u8] = compressed_owned.as_deref().unwrap_or(raw);

    let local_offset = u32::try_from(*written).map_err(|_| {
        AperireError::CorruptedContent("Archive exceeds 4GB standard ZIP limit".to_owned())
    })?;
    let name_bytes = name.as_bytes();
    let name_len = u16::try_from(name_bytes.len()).map_err(|_| {
        AperireError::CorruptedContent("ZIP entry name exceeds 64KB limit".to_owned())
    })?;
    let comp_len = u32::try_from(payload.len()).map_err(|_| {
        AperireError::CorruptedContent("ZIP compressed entry exceeds 4GB limit".to_owned())
    })?;
    let raw_len = u32::try_from(raw.len()).map_err(|_| {
        AperireError::CorruptedContent("ZIP uncompressed entry exceeds 4GB limit".to_owned())
    })?;
    let next_entry_count = entry_count.checked_add(1).ok_or_else(|| {
        AperireError::CorruptedContent("Archive exceeds 65535 standard ZIP entry limit".to_owned())
    })?;
    let flags: u16 = 0x0800; // UTF-8 filename

    let mut lfh = [0u8; 30];
    lfh[0..4].copy_from_slice(&0x0403_4b50u32.to_le_bytes());
    lfh[4..6].copy_from_slice(&20u16.to_le_bytes());
    lfh[6..8].copy_from_slice(&flags.to_le_bytes());
    lfh[8..10].copy_from_slice(&method.to_le_bytes());
    lfh[14..18].copy_from_slice(&crc.to_le_bytes());
    lfh[18..22].copy_from_slice(&comp_len.to_le_bytes());
    lfh[22..26].copy_from_slice(&raw_len.to_le_bytes());
    lfh[26..28].copy_from_slice(&name_len.to_le_bytes());

    out.write_all(&lfh)
        .and_then(|()| out.write_all(name_bytes))
        .and_then(|()| out.write_all(payload))
        .map_err(|e| AperireError::Io(e.to_string()))?;
    *written = written.saturating_add(30 + name_bytes.len() as u64 + payload.len() as u64);

    // Central Directory Entry
    central_dir.extend_from_slice(&0x0201_4b50u32.to_le_bytes());
    central_dir.extend_from_slice(&20u16.to_le_bytes());
    central_dir.extend_from_slice(&20u16.to_le_bytes());
    central_dir.extend_from_slice(&flags.to_le_bytes());
    central_dir.extend_from_slice(&method.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&crc.to_le_bytes());
    central_dir.extend_from_slice(&comp_len.to_le_bytes());
    central_dir.extend_from_slice(&raw_len.to_le_bytes());
    central_dir.extend_from_slice(&name_len.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u16.to_le_bytes());
    central_dir.extend_from_slice(&0u32.to_le_bytes());
    central_dir.extend_from_slice(&local_offset.to_le_bytes());
    central_dir.extend_from_slice(name_bytes);

    *entry_count = next_entry_count;
    Ok(())
}

pub fn read_aperire_manifest_source(
    source: Arc<dyn RandomAccessSource>,
) -> Result<Option<String>, AperireError> {
    let zip = ZipArchive::open(source)?;
    if zip.entries().len() > MAX_ARCHIVE_ENTRIES {
        return Err(AperireError::CorruptedContent(
            "Invalid .aperire archive: exceeds maximum entry count".to_owned(),
        ));
    }
    let Some(entry) = zip
        .entries()
        .iter()
        .find(|e| !e.name.ends_with('/') && e.name == MANIFEST_ENTRY)
    else {
        return Ok(None);
    };
    if entry.uncompressed_size as usize > MAX_JSON_ENTRY_BYTES {
        return Err(AperireError::CorruptedContent(format!(
            "Archive entry exceeds maximum allowed size ({MAX_JSON_ENTRY_BYTES} bytes)"
        )));
    }
    let bytes = zip.read_entry_bytes(entry, MAX_JSON_ENTRY_BYTES as u64)?;
    if bytes.len() > MAX_JSON_ENTRY_BYTES {
        return Err(AperireError::CorruptedContent(format!(
            "Archive entry exceeds maximum allowed size ({MAX_JSON_ENTRY_BYTES} bytes)"
        )));
    }
    let text = String::from_utf8(bytes).map_err(|e| {
        AperireError::CorruptedContent(format!("Invalid UTF-8 in manifest.json: {e}"))
    })?;
    Ok(Some(text))
}

pub fn read_aperire_manifest_bytes(archive_bytes: Vec<u8>) -> Result<Option<String>, AperireError> {
    read_aperire_manifest_source(Arc::new(MemorySource::new(archive_bytes)))
}

pub fn read_aperire_manifest_file(path: &Path) -> Result<Option<String>, AperireError> {
    let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
    read_aperire_manifest_source(Arc::new(FileSource::from_file(file)?))
}

#[cfg(unix)]
pub fn read_aperire_manifest_fd(fd: i32) -> Result<Option<String>, AperireError> {
    read_aperire_manifest_source(Arc::new(FileSource::from_raw_fd(fd)?))
}

pub fn read_aperire_archive_source(
    source: Arc<dyn RandomAccessSource>,
    extract_covers: bool,
    covers_dir: &Path,
) -> Result<ReadAperireArchive, AperireError> {
    let zip = ZipArchive::open(source)?;
    if zip.entries().len() > MAX_ARCHIVE_ENTRIES {
        return Err(AperireError::CorruptedContent(
            "Invalid .aperire archive: exceeds maximum entry count".to_owned(),
        ));
    }

    let mut manifest_json: Option<String> = None;
    let mut snapshot_json: Option<String> = None;
    let mut extracted_hashes: Vec<String> = Vec::new();
    let mut seen_hashes: HashSet<String> = HashSet::new();
    let mut total_extracted: u64 = 0;

    for entry in zip.entries() {
        if entry.name.ends_with('/') {
            continue;
        }
        if entry.name == MANIFEST_ENTRY {
            if entry.uncompressed_size as usize > MAX_JSON_ENTRY_BYTES {
                return Err(AperireError::CorruptedContent(
                    "manifest.json exceeds size limit".to_owned(),
                ));
            }
            let bytes = zip.read_entry_bytes(entry, MAX_JSON_ENTRY_BYTES as u64)?;
            total_extracted = total_extracted.saturating_add(bytes.len() as u64);
            if bytes.len() > MAX_JSON_ENTRY_BYTES || total_extracted > MAX_TOTAL_EXTRACTED_BYTES {
                return Err(AperireError::CorruptedContent(
                    "Invalid .aperire archive: exceeds extracted size limit".to_owned(),
                ));
            }
            manifest_json = String::from_utf8(bytes).ok();
        } else if entry.name == SNAPSHOT_ENTRY {
            if entry.uncompressed_size as usize > MAX_JSON_ENTRY_BYTES {
                return Err(AperireError::CorruptedContent(
                    "snapshot.json exceeds size limit".to_owned(),
                ));
            }
            let bytes = zip.read_entry_bytes(entry, MAX_JSON_ENTRY_BYTES as u64)?;
            total_extracted = total_extracted.saturating_add(bytes.len() as u64);
            if bytes.len() > MAX_JSON_ENTRY_BYTES || total_extracted > MAX_TOTAL_EXTRACTED_BYTES {
                return Err(AperireError::CorruptedContent(
                    "Invalid .aperire archive: exceeds extracted size limit".to_owned(),
                ));
            }
            snapshot_json = Some(String::from_utf8(bytes).map_err(|e| {
                AperireError::CorruptedContent(format!("Invalid UTF-8 in snapshot.json: {e}"))
            })?);
        } else if extract_covers && let Some(file_name) = entry.name.strip_prefix(COVERS_PREFIX) {
            let Some(hash) = is_valid_cover_filename(file_name) else {
                continue;
            };
            let target_path = covers_dir.join(file_name);
            if target_path.is_file() && fs::metadata(&target_path).is_ok_and(|m| m.len() > 0) {
                if seen_hashes.insert(hash.to_owned()) {
                    extracted_hashes.push(hash.to_owned());
                }
                continue;
            }
            if entry.uncompressed_size as usize > MAX_COVER_ENTRY_BYTES {
                return Err(AperireError::CorruptedContent(
                    "Cover entry exceeds size limit".to_owned(),
                ));
            }
            let bytes = zip.read_entry_bytes(entry, MAX_COVER_ENTRY_BYTES as u64)?;
            if bytes.is_empty() {
                continue;
            }
            if bytes.len() > MAX_COVER_ENTRY_BYTES {
                return Err(AperireError::CorruptedContent(
                    "Cover entry exceeds size limit".to_owned(),
                ));
            }
            total_extracted = total_extracted.saturating_add(bytes.len() as u64);
            if total_extracted > MAX_TOTAL_EXTRACTED_BYTES {
                return Err(AperireError::CorruptedContent(
                    "Invalid .aperire archive: exceeds total extracted size limit".to_owned(),
                ));
            }
            fs::create_dir_all(covers_dir).map_err(|e| AperireError::Io(e.to_string()))?;
            let tmp_path = covers_dir.join(format!("restore_cover_{hash}.tmp"));
            fs::write(&tmp_path, &bytes).map_err(|e| AperireError::Io(e.to_string()))?;
            if let Err(e) = fs::rename(&tmp_path, &target_path) {
                let _ = fs::remove_file(&tmp_path);
                return Err(AperireError::Io(e.to_string()));
            }
            if seen_hashes.insert(hash.to_owned()) {
                extracted_hashes.push(hash.to_owned());
            }
        }
    }

    let snapshot_json = snapshot_json.ok_or_else(|| {
        AperireError::CorruptedContent(format!(
            "Invalid .aperire archive: missing {SNAPSHOT_ENTRY}"
        ))
    })?;

    Ok(ReadAperireArchive {
        manifest_json,
        snapshot_json,
        extracted_cover_hashes: extracted_hashes,
    })
}

pub fn read_aperire_archive_bytes(
    archive_bytes: Vec<u8>,
    extract_covers: bool,
    covers_dir: &Path,
) -> Result<ReadAperireArchive, AperireError> {
    read_aperire_archive_source(
        Arc::new(MemorySource::new(archive_bytes)),
        extract_covers,
        covers_dir,
    )
}

pub fn read_aperire_archive_file(
    path: &Path,
    extract_covers: bool,
    covers_dir: &Path,
) -> Result<ReadAperireArchive, AperireError> {
    let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
    read_aperire_archive_source(
        Arc::new(FileSource::from_file(file)?),
        extract_covers,
        covers_dir,
    )
}

#[cfg(unix)]
pub fn read_aperire_archive_fd(
    fd: i32,
    extract_covers: bool,
    covers_dir: &Path,
) -> Result<ReadAperireArchive, AperireError> {
    read_aperire_archive_source(
        Arc::new(FileSource::from_raw_fd(fd)?),
        extract_covers,
        covers_dir,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn aperire_archive_roundtrips_manifest_snapshot_and_covers() {
        let dir = std::env::temp_dir().join("aperire_sync_archive_test");
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();

        let cover_bytes = vec![0x52, 0x49, 0x46, 0x46, 1, 2, 3, 4];
        let bytes = write_aperire_archive_bytes(
            r#"{"schemaVersion":2,"bookCount":1}"#,
            r#"{"books":[{"title":"Dune"}]}"#,
            &[
                ArchiveCoverEntry {
                    cover_hash: "abcdef0123456789".to_owned(),
                    bytes: cover_bytes.clone(),
                },
                ArchiveCoverEntry {
                    cover_hash: "../evil".to_owned(),
                    bytes: vec![9, 9],
                },
            ],
        )
        .unwrap();

        let manifest = read_aperire_manifest_bytes(bytes.clone()).unwrap().unwrap();
        assert!(manifest.contains("schemaVersion"));

        let read = read_aperire_archive_bytes(bytes, true, &dir).unwrap();
        assert_eq!(read.snapshot_json, r#"{"books":[{"title":"Dune"}]}"#);
        assert_eq!(read.extracted_cover_hashes, vec!["abcdef0123456789"]);
        assert_eq!(
            fs::read(dir.join("abcdef0123456789.webp")).unwrap(),
            cover_bytes
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn aperire_archive_file_streaming_roundtrips_without_memory_archive() {
        let dir = std::env::temp_dir().join("aperire_sync_archive_file_test");
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();

        let cover_src = dir.join("src_cover.webp");
        let cover_bytes = vec![0x52, 0x49, 0x46, 0x46, 9, 8, 7, 6];
        fs::write(&cover_src, &cover_bytes).unwrap();

        let out_archive = dir.join("backup.aperire");
        write_aperire_archive_file(
            &out_archive,
            r#"{"formatVersion":2,"bookCount":2}"#,
            r#"{"books":[{"title":"Foundation"}]}"#,
            &[ArchiveCoverFileRef {
                cover_hash: "1122334455667788".to_owned(),
                file_path: cover_src.to_string_lossy().into_owned(),
            }],
            &[],
        )
        .unwrap();

        let manifest = read_aperire_manifest_file(&out_archive).unwrap().unwrap();
        assert!(manifest.contains("formatVersion"));

        let restore_dir = dir.join("restored_covers");
        let read = read_aperire_archive_file(&out_archive, true, &restore_dir).unwrap();
        assert_eq!(read.snapshot_json, r#"{"books":[{"title":"Foundation"}]}"#);
        assert_eq!(read.extracted_cover_hashes, vec!["1122334455667788"]);
        assert_eq!(
            fs::read(restore_dir.join("1122334455667788.webp")).unwrap(),
            cover_bytes
        );

        let _ = fs::remove_dir_all(&dir);
    }
}
