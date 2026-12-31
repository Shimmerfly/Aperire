pub mod archive;
pub mod bundle_wire;
pub mod charset;
pub mod chinese;
mod chinese_tables;
pub mod epub;
pub mod export;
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

pub fn contains_ascii_ci(haystack: &[u8], needle: &[u8]) -> bool {
    if needle.is_empty() {
        return true;
    }
    if needle.len() > haystack.len() {
        return false;
    }
    let b0 = needle[0];
    let mut pos = 0usize;
    let last = haystack.len() - needle.len();
    while pos <= last {
        let found = if b0.is_ascii_alphabetic() {
            memchr::memchr2(
                b0.to_ascii_lowercase(),
                b0.to_ascii_uppercase(),
                &haystack[pos..=last],
            )
        } else {
            memchr::memchr(b0, &haystack[pos..=last])
        };
        let Some(rel) = found else {
            return false;
        };
        let idx = pos + rel;
        if haystack[idx..idx + needle.len()].eq_ignore_ascii_case(needle) {
            return true;
        }
        pos = idx + 1;
    }
    false
}

use crate::model::AperireError;
use flate2::read::DeflateDecoder;
use std::fs::File;
use std::io::{self, BufReader, Read};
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

pub struct SliceSource<'a>(&'a [u8]);

impl<'a> SliceSource<'a> {
    pub fn new(bytes: &'a [u8]) -> Self {
        Self(bytes)
    }
}

impl RandomAccessSource for SliceSource<'_> {
    fn len(&self) -> u64 {
        self.0.len() as u64
    }

    fn read_at(&self, offset: u64, buf: &mut [u8]) -> Result<usize, AperireError> {
        let Ok(start) = usize::try_from(offset) else {
            return Ok(0);
        };
        if start >= self.0.len() || buf.is_empty() {
            return Ok(0);
        }
        let n = (self.0.len() - start).min(buf.len());
        buf[..n].copy_from_slice(&self.0[start..start + n]);
        Ok(n)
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

/// `std::io::Read` adapter over a bounded slice of `RandomAccessSource`.
pub struct RandomAccessReader {
    source: Arc<dyn RandomAccessSource>,
    offset: u64,
    end: u64,
}

impl RandomAccessReader {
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
}

impl Read for RandomAccessReader {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        let remaining = self.end.saturating_sub(self.offset);
        if remaining == 0 || buf.is_empty() {
            return Ok(0);
        }
        let to_read = (remaining as usize).min(buf.len());
        let n = self
            .source
            .read_at(self.offset, &mut buf[..to_read])
            .map_err(|e| io::Error::other(e.to_string()))?;
        self.offset = self.offset.saturating_add(n as u64);
        Ok(n)
    }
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

pub struct DeflateAssetStream {
    decoder: Box<DeflateDecoder<BufReader<RandomAccessReader>>>,
    produced_bytes: u64,
    max_bytes: u64,
    declared_uncompressed: u64,
    eof: bool,
}

impl DeflateAssetStream {
    pub fn new(
        source: Arc<dyn RandomAccessSource>,
        compressed_offset: u64,
        compressed_len: u64,
        declared_uncompressed: u64,
        max_bytes: u64,
    ) -> Self {
        let reader = RandomAccessReader::new(source, compressed_offset, compressed_len);
        let buffered = BufReader::with_capacity(32 * 1024, reader);
        Self {
            decoder: Box::new(DeflateDecoder::new(buffered)),
            produced_bytes: 0,
            max_bytes,
            declared_uncompressed,
            eof: false,
        }
    }

    pub fn remaining_bytes(&self) -> u64 {
        if self.eof {
            0
        } else {
            self.declared_uncompressed
                .saturating_sub(self.produced_bytes)
        }
    }

    pub fn next_chunk(&mut self, max_bytes: usize) -> Result<Vec<u8>, AperireError> {
        if self.eof || max_bytes == 0 {
            return Ok(Vec::new());
        }
        let cap = max_bytes.min(512 * 1024);
        let mut out = vec![0u8; cap];
        let mut filled = 0usize;
        while filled < cap {
            let n = self.decoder.read(&mut out[filled..]).map_err(|e| {
                AperireError::CorruptedContent(format!("deflate stream error: {e}"))
            })?;
            if n == 0 {
                self.eof = true;
                break;
            }
            filled += n;
            self.produced_bytes = self.produced_bytes.saturating_add(n as u64);
            if self.produced_bytes > self.max_bytes {
                self.eof = true;
                return Err(AperireError::CorruptedContent(format!(
                    "decompressed asset stream exceeds limit ({})",
                    self.max_bytes
                )));
            }
        }
        out.truncate(filled);
        Ok(out)
    }
}

pub enum AssetStream {
    Slice(ChunkedAssetStream),
    Deflate(DeflateAssetStream),
}

impl AssetStream {
    pub fn from_bytes(bytes: Vec<u8>) -> Self {
        let len = bytes.len() as u64;
        let src: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(bytes));
        Self::Slice(ChunkedAssetStream::new(src, 0, len))
    }

    pub fn from_slice(source: Arc<dyn RandomAccessSource>, start: u64, length: u64) -> Self {
        Self::Slice(ChunkedAssetStream::new(source, start, length))
    }

    pub fn from_deflate(
        source: Arc<dyn RandomAccessSource>,
        compressed_offset: u64,
        compressed_len: u64,
        declared_uncompressed: u64,
        max_bytes: u64,
    ) -> Self {
        Self::Deflate(DeflateAssetStream::new(
            source,
            compressed_offset,
            compressed_len,
            declared_uncompressed,
            max_bytes,
        ))
    }

    pub fn remaining_bytes(&self) -> u64 {
        match self {
            Self::Slice(s) => s.remaining_bytes(),
            Self::Deflate(d) => d.remaining_bytes(),
        }
    }

    pub fn next_chunk(&mut self, max_bytes: usize) -> Result<Vec<u8>, AperireError> {
        match self {
            Self::Slice(s) => s.next_chunk(max_bytes),
            Self::Deflate(d) => d.next_chunk(max_bytes),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn chunked_stream_reads_bounded_window_without_overrun() {
        let src: Arc<dyn RandomAccessSource> =
            Arc::new(MemorySource::new(b"0123456789abcdef".as_slice()));
        let mut stream = ChunkedAssetStream::new(src, 4, 7);
        assert_eq!(stream.remaining_bytes(), 7);
        assert_eq!(stream.next_chunk(3).unwrap(), b"456");
        assert_eq!(stream.next_chunk(10).unwrap(), b"789a");
        assert_eq!(stream.remaining_bytes(), 0);
        assert!(stream.next_chunk(4).unwrap().is_empty());
    }
}
