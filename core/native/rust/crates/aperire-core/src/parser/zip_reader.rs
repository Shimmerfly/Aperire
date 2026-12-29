use crate::model::AperireError;
use crate::parser::{AssetStream, RandomAccessSource};
use flate2::Compression;
use flate2::read::DeflateDecoder;
use flate2::write::DeflateEncoder;
use std::io::{Read, Write};
use std::sync::Arc;

const SIG_LOCAL_FILE_HEADER: u32 = 0x0403_4B50;
const SIG_CENTRAL_DIR_HEADER: u32 = 0x0201_4B50;
const SIG_EOCD: u32 = 0x0605_4B50;
const SIG_ZIP64_EOCD_LOCATOR: u32 = 0x0706_4B50;
const SIG_ZIP64_EOCD: u32 = 0x0606_4B50;

pub const METHOD_STORE: u16 = 0;
pub const METHOD_DEFLATE: u16 = 8;

const MAX_ARCHIVE_ENTRIES: usize = 20_000;
const MAX_EOCD_SCAN: usize = 65_535 + 22;

#[derive(Debug, Clone)]
pub struct ZipEntryMeta {
    pub raw_name: Vec<u8>,
    pub name: String,
    pub uses_utf8: bool,
    pub compression_method: u16,
    pub compressed_size: u64,
    pub uncompressed_size: u64,
    pub crc32: u32,
    pub local_header_offset: u64,
    pub is_directory: bool,
}

/// Lock-free concurrent Central-Directory-first ZIP reader over `RandomAccessSource` (`pread`).
///
/// Mirrors `CommonsZipFile.setIgnoreLocalFileHeader(true)`: relies strictly on Central Directory
/// sizes, offsets, and compression methods, tolerating malformed/mismatched local headers.
pub struct ZipArchive {
    source: Arc<dyn RandomAccessSource>,
    entries: Vec<ZipEntryMeta>,
}

impl ZipArchive {
    pub fn open(source: Arc<dyn RandomAccessSource>) -> Result<Self, AperireError> {
        let file_len = source.len();
        if file_len < 22 {
            return Err(AperireError::CorruptedContent(
                "file too small to be a valid ZIP archive".to_owned(),
            ));
        }
        let scan_len = (file_len as usize).min(MAX_EOCD_SCAN);
        let scan_start = file_len - scan_len as u64;
        let tail = source.read_range(scan_start, scan_len)?;

        let eocd_rel = find_eocd(&tail).ok_or_else(|| {
            AperireError::CorruptedContent(
                "ZIP end-of-central-directory record not found".to_owned(),
            )
        })?;
        let eocd_abs = scan_start + eocd_rel as u64;

        let mut total_entries = u64::from(read_u16_le(&tail, eocd_rel + 10));
        let mut cd_size = u64::from(read_u32_le(&tail, eocd_rel + 12));
        let mut cd_offset = u64::from(read_u32_le(&tail, eocd_rel + 16));

        // Zip64 EOCD Locator sits 20 bytes before standard EOCD when fields overflow.
        if (total_entries == 0xFFFF || cd_size == 0xFFFF_FFFF || cd_offset == 0xFFFF_FFFF)
            && eocd_abs >= 20
        {
            let loc = source.read_range(eocd_abs - 20, 20)?;
            if loc.len() == 20 && read_u32_le(&loc, 0) == SIG_ZIP64_EOCD_LOCATOR {
                let z64_off = read_u64_le(&loc, 8);
                let z64 = source.read_range(z64_off, 56)?;
                if z64.len() >= 56 && read_u32_le(&z64, 0) == SIG_ZIP64_EOCD {
                    total_entries = read_u64_le(&z64, 32);
                    cd_size = read_u64_le(&z64, 40);
                    cd_offset = read_u64_le(&z64, 48);
                }
            }
        }

        if total_entries as usize > MAX_ARCHIVE_ENTRIES {
            return Err(AperireError::CorruptedContent(format!(
                "ZIP archive exceeds maximum entry count ({MAX_ARCHIVE_ENTRIES})"
            )));
        }
        if cd_offset >= file_len || cd_size > file_len.saturating_sub(cd_offset) {
            return Err(AperireError::CorruptedContent(
                "ZIP central directory out of bounds".to_owned(),
            ));
        }

        let cd_bytes = source.read_range(cd_offset, cd_size as usize)?;
        let mut entries = Vec::with_capacity((total_entries as usize).min(1024));
        let mut pos = 0usize;
        while pos + 46 <= cd_bytes.len() && entries.len() < MAX_ARCHIVE_ENTRIES {
            if read_u32_le(&cd_bytes, pos) != SIG_CENTRAL_DIR_HEADER {
                break;
            }
            let flags = read_u16_le(&cd_bytes, pos + 8);
            let method = read_u16_le(&cd_bytes, pos + 10);
            let crc32 = read_u32_le(&cd_bytes, pos + 16);
            let mut comp_size = u64::from(read_u32_le(&cd_bytes, pos + 20));
            let mut uncomp_size = u64::from(read_u32_le(&cd_bytes, pos + 24));
            let name_len = usize::from(read_u16_le(&cd_bytes, pos + 28));
            let extra_len = usize::from(read_u16_le(&cd_bytes, pos + 30));
            let comment_len = usize::from(read_u16_le(&cd_bytes, pos + 32));
            let mut local_off = u64::from(read_u32_le(&cd_bytes, pos + 42));

            let name_start = pos + 46;
            let name_end = name_start + name_len;
            let extra_end = name_end + extra_len;
            let next_pos = extra_end + comment_len;
            if next_pos > cd_bytes.len() {
                break;
            }

            if uncomp_size == 0xFFFF_FFFF || comp_size == 0xFFFF_FFFF || local_off == 0xFFFF_FFFF {
                parse_zip64_extra(
                    &cd_bytes[name_end..extra_end],
                    &mut uncomp_size,
                    &mut comp_size,
                    &mut local_off,
                );
            }

            let raw_name = cd_bytes[name_start..name_end].to_vec();
            let uses_utf8 = (flags & 0x0800) != 0;
            let name = String::from_utf8_lossy(&raw_name).into_owned();
            let is_directory = name.ends_with('/') || name.ends_with('\\');

            entries.push(ZipEntryMeta {
                raw_name,
                name,
                uses_utf8,
                compression_method: method,
                compressed_size: comp_size,
                uncompressed_size: uncomp_size,
                crc32,
                local_header_offset: local_off,
                is_directory,
            });
            pos = next_pos;
        }

        Ok(Self { source, entries })
    }

    pub fn entries(&self) -> &[ZipEntryMeta] {
        &self.entries
    }

    pub fn entry_names(&self) -> Vec<String> {
        self.entries
            .iter()
            .filter(|e| !e.is_directory)
            .map(|e| e.name.replace('\\', "/"))
            .collect()
    }

    pub fn find_entry(&self, name: &str) -> Option<&ZipEntryMeta> {
        self.entries.iter().find(|e| e.name == name).or_else(|| {
            self.entries
                .iter()
                .find(|e| e.name.eq_ignore_ascii_case(name))
        })
    }

    pub fn locate_epub_opf_entry_name(&self) -> Option<String> {
        if let Some(container) = self.find_entry("META-INF/container.xml")
            && let Ok(bytes) = self.read_entry_bytes(container, 2 * 1024 * 1024)
        {
            let xml = String::from_utf8_lossy(&bytes);
            let root = crate::parser::xml_tree::parse_xml(&xml);
            {
                let mut rootfiles: Vec<&crate::parser::xml_tree::XmlNode> = Vec::new();
                root.find_all_local("rootfile", &mut rootfiles);
                rootfiles.sort_by_key(|rf| {
                    let mt = rf.attr("media-type").unwrap_or("");
                    if mt.eq_ignore_ascii_case("application/oebps-package+xml") {
                        0
                    } else {
                        1
                    }
                });
                for rf in rootfiles {
                    if let Some(raw_path) = rf
                        .attr("full-path")
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                    {
                        let decoded = crate::parser::path_math::safe_decode_url(
                            raw_path.replace('\\', "/").trim_start_matches('/'),
                        );
                        let norm = crate::parser::path_math::normalize_path(&decoded);
                        if let Some(found) = self.find_entry(&norm) {
                            return Some(found.name.clone());
                        }
                    }
                }
            }
        }
        self.entries
            .iter()
            .find(|e| !e.is_directory && e.name.to_ascii_lowercase().ends_with(".opf"))
            .map(|e| e.name.clone())
    }

    pub fn locate_primary_fb2_entry_name(&self) -> Option<String> {
        let mut best_by_ext: Option<&ZipEntryMeta> = None;
        let mut largest_fallback: Option<&ZipEntryMeta> = None;
        for entry in &self.entries {
            if entry.is_directory {
                continue;
            }
            if entry.name.to_ascii_lowercase().ends_with(".fb2")
                && best_by_ext.is_none_or(|b| entry.uncompressed_size > b.uncompressed_size)
            {
                best_by_ext = Some(entry);
            }
            if largest_fallback.is_none_or(|b| entry.uncompressed_size > b.uncompressed_size) {
                largest_fallback = Some(entry);
            }
        }
        best_by_ext.or(largest_fallback).map(|e| e.name.clone())
    }

    pub fn read_raw_compressed(&self, entry: &ZipEntryMeta) -> Result<Vec<u8>, AperireError> {
        let data_offset = self.resolve_entry_data_offset(entry)?;
        self.source
            .read_range(data_offset, entry.compressed_size as usize)
    }

    pub fn open_entry_stream(
        &self,
        entry: &ZipEntryMeta,
        max_bytes: u64,
    ) -> Result<AssetStream, AperireError> {
        if entry.uncompressed_size > max_bytes {
            return Err(AperireError::CorruptedContent(format!(
                "ZIP entry '{}' exceeds size limit ({} > {max_bytes})",
                entry.name, entry.uncompressed_size
            )));
        }
        let data_offset = self.resolve_entry_data_offset(entry)?;
        match entry.compression_method {
            METHOD_STORE => {
                if entry.compressed_size > max_bytes {
                    return Err(AperireError::CorruptedContent(format!(
                        "ZIP entry '{}' exceeds size limit",
                        entry.name
                    )));
                }
                Ok(AssetStream::from_slice(
                    Arc::clone(&self.source),
                    data_offset,
                    entry.compressed_size,
                ))
            }
            METHOD_DEFLATE => Ok(AssetStream::from_deflate(
                Arc::clone(&self.source),
                data_offset,
                entry.compressed_size,
                entry.uncompressed_size,
                max_bytes,
            )),
            other => Err(AperireError::UnsupportedFormat(format!(
                "unsupported ZIP compression method {other} for '{}'",
                entry.name
            ))),
        }
    }

    pub fn read_entry_bytes(
        &self,
        entry: &ZipEntryMeta,
        max_bytes: u64,
    ) -> Result<Vec<u8>, AperireError> {
        if entry.uncompressed_size > max_bytes {
            return Err(AperireError::CorruptedContent(format!(
                "ZIP entry '{}' exceeds size limit ({} > {max_bytes})",
                entry.name, entry.uncompressed_size
            )));
        }
        let data_offset = self.resolve_entry_data_offset(entry)?;
        let compressed = self
            .source
            .read_range(data_offset, entry.compressed_size as usize)?;
        match entry.compression_method {
            METHOD_STORE => {
                if compressed.len() as u64 > max_bytes {
                    return Err(AperireError::CorruptedContent(format!(
                        "ZIP entry '{}' exceeds size limit",
                        entry.name
                    )));
                }
                Ok(compressed)
            }
            METHOD_DEFLATE => {
                let cap = (entry.uncompressed_size as usize)
                    .min(max_bytes as usize)
                    .min(64 * 1024 * 1024);
                let reader = flate2::bufread::DeflateDecoder::new(compressed.as_slice());
                let mut limited = reader.take(max_bytes.saturating_add(1));
                let mut out = Vec::with_capacity(cap);
                limited.read_to_end(&mut out).map_err(|e| {
                    AperireError::CorruptedContent(format!(
                        "deflate error in '{}': {e}",
                        entry.name
                    ))
                })?;
                if out.len() as u64 > max_bytes {
                    return Err(AperireError::CorruptedContent(format!(
                        "ZIP entry '{}' decompressed output exceeds limit ({max_bytes})",
                        entry.name
                    )));
                }
                Ok(out)
            }
            other => Err(AperireError::UnsupportedFormat(format!(
                "unsupported ZIP compression method {other} for '{}'",
                entry.name
            ))),
        }
    }

    pub fn read_entry_prefix(
        &self,
        entry: &ZipEntryMeta,
        max_bytes: usize,
    ) -> Result<Vec<u8>, AperireError> {
        if max_bytes == 0 {
            return Ok(Vec::new());
        }
        let data_offset = self.resolve_entry_data_offset(entry)?;
        match entry.compression_method {
            METHOD_STORE => {
                let to_read = (entry.compressed_size as usize).min(max_bytes);
                self.source.read_range(data_offset, to_read)
            }
            METHOD_DEFLATE => {
                let comp_cap = (entry.compressed_size as usize)
                    .min(max_bytes.saturating_mul(2).max(64 * 1024));
                let compressed = self.source.read_range(data_offset, comp_cap)?;
                let mut decoder = DeflateDecoder::new(compressed.as_slice());
                let mut out = vec![0u8; max_bytes];
                let mut filled = 0;
                while filled < max_bytes {
                    match decoder.read(&mut out[filled..]) {
                        Ok(0) => {
                            if filled < max_bytes && comp_cap < entry.compressed_size as usize {
                                let full = self.read_entry_bytes(entry, 50 * 1024 * 1024)?;
                                let take = full.len().min(max_bytes);
                                return Ok(full[..take].to_vec());
                            }
                            break;
                        }
                        Ok(n) => filled += n,
                        Err(_) if filled > 0 => break,
                        Err(e) => {
                            if comp_cap < entry.compressed_size as usize {
                                let full = self.read_entry_bytes(entry, 50 * 1024 * 1024)?;
                                let take = full.len().min(max_bytes);
                                return Ok(full[..take].to_vec());
                            }
                            return Err(AperireError::CorruptedContent(format!(
                                "deflate prefix error in '{}': {e}",
                                entry.name
                            )));
                        }
                    }
                }
                out.truncate(filled);
                Ok(out)
            }
            other => Err(AperireError::UnsupportedFormat(format!(
                "unsupported ZIP compression method {other}"
            ))),
        }
    }

    fn resolve_entry_data_offset(&self, entry: &ZipEntryMeta) -> Result<u64, AperireError> {
        let mut lfh = [0u8; 30];
        let mut filled = 0usize;
        while filled < 30 {
            let n = self.source.read_at(
                entry.local_header_offset + filled as u64,
                &mut lfh[filled..],
            )?;
            if n == 0 {
                break;
            }
            filled += n;
        }
        if filled < 30 || read_u32_le(&lfh, 0) != SIG_LOCAL_FILE_HEADER {
            return Err(AperireError::CorruptedContent(format!(
                "invalid local file header for '{}'",
                entry.name
            )));
        }
        let lfh_name_len = u64::from(read_u16_le(&lfh, 26));
        let lfh_extra_len = u64::from(read_u16_le(&lfh, 28));
        Ok(entry.local_header_offset + 30 + lfh_name_len + lfh_extra_len)
    }
}

/// Clean standard ZIP writer (STORE / DEFLATE + raw compressed pass-through) for EPUB/FB2 export.
pub struct ZipWriter<W: Write> {
    out: W,
    offset: u64,
    records: Vec<WrittenRecord>,
}

struct WrittenRecord {
    name: Vec<u8>,
    method: u16,
    crc32: u32,
    compressed_size: u32,
    uncompressed_size: u32,
    local_header_offset: u32,
}

impl<W: Write> ZipWriter<W> {
    pub fn new(out: W) -> Self {
        Self {
            out,
            offset: 0,
            records: Vec::new(),
        }
    }

    pub fn write_stored(&mut self, name: &str, data: &[u8]) -> Result<(), AperireError> {
        let crc = crc32fast::hash(data);
        self.write_raw_entry(name, METHOD_STORE, crc, data, data.len() as u32)
    }

    pub fn write_deflated(&mut self, name: &str, data: &[u8]) -> Result<(), AperireError> {
        let crc = crc32fast::hash(data);
        let mut enc = DeflateEncoder::new(Vec::new(), Compression::default());
        enc.write_all(data)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        let compressed = enc.finish().map_err(|e| AperireError::Io(e.to_string()))?;
        self.write_raw_entry(name, METHOD_DEFLATE, crc, &compressed, data.len() as u32)
    }

    pub fn write_raw_entry(
        &mut self,
        name: &str,
        method: u16,
        crc32: u32,
        compressed_data: &[u8],
        uncompressed_size: u32,
    ) -> Result<(), AperireError> {
        let name_bytes = name.as_bytes();
        let local_off = self.offset as u32;
        let comp_size = compressed_data.len() as u32;

        let mut hdr = Vec::with_capacity(30 + name_bytes.len());
        hdr.extend_from_slice(&SIG_LOCAL_FILE_HEADER.to_le_bytes());
        hdr.extend_from_slice(&20u16.to_le_bytes()); // version needed
        hdr.extend_from_slice(&0x0800u16.to_le_bytes()); // UTF-8 flag
        hdr.extend_from_slice(&method.to_le_bytes());
        hdr.extend_from_slice(&0u16.to_le_bytes()); // mod time
        hdr.extend_from_slice(&0u16.to_le_bytes()); // mod date
        hdr.extend_from_slice(&crc32.to_le_bytes());
        hdr.extend_from_slice(&comp_size.to_le_bytes());
        hdr.extend_from_slice(&uncompressed_size.to_le_bytes());
        hdr.extend_from_slice(&(name_bytes.len() as u16).to_le_bytes());
        hdr.extend_from_slice(&0u16.to_le_bytes()); // extra len
        hdr.extend_from_slice(name_bytes);

        self.out
            .write_all(&hdr)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        self.out
            .write_all(compressed_data)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        self.offset += (hdr.len() + compressed_data.len()) as u64;

        self.records.push(WrittenRecord {
            name: name_bytes.to_vec(),
            method,
            crc32,
            compressed_size: comp_size,
            uncompressed_size,
            local_header_offset: local_off,
        });
        Ok(())
    }

    pub fn finish(mut self) -> Result<W, AperireError> {
        let cd_offset = self.offset as u32;
        let mut cd_size = 0u32;
        for rec in &self.records {
            let mut hdr = Vec::with_capacity(46 + rec.name.len());
            hdr.extend_from_slice(&SIG_CENTRAL_DIR_HEADER.to_le_bytes());
            hdr.extend_from_slice(&20u16.to_le_bytes()); // version made by
            hdr.extend_from_slice(&20u16.to_le_bytes()); // version needed
            hdr.extend_from_slice(&0x0800u16.to_le_bytes()); // UTF-8 flag
            hdr.extend_from_slice(&rec.method.to_le_bytes());
            hdr.extend_from_slice(&0u16.to_le_bytes());
            hdr.extend_from_slice(&0u16.to_le_bytes());
            hdr.extend_from_slice(&rec.crc32.to_le_bytes());
            hdr.extend_from_slice(&rec.compressed_size.to_le_bytes());
            hdr.extend_from_slice(&rec.uncompressed_size.to_le_bytes());
            hdr.extend_from_slice(&(rec.name.len() as u16).to_le_bytes());
            hdr.extend_from_slice(&0u16.to_le_bytes()); // extra
            hdr.extend_from_slice(&0u16.to_le_bytes()); // comment
            hdr.extend_from_slice(&0u16.to_le_bytes()); // disk start
            hdr.extend_from_slice(&0u16.to_le_bytes()); // internal attr
            hdr.extend_from_slice(&0u32.to_le_bytes()); // external attr
            hdr.extend_from_slice(&rec.local_header_offset.to_le_bytes());
            hdr.extend_from_slice(&rec.name);
            self.out
                .write_all(&hdr)
                .map_err(|e| AperireError::Io(e.to_string()))?;
            cd_size += hdr.len() as u32;
        }
        let count = self.records.len() as u16;
        let mut eocd = Vec::with_capacity(22);
        eocd.extend_from_slice(&SIG_EOCD.to_le_bytes());
        eocd.extend_from_slice(&0u16.to_le_bytes());
        eocd.extend_from_slice(&0u16.to_le_bytes());
        eocd.extend_from_slice(&count.to_le_bytes());
        eocd.extend_from_slice(&count.to_le_bytes());
        eocd.extend_from_slice(&cd_size.to_le_bytes());
        eocd.extend_from_slice(&cd_offset.to_le_bytes());
        eocd.extend_from_slice(&0u16.to_le_bytes());
        self.out
            .write_all(&eocd)
            .map_err(|e| AperireError::Io(e.to_string()))?;
        self.out
            .flush()
            .map_err(|e| AperireError::Io(e.to_string()))?;
        Ok(self.out)
    }
}

fn find_eocd(tail: &[u8]) -> Option<usize> {
    if tail.len() < 22 {
        return None;
    }
    let mut i = tail.len() - 22;
    loop {
        if read_u32_le(tail, i) == SIG_EOCD {
            let comment_len = usize::from(read_u16_le(tail, i + 20));
            if i + 22 + comment_len <= tail.len() {
                return Some(i);
            }
        }
        if i == 0 {
            break;
        }
        i -= 1;
    }
    None
}

fn parse_zip64_extra(
    extra: &[u8],
    uncomp_size: &mut u64,
    comp_size: &mut u64,
    local_off: &mut u64,
) {
    let mut pos = 0;
    while pos + 4 <= extra.len() {
        let header_id = read_u16_le(extra, pos);
        let data_size = usize::from(read_u16_le(extra, pos + 2));
        let data_start = pos + 4;
        let data_end = data_start + data_size;
        if data_end > extra.len() {
            break;
        }
        if header_id == 0x0001 {
            let mut p = data_start;
            if *uncomp_size == 0xFFFF_FFFF && p + 8 <= data_end {
                *uncomp_size = read_u64_le(extra, p);
                p += 8;
            }
            if *comp_size == 0xFFFF_FFFF && p + 8 <= data_end {
                *comp_size = read_u64_le(extra, p);
                p += 8;
            }
            if *local_off == 0xFFFF_FFFF && p + 8 <= data_end {
                *local_off = read_u64_le(extra, p);
            }
            return;
        }
        pos = data_end;
    }
}

#[derive(Debug, Clone)]
pub struct ZipEntryPatch {
    pub name: String,
    pub data: Vec<u8>,
    pub stored: bool,
}

/// Repackages a ZIP archive while raw-copying untouched entries without recompression.
pub fn repackage_zip_file(
    source_path: &std::path::Path,
    output_path: &std::path::Path,
    first_stored_entry: Option<&ZipEntryPatch>,
    skip_entries_ci: &[String],
    replacements: &[ZipEntryPatch],
    additions: &[ZipEntryPatch],
) -> Result<(), AperireError> {
    let file = std::fs::File::open(source_path).map_err(|e| AperireError::Io(e.to_string()))?;
    let source: Arc<dyn RandomAccessSource> = Arc::new(crate::parser::FileSource::from_file(file)?);
    let zip = ZipArchive::open(source)?;

    let out_file =
        std::fs::File::create(output_path).map_err(|e| AperireError::Io(e.to_string()))?;
    let buf_writer = std::io::BufWriter::with_capacity(256 * 1024, out_file);
    let mut writer = ZipWriter::new(buf_writer);

    let lower_key = |s: &str| s.to_ascii_lowercase();
    let first_key = first_stored_entry.map(|f| lower_key(&f.name));
    let mut skip_set: std::collections::HashSet<String> =
        skip_entries_ci.iter().map(|s| lower_key(s)).collect();
    for a in additions {
        skip_set.insert(lower_key(&a.name));
    }
    let rep_map: std::collections::HashMap<&str, &ZipEntryPatch> =
        replacements.iter().map(|r| (r.name.as_str(), r)).collect();

    if let Some(first) = first_stored_entry {
        writer.write_stored(&first.name, &first.data)?;
    }

    for entry in zip.entries() {
        let key = lower_key(&entry.name);
        if Some(&key) == first_key.as_ref() || skip_set.contains(&key) {
            continue;
        }
        if let Some(rep) = rep_map.get(entry.name.as_str()) {
            if rep.stored {
                writer.write_stored(&rep.name, &rep.data)?;
            } else {
                writer.write_deflated(&rep.name, &rep.data)?;
            }
            continue;
        }
        if entry.is_directory {
            writer.write_stored(&entry.name, &[])?;
            continue;
        }
        if (entry.compression_method == METHOD_STORE || entry.compression_method == METHOD_DEFLATE)
            && entry.uncompressed_size <= u64::from(u32::MAX)
            && entry.compressed_size <= u64::from(u32::MAX)
        {
            let raw = zip.read_raw_compressed(entry)?;
            writer.write_raw_entry(
                &entry.name,
                entry.compression_method,
                entry.crc32,
                &raw,
                entry.uncompressed_size as u32,
            )?;
        } else {
            let bytes = zip.read_entry_bytes(entry, 128 * 1024 * 1024)?;
            writer.write_deflated(&entry.name, &bytes)?;
        }
    }

    for add in additions {
        if add.stored {
            writer.write_stored(&add.name, &add.data)?;
        } else {
            writer.write_deflated(&add.name, &add.data)?;
        }
    }

    writer.finish()?;
    Ok(())
}

#[inline]
fn read_u16_le(b: &[u8], off: usize) -> u16 {
    u16::from_le_bytes([b[off], b[off + 1]])
}

#[inline]
fn read_u32_le(b: &[u8], off: usize) -> u32 {
    u32::from_le_bytes([b[off], b[off + 1], b[off + 2], b[off + 3]])
}

#[inline]
fn read_u64_le(b: &[u8], off: usize) -> u64 {
    u64::from_le_bytes([
        b[off],
        b[off + 1],
        b[off + 2],
        b[off + 3],
        b[off + 4],
        b[off + 5],
        b[off + 6],
        b[off + 7],
    ])
}
