use crate::model::AperireError;
use crate::parser::archive::BookArchive;
use crate::parser::charset::{
    decode_lenient, decode_strict, detect_legacy_charset, has_utf8_bom,
    trim_incomplete_utf8_trailing_bytes,
};
use crate::parser::path_math::{normalize_path, safe_decode_url};
use crate::parser::xml_tree::parse_xml;
use crate::parser::zip_reader::ZipArchive;
use crate::parser::{FileSource, RandomAccessSource};
use encoding_rs::Encoding;
use sha1::{Digest, Sha1};
use std::collections::{HashMap, HashSet};
use std::fs::File;
use std::path::Path;
use std::sync::{Arc, LazyLock, Mutex, OnceLock};
use unicode_normalization::UnicodeNormalization;

const MAX_READABLE_ENTRY_SIZE: u64 = 50 * 1024 * 1024;
const MAX_ENTRY_CACHE_SIZE: usize = 4 * 1024 * 1024;
const DEFAULT_ARCHIVE_CACHE_BYTES: usize = 16 * 1024 * 1024;

const ENCRYPTION_XML_KEY: &str = "meta-inf/encryption.xml";
const IDPF_OBFUSCATION_URI: &str = "http://www.idpf.org/2008/embedding";
const ADOBE_OBFUSCATION_URI: &str = "http://ns.adobe.com/pdf/enc#RC";
const IDPF_OBFUSCATION_BYTES: usize = 1040;
const ADOBE_OBFUSCATION_BYTES: usize = 1024;

static XML_ENCODING_RE: LazyLock<regex::bytes::Regex> = LazyLock::new(|| {
    regex::bytes::Regex::new(r#"(?i)<\?xml[^>]+encoding=["']([^"']+)["']"#)
        .expect("valid XML encoding regex")
});
static HTML_META_CHARSET_RE: LazyLock<regex::bytes::Regex> = LazyLock::new(|| {
    regex::bytes::Regex::new(r#"(?i)<meta[^>]+charset=["']?([^"'>\s/]+)"#)
        .expect("valid HTML meta charset regex")
});
static HTML_META_CONTENT_TYPE_RE: LazyLock<regex::bytes::Regex> = LazyLock::new(|| {
    regex::bytes::Regex::new(r#"(?i)<meta[^>]+content=["'][^"']*charset=([^"';\s]+)"#)
        .expect("valid HTML content-type regex")
});

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum FontObfuscationAlgorithm {
    Idpf,
    Adobe,
}

struct EncryptionManifest {
    obfuscated_fonts: HashMap<String, FontObfuscationAlgorithm>,
    drm_entries: HashSet<String>,
}

struct IndexedEntry {
    path: String,
    zip_index: usize,
}

struct SimpleByteCache {
    map: HashMap<String, (Arc<Vec<u8>>, usize)>,
    order: std::collections::VecDeque<(String, usize)>,
    generation: usize,
    total_bytes: usize,
    max_bytes: usize,
}

impl SimpleByteCache {
    fn new(max_bytes: usize) -> Self {
        Self {
            map: HashMap::new(),
            order: std::collections::VecDeque::new(),
            generation: 0,
            total_bytes: 0,
            max_bytes,
        }
    }

    fn get(&self, key: &str) -> Option<Arc<Vec<u8>>> {
        self.map.get(key).map(|(v, _)| Arc::clone(v))
    }

    fn put(&mut self, key: String, val: Arc<Vec<u8>>) {
        if val.len() > MAX_ENTRY_CACHE_SIZE || self.max_bytes == 0 || self.map.contains_key(&key) {
            return;
        }
        self.generation = self.generation.wrapping_add(1);
        self.total_bytes += val.len();
        self.map.insert(key.clone(), (val, self.generation));
        self.order.push_back((key, self.generation));
        self.evict_to(self.max_bytes);
    }

    fn evict_to(&mut self, limit: usize) {
        if limit == 0 {
            self.map.clear();
            self.order.clear();
            self.total_bytes = 0;
            return;
        }
        while self.total_bytes > limit {
            let Some((oldest_key, entry_gen)) = self.order.pop_front() else {
                break;
            };
            if self
                .map
                .get(&oldest_key)
                .is_some_and(|entry| entry.1 == entry_gen)
                && let Some((removed, _)) = self.map.remove(&oldest_key)
            {
                self.total_bytes = self.total_bytes.saturating_sub(removed.len());
            }
        }
    }
}

pub struct EpubArchive {
    pub(crate) zip: ZipArchive,
    entry_index: HashMap<String, IndexedEntry>,
    ordered_paths: Vec<String>,
    has_encryption_xml: bool,
    encryption_manifest: OnceLock<EncryptionManifest>,
    unique_id: Mutex<Option<Option<String>>>,
    pub(crate) package_cache: OnceLock<Option<crate::parser::epub::metadata::EpubPackageInfo>>,
    pub(crate) cover_path_cache: OnceLock<Option<String>>,
    pub(crate) opf_path_cache: OnceLock<Option<String>>,
    cache: Mutex<SimpleByteCache>,
}

impl EpubArchive {
    pub fn open_file(path: &Path) -> Result<Self, AperireError> {
        let file = File::open(path).map_err(|e| AperireError::Io(e.to_string()))?;
        let source: Arc<dyn RandomAccessSource> = Arc::new(FileSource::from_file(file)?);
        Self::open_source(source)
    }

    pub fn open_source(source: Arc<dyn RandomAccessSource>) -> Result<Self, AperireError> {
        let zip = ZipArchive::open(source)?;
        let mut entry_index: HashMap<String, IndexedEntry> = HashMap::new();
        let mut ordered_paths = Vec::new();

        for (idx, ze) in zip.entries().iter().enumerate() {
            if ze.is_directory {
                continue;
            }
            let normalized = normalize_path(&ze.name);
            if normalized.is_empty() || is_system_noise_entry(&normalized) {
                continue;
            }
            let primary_key = to_index_key(&normalized);
            if let std::collections::hash_map::Entry::Vacant(slot) = entry_index.entry(primary_key)
            {
                slot.insert(IndexedEntry {
                    path: normalized.clone(),
                    zip_index: idx,
                });
                ordered_paths.push(normalized);
            }
            if !ze.uses_utf8 && ze.raw_name.iter().any(|&b| (b & 0x80) != 0) {
                for enc in [encoding_rs::GB18030, encoding_rs::SHIFT_JIS] {
                    if let Some(decoded) = decode_strict(&ze.raw_name, enc, false) {
                        let alt = normalize_path(&decoded);
                        if !alt.is_empty() && !is_system_noise_entry(&alt) {
                            entry_index
                                .entry(to_index_key(&alt))
                                .or_insert(IndexedEntry {
                                    path: alt,
                                    zip_index: idx,
                                });
                        }
                    }
                }
            }
        }

        let has_encryption_xml = entry_index.contains_key(ENCRYPTION_XML_KEY);
        Ok(Self {
            zip,
            entry_index,
            ordered_paths,
            has_encryption_xml,
            encryption_manifest: OnceLock::new(),
            unique_id: Mutex::new(None),
            package_cache: OnceLock::new(),
            cover_path_cache: OnceLock::new(),
            opf_path_cache: OnceLock::new(),
            cache: Mutex::new(SimpleByteCache::new(DEFAULT_ARCHIVE_CACHE_BYTES)),
        })
    }

    pub fn has_unsupported_drm(&self) -> bool {
        self.has_encryption_xml && !self.resolve_encryption_manifest().drm_entries.is_empty()
    }

    pub fn set_publication_unique_identifier(&self, raw_id: Option<&str>) {
        if let Some(id) = raw_id.map(str::trim).filter(|s| !s.is_empty())
            && let Ok(mut guard) = self.unique_id.lock()
        {
            *guard = Some(Some(id.to_owned()));
        }
    }

    pub fn list_entries(&self) -> &[String] {
        &self.ordered_paths
    }

    pub fn resolve_entry_path(&self, path: &str) -> Option<&str> {
        let key = entry_key(path);
        self.entry_index.get(&key).map(|e| e.path.as_str())
    }

    pub fn find_first_entry<F>(&self, predicate: F) -> Option<&str>
    where
        F: Fn(&str) -> bool,
    {
        self.ordered_paths
            .iter()
            .find(|p| predicate(p.as_str()))
            .map(String::as_str)
    }

    pub fn get_entry_size(&self, path: &str) -> u64 {
        let key = entry_key(path);
        self.entry_index
            .get(&key)
            .map(|e| self.zip.entries()[e.zip_index].uncompressed_size)
            .unwrap_or(0)
    }

    pub fn read_bytes_uncached(&self, path: &str) -> Result<Vec<u8>, AperireError> {
        self.read_bytes_vec(path, false)
    }

    pub(crate) fn read_bytes_vec(
        &self,
        path: &str,
        allow_cache: bool,
    ) -> Result<Vec<u8>, AperireError> {
        let key = entry_key(path);
        if allow_cache
            && let Ok(cache) = self.cache.lock()
            && let Some(hit) = cache.get(&key)
        {
            return Ok(Arc::try_unwrap(hit).unwrap_or_else(|shared| shared.as_ref().clone()));
        }
        let bytes = self.read_bytes_fresh(path)?;
        if allow_cache
            && bytes.len() <= MAX_ENTRY_CACHE_SIZE
            && let Ok(mut cache) = self.cache.lock()
        {
            cache.put(key, Arc::new(bytes.clone()));
        }
        Ok(bytes)
    }

    pub(crate) fn read_bytes_arc(&self, path: &str) -> Result<Arc<Vec<u8>>, AperireError> {
        let allow_cache = should_cache_static_entry(path);
        let key = entry_key(path);
        if allow_cache
            && let Ok(cache) = self.cache.lock()
            && let Some(hit) = cache.get(&key)
        {
            return Ok(hit);
        }
        let bytes = self.read_bytes_fresh(path)?;
        if allow_cache && bytes.len() <= MAX_ENTRY_CACHE_SIZE {
            let arc = Arc::new(bytes);
            if let Ok(mut cache) = self.cache.lock() {
                cache.put(key, Arc::clone(&arc));
            }
            return Ok(arc);
        }
        Ok(Arc::new(bytes))
    }

    fn read_bytes_fresh(&self, path: &str) -> Result<Vec<u8>, AperireError> {
        let key = entry_key(path);
        let indexed = self
            .entry_index
            .get(&key)
            .ok_or_else(|| AperireError::EntryNotFound(path.to_owned()))?;
        if self.has_encryption_xml
            && key != ENCRYPTION_XML_KEY
            && self
                .resolve_encryption_manifest()
                .drm_entries
                .contains(&key)
        {
            return Err(AperireError::DrmProtected(path.to_owned()));
        }
        let zip_entry = &self.zip.entries()[indexed.zip_index];
        let obfuscation = self.resolve_obfuscation_algorithm(&key);
        let raw = self
            .zip
            .read_entry_bytes(zip_entry, MAX_READABLE_ENTRY_SIZE)?;
        match obfuscation {
            Some(algo) => Ok(self.deobfuscate_font_bytes(&raw, algo)),
            None => Ok(raw),
        }
    }

    fn resolve_obfuscation_algorithm(&self, key: &str) -> Option<FontObfuscationAlgorithm> {
        if !self.has_encryption_xml || key == ENCRYPTION_XML_KEY {
            return None;
        }
        self.resolve_encryption_manifest()
            .obfuscated_fonts
            .get(key)
            .copied()
    }

    fn resolve_encryption_manifest(&self) -> &EncryptionManifest {
        self.encryption_manifest.get_or_init(|| {
            if !self.has_encryption_xml {
                return EncryptionManifest {
                    obfuscated_fonts: HashMap::new(),
                    drm_entries: HashSet::new(),
                };
            }
            let Some(xml) = self.read_raw_text_unobfuscated(ENCRYPTION_XML_KEY) else {
                return EncryptionManifest {
                    obfuscated_fonts: HashMap::new(),
                    drm_entries: HashSet::new(),
                };
            };
            let tree = parse_xml(&xml);
            let mut enc_nodes = Vec::new();
            tree.find_all_local("EncryptedData", &mut enc_nodes);

            let mut obfuscated_fonts = HashMap::new();
            let mut drm_entries = HashSet::new();
            for enc_data in enc_nodes {
                let algorithm = enc_data
                    .find_first_local("EncryptionMethod")
                    .and_then(|n| n.attr("Algorithm"))
                    .map(str::trim)
                    .unwrap_or("");
                let cipher_uri = enc_data
                    .find_first_local("CipherReference")
                    .and_then(|n| n.attr("URI"))
                    .map(str::trim)
                    .unwrap_or("");
                if cipher_uri.is_empty() {
                    continue;
                }
                let cleaned =
                    safe_decode_url(cipher_uri.replace('\\', "/").trim_start_matches('/'));
                let target_key = entry_key(&cleaned);
                if !self.entry_index.contains_key(&target_key) {
                    continue;
                }
                if algorithm.eq_ignore_ascii_case(IDPF_OBFUSCATION_URI) {
                    obfuscated_fonts.insert(target_key, FontObfuscationAlgorithm::Idpf);
                } else if algorithm.eq_ignore_ascii_case(ADOBE_OBFUSCATION_URI) {
                    obfuscated_fonts.insert(target_key, FontObfuscationAlgorithm::Adobe);
                } else {
                    drm_entries.insert(target_key);
                }
            }
            EncryptionManifest {
                obfuscated_fonts,
                drm_entries,
            }
        })
    }

    fn read_raw_text_unobfuscated(&self, key: &str) -> Option<String> {
        let indexed = self.entry_index.get(key)?;
        let raw = self
            .zip
            .read_entry_bytes(
                &self.zip.entries()[indexed.zip_index],
                MAX_READABLE_ENTRY_SIZE,
            )
            .ok()?;
        let text = decode_lenient(&raw, encoding_rs::UTF_8);
        Some(text.strip_prefix('\u{FEFF}').unwrap_or(&text).to_owned())
    }

    fn resolve_unique_identifier_raw(&self) -> Option<String> {
        if let Ok(guard) = self.unique_id.lock()
            && let Some(cached) = guard.as_ref()
        {
            return cached.clone();
        }
        let resolved = crate::parser::epub::metadata::locate_opf_path(self).and_then(|opf_path| {
            let opf_xml = self.read_raw_text_unobfuscated(&entry_key(&opf_path))?;
            let tree = parse_xml(&opf_xml);
            let pkg = tree.find_first_local("package")?;
            let unique_ref = pkg.attr("unique-identifier").map(str::trim);
            let mut ids = Vec::new();
            pkg.find_all_local("identifier", &mut ids);
            let matched = unique_ref.and_then(|ur| {
                ids.iter()
                    .find(|n| n.attr("id").is_some_and(|i| i.eq_ignore_ascii_case(ur)))
                    .copied()
            });
            matched
                .or_else(|| ids.first().copied())
                .map(|n| n.text().trim().to_owned())
                .filter(|s| !s.is_empty())
        });
        if let Ok(mut guard) = self.unique_id.lock() {
            *guard = Some(resolved.clone());
        }
        resolved
    }

    fn deobfuscate_font_bytes(&self, raw: &[u8], algo: FontObfuscationAlgorithm) -> Vec<u8> {
        let Some(unique_id) = self.resolve_unique_identifier_raw() else {
            return raw.to_vec();
        };
        let (key, max_bytes): (Vec<u8>, usize) = match algo {
            FontObfuscationAlgorithm::Idpf => {
                let stripped: String = unique_id.chars().filter(|c| !c.is_whitespace()).collect();
                let digest = Sha1::digest(stripped.as_bytes());
                (digest.to_vec(), IDPF_OBFUSCATION_BYTES)
            }
            FontObfuscationAlgorithm::Adobe => {
                let stripped = unique_id.trim();
                let body = if stripped.len() >= 9 && stripped[..9].eq_ignore_ascii_case("urn:uuid:")
                {
                    &stripped[9..]
                } else {
                    stripped
                };
                let hex: String = body.chars().filter(|c| c.is_ascii_hexdigit()).collect();
                if hex.len() < 32 {
                    return raw.to_vec();
                }
                let mut key = Vec::with_capacity(16);
                for idx in 0..16 {
                    let byte = u8::from_str_radix(&hex[idx * 2..idx * 2 + 2], 16).unwrap_or(0);
                    key.push(byte);
                }
                (key, ADOBE_OBFUSCATION_BYTES)
            }
        };
        if key.is_empty() {
            return raw.to_vec();
        }
        let mut out = raw.to_vec();
        let limit = out.len().min(max_bytes);
        for (i, b) in out.iter_mut().take(limit).enumerate() {
            *b ^= key[i % key.len()];
        }
        out
    }
}

impl BookArchive for EpubArchive {
    fn has_entry(&self, path: &str) -> bool {
        self.entry_index.contains_key(&entry_key(path))
    }

    fn read_bytes(&self, path: &str) -> Result<Vec<u8>, AperireError> {
        self.read_bytes_vec(path, should_cache_static_entry(path))
    }

    fn open_entry_stream(&self, path: &str) -> Result<crate::parser::AssetStream, AperireError> {
        let key = entry_key(path);
        if let Ok(cache) = self.cache.lock()
            && let Some(hit) = cache.get(&key)
        {
            return Ok(crate::parser::AssetStream::from_bytes(
                Arc::try_unwrap(hit).unwrap_or_else(|shared| shared.as_ref().clone()),
            ));
        }
        let indexed = self
            .entry_index
            .get(&key)
            .ok_or_else(|| AperireError::EntryNotFound(path.to_owned()))?;
        if self.has_encryption_xml
            && key != ENCRYPTION_XML_KEY
            && self
                .resolve_encryption_manifest()
                .drm_entries
                .contains(&key)
        {
            return Err(AperireError::DrmProtected(path.to_owned()));
        }
        if self.resolve_obfuscation_algorithm(&key).is_some() {
            return Ok(crate::parser::AssetStream::from_bytes(
                self.read_bytes(path)?,
            ));
        }
        let zip_entry = &self.zip.entries()[indexed.zip_index];
        self.zip
            .open_entry_stream(zip_entry, MAX_READABLE_ENTRY_SIZE)
    }

    fn read_text(&self, path: &str) -> Result<String, AperireError> {
        let raw = self.read_bytes_vec(path, should_cache_static_entry(path))?;
        decode_epub_bytes(path, &raw, false, false)
    }

    fn read_text_lenient(&self, path: &str) -> Result<String, AperireError> {
        let raw = self.read_bytes_arc(path)?;
        decode_epub_bytes(path, &raw, false, true)
    }

    fn read_text_prefix(&self, path: &str, max_bytes: usize) -> Result<String, AperireError> {
        let key = entry_key(path);
        if let Ok(cache) = self.cache.lock()
            && let Some(hit) = cache.get(&key)
        {
            let lim = hit.len().min(max_bytes);
            return decode_epub_bytes(path, &hit[..lim], true, false);
        }
        let indexed = self
            .entry_index
            .get(&key)
            .ok_or_else(|| AperireError::EntryNotFound(path.to_owned()))?;
        let raw = self
            .zip
            .read_entry_prefix(&self.zip.entries()[indexed.zip_index], max_bytes)?;
        decode_epub_bytes(path, &raw, true, false)
    }

    fn split_href(&self, href: &str) -> (String, Option<String>) {
        if href.is_empty() {
            return (String::new(), None);
        }
        let path_without_pipe = href.split('|').next().unwrap_or(href);
        let norm_base = normalize_path(path_without_pipe);
        if self.entry_index.contains_key(&to_index_key(&norm_base)) {
            return (norm_base, None);
        }
        let mut candidate = path_without_pipe;
        while let Some((file_part, _)) = candidate.rsplit_once('#') {
            let anchor_part = &path_without_pipe[file_part.len() + 1..];
            let norm_file = normalize_path(file_part);
            if self.entry_index.contains_key(&to_index_key(&norm_file)) {
                return (
                    norm_file,
                    (!anchor_part.is_empty()).then(|| anchor_part.to_owned()),
                );
            }
            candidate = file_part;
        }
        if let Some((file_part, anchor_part)) = path_without_pipe.rsplit_once('#') {
            (
                normalize_path(file_part),
                (!anchor_part.is_empty()).then(|| anchor_part.to_owned()),
            )
        } else {
            (norm_base, None)
        }
    }

    fn trim_cache(&self, max_bytes: usize) {
        if let Ok(mut cache) = self.cache.lock() {
            cache.evict_to(max_bytes);
        }
    }
}

fn should_cache_static_entry(path: &str) -> bool {
    let ext = path
        .rsplit_once('.')
        .map_or("", |(_, e)| e)
        .to_ascii_lowercase();
    !matches!(ext.as_str(), "xhtml" | "html" | "htm")
}

fn is_system_noise_entry(normalized: &str) -> bool {
    let file_name = normalized.rsplit_once('/').map_or(normalized, |(_, f)| f);
    normalized.to_ascii_lowercase().contains("__macosx")
        || file_name.starts_with("._")
        || file_name.to_ascii_lowercase().starts_with(".ds_store")
        || file_name.eq_ignore_ascii_case("thumbs.db")
        || file_name.eq_ignore_ascii_case("desktop.ini")
}

fn entry_key(path: &str) -> String {
    to_index_key(&normalize_path(path))
}

fn to_index_key(normalized_path: &str) -> String {
    if normalized_path.is_ascii() {
        normalized_path.to_ascii_lowercase()
    } else {
        normalized_path.nfc().collect::<String>().to_lowercase()
    }
}

pub(crate) fn decode_epub_bytes_pub(path: &str, raw: &[u8]) -> Result<String, AperireError> {
    decode_epub_bytes(path, raw, false, true)
}

fn decode_epub_bytes(
    path: &str,
    raw: &[u8],
    trim_trailing: bool,
    lenient: bool,
) -> Result<String, AperireError> {
    if raw.is_empty() {
        return Ok(String::new());
    }
    let utf8_len = if trim_trailing {
        trim_incomplete_utf8_trailing_bytes(raw)
    } else {
        raw.len()
    };
    if let Ok(decoded_utf8) = std::str::from_utf8(&raw[..utf8_len]) {
        let stripped = decoded_utf8
            .strip_prefix('\u{FEFF}')
            .unwrap_or(decoded_utf8);
        return Ok(stripped.to_owned());
    }

    let bom: Option<(&'static Encoding, usize)> = if has_utf8_bom(raw) {
        Some((encoding_rs::UTF_8, 3))
    } else if raw.len() >= 2 && raw[0] == 0xFE && raw[1] == 0xFF {
        Some((encoding_rs::UTF_16BE, 2))
    } else if raw.len() >= 2 && raw[0] == 0xFF && raw[1] == 0xFE {
        Some((encoding_rs::UTF_16LE, 2))
    } else {
        None
    };

    if let Some((enc, bom_len)) = bom
        && raw.len() > bom_len
        && let Some(decoded) = decode_strict(&raw[bom_len..], enc, trim_trailing)
    {
        return Ok(decoded);
    }

    let declared = detect_declared_encoding(raw);
    let sniffed = detect_legacy_charset(raw, trim_trailing, true).map(|k| k.encoding());
    let fallbacks: &[&'static Encoding] = if trim_trailing {
        &[encoding_rs::GB18030, encoding_rs::SHIFT_JIS]
    } else {
        &[
            encoding_rs::GB18030,
            encoding_rs::SHIFT_JIS,
            encoding_rs::BIG5,
            encoding_rs::EUC_JP,
            encoding_rs::EUC_KR,
        ]
    };

    let mut ordered: Vec<&'static Encoding> = Vec::with_capacity(fallbacks.len() + 2);
    for cand in [declared, sniffed].into_iter().flatten() {
        if cand != encoding_rs::UTF_8
            && bom.is_none_or(|(b, _)| b != cand)
            && !ordered.contains(&cand)
        {
            ordered.push(cand);
        }
    }
    for &fb in fallbacks {
        if bom.is_none_or(|(b, _)| b != fb) && !ordered.contains(&fb) {
            ordered.push(fb);
        }
    }
    for enc in ordered {
        if let Some(decoded) = decode_strict(raw, enc, trim_trailing) {
            return Ok(decoded);
        }
    }

    if lenient {
        let enc = bom
            .map(|(b, _)| b)
            .or(declared)
            .or(sniffed)
            .unwrap_or(encoding_rs::UTF_8);
        let offset = bom.filter(|(b, _)| *b == enc).map_or(0, |(_, l)| l);
        let decoded = decode_lenient(&raw[offset..], enc);
        return Ok(decoded
            .strip_prefix('\u{FEFF}')
            .unwrap_or(&decoded)
            .to_owned());
    }

    Err(AperireError::CorruptedContent(format!(
        "failed to decode EPUB entry '{path}' using strict charset waterfall"
    )))
}

fn detect_declared_encoding(raw: &[u8]) -> Option<&'static Encoding> {
    let sample = &raw[..raw.len().min(1024)];
    if sample.len() < 10 {
        return None;
    }
    let label = XML_ENCODING_RE
        .captures(sample)
        .or_else(|| HTML_META_CHARSET_RE.captures(sample))
        .or_else(|| HTML_META_CONTENT_TYPE_RE.captures(sample))?
        .get(1)?;
    let label = std::str::from_utf8(label.as_bytes()).ok()?.trim();
    Encoding::for_label(label.as_bytes())
}
