use aperire_core::parser::archive::BookArchive;
use aperire_core::parser::epub::archive::EpubArchive;
use aperire_core::parser::fb2::Fb2Archive;
use aperire_core::parser::mobi::binary::{HuffCdicDecoder, decompress_palmdoc};
use aperire_core::parser::zip_reader::{ZipArchive, ZipEntryPatch, ZipWriter, repackage_zip_file};
use aperire_core::parser::{MemorySource, RandomAccessSource};
use base64::Engine;
use sha1::{Digest, Sha1};
use std::io::Cursor;
use std::sync::Arc;

#[test]
fn palmdoc_decompresses_literals_spaces_and_backreferences() {
    // Literal "abc" + space-pair 0x80|'d' (" d") + backreference (distance 5, len 3 -> "abc")
    let mut encoded = Vec::new();
    encoded.extend_from_slice(b"abc");
    encoded.push(0x80 | b'd');
    // backreference: 0x8000 | (distance << 3) | (len - 3)
    let code: u16 = 0x8000 | (5u16 << 3);
    encoded.extend_from_slice(&code.to_be_bytes());
    let decoded = decompress_palmdoc(&encoded).expect("palmdoc decode");
    assert_eq!(decoded, b"abc dabc");
}

#[test]
fn huff_cdic_decodes_leaf_and_recursive_entries() {
    // Minimal HUFF + CDIC where 1-bit code 0 -> symbol 0 (leaf "Hi"), 1-bit code 1 -> symbol 1 (recursive -> symbol 0 + symbol 0)
    let mut huff = vec![0u8; 24 + 256 * 4 + 64 * 4];
    huff[0..4].copy_from_slice(b"HUFF");
    huff[8..12].copy_from_slice(&24u32.to_be_bytes()); // cache offset
    huff[12..16].copy_from_slice(&(24u32 + 256 * 4).to_be_bytes()); // base offset
    // cache table: 0..128 -> codelen=1, term=1 (0x80), value=0; 128..256 -> codelen=1, term=1, value=1
    for i in 0..256usize {
        let val = if i < 128 { 0u32 } else { 1u32 };
        let entry = (val << 9) | 0x80 | 1;
        let off = 24 + i * 4;
        huff[off..off + 4].copy_from_slice(&entry.to_be_bytes());
    }
    // CDIC: code_length = 4, 2 slices: idx 0 = "Hi" (leaf, bit 0x8000), idx 1 = 0b00_000000 (two 1-bit 0s -> "HiHi")
    let mut cdic = Vec::new();
    cdic.extend_from_slice(b"CDIC");
    cdic.extend_from_slice(&16u32.to_be_bytes()); // header len
    cdic.extend_from_slice(&2u32.to_be_bytes()); // num_phrases
    cdic.extend_from_slice(&4u32.to_be_bytes()); // code_length
    // offset table (2 entries * 2 bytes)
    let off0: u16 = 4; // right after 2*2 offset table
    let off1: u16 = 4 + 2 + 2; // after len(2) + "Hi"(2)
    cdic.extend_from_slice(&off0.to_be_bytes());
    cdic.extend_from_slice(&off1.to_be_bytes());
    // entry 0: leaf (0x8000 | 2), "Hi"
    cdic.extend_from_slice(&(0x8000u16 | 2).to_be_bytes());
    cdic.extend_from_slice(b"Hi");
    // entry 1: non-leaf (len=1 byte, bit 0x8000 = 0), data = 0x00 (8 zero bits -> 8x "Hi" if consumed? wait bitlen = len*8 = 8!)
    // Actually bitlen = 1 byte = 8 bits -> 8 symbols of 0 -> "Hi" x 8. Let's assert exact output!
    cdic.extend_from_slice(&1u16.to_be_bytes());
    cdic.push(0x00);

    let decoder = HuffCdicDecoder::new(&huff, &[cdic]).expect("huff/cdic init");
    // Input byte 0x80 -> first bit 1 (entry 1 -> 8x"Hi"), remaining 7 bits 0 (7x"Hi") => 15x "Hi"
    let out = decoder.decompress(&[0x80]).expect("huff/cdic decompress");
    assert_eq!(out, b"Hi".repeat(15));
}

#[test]
fn fb2_zip_with_windows1251_parses_metadata_chapters_and_cover() {
    let png_1x1 = base64::engine::general_purpose::STANDARD.encode([
        0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D, b'I', b'H', b'D',
        b'R', 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01, 0x08, 0x02, 0x00, 0x00, 0x00, 0x90,
        0x77, 0x53, 0xDE,
    ]);
    let xml_utf8 = format!(
        r##"<?xml version="1.0" encoding="windows-1251"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
  <description>
    <title-info>
      <genre>sf</genre>
      <author><first-name>Иван</first-name><last-name>Петров</last-name></author>
      <book-title>Звездный путь</book-title>
      <coverpage><image l:href="#cover.png"/></coverpage>
      <lang>ru</lang>
    </title-info>
  </description>
  <body>
    <section>
      <title><p>Глава 1</p></title>
      <p>Привет, мир!</p>
    </section>
  </body>
  <binary id="cover.png" content-type="image/png">{png_1x1}</binary>
</FictionBook>"##
    );
    let (cp1251_bytes, _, _) = encoding_rs::WINDOWS_1251.encode(&xml_utf8);

    let mut zip_buf = Vec::new();
    {
        let mut w = ZipWriter::new(Cursor::new(&mut zip_buf));
        w.write_deflated("book.fb2", cp1251_bytes.as_ref()).unwrap();
        w.finish().unwrap();
    }

    let source: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(zip_buf));
    let archive = Fb2Archive::open_source(source).expect("open fb2.zip");
    let parsed = archive.parse_book("Fallback");
    assert_eq!(parsed.title, "Звездный путь");
    assert_eq!(parsed.author.as_deref(), Some("Иван Петров"));
    assert_eq!(parsed.language.as_deref(), Some("ru"));
    assert!(parsed.cover_path.is_some());
    let cover = archive.read_cover_bytes().expect("cover bytes");
    assert!(cover.starts_with(&[0x89, b'P', b'N', b'G']));
    assert!(!parsed.chapters.is_empty());
}

#[test]
fn epub_deobfuscates_idpf_and_adobe_fonts() {
    let uid = "urn:uuid:12345678-1234-5678-9abc-def012345678";
    let orig_font: Vec<u8> = (0..1200u32).map(|i| (i % 251) as u8).collect();

    // IDPF key: SHA-1 of whitespace-stripped uid, XOR first 1040 bytes
    let idpf_key = Sha1::digest(uid.as_bytes());
    let mut idpf_obf = orig_font.clone();
    for i in 0..1040 {
        idpf_obf[i] ^= idpf_key[i % 20];
    }

    // Adobe key: 16 raw UUID bytes, XOR first 1024 bytes
    let adobe_key: [u8; 16] = [
        0x12, 0x34, 0x56, 0x78, 0x12, 0x34, 0x56, 0x78, 0x9a, 0xbc, 0xde, 0xf0, 0x12, 0x34, 0x56,
        0x78,
    ];
    let mut adobe_obf = orig_font.clone();
    for i in 0..1024 {
        adobe_obf[i] ^= adobe_key[i % 16];
    }

    let container = r#"<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"#;
    let opf = format!(
        r#"<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">{uid}</dc:identifier><dc:title>Font Test</dc:title></metadata><manifest><item id="f1" href="fonts/idpf.otf" media-type="font/otf"/><item id="f2" href="fonts/adobe.otf" media-type="font/otf"/></manifest><spine/></package>"#
    );
    let encryption = r#"<?xml version="1.0"?><encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
      <enc:EncryptedData><enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/><enc:CipherData><enc:CipherReference URI="OEBPS/fonts/idpf.otf"/></enc:CipherData></enc:EncryptedData>
      <enc:EncryptedData><enc:EncryptionMethod Algorithm="http://ns.adobe.com/pdf/enc#RC"/><enc:CipherData><enc:CipherReference URI="OEBPS/fonts/adobe.otf"/></enc:CipherData></enc:EncryptedData>
    </encryption>"#;

    let mut zip_buf = Vec::new();
    {
        let mut w = ZipWriter::new(Cursor::new(&mut zip_buf));
        w.write_stored("mimetype", b"application/epub+zip").unwrap();
        w.write_deflated("META-INF/container.xml", container.as_bytes())
            .unwrap();
        w.write_deflated("META-INF/encryption.xml", encryption.as_bytes())
            .unwrap();
        w.write_deflated("OEBPS/content.opf", opf.as_bytes())
            .unwrap();
        w.write_deflated("OEBPS/fonts/idpf.otf", &idpf_obf).unwrap();
        w.write_deflated("OEBPS/fonts/adobe.otf", &adobe_obf)
            .unwrap();
        w.finish().unwrap();
    }

    let source: Arc<dyn RandomAccessSource> = Arc::new(MemorySource::new(zip_buf));
    let archive = EpubArchive::open_source(source).expect("open epub");
    assert_eq!(
        archive.read_bytes("OEBPS/fonts/idpf.otf").unwrap(),
        orig_font
    );
    assert_eq!(
        archive.read_bytes("OEBPS/fonts/adobe.otf").unwrap(),
        orig_font
    );
}

#[test]
fn repackage_zip_preserves_untouched_entries_and_applies_patches() {
    let dir = std::env::temp_dir().join("aperire_zip_repackage_test");
    let _ = std::fs::create_dir_all(&dir);
    let src_path = dir.join("src.epub");
    let out_path = dir.join("out.epub");

    let mut buf = Vec::new();
    {
        let mut w = ZipWriter::new(Cursor::new(&mut buf));
        w.write_stored("mimetype", b"application/epub+zip").unwrap();
        w.write_deflated("META-INF/signatures.xml", b"<sig/>")
            .unwrap();
        w.write_deflated("OEBPS/content.opf", b"<package>old</package>")
            .unwrap();
        w.write_deflated("OEBPS/img.bin", &[42u8; 4096]).unwrap();
        w.finish().unwrap();
    }
    std::fs::write(&src_path, &buf).unwrap();

    let first = ZipEntryPatch {
        name: "mimetype".to_owned(),
        data: b"application/epub+zip".to_vec(),
        stored: true,
    };
    let rep = ZipEntryPatch {
        name: "OEBPS/content.opf".to_owned(),
        data: b"<package>new</package>".to_vec(),
        stored: false,
    };
    let add = ZipEntryPatch {
        name: "OEBPS/cover.jpg".to_owned(),
        data: vec![0xFF, 0xD8, 0xFF],
        stored: false,
    };

    repackage_zip_file(
        &src_path,
        &out_path,
        Some(&first),
        &["META-INF/signatures.xml".to_owned()],
        &[rep],
        &[add],
    )
    .expect("repackage zip");

    let out_bytes = std::fs::read(&out_path).unwrap();
    let zip = ZipArchive::open(Arc::new(MemorySource::new(out_bytes))).unwrap();
    assert_eq!(zip.entries()[0].name, "mimetype");
    assert_eq!(zip.entries()[0].compression_method, 0);
    assert!(zip.find_entry("META-INF/signatures.xml").is_none());
    assert_eq!(
        zip.read_entry_bytes(zip.find_entry("OEBPS/content.opf").unwrap(), 1024)
            .unwrap(),
        b"<package>new</package>"
    );
    assert_eq!(
        zip.read_entry_bytes(zip.find_entry("OEBPS/img.bin").unwrap(), 8192)
            .unwrap(),
        vec![42u8; 4096]
    );
    assert_eq!(
        zip.read_entry_bytes(zip.find_entry("OEBPS/cover.jpg").unwrap(), 1024)
            .unwrap(),
        vec![0xFF, 0xD8, 0xFF]
    );

    let _ = std::fs::remove_dir_all(&dir);
}
