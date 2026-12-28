pub mod archive;
pub mod charset;
pub mod chinese;
mod chinese_tables;
pub mod epub;
pub mod fb2;
pub mod html_dom;
pub mod image_header;
pub mod mobi;
pub mod opentype;
pub mod path_math;
pub mod pipeline;
pub mod search;
pub mod txt;
pub mod word_counter;
pub mod xml_tree;
pub mod zip_reader;

use aperire_domain::AperireError;
use std::fs::File;
use std::io;
use std::sync::Arc;

/// Thread-safe, lock-free positional random access source for books (files, dup'd SAF OwnedFd, or in-memory slices).
pub trait RandomAccessSource: Send + Sync {
    fn len(&self) -> u64;

    fn is_empty(&self) -> bool {
        self.len() == 0
    }

    fn read_at(&self, offset: u64, buf: &mut [u8]) -> Result<usize, AperireError>;

    fn read_range(&self, offset: u64, len: usize) -> Result<Vec<u8>, AperireError> {
        let total = self.len();
        if offset >= total || len == 0 {
            return Ok(Vec::new());
        }
        let available = (total - offset).min(len as u64) as usize;
        let mut out = vec![0u8; available];
        let mut filled = 0;
        while filled < available {
            let n = self.read_at(offset + filled as u64, &mut out[filled..])?;
            if n == 0 {
                break;
            }
            filled += n;
        }
        out.truncate(filled);
        Ok(out)
    }
}

pub struct MemorySource {
    bytes: Arc<[u8]>,
}

impl MemorySource {
    pub fn new(bytes: impl Into<Arc<[u8]>>) -> Self {
        Self {
            bytes: bytes.into(),
        }
    }
}

impl RandomAccessSource for MemorySource {
    fn len(&self) -> u64 {
        self.bytes.len() as u64
    }

    fn read_at(&self, offset: u64, buf: &mut [u8]) -> Result<usize, AperireError> {
        let Ok(start) = usize::try_from(offset) else {
            return Ok(0);
        };
        if start >= self.bytes.len() || buf.is_empty() {
            return Ok(0);
        }
        let n = (self.bytes.len() - start).min(buf.len());
        buf[..n].copy_from_slice(&self.bytes[start..start + n]);
        Ok(n)
    }
}

pub struct FileSource {
    file: File,
    len: u64,
}

impl FileSource {
    pub fn from_file(file: File) -> Result<Self, AperireError> {
        let len = file
            .metadata()
            .map_err(|e| AperireError::Io(e.to_string()))?
            .len();
        Ok(Self { file, len })
    }

    /// Takes ownership of a Unix file descriptor (caller must `dup()` / `detachFd()` first).
    #[cfg(unix)]
    pub fn from_raw_fd(fd: i32) -> Result<Self, AperireError> {
        use std::os::unix::io::FromRawFd;
        if fd < 0 {
            return Err(AperireError::Io(format!("invalid file descriptor: {fd}")));
        }
        // SAFETY: Caller transfers exclusive ownership of a freshly dup'd / detached fd.
        let file = unsafe { File::from_raw_fd(fd) };
        Self::from_file(file)
    }
}

impl RandomAccessSource for FileSource {
    fn len(&self) -> u64 {
        self.len
    }

    fn read_at(&self, offset: u64, buf: &mut [u8]) -> Result<usize, AperireError> {
        platform_read_at(&self.file, offset, buf).map_err(|e| AperireError::Io(e.to_string()))
    }
}

#[cfg(unix)]
fn platform_read_at(file: &File, offset: u64, buf: &mut [u8]) -> io::Result<usize> {
    use std::os::unix::fs::FileExt;
    file.read_at(buf, offset)
}

#[cfg(windows)]
fn platform_read_at(file: &File, offset: u64, buf: &mut [u8]) -> io::Result<usize> {
    use std::os::windows::fs::FileExt;
    file.seek_read(buf, offset)
}

/// Chunked pull stream used to feed platform WebView asset responses without whole-file FFI copies.
pub struct ChunkedAssetStream {
    source: Arc<dyn RandomAccessSource>,
    offset: u64,
    end: u64,
}

impl ChunkedAssetStream {
    pub fn new(source: Arc<dyn RandomAccessSource>, start: u64, length: u64) -> Self {
        let total = source.len();
        let clamped_start = start.min(total);
        let clamped_end = clamped_start.saturating_add(length).min(total);
        Self {
            source,
            offset: clamped_start,
            end: clamped_end,
        }
    }

    pub fn remaining_bytes(&self) -> u64 {
        self.end.saturating_sub(self.offset)
    }

    pub fn next_chunk(&mut self, max_bytes: usize) -> Result<Vec<u8>, AperireError> {
        let remaining = self.remaining_bytes();
        if remaining == 0 || max_bytes == 0 {
            return Ok(Vec::new());
        }
        let to_read = (remaining as usize).min(max_bytes);
        let chunk = self.source.read_range(self.offset, to_read)?;
        self.offset = self.offset.saturating_add(chunk.len() as u64);
        Ok(chunk)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn chunked_stream_reads_bounded_window_without_overrun() {
        let src: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(b"0123456789abcdef".as_slice()));
        let mut stream = ChunkedAssetStream::new(src, 4, 7);
        assert_eq!(stream.remaining_bytes(), 7);
        assert_eq!(stream.next_chunk(3).unwrap(), b"456");
        assert_eq!(stream.next_chunk(10).unwrap(), b"789a");
        assert_eq!(stream.remaining_bytes(), 0);
        assert!(stream.next_chunk(4).unwrap().is_empty());
    }
}
