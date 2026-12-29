use crate::model::AperireError;
use crate::parser::RandomAccessSource;
use crate::parser::charset::decode_lenient;
use crate::parser::path_math::{normalize_language_tag, normalize_name_list};
use encoding_rs::Encoding;
use std::collections::HashMap;
use std::sync::{Arc, RwLock};

pub const COMPRESSION_NONE: u16 = 1;
pub const COMPRESSION_PALMDOC: u16 = 2;
pub const COMPRESSION_HUFFCDIC: u16 = 17480;

const PDB_HEADER_SIZE: usize = 78;
const RECORD_ENTRY_SIZE: usize = 8;
const MAX_RECORD_BYTES: u64 = 32 * 1024 * 1024;
const MAX_PALMDOC_OUTPUT_BYTES: usize = 1024 * 1024;
const MAX_HUFF_PHRASES: usize = 1_048_576;
const MAX_RECURSION_DEPTH: usize = 64;
const MAX_PHRASE_BYTES: usize = 256 * 1024;
const UNSIGNED_NONE: u32 = 0xFFFF_FFFF;

pub struct PdbReader {
    source: Arc<dyn RandomAccessSource>,
    pub name: String,
    pub record_count: usize,
    record_offsets: Vec<u64>,
    file_length: u64,
}

impl PdbReader {
    pub fn open(source: Arc<dyn RandomAccessSource>) -> Result<Self, AperireError> {
        let file_length = source.len();
        if file_length < PDB_HEADER_SIZE as u64 {
            return Err(AperireError::CorruptedContent(format!(
                "file too small to be a valid PalmDB container ({file_length} bytes)"
            )));
        }
        let header = source.read_range(0, PDB_HEADER_SIZE)?;
        let name = read_null_terminated_ascii(&header, 0, 32);
        let record_count = usize::from(read_u16_be(&header, 76));
        if record_count == 0 {
            return Err(AperireError::CorruptedContent(
                "PalmDB contains no records".to_owned(),
            ));
        }
        let table_size = record_count.checked_mul(RECORD_ENTRY_SIZE).ok_or_else(|| {
            AperireError::CorruptedContent("PalmDB record table overflow".to_owned())
        })?;
        if PDB_HEADER_SIZE as u64 + table_size as u64 > file_length {
            return Err(AperireError::CorruptedContent(
                "PalmDB record table exceeds file length".to_owned(),
            ));
        }
        let table = source.read_range(PDB_HEADER_SIZE as u64, table_size)?;
        let mut record_offsets = Vec::with_capacity(record_count);
        for i in 0..record_count {
            let off = u64::from(read_u32_be(&table, i * RECORD_ENTRY_SIZE));
            if off > file_length {
                return Err(AperireError::CorruptedContent(format!(
                    "PalmDB record {i} offset {off} exceeds file length {file_length}"
                )));
            }
            record_offsets.push(off);
        }
        Ok(Self {
            source,
            name,
            record_count,
            record_offsets,
            file_length,
        })
    }

    pub fn read_record(&self, index: usize) -> Result<Vec<u8>, AperireError> {
        if index >= self.record_count {
            return Err(AperireError::EntryNotFound(format!(
                "PDB record index {index} out of bounds (count={})",
                self.record_count
            )));
        }
        let start = self.record_offsets[index];
        let end = if index + 1 < self.record_count {
            self.record_offsets[index + 1]
        } else {
            self.file_length
        };
        let len = end.saturating_sub(start);
        if len == 0 {
            return Ok(Vec::new());
        }
        if len > MAX_RECORD_BYTES {
            return Err(AperireError::CorruptedContent(format!(
                "PDB record {index} size {len} exceeds limit"
            )));
        }
        self.source.read_range(start, len as usize)
    }

    pub fn read_record_prefix(
        &self,
        index: usize,
        max_bytes: usize,
    ) -> Result<Vec<u8>, AperireError> {
        if index >= self.record_count || max_bytes == 0 {
            return Ok(Vec::new());
        }
        let start = self.record_offsets[index];
        let end = if index + 1 < self.record_count {
            self.record_offsets[index + 1]
        } else {
            self.file_length
        };
        let avail = end.saturating_sub(start) as usize;
        let len = avail.min(max_bytes);
        if len == 0 {
            return Ok(Vec::new());
        }
        self.source.read_range(start, len)
    }
}

pub fn strip_trailing_bytes_length(data: &[u8], extra_data_flags: u16) -> usize {
    let mut end = data.len();
    if end == 0 || extra_data_flags == 0 {
        return end;
    }
    let mut flags = extra_data_flags >> 1;
    while flags != 0 && end > 0 {
        if (flags & 1) != 0 {
            let trailing = read_trailing_var_len(data, end);
            if trailing == 0 || trailing > end {
                break;
            }
            end -= trailing;
        }
        flags >>= 1;
    }
    if (extra_data_flags & 1) != 0 && end > 0 {
        let mb_size = usize::from(data[end - 1] & 0x03) + 1;
        end = end.saturating_sub(mb_size);
    }
    end
}

fn read_trailing_var_len(data: &[u8], end: usize) -> usize {
    let start = end.saturating_sub(4);
    let mut value = 0usize;
    for &b in &data[start..end] {
        if (b & 0x80) != 0 {
            value = 0;
        }
        value = (value << 7) | usize::from(b & 0x7F);
    }
    value
}

pub fn decompress_palmdoc(data: &[u8]) -> Result<Vec<u8>, AperireError> {
    if data.is_empty() {
        return Ok(Vec::new());
    }
    let mut out = Vec::with_capacity((data.len() * 2).clamp(64, MAX_PALMDOC_OUTPUT_BYTES));
    let mut i = 0;
    let limit = data.len();
    while i < limit {
        let b = data[i];
        i += 1;
        if b == 0x00 || (0x09..=0x7F).contains(&b) {
            if out.len() + 1 > MAX_PALMDOC_OUTPUT_BYTES {
                return Err(AperireError::CorruptedContent(
                    "PalmDOC record exceeds maximum allowed decompressed size".to_owned(),
                ));
            }
            out.push(b);
        } else if (0x01..=0x08).contains(&b) {
            let count = usize::from(b).min(limit - i);
            if out.len() + count > MAX_PALMDOC_OUTPUT_BYTES {
                return Err(AperireError::CorruptedContent(
                    "PalmDOC record exceeds maximum allowed decompressed size".to_owned(),
                ));
            }
            out.extend_from_slice(&data[i..i + count]);
            i += count;
        } else if (0x80..=0xBF).contains(&b) {
            if i >= limit {
                break;
            }
            let next = data[i];
            i += 1;
            let pair = (((u16::from(b) << 8) | u16::from(next)) & 0x3FFF) as usize;
            let distance = pair >> 3;
            let length = (pair & 0x07) + 3;
            if distance > 0 && distance <= out.len() {
                if out.len() + length > MAX_PALMDOC_OUTPUT_BYTES {
                    return Err(AperireError::CorruptedContent(
                        "PalmDOC record exceeds maximum allowed decompressed size".to_owned(),
                    ));
                }
                let base = out.len() - distance;
                for k in 0..length {
                    let byte = out[base + k];
                    out.push(byte);
                }
            }
        } else {
            if out.len() + 2 > MAX_PALMDOC_OUTPUT_BYTES {
                return Err(AperireError::CorruptedContent(
                    "PalmDOC record exceeds maximum allowed decompressed size".to_owned(),
                ));
            }
            out.push(0x20);
            out.push(b ^ 0x80);
        }
    }
    Ok(out)
}

pub enum MobiDecompressor {
    None,
    PalmDoc,
    HuffCdic(Box<HuffCdicDecoder>),
}

impl MobiDecompressor {
    pub fn decompress(&self, data: &[u8]) -> Result<Vec<u8>, AperireError> {
        match self {
            Self::None => Ok(data.to_vec()),
            Self::PalmDoc => decompress_palmdoc(data),
            Self::HuffCdic(dec) => dec.decompress(data),
        }
    }
}

pub struct HuffCdicDecoder {
    dict1_codelen: [u8; 256],
    dict1_term: [bool; 256],
    dict1_maxcode: [u32; 256],
    mincode: [u32; 33],
    maxcode: [u32; 33],
    raw_entries: Vec<Option<Vec<u8>>>,
    is_leaf: Vec<bool>,
    leaf_expanded: Vec<Option<Arc<[u8]>>>,
    nonleaf_cache: RwLock<Vec<Option<Arc<[u8]>>>>,
}

impl HuffCdicDecoder {
    pub fn new(huff: &[u8], cdics: &[Vec<u8>]) -> Result<Self, AperireError> {
        if huff.len() < 24 || &huff[0..4] != b"HUFF" {
            return Err(AperireError::CorruptedContent(
                "Invalid HUFF record header".to_owned(),
            ));
        }
        let off1 = read_u32_be(huff, 8) as usize;
        let off2 = read_u32_be(huff, 12) as usize;
        if off1 + 256 * 4 > huff.len() || off2 + 64 * 4 > huff.len() {
            return Err(AperireError::CorruptedContent(
                "HUFF lookup tables truncated".to_owned(),
            ));
        }

        let mut dict1_codelen = [0u8; 256];
        let mut dict1_term = [false; 256];
        let mut dict1_maxcode = [0u32; 256];
        for i in 0..256 {
            let v = read_u32_be(huff, off1 + i * 4);
            dict1_codelen[i] = (v & 0x1F) as u8;
            dict1_term[i] = (v & 0x80) != 0;
            dict1_maxcode[i] = v >> 8;
        }

        let mut mincode = [0u32; 33];
        let mut maxcode = [0u32; 33];
        for len in 1..=32 {
            let base = off2 + (len - 1) * 8;
            mincode[len] = read_u32_be(huff, base).wrapping_shl((32 - len) as u32);
            maxcode[len] = read_u32_be(huff, base + 4);
        }

        let first_cdic = cdics.first().ok_or_else(|| {
            AperireError::CorruptedContent("HUFF/CDIC missing CDIC dictionary records".to_owned())
        })?;
        if first_cdic.len() < 16 || &first_cdic[0..4] != b"CDIC" {
            return Err(AperireError::CorruptedContent(
                "Invalid CDIC record header".to_owned(),
            ));
        }
        let total_phrases = read_u32_be(first_cdic, 8) as usize;
        let code_bits = read_u32_be(first_cdic, 12).clamp(1, 20);
        let entries_per_cdic = 1usize << code_bits;
        let rec_cap = cdics.len().saturating_mul(entries_per_cdic);
        if total_phrases > MAX_HUFF_PHRASES || rec_cap > MAX_HUFF_PHRASES {
            return Err(AperireError::CorruptedContent(
                "HUFF/CDIC dictionary exceeds phrase capacity".to_owned(),
            ));
        }
        let capacity = total_phrases.max(rec_cap);
        let mut raw_entries: Vec<Option<Vec<u8>>> = vec![None; capacity];
        let mut is_leaf = vec![false; capacity];
        let mut leaf_expanded: Vec<Option<Arc<[u8]>>> = vec![None; capacity];
        let nonleaf_cache: Vec<Option<Arc<[u8]>>> = vec![None; capacity];

        let mut global_idx = 0usize;
        for cdic in cdics {
            if cdic.len() < 16 || &cdic[0..4] != b"CDIC" {
                break;
            }
            let hdr_len = (read_u32_be(cdic, 4) as usize).max(16);
            let count = entries_per_cdic.min(total_phrases.saturating_sub(global_idx));
            for local_idx in 0..count {
                let ptr_pos = hdr_len + local_idx * 2;
                if ptr_pos + 2 > cdic.len() {
                    break;
                }
                let entry_off = hdr_len + usize::from(read_u16_be(cdic, ptr_pos));
                if entry_off + 2 > cdic.len() {
                    global_idx += 1;
                    continue;
                }
                let entry_hdr = read_u16_be(cdic, entry_off);
                let payload_len = usize::from(entry_hdr & 0x7FFF);
                let leaf = (entry_hdr & 0x8000) != 0;
                let start = entry_off + 2;
                let end = (start + payload_len).min(cdic.len());
                let slice = cdic[start..end].to_vec();
                if leaf {
                    leaf_expanded[global_idx] = Some(Arc::from(slice.as_slice()));
                }
                raw_entries[global_idx] = Some(slice);
                is_leaf[global_idx] = leaf;
                global_idx += 1;
            }
        }

        Ok(Self {
            dict1_codelen,
            dict1_term,
            dict1_maxcode,
            mincode,
            maxcode,
            raw_entries,
            is_leaf,
            leaf_expanded,
            nonleaf_cache: RwLock::new(nonleaf_cache),
        })
    }

    pub fn decompress(&self, data: &[u8]) -> Result<Vec<u8>, AperireError> {
        if data.is_empty() {
            return Ok(Vec::new());
        }
        let mut out = Vec::with_capacity((data.len() * 2).min(MAX_PALMDOC_OUTPUT_BYTES));
        self.unpack_into(data, &mut out, MAX_PALMDOC_OUTPUT_BYTES, 0)?;
        Ok(out)
    }

    fn unpack_into(
        &self,
        src: &[u8],
        out: &mut Vec<u8>,
        max_out: usize,
        depth: usize,
    ) -> Result<(), AperireError> {
        if depth > MAX_RECURSION_DEPTH {
            return Err(AperireError::CorruptedContent(
                "HUFF/CDIC recursion depth exceeded".to_owned(),
            ));
        }
        let total_bits = src.len() * 8;
        let mut bit_pos = 0usize;
        while bit_pos < total_bits {
            let byte_idx = bit_pos >> 3;
            let bit_shift = (bit_pos & 7) as u32;
            let window = read_u64_be_padded(src, byte_idx);
            let x = ((window << bit_shift) >> 32) as u32;

            let top_byte = (x >> 24) as usize;
            let mut codelen = usize::from(self.dict1_codelen[top_byte]);
            let dict_index: i64 = if self.dict1_term[top_byte] {
                if codelen == 0 {
                    break;
                }
                i64::from(self.dict1_maxcode[top_byte]) - i64::from(x >> (32 - codelen))
            } else {
                if codelen < 9 {
                    codelen = 9;
                }
                while codelen < 32 && x < self.mincode[codelen] {
                    codelen += 1;
                }
                i64::from(self.maxcode[codelen]) - i64::from(x >> (32 - codelen))
            };
            if bit_pos + codelen > total_bits {
                break;
            }
            bit_pos += codelen;

            let Ok(idx) = usize::try_from(dict_index) else {
                continue;
            };
            if let Some(Some(leaf)) = self.leaf_expanded.get(idx) {
                // Leaf phrases are immutable after construction: borrow directly with no lock or Arc refcount.
                if out.len() + leaf.len() > max_out {
                    return Err(AperireError::CorruptedContent(
                        "HUFF/CDIC decompressed output exceeds limit".to_owned(),
                    ));
                }
                out.extend_from_slice(leaf);
            } else if let Some(phrase) = self.resolve_nonleaf_phrase(idx, depth)? {
                if out.len() + phrase.len() > max_out {
                    return Err(AperireError::CorruptedContent(
                        "HUFF/CDIC decompressed output exceeds limit".to_owned(),
                    ));
                }
                out.extend_from_slice(&phrase);
            }
        }
        Ok(())
    }

    fn resolve_nonleaf_phrase(
        &self,
        idx: usize,
        depth: usize,
    ) -> Result<Option<Arc<[u8]>>, AperireError> {
        if idx >= self.raw_entries.len() || self.is_leaf[idx] {
            return Ok(None);
        }
        if let Ok(cache) = self.nonleaf_cache.read()
            && let Some(hit) = &cache[idx]
        {
            return Ok(Some(Arc::clone(hit)));
        }
        let Some(raw) = &self.raw_entries[idx] else {
            return Ok(None);
        };
        let mut expanded = Vec::with_capacity((raw.len() * 2).min(MAX_PHRASE_BYTES));
        self.unpack_into(raw, &mut expanded, MAX_PHRASE_BYTES, depth + 1)?;
        let resolved: Arc<[u8]> = Arc::from(expanded.into_boxed_slice());
        if let Ok(mut cache) = self.nonleaf_cache.write() {
            cache[idx] = Some(Arc::clone(&resolved));
        }
        Ok(Some(resolved))
    }
}

#[derive(Debug, Clone)]
pub struct MobiMetadata {
    pub title: String,
    pub author: Option<String>,
    pub authors: Vec<String>,
    pub title_sort: Option<String>,
    pub author_sort: Option<String>,
    pub publisher: Option<String>,
    pub publish_date: Option<String>,
    pub description: Option<String>,
    pub isbn: Option<String>,
    pub language: Option<String>,
    pub subjects: Option<String>,
    pub subject_list: Vec<String>,
    pub rights: Option<String>,
    pub source_url: Option<String>,
    pub cover_offset: Option<u32>,
    pub thumbnail_offset: Option<u32>,
    pub has_fake_cover: bool,
    pub primary_writing_mode: Option<String>,
    pub page_progression_direction: Option<String>,
}

#[derive(Debug, Clone)]
pub struct MobiSectionHeader {
    pub header_record_index: usize,
    pub compression: u16,
    pub text_length: u64,
    pub text_record_count: usize,
    pub encoding: &'static Encoding,
    pub unique_id: u32,
    pub file_version: u32,
    pub first_image_index: Option<usize>,
    pub huff_record_offset: Option<usize>,
    pub huff_record_count: usize,
    pub extra_data_flags: u16,
    pub ncx_index: Option<usize>,
    pub fdst_index: Option<usize>,
    pub fragment_index: Option<usize>,
    pub skeleton_index: Option<usize>,
    pub kf8_boundary_offset: Option<usize>,
    pub metadata: MobiMetadata,
}

impl MobiSectionHeader {
    pub fn is_kf8(&self) -> bool {
        self.file_version >= 8
    }

    pub fn first_text_record(&self) -> usize {
        self.header_record_index + 1
    }

    pub fn resolve_record_index(&self, rel: Option<usize>) -> Option<usize> {
        rel.map(|r| self.header_record_index + r)
    }
}

#[derive(Debug, Clone)]
pub struct MobiBookHeaders {
    pub active: MobiSectionHeader,
    pub resource_start: usize,
    pub is_combo: bool,
    pub metadata: MobiMetadata,
}

pub fn parse_mobi_headers(pdb: &PdbReader) -> Result<MobiBookHeaders, AperireError> {
    let primary_rec = pdb.read_record(0)?;
    let primary = parse_section_header(&primary_rec, 0, &pdb.name)?;

    if !primary.is_kf8()
        && let Some(boundary) = primary.kf8_boundary_offset
        && boundary >= 1
        && boundary < pdb.record_count
    {
        let boundary_rec = pdb.read_record(boundary)?;
        if boundary_rec.len() >= 24 && &boundary_rec[16..20] == b"MOBI" {
            let kf8 = parse_section_header(&boundary_rec, boundary, &pdb.name)?;
            if kf8.is_kf8() {
                let resource_start = primary
                    .first_image_index
                    .filter(|&i| i >= 1 && i < pdb.record_count)
                    .or_else(|| {
                        kf8.first_image_index
                            .filter(|&i| i >= 1 && i < pdb.record_count)
                    })
                    .unwrap_or(pdb.record_count);
                let merged = merge_metadata(&kf8.metadata, &primary.metadata);
                return Ok(MobiBookHeaders {
                    active: kf8,
                    resource_start,
                    is_combo: true,
                    metadata: merged,
                });
            }
        }
    }

    let resource_start = primary
        .first_image_index
        .filter(|&i| i >= 1 && i < pdb.record_count)
        .unwrap_or(pdb.record_count);
    let metadata = primary.metadata.clone();
    Ok(MobiBookHeaders {
        active: primary,
        resource_start,
        is_combo: false,
        metadata,
    })
}

fn parse_section_header(
    rec: &[u8],
    header_record_index: usize,
    pdb_name: &str,
) -> Result<MobiSectionHeader, AperireError> {
    if rec.len() < 16 {
        return Err(AperireError::CorruptedContent(format!(
            "MOBI header record {header_record_index} truncated"
        )));
    }
    let compression = read_u16_be(rec, 0);
    let text_length = u64::from(read_u32_be(rec, 4));
    let text_record_count = usize::from(read_u16_be(rec, 8));
    let encryption_type = read_u16_be(rec, 12);
    if encryption_type != 0 {
        return Err(AperireError::DrmProtected(pdb_name.to_owned()));
    }

    let has_mobi = rec.len() >= 24 && &rec[16..20] == b"MOBI";
    if !has_mobi {
        return Ok(MobiSectionHeader {
            header_record_index,
            compression,
            text_length,
            text_record_count,
            encoding: encoding_rs::UTF_8,
            unique_id: 0,
            file_version: 1,
            first_image_index: None,
            huff_record_offset: None,
            huff_record_count: 0,
            extra_data_flags: 0,
            ncx_index: None,
            fdst_index: None,
            fragment_index: None,
            skeleton_index: None,
            kf8_boundary_offset: None,
            metadata: MobiMetadata {
                title: pdb_name.to_owned(),
                author: None,
                authors: Vec::new(),
                title_sort: None,
                author_sort: None,
                publisher: None,
                publish_date: None,
                description: None,
                isbn: None,
                language: None,
                subjects: None,
                subject_list: Vec::new(),
                rights: None,
                source_url: None,
                cover_offset: None,
                thumbnail_offset: None,
                has_fake_cover: false,
                primary_writing_mode: None,
                page_progression_direction: None,
            },
        });
    }

    let header_len = read_u32_be(rec, 20) as usize;
    let text_enc = read_u32_be(rec, 28);
    let encoding = resolve_mobi_encoding(text_enc, encoding_rs::UTF_8);
    let unique_id = read_u32_be(rec, 32);
    let file_version = read_u32_be(rec, 36);
    let full_name_off = read_u32_be(rec, 84) as usize;
    let full_name_len = read_u32_be(rec, 88) as usize;
    let locale_code = read_u32_be(rec, 92);
    let first_image_index = read_opt_index(rec, 108);
    let huff_record_offset = read_opt_index(rec, 112);
    let huff_record_count = read_u32_be(rec, 116) as usize;
    let exth_flags = read_u32_be(rec, 128);

    let full_name =
        if full_name_off > 0 && full_name_len > 0 && full_name_off + full_name_len <= rec.len() {
            decode_lenient(&rec[full_name_off..full_name_off + full_name_len], encoding)
                .trim()
                .to_owned()
        } else {
            pdb_name.trim().to_owned()
        };

    let is_kf8 = file_version >= 8;
    let fdst_index = if is_kf8 && header_len >= 180 {
        read_opt_index(rec, 192)
    } else {
        None
    };
    let extra_data_flags = if header_len >= 228 && rec.len() >= 244 {
        read_u16_be(rec, 242)
    } else {
        0
    };
    let ncx_index = if header_len >= 232 && rec.len() >= 248 {
        read_opt_index(rec, 244)
    } else {
        None
    };
    let fragment_index = if is_kf8 && header_len >= 236 && rec.len() >= 252 {
        read_opt_index(rec, 248)
    } else {
        None
    };
    let skeleton_index = if is_kf8 && header_len >= 240 && rec.len() >= 256 {
        read_opt_index(rec, 252)
    } else {
        None
    };

    let exth = if (exth_flags & 0x40) != 0 {
        parse_exth(rec, 16 + header_len, encoding)
    } else {
        ExthData::default()
    };

    let title = exth
        .updated_title
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| {
            if !full_name.trim().is_empty() {
                full_name
            } else {
                pdb_name.to_owned()
            }
        });
    let language =
        normalize_language_tag(exth.language.as_deref()).or_else(|| map_kindle_locale(locale_code));
    let author_list = normalize_name_list(exth.authors);
    let subject_list = normalize_name_list(exth.subjects);

    let metadata = MobiMetadata {
        title,
        author: (!author_list.is_empty()).then(|| author_list.join(" / ")),
        authors: author_list,
        title_sort: exth.title_sort,
        author_sort: exth.author_sort,
        publisher: exth.publisher,
        publish_date: exth.publish_date,
        description: exth.description,
        isbn: exth.isbn,
        language,
        subjects: (!subject_list.is_empty()).then(|| subject_list.join(", ")),
        subject_list,
        rights: exth.rights,
        source_url: exth.source,
        cover_offset: exth.cover_offset,
        thumbnail_offset: exth.thumbnail_offset,
        has_fake_cover: exth.has_fake_cover,
        primary_writing_mode: exth.primary_writing_mode.and_then(|s| {
            let l = s.trim().to_ascii_lowercase();
            (l.contains("vertical") || l.contains("horizontal")).then_some(l)
        }),
        page_progression_direction: exth.page_progression_direction.and_then(|s| {
            let l = s.trim().to_ascii_lowercase();
            matches!(l.as_str(), "ltr" | "rtl").then_some(l)
        }),
    };

    Ok(MobiSectionHeader {
        header_record_index,
        compression,
        text_length,
        text_record_count,
        encoding,
        unique_id,
        file_version,
        first_image_index,
        huff_record_offset,
        huff_record_count,
        extra_data_flags,
        ncx_index,
        fdst_index,
        fragment_index,
        skeleton_index,
        kf8_boundary_offset: exth.kf8_boundary.map(|v| v as usize),
        metadata,
    })
}

#[derive(Default)]
struct ExthData {
    authors: Vec<String>,
    publisher: Option<String>,
    description: Option<String>,
    isbn: Option<String>,
    subjects: Vec<String>,
    publish_date: Option<String>,
    rights: Option<String>,
    source: Option<String>,
    updated_title: Option<String>,
    title_sort: Option<String>,
    author_sort: Option<String>,
    language: Option<String>,
    primary_writing_mode: Option<String>,
    page_progression_direction: Option<String>,
    kf8_boundary: Option<u32>,
    cover_offset: Option<u32>,
    thumbnail_offset: Option<u32>,
    has_fake_cover: bool,
}

fn parse_exth(rec: &[u8], start_offset: usize, enc: &'static Encoding) -> ExthData {
    let mut out = ExthData::default();
    if start_offset + 12 > rec.len() || &rec[start_offset..start_offset + 4] != b"EXTH" {
        return out;
    }
    let exth_len = read_u32_be(rec, start_offset + 4) as usize;
    let rec_count = read_u32_be(rec, start_offset + 8) as usize;
    let limit = (start_offset + exth_len).min(rec.len());
    let mut pos = start_offset + 12;

    for _ in 0..rec_count {
        if pos + 8 > limit {
            break;
        }
        let rec_type = read_u32_be(rec, pos);
        let len = read_u32_be(rec, pos + 4) as usize;
        if len < 8 || pos + len > limit {
            break;
        }
        let payload = &rec[pos + 8..pos + len];
        match rec_type {
            100 => {
                if let Some(s) = decode_exth_str(payload, enc) {
                    out.authors.push(s);
                }
            }
            101 => out.publisher = decode_exth_str(payload, enc),
            103 => out.description = decode_exth_str(payload, enc),
            104 => out.isbn = decode_exth_str(payload, enc),
            105 => {
                if let Some(s) = decode_exth_str(payload, enc) {
                    out.subjects.push(s);
                }
            }
            106 => out.publish_date = decode_exth_str(payload, enc),
            109 => out.rights = decode_exth_str(payload, enc),
            112 => out.source = decode_exth_str(payload, enc),
            121 => out.kf8_boundary = read_exth_u32(payload),
            201 => out.cover_offset = read_exth_u32(payload),
            202 => out.thumbnail_offset = read_exth_u32(payload),
            203 => {
                if let Some(v) = read_exth_u32(payload) {
                    out.has_fake_cover = v == 1;
                }
            }
            503 => out.updated_title = decode_exth_str(payload, enc),
            508 => out.title_sort = decode_exth_str(payload, enc),
            517 => out.author_sort = decode_exth_str(payload, enc),
            524 => out.language = decode_exth_str(payload, enc),
            525 => out.primary_writing_mode = decode_exth_str(payload, enc),
            527 => out.page_progression_direction = decode_exth_str(payload, enc),
            _ => {}
        }
        pos += len;
    }
    out
}

fn decode_exth_str(payload: &[u8], enc: &'static Encoding) -> Option<String> {
    if payload.is_empty() {
        return None;
    }
    let decoded = decode_lenient(payload, enc);
    let trimmed = decoded.trim().trim_matches('\0');
    (!trimmed.is_empty()).then(|| trimmed.to_owned())
}

fn read_exth_u32(payload: &[u8]) -> Option<u32> {
    if payload.len() < 4 {
        return None;
    }
    let v = read_u32_be(payload, 0);
    (v != UNSIGNED_NONE).then_some(v)
}

fn read_opt_index(rec: &[u8], off: usize) -> Option<usize> {
    if off + 4 > rec.len() {
        return None;
    }
    let v = read_u32_be(rec, off);
    (v != UNSIGNED_NONE).then_some(v as usize)
}

fn merge_metadata(primary: &MobiMetadata, fallback: &MobiMetadata) -> MobiMetadata {
    let authors = if primary.authors.is_empty() {
        fallback.authors.clone()
    } else {
        primary.authors.clone()
    };
    let subject_list = if primary.subject_list.is_empty() {
        fallback.subject_list.clone()
    } else {
        primary.subject_list.clone()
    };
    MobiMetadata {
        title: if primary.title.trim().is_empty() {
            fallback.title.clone()
        } else {
            primary.title.clone()
        },
        author: primary.author.clone().or_else(|| fallback.author.clone()),
        authors,
        title_sort: primary
            .title_sort
            .clone()
            .or_else(|| fallback.title_sort.clone()),
        author_sort: primary
            .author_sort
            .clone()
            .or_else(|| fallback.author_sort.clone()),
        publisher: primary
            .publisher
            .clone()
            .or_else(|| fallback.publisher.clone()),
        publish_date: primary
            .publish_date
            .clone()
            .or_else(|| fallback.publish_date.clone()),
        description: primary
            .description
            .clone()
            .or_else(|| fallback.description.clone()),
        isbn: primary.isbn.clone().or_else(|| fallback.isbn.clone()),
        language: primary
            .language
            .clone()
            .or_else(|| fallback.language.clone()),
        subjects: primary
            .subjects
            .clone()
            .or_else(|| fallback.subjects.clone()),
        subject_list,
        rights: primary.rights.clone().or_else(|| fallback.rights.clone()),
        source_url: primary
            .source_url
            .clone()
            .or_else(|| fallback.source_url.clone()),
        cover_offset: primary.cover_offset.or(fallback.cover_offset),
        thumbnail_offset: primary.thumbnail_offset.or(fallback.thumbnail_offset),
        has_fake_cover: primary.has_fake_cover && fallback.has_fake_cover,
        primary_writing_mode: primary
            .primary_writing_mode
            .clone()
            .or_else(|| fallback.primary_writing_mode.clone()),
        page_progression_direction: primary
            .page_progression_direction
            .clone()
            .or_else(|| fallback.page_progression_direction.clone()),
    }
}

pub fn resolve_mobi_encoding(codepage: u32, fallback: &'static Encoding) -> &'static Encoding {
    match codepage {
        65001 => encoding_rs::UTF_8,
        1252 | 28591 => encoding_rs::WINDOWS_1252,
        1251 => encoding_rs::WINDOWS_1251,
        1250 => encoding_rs::WINDOWS_1250,
        1253 => encoding_rs::WINDOWS_1253,
        1254 => encoding_rs::WINDOWS_1254,
        1255 => encoding_rs::WINDOWS_1255,
        1256 => encoding_rs::WINDOWS_1256,
        1257 => encoding_rs::WINDOWS_1257,
        1258 => encoding_rs::WINDOWS_1258,
        936 | 54936 => encoding_rs::GB18030,
        932 => encoding_rs::SHIFT_JIS,
        950 => encoding_rs::BIG5,
        949 => encoding_rs::EUC_KR,
        20866 => encoding_rs::KOI8_R,
        21866 => encoding_rs::KOI8_U,
        28595 => encoding_rs::ISO_8859_5,
        _ => fallback,
    }
}

fn map_kindle_locale(locale: u32) -> Option<String> {
    let primary = locale & 0xFF;
    let sub = (locale >> 8) & 0xFF;
    let tag = match primary {
        0x04 => match sub {
            0x04 | 0x0C | 0x14 => "zh-TW",
            0x08 | 0x10 => "zh-CN",
            _ => "zh",
        },
        0x14 => {
            if sub == 0x08 {
                "nn"
            } else {
                "nb"
            }
        }
        0x16 => match sub {
            0x04 => "pt-BR",
            0x08 => "pt-PT",
            _ => "pt",
        },
        0x1A => match sub {
            0x08 | 0x18 => "sr-Latn",
            0x0C | 0x1C => "sr-Cyrl",
            0x14 => "bs",
            _ => "hr",
        },
        0x01 => "ar",
        0x02 => "bg",
        0x03 => "ca",
        0x05 => "cs",
        0x06 => "da",
        0x07 => "de",
        0x08 => "el",
        0x09 => "en",
        0x0A => "es",
        0x0B => "fi",
        0x0C => "fr",
        0x0D => "he",
        0x0E => "hu",
        0x0F => "is",
        0x10 => "it",
        0x11 => "ja",
        0x12 => "ko",
        0x13 => "nl",
        0x15 => "pl",
        0x18 => "ro",
        0x19 => "ru",
        0x1B => "sk",
        0x1C => "sq",
        0x1D => "sv",
        0x1E => "th",
        0x1F => "tr",
        0x20 => "ur",
        0x21 => "id",
        0x22 => "uk",
        0x23 => "be",
        0x24 => "sl",
        0x25 => "et",
        0x26 => "lv",
        0x27 => "lt",
        0x29 => "fa",
        0x2A => "vi",
        0x2B => "hy",
        0x2C => "az",
        0x2D => "eu",
        0x2F => "mk",
        0x36 => "af",
        0x37 => "ka",
        0x39 => "hi",
        0x3A => "mt",
        0x3E => "ms",
        0x3F => "kk",
        0x41 => "sw",
        0x43 => "uz",
        0x45 => "bn",
        0x46 => "pa",
        0x47 => "gu",
        0x49 => "ta",
        0x4A => "te",
        0x4B => "kn",
        0x4C => "ml",
        0x4E => "mr",
        0x4F => "sa",
        0x52 => "cy",
        0x53 => "km",
        0x54 => "lo",
        0x55 => "my",
        0x56 => "gl",
        0x58 => "si",
        0x5E => "am",
        0x61 => "ne",
        _ => return None,
    };
    Some(tag.to_owned())
}

#[derive(Debug, Clone)]
pub struct IndxEntry {
    pub name: String,
    pub tags: Vec<(u8, Vec<u32>)>,
}

impl IndxEntry {
    pub fn tag(&self, id: u8) -> Option<&[u32]> {
        self.tags
            .iter()
            .find(|(k, _)| *k == id)
            .map(|(_, v)| v.as_slice())
    }

    pub fn tag_first(&self, id: u8) -> Option<u32> {
        self.tag(id).and_then(|v| v.first().copied())
    }
}

#[derive(Debug, Clone)]
pub struct IndxTable {
    pub entries: Vec<IndxEntry>,
    pub cncx: HashMap<u32, String>,
}

struct TagxDef {
    tag_id: u8,
    num_values: usize,
    bitmask: u8,
    is_eof: bool,
}

pub fn parse_indx(
    pdb: &PdbReader,
    header_record_index: usize,
    fallback_enc: &'static Encoding,
    decode_cncx: bool,
) -> Option<IndxTable> {
    if header_record_index >= pdb.record_count {
        return None;
    }
    let header = pdb.read_record(header_record_index).ok()?;
    if header.len() < 56 || &header[0..4] != b"INDX" {
        return None;
    }
    let header_len = read_u32_be(&header, 4) as usize;
    let data_rec_count = read_u32_be(&header, 24) as usize;
    let enc_code = read_u32_be(&header, 28);
    let num_cncx = read_u32_be(&header, 52) as usize;
    let enc = resolve_mobi_encoding(enc_code, fallback_enc);

    let (num_ctrl_bytes, tag_defs) = parse_tagx(&header, header_len);
    let mut entries = Vec::new();
    let mut entry_offsets = Vec::new();
    for i in 1..=data_rec_count {
        let rec_idx = header_record_index + i;
        if rec_idx >= pdb.record_count {
            break;
        }
        if let Ok(rec) = pdb.read_record(rec_idx) {
            parse_indx_data_record(
                &rec,
                num_ctrl_bytes,
                &tag_defs,
                enc,
                &mut entry_offsets,
                &mut entries,
            );
        }
    }

    let mut cncx = HashMap::new();
    if decode_cncx {
        let cncx_start = header_record_index + 1 + data_rec_count;
        for i in 0..num_cncx {
            let rec_idx = cncx_start + i;
            if rec_idx >= pdb.record_count {
                break;
            }
            if let Ok(rec) = pdb.read_record(rec_idx) {
                parse_cncx_record(&rec, i as u32, enc, &mut cncx);
            }
        }
    }

    Some(IndxTable { entries, cncx })
}

fn parse_tagx(header: &[u8], offset: usize) -> (usize, Vec<TagxDef>) {
    if offset + 12 > header.len() || &header[offset..offset + 4] != b"TAGX" {
        return (0, Vec::new());
    }
    let tagx_len = read_u32_be(header, offset + 4) as usize;
    let num_ctrl = read_u32_be(header, offset + 8) as usize;
    let end = (offset + tagx_len).min(header.len());
    let mut defs = Vec::new();
    let mut pos = offset + 12;
    while pos + 4 <= end {
        defs.push(TagxDef {
            tag_id: header[pos],
            num_values: usize::from(header[pos + 1]),
            bitmask: header[pos + 2],
            is_eof: header[pos + 3] == 1,
        });
        pos += 4;
    }
    (num_ctrl, defs)
}

fn parse_indx_data_record(
    rec: &[u8],
    num_ctrl_bytes: usize,
    tag_defs: &[TagxDef],
    enc: &'static Encoding,
    entry_offsets: &mut Vec<usize>,
    out: &mut Vec<IndxEntry>,
) {
    if rec.len() < 28 || &rec[0..4] != b"INDX" {
        return;
    }
    let idxt_off = read_u32_be(rec, 20) as usize;
    let entry_count = read_u32_be(rec, 24) as usize;
    if idxt_off + 4 > rec.len() || &rec[idxt_off..idxt_off + 4] != b"IDXT" {
        return;
    }
    let max_entries = (rec.len() - idxt_off - 4) / 2;
    if entry_count > max_entries {
        return;
    }
    entry_offsets.clear();
    entry_offsets.reserve(entry_count + 1);
    for i in 0..entry_count {
        entry_offsets.push(usize::from(read_u16_be(rec, idxt_off + 4 + i * 2)));
    }
    entry_offsets.push(idxt_off);

    for i in 0..entry_count {
        let start = entry_offsets[i];
        if start >= rec.len() {
            continue;
        }
        let end = entry_offsets[i + 1].clamp(start, rec.len());
        if start >= end {
            continue;
        }
        let label_len = usize::from(rec[start]);
        let label_start = start + 1;
        let label_end = (label_start + label_len).min(end);
        let label = decode_lenient(&rec[label_start..label_end], enc);

        let mut tags: Vec<(u8, Vec<u32>)> = Vec::with_capacity(6);
        let ctrl_start = label_end;
        if num_ctrl_bytes > 0 && ctrl_start + num_ctrl_bytes <= end {
            let mut val_pos = ctrl_start + num_ctrl_bytes;
            let mut ctrl_idx = 0usize;
            for def in tag_defs {
                if def.is_eof {
                    ctrl_idx += 1;
                    continue;
                }
                if ctrl_idx >= num_ctrl_bytes {
                    break;
                }
                let ctrl_byte = rec[ctrl_start + ctrl_idx];
                let masked = ctrl_byte & def.bitmask;
                if masked == 0 {
                    continue;
                }
                let tz = def.bitmask.trailing_zeros();
                let val_count = usize::from(masked >> tz);
                let max_masked = usize::from(def.bitmask >> tz);
                let is_var_len = (val_count == max_masked) && (def.bitmask.count_ones() > 1);
                if val_pos >= end {
                    break;
                }
                let mut values = Vec::new();
                if is_var_len {
                    let (byte_len, consumed) = read_forward_vwi(rec, val_pos, end);
                    val_pos += consumed;
                    let block_end = (val_pos + byte_len as usize).min(end);
                    values.reserve(block_end - val_pos);
                    while val_pos < block_end {
                        let (v, c) = read_forward_vwi(rec, val_pos, block_end);
                        if c == 0 {
                            break;
                        }
                        val_pos += c;
                        values.push(v);
                    }
                } else {
                    let total = (val_count * def.num_values).min(end - val_pos);
                    values.reserve(total);
                    for _ in 0..total {
                        if val_pos >= end {
                            break;
                        }
                        let (v, c) = read_forward_vwi(rec, val_pos, end);
                        if c == 0 {
                            break;
                        }
                        val_pos += c;
                        values.push(v);
                    }
                }
                if !values.is_empty() {
                    if let Some(existing) = tags.iter_mut().find(|(k, _)| *k == def.tag_id) {
                        existing.1 = values;
                    } else {
                        tags.push((def.tag_id, values));
                    }
                }
            }
        }
        out.push(IndxEntry { name: label, tags });
    }
}

fn parse_cncx_record(
    rec: &[u8],
    rec_ordinal: u32,
    enc: &'static Encoding,
    out: &mut HashMap<u32, String>,
) {
    let base_key = rec_ordinal << 16;
    let mut pos = 0usize;
    while pos < rec.len() {
        let start = pos;
        let (str_len, consumed) = read_forward_vwi(rec, pos, rec.len());
        pos += consumed;
        let len = str_len as usize;
        if consumed == 0 || pos + len > rec.len() {
            break;
        }
        out.insert(
            base_key + start as u32,
            decode_lenient(&rec[pos..pos + len], enc),
        );
        pos += len;
    }
}

pub fn read_forward_vwi(data: &[u8], start: usize, limit: usize) -> (u32, usize) {
    let mut pos = start;
    let mut value = 0u32;
    let mut consumed = 0usize;
    while pos < limit && consumed < 5 {
        let b = data[pos];
        pos += 1;
        consumed += 1;
        value = (value << 7) | u32::from(b & 0x7F);
        if (b & 0x80) != 0 {
            break;
        }
    }
    (value, consumed)
}

#[inline]
pub fn read_u16_be(data: &[u8], off: usize) -> u16 {
    if off + 2 > data.len() {
        return 0;
    }
    u16::from_be_bytes([data[off], data[off + 1]])
}

#[inline]
pub fn read_u32_be(data: &[u8], off: usize) -> u32 {
    if off + 4 > data.len() {
        return 0;
    }
    u32::from_be_bytes([data[off], data[off + 1], data[off + 2], data[off + 3]])
}

fn read_u64_be_padded(data: &[u8], off: usize) -> u64 {
    if off + 8 <= data.len() {
        return u64::from_be_bytes([
            data[off],
            data[off + 1],
            data[off + 2],
            data[off + 3],
            data[off + 4],
            data[off + 5],
            data[off + 6],
            data[off + 7],
        ]);
    }
    let mut result = 0u64;
    let limit = (off + 8).min(data.len());
    let mut shift = 56i32;
    for &b in &data[off..limit] {
        result |= u64::from(b) << shift;
        shift -= 8;
    }
    result
}

pub fn read_null_terminated_ascii(data: &[u8], off: usize, max_len: usize) -> String {
    if off >= data.len() || max_len == 0 {
        return String::new();
    }
    let end = (off + max_len).min(data.len());
    let slice = &data[off..end];
    let nul = slice.iter().position(|&b| b == 0).unwrap_or(slice.len());
    slice[..nul].iter().map(|&b| char::from(b)).collect()
}
