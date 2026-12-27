use aperire_domain::{AperireError, CORE_PROTOCOL_VERSION, ParserVersions};
use aperire_parser::{ChunkedAssetStream, MemorySource, RandomAccessSource};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::{Arc, Mutex};
use thiserror::Error;

uniffi::setup_scaffolding!();

#[derive(Debug, Error, uniffi::Error)]
pub enum AperireFfiError {
    #[error("unsupported format: {message}")]
    UnsupportedFormat { message: String },
    #[error("drm protected: {message}")]
    DrmProtected { message: String },
    #[error("corrupted content: {message}")]
    CorruptedContent { message: String },
    #[error("entry not found: {message}")]
    EntryNotFound { message: String },
    #[error("io error: {message}")]
    Io { message: String },
    #[error("cancelled")]
    Cancelled,
    #[error("internal panic: {message}")]
    InternalPanic { message: String },
}

impl From<AperireError> for AperireFfiError {
    fn from(value: AperireError) -> Self {
        match value {
            AperireError::UnsupportedFormat(message) => Self::UnsupportedFormat { message },
            AperireError::DrmProtected(message) => Self::DrmProtected { message },
            AperireError::CorruptedContent(message) => Self::CorruptedContent { message },
            AperireError::EntryNotFound(message) => Self::EntryNotFound { message },
            AperireError::Io(message) => Self::Io { message },
            AperireError::Cancelled => Self::Cancelled,
        }
    }
}

fn guard_ffi<T, F>(f: F) -> Result<T, AperireFfiError>
where
    F: FnOnce() -> Result<T, AperireFfiError>,
{
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(res) => res,
        Err(payload) => {
            let message = if let Some(s) = payload.downcast_ref::<&str>() {
                (*s).to_owned()
            } else if let Some(s) = payload.downcast_ref::<String>() {
                s.clone()
            } else {
                "unknown panic".to_owned()
            };
            Err(AperireFfiError::InternalPanic { message })
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct CoreVersions {
    pub protocol_version: u32,
    pub core_version: String,
    pub epub_parser_version: u32,
    pub mobi_parser_version: u32,
    pub fb2_parser_version: u32,
    pub txt_parser_version: u32,
}

#[uniffi::export]
pub fn get_core_versions() -> CoreVersions {
    CoreVersions {
        protocol_version: CORE_PROTOCOL_VERSION,
        core_version: env!("CARGO_PKG_VERSION").to_owned(),
        epub_parser_version: ParserVersions::EPUB,
        mobi_parser_version: ParserVersions::MOBI,
        fb2_parser_version: ParserVersions::FB2,
        txt_parser_version: ParserVersions::TXT,
    }
}

/// Chunked pull handle for streaming WebView asset responses without whole-file FFI copies.
#[derive(uniffi::Object)]
pub struct AssetStreamHandle {
    inner: Mutex<Option<ChunkedAssetStream>>,
}

#[uniffi::export]
impl AssetStreamHandle {
    #[uniffi::constructor]
    pub fn from_bytes(bytes: Vec<u8>) -> Arc<Self> {
        let len = bytes.len() as u64;
        let src: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(bytes));
        Arc::new(Self {
            inner: Mutex::new(Some(ChunkedAssetStream::new(src, 0, len))),
        })
    }

    pub fn remaining_bytes(&self) -> Result<u64, AperireFfiError> {
        guard_ffi(|| {
            let guard = self.inner.lock().map_err(|_| AperireFfiError::InternalPanic {
                message: "asset stream lock poisoned".to_owned(),
            })?;
            Ok(guard.as_ref().map_or(0, ChunkedAssetStream::remaining_bytes))
        })
    }

    pub fn next_chunk(&self, max_bytes: u32) -> Result<Vec<u8>, AperireFfiError> {
        guard_ffi(|| {
            let mut guard = self.inner.lock().map_err(|_| AperireFfiError::InternalPanic {
                message: "asset stream lock poisoned".to_owned(),
            })?;
            let Some(stream) = guard.as_mut() else {
                return Ok(Vec::new());
            };
            stream.next_chunk(max_bytes as usize).map_err(Into::into)
        })
    }

    pub fn close(&self) {
        if let Ok(mut guard) = self.inner.lock() {
            *guard = None;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ffi_guard_converts_panic_into_error() {
        let err = guard_ffi::<(), _>(|| panic!("boom")).unwrap_err();
        assert!(matches!(err, AperireFfiError::InternalPanic { message } if message == "boom"));
    }

    #[test]
    fn asset_stream_handle_chunks_and_closes_cleanly() {
        let handle = AssetStreamHandle::from_bytes(b"aperire-stream".to_vec());
        assert_eq!(handle.remaining_bytes().unwrap(), 14);
        assert_eq!(handle.next_chunk(7).unwrap(), b"aperire");
        assert_eq!(handle.next_chunk(16).unwrap(), b"-stream");
        assert!(handle.next_chunk(16).unwrap().is_empty());
        handle.close();
        assert_eq!(handle.remaining_bytes().unwrap(), 0);
    }
}
