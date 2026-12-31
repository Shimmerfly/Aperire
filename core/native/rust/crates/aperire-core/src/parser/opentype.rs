use crate::model::{FontClassification, ParsedFontMetadata};
use crate::parser::{FileSource, RandomAccessSource, SliceSource};
use std::fs::File;
use std::path::Path;

const TAG_OS2: u32 = 0x4F53_2F32; // 'OS/2'
const TAG_NAME: u32 = 0x6E61_6D65; // 'name'
const TAG_TTCF: u32 = 0x7474_6366; // 'ttcf'
const TAG_FVAR: u32 = 0x6676_6172; // 'fvar'
const TAG_WGHT: u32 = 0x7767_6874; // 'wght'

pub fn default_font_metadata() -> ParsedFontMetadata {
    ParsedFontMetadata {
        family_name: None,
        full_name: None,
        classification: None,
        is_variable: false,
        min_weight: 400,
        max_weight: 400,
        native_weight: 400,
    }
}

pub fn parse_opentype_file(path: &Path) -> ParsedFontMetadata {
    let Ok(file) = File::open(path) else {
        return default_font_metadata();
    };
    let Ok(source) = FileSource::from_file(file) else {
        return default_font_metadata();
    };
    parse_opentype_source(&source)
}

pub fn parse_opentype_bytes(bytes: &[u8]) -> ParsedFontMetadata {
    let source = SliceSource::new(bytes);
    parse_opentype_source(&source)
}

pub fn parse_opentype_source(source: &dyn RandomAccessSource) -> ParsedFontMetadata {
    if source.len() < 32 {
        return default_font_metadata();
    }
    parse_internal(source).unwrap_or_else(default_font_metadata)
}

fn parse_internal(source: &dyn RandomAccessSource) -> Option<ParsedFontMetadata> {
    let mut header_offset = 0u64;
    let sfnt_version = read_u32_be(source, 0)?;

    if sfnt_version == TAG_TTCF {
        let num_fonts = read_i32_be(source, 8)?;
        if num_fonts <= 0 {
            return Some(default_font_metadata());
        }
        header_offset = u64::from(read_u32_be(source, 12)?);
        let _ = read_u32_be(source, header_offset)?;
    }

    let num_tables = usize::from(read_u16_be(source, header_offset + 4)?);
    let dir_offset = header_offset + 12;
    let dir_len = num_tables.checked_mul(16)?;
    let dir_bytes = read_exact_vec(source, dir_offset, dir_len)?;

    let mut os2_loc: Option<(u64, u64)> = None;
    let mut name_loc: Option<(u64, u64)> = None;
    let mut fvar_loc: Option<(u64, u64)> = None;

    for i in 0..num_tables {
        let base = i * 16;
        let tag = slice_u32_be(&dir_bytes, base)?;
        let offset = u64::from(slice_u32_be(&dir_bytes, base + 8)?);
        let length = u64::from(slice_u32_be(&dir_bytes, base + 12)?);
        match tag {
            TAG_OS2 => os2_loc = Some((offset, length)),
            TAG_NAME => name_loc = Some((offset, length)),
            TAG_FVAR => fvar_loc = Some((offset, length)),
            _ => {}
        }
    }

    let classification = os2_loc
        .filter(|&(off, len)| off > 0 && len >= 34)
        .and_then(|(off, _)| parse_os2_classification(source, off));

    let native_weight = os2_loc
        .filter(|&(off, len)| off > 0 && len >= 6)
        .and_then(|(off, _)| parse_os2_weight(source, off))
        .unwrap_or(400);

    let (family_name, full_name) = name_loc
        .filter(|&(off, len)| off > 0 && len > 6)
        .and_then(|(off, len)| parse_name_table(source, off, len))
        .unwrap_or((None, None));

    let variable_weight = fvar_loc
        .filter(|&(off, len)| off > 0 && len >= 16)
        .and_then(|(off, len)| parse_fvar_weight_axis(source, off, len));

    Some(ParsedFontMetadata {
        family_name,
        full_name,
        classification,
        is_variable: variable_weight.is_some(),
        min_weight: variable_weight.map_or(native_weight, |(min, _)| min),
        max_weight: variable_weight.map_or(native_weight, |(_, max)| max),
        native_weight,
    })
}

fn parse_os2_weight(source: &dyn RandomAccessSource, os2_offset: u64) -> Option<u32> {
    let weight = u32::from(read_u16_be(source, os2_offset + 4)?);
    Some(if (1..=1000).contains(&weight) {
        weight
    } else {
        400
    })
}

fn parse_fvar_weight_axis(
    source: &dyn RandomAccessSource,
    fvar_offset: u64,
    fvar_length: u64,
) -> Option<(u32, u32)> {
    let hdr = read_exact_vec(source, fvar_offset + 4, 8)?;
    let axes_array_offset = u64::from(slice_u16_be(&hdr, 0)?);
    let axis_count = u64::from(slice_u16_be(&hdr, 4)?);
    let axis_size = u64::from(slice_u16_be(&hdr, 6)?);

    if axis_count == 0 || axis_size < 12 || axes_array_offset < 8 {
        return None;
    }
    let axes_start = fvar_offset.checked_add(axes_array_offset)?;
    let axes_total = axis_count.checked_mul(axis_size)?;
    if axes_start.checked_add(axes_total)? > fvar_offset.checked_add(fvar_length)? {
        return None;
    }

    for i in 0..axis_count {
        let rec_off = axes_start + i * axis_size;
        let mut rec = [0u8; 16];
        read_into(source, rec_off, &mut rec)?;
        let axis_tag = slice_u32_be(&rec, 0)?;
        if axis_tag == TAG_WGHT {
            let min_fixed = slice_i32_be(&rec, 4)?;
            let max_fixed = slice_i32_be(&rec, 12)?;
            let min_w = ((f64::from(min_fixed) / 65536.0).round() as i64).clamp(1, 1000) as u32;
            let max_w = ((f64::from(max_fixed) / 65536.0).round() as i64)
                .clamp(i64::from(min_w), 1000) as u32;
            return Some((min_w, max_w));
        }
    }
    None
}

fn parse_os2_classification(
    source: &dyn RandomAccessSource,
    os2_offset: u64,
) -> Option<FontClassification> {
    let s_family_class = read_i16_be(source, os2_offset + 30)?;
    let class_id = ((s_family_class as i32) >> 8) & 0xFF;
    match class_id {
        1..=5 | 7 => return Some(FontClassification::Serif),
        8 => return Some(FontClassification::SansSerif),
        10 => return Some(FontClassification::Script),
        _ => {}
    }

    let panose = read_exact_vec(source, os2_offset + 32, 10)?;
    let b_family_type = panose[0];
    let b_serif_style = panose[1];
    match (b_family_type, b_serif_style) {
        (3, _) => Some(FontClassification::Script),
        (_, 2..=10) => Some(FontClassification::Serif),
        (_, 11..=13) => Some(FontClassification::SansSerif),
        _ => None,
    }
}

fn parse_name_table(
    source: &dyn RandomAccessSource,
    name_offset: u64,
    name_length: u64,
) -> Option<(Option<String>, Option<String>)> {
    let table_len = usize::try_from(name_length).ok()?;
    if table_len > 16 * 1024 * 1024 {
        return None;
    }
    let table = read_exact_vec(source, name_offset, table_len)?;
    let count = usize::from(slice_u16_be(&table, 2)?);
    let string_offset = usize::from(slice_u16_be(&table, 4)?);
    if string_offset >= table_len {
        return Some((None, None));
    }

    let mut best_family: Option<String> = None;
    let mut best_full: Option<String> = None;
    let mut best_family_score = -1i32;
    let mut best_full_score = -1i32;

    for i in 0..count {
        let rec_off = 6 + i * 12;
        if rec_off + 12 > table_len {
            break;
        }
        let platform_id = slice_u16_be(&table, rec_off)?;
        let encoding_id = slice_u16_be(&table, rec_off + 2)?;
        let language_id = slice_u16_be(&table, rec_off + 4)?;
        let name_id = slice_u16_be(&table, rec_off + 6)?;
        let length = usize::from(slice_u16_be(&table, rec_off + 8)?);
        let offset = usize::from(slice_u16_be(&table, rec_off + 10)?);

        if (name_id != 1 && name_id != 4 && name_id != 16) || length == 0 {
            continue;
        }
        let Some(str_start) = string_offset.checked_add(offset) else {
            continue;
        };
        let Some(str_end) = str_start.checked_add(length) else {
            continue;
        };
        if str_end > table_len {
            continue;
        }
        let raw = &table[str_start..str_end];
        let decoded =
            if (platform_id == 3 && (encoding_id == 1 || encoding_id == 10)) || platform_id == 0 {
                decode_utf16be(raw)
            } else if platform_id == 1 && encoding_id == 0 {
                Some(raw.iter().map(|&b| char::from(b)).collect::<String>())
            } else {
                None
            };

        let Some(cleaned) = decoded
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
        else {
            continue;
        };

        let score = score_record(platform_id, language_id, name_id);
        if (name_id == 1 || name_id == 16) && score > best_family_score {
            best_family_score = score;
            best_family = Some(cleaned.clone());
        }
        if name_id == 4 && score > best_full_score {
            best_full_score = score;
            best_full = Some(cleaned);
        }
    }

    Some((best_family.or_else(|| best_full.clone()), best_full))
}

fn decode_utf16be(bytes: &[u8]) -> Option<String> {
    let units: Vec<u16> = bytes
        .chunks_exact(2)
        .map(|chunk| u16::from_be_bytes([chunk[0], chunk[1]]))
        .collect();
    Some(String::from_utf16_lossy(&units))
}

fn score_record(platform_id: u16, language_id: u16, name_id: u16) -> i32 {
    let mut score = 0;
    if name_id == 16 {
        score += 20;
    }
    if platform_id == 3 {
        score += 10;
    } else if platform_id == 0 {
        score += 8;
    }
    score += match language_id {
        0x0804 => 50,
        0x0404 => 45,
        0x0C04 => 40,
        0x0411 => 35,
        0x0409 => 30,
        _ => 5,
    };
    score
}

fn read_into(source: &dyn RandomAccessSource, offset: u64, buf: &mut [u8]) -> Option<()> {
    let mut filled = 0usize;
    while filled < buf.len() {
        let n = source
            .read_at(offset + filled as u64, &mut buf[filled..])
            .ok()?;
        if n == 0 {
            return None;
        }
        filled += n;
    }
    Some(())
}

fn read_exact_vec(source: &dyn RandomAccessSource, offset: u64, len: usize) -> Option<Vec<u8>> {
    let mut data = vec![0u8; len];
    read_into(source, offset, &mut data)?;
    Some(data)
}

fn read_u16_be(source: &dyn RandomAccessSource, offset: u64) -> Option<u16> {
    let mut b = [0u8; 2];
    read_into(source, offset, &mut b)?;
    Some(u16::from_be_bytes(b))
}

fn read_i16_be(source: &dyn RandomAccessSource, offset: u64) -> Option<i16> {
    let mut b = [0u8; 2];
    read_into(source, offset, &mut b)?;
    Some(i16::from_be_bytes(b))
}

fn read_u32_be(source: &dyn RandomAccessSource, offset: u64) -> Option<u32> {
    let mut b = [0u8; 4];
    read_into(source, offset, &mut b)?;
    Some(u32::from_be_bytes(b))
}

fn read_i32_be(source: &dyn RandomAccessSource, offset: u64) -> Option<i32> {
    let mut b = [0u8; 4];
    read_into(source, offset, &mut b)?;
    Some(i32::from_be_bytes(b))
}

fn slice_u16_be(slice: &[u8], offset: usize) -> Option<u16> {
    let b = slice.get(offset..offset + 2)?;
    Some(u16::from_be_bytes([b[0], b[1]]))
}

fn slice_u32_be(slice: &[u8], offset: usize) -> Option<u32> {
    let b = slice.get(offset..offset + 4)?;
    Some(u32::from_be_bytes([b[0], b[1], b[2], b[3]]))
}

fn slice_i32_be(slice: &[u8], offset: usize) -> Option<i32> {
    let b = slice.get(offset..offset + 4)?;
    Some(i32::from_be_bytes([b[0], b[1], b[2], b[3]]))
}
