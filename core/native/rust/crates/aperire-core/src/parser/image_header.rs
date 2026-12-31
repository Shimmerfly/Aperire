use regex::Regex;
use std::sync::LazyLock;

const MAX_JPEG_SCAN_BYTES: usize = 256 * 1024;

static SVG_VIEWBOX_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)viewBox\s*=\s*["'][^"']*?\b0\s+0\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)["']"#)
        .expect("valid SVG viewBox regex")
});
static SVG_WIDTH_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)\bwidth\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']"#)
        .expect("valid SVG width regex")
});
static SVG_HEIGHT_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)\bheight\s*=\s*["'](\d+(?:\.\d+)?)(?:px)?["']"#)
        .expect("valid SVG height regex")
});

pub fn parse_image_dimensions(bytes: &[u8], ext_hint: &str) -> Option<(u32, u32)> {
    if ext_hint.eq_ignore_ascii_case("svg") {
        return parse_svg_dimensions(bytes);
    }
    parse_raster_dimensions(bytes)
}

pub fn parse_svg_dimensions(bytes: &[u8]) -> Option<(u32, u32)> {
    let sample = &bytes[..bytes.len().min(2048)];
    let header = String::from_utf8_lossy(sample);
    if let Some(caps) = SVG_VIEWBOX_RE.captures(&header) {
        let w = caps.get(1)?.as_str().parse::<f32>().ok()? as u32;
        let h = caps.get(2)?.as_str().parse::<f32>().ok()? as u32;
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    if let (Some(wc), Some(hc)) = (
        SVG_WIDTH_RE.captures(&header),
        SVG_HEIGHT_RE.captures(&header),
    ) {
        let w = wc.get(1)?.as_str().parse::<f32>().ok()? as u32;
        let h = hc.get(1)?.as_str().parse::<f32>().ok()? as u32;
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    None
}

pub fn parse_raster_dimensions(data: &[u8]) -> Option<(u32, u32)> {
    if data.len() < 10 {
        return None;
    }
    // PNG
    if data.len() >= 24 && data[0..4] == [0x89, 0x50, 0x4E, 0x47] {
        let w = u32::from_be_bytes([data[16], data[17], data[18], data[19]]);
        let h = u32::from_be_bytes([data[20], data[21], data[22], data[23]]);
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    // GIF
    if &data[0..3] == b"GIF" {
        let w = u32::from(u16::from_le_bytes([data[6], data[7]]));
        let h = u32::from(u16::from_le_bytes([data[8], data[9]]));
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    // JPEG
    if data[0] == 0xFF && data[1] == 0xD8 {
        return parse_jpeg_dimensions(data);
    }
    // WebP
    if data.len() >= 30 && &data[0..4] == b"RIFF" && &data[8..12] == b"WEBP" {
        if &data[12..16] == b"VP8 " && data[23..26] == [0x9D, 0x01, 0x2A] {
            let w = u32::from(u16::from_le_bytes([data[26], data[27]]) & 0x3FFF);
            let h = u32::from(u16::from_le_bytes([data[28], data[29]]) & 0x3FFF);
            if w > 0 && h > 0 {
                return Some((w, h));
            }
        } else if &data[12..16] == b"VP8L" && data[20] == 0x2F {
            let b1 = u32::from(data[21]);
            let b2 = u32::from(data[22]);
            let b3 = u32::from(data[23]);
            let b4 = u32::from(data[24]);
            let w = 1 + (((b2 & 0x3F) << 8) | b1);
            let h = 1 + (((b4 & 0x0F) << 10) | (b3 << 2) | (b2 >> 6));
            if w > 0 && h > 0 {
                return Some((w, h));
            }
        } else if &data[12..16] == b"VP8X" {
            let w =
                1 + u32::from(data[24]) + (u32::from(data[25]) << 8) + (u32::from(data[26]) << 16);
            let h =
                1 + u32::from(data[27]) + (u32::from(data[28]) << 8) + (u32::from(data[29]) << 16);
            if w > 0 && h > 0 {
                return Some((w, h));
            }
        }
    }
    None
}

fn parse_jpeg_dimensions(data: &[u8]) -> Option<(u32, u32)> {
    let limit = data.len().min(MAX_JPEG_SCAN_BYTES);
    let mut pos = 2usize;
    while pos < limit {
        while pos < limit && data[pos] != 0xFF {
            pos += 1;
        }
        while pos < limit && data[pos] == 0xFF {
            pos += 1;
        }
        if pos >= limit {
            return None;
        }
        let marker = data[pos];
        pos += 1;
        if marker == 0xDA || marker == 0xD9 {
            return None;
        }
        if marker == 0x00 || marker == 0x01 || (0xD0..=0xD7).contains(&marker) {
            continue;
        }
        if pos + 2 > limit {
            return None;
        }
        let seg_len = usize::from(u16::from_be_bytes([data[pos], data[pos + 1]]));
        if seg_len < 2 {
            return None;
        }
        let is_sof = matches!(marker, 0xC0..=0xC3 | 0xC5..=0xC7 | 0xC9..=0xCB | 0xCD..=0xCF);
        if is_sof {
            if seg_len < 7 || pos + 7 > limit {
                return None;
            }
            let h = u32::from(u16::from_be_bytes([data[pos + 3], data[pos + 4]]));
            let w = u32::from(u16::from_be_bytes([data[pos + 5], data[pos + 6]]));
            return (w > 0 && h > 0).then_some((w, h));
        }
        pos = pos.checked_add(seg_len)?;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_png_gif_webp_and_svg_dimensions_without_panicking() {
        let mut png = vec![
            0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, b'I', b'H', b'D', b'R',
        ];
        png.extend_from_slice(&800u32.to_be_bytes());
        png.extend_from_slice(&1200u32.to_be_bytes());
        assert_eq!(parse_image_dimensions(&png, "png"), Some((800, 1200)));

        let gif = [b'G', b'I', b'F', b'8', b'9', b'a', 0x40, 0x01, 0xE0, 0x00];
        assert_eq!(parse_image_dimensions(&gif, "gif"), Some((320, 224)));

        let svg = br#"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 900"></svg>"#;
        assert_eq!(parse_image_dimensions(svg, "svg"), Some((600, 900)));

        assert_eq!(
            parse_image_dimensions(&[0xFF, 0xD8, 0xFF, 0xC0, 0x00, 0x02], "jpg"),
            None
        );
    }
}
