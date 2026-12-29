use crate::parser::AssetStream;
use crate::model::AperireError;

pub const DEFAULT_PREFIX_READ_BYTES: usize = 64 * 1024;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BookIllustration {
    pub path: String,
    pub chapter_index: i32,
    pub chapter_title: String,
    pub alt: Option<String>,
    pub width: i32,
    pub height: i32,
    pub block_index: i32,
}

/// Thread-safe read-only virtual archive contract shared by EPUB, FB2, and MOBI/KF8.
pub trait BookArchive: Send + Sync {
    fn has_entry(&self, path: &str) -> bool;

    fn read_bytes(&self, path: &str) -> Result<Vec<u8>, AperireError>;

    fn open_entry_stream(&self, path: &str) -> Result<AssetStream, AperireError> {
        Ok(AssetStream::from_bytes(self.read_bytes(path)?))
    }

    fn read_bytes_or_none(&self, path: &str) -> Option<Vec<u8>> {
        if !self.has_entry(path) {
            return None;
        }
        self.read_bytes(path).ok()
    }

    fn read_bytes_prefix(&self, path: &str, max_bytes: usize) -> Option<Vec<u8>> {
        if max_bytes == 0 || !self.has_entry(path) {
            return None;
        }
        let mut stream = self.open_entry_stream(path).ok()?;
        let mut out = Vec::with_capacity(max_bytes.min(16 * 1024));
        while out.len() < max_bytes {
            let remaining = max_bytes - out.len();
            let chunk = stream.next_chunk(remaining.min(16 * 1024)).ok()?;
            if chunk.is_empty() {
                break;
            }
            out.extend_from_slice(&chunk);
        }
        (!out.is_empty()).then_some(out)
    }

    fn read_text(&self, path: &str) -> Result<String, AperireError> {
        let bytes = self.read_bytes(path)?;
        String::from_utf8(bytes)
            .map_err(|e| AperireError::CorruptedContent(format!("invalid UTF-8 in '{path}': {e}")))
    }

    fn read_text_lenient(&self, path: &str) -> Result<String, AperireError> {
        let bytes = self.read_bytes(path)?;
        Ok(String::from_utf8_lossy(&bytes).into_owned())
    }

    fn read_text_or_none(&self, path: &str) -> Option<String> {
        if !self.has_entry(path) {
            return None;
        }
        self.read_text(path).ok()
    }

    fn read_text_prefix(&self, path: &str, max_bytes: usize) -> Result<String, AperireError>;

    fn split_href(&self, href: &str) -> (String, Option<String>);

    fn extract_entry_path(&self, raw_path: &str) -> String {
        self.split_href(raw_path).0
    }

    fn trim_cache(&self, _max_bytes: usize) {}
}
