#!/usr/bin/env python3
"""Emit a concise Markdown APK size & composition breakdown for GitHub Step Summary."""

from __future__ import annotations

import argparse
import os
import struct
import sys
import zipfile
from collections import defaultdict

PAGE_ALIGN_16KB = 16384
ELF_MAGIC = b"\x7fELF"
PT_LOAD = 1
REQUIRED_64BIT_ABIS = ("arm64-v8a", "x86_64")


CATEGORIES = (
    "DEX",
    "Resources & Manifest",
    "Web Reader Assets",
    "Other Assets",
    "Native Libraries",
    "Kotlin / META-INF / Other",
)


def classify(name: str) -> str:
    if name.endswith(".dex"):
        return "DEX"
    if name == "resources.arsc" or name == "AndroidManifest.xml" or name.startswith("res/"):
        return "Resources & Manifest"
    if name.startswith("assets/reader/"):
        return "Web Reader Assets"
    if name.startswith("assets/"):
        return "Other Assets"
    if name.startswith("lib/"):
        return "Native Libraries"
    return "Kotlin / META-INF / Other"


def fmt_size(num_bytes: int) -> str:
    if num_bytes >= 1024 * 1024:
        return f"{num_bytes / (1024 * 1024):.2f} MB"
    if num_bytes >= 1024:
        return f"{num_bytes / 1024:.1f} KB"
    return f"{num_bytes} B"


def inspect_elf_load_alignment(elf_bytes: bytes) -> tuple[bool, int]:
    """Return (is_elf, min_pt_load_p_align) for an ELF32 or ELF64 shared library."""
    if len(elf_bytes) < 64 or elf_bytes[:4] != ELF_MAGIC:
        return False, 0
    ei_class = elf_bytes[4]
    ei_data = elf_bytes[5]
    endian = "<" if ei_data == 1 else ">"
    if ei_class == 2:
        # ELF64: e_phoff @ 32 (Q), e_phentsize @ 54 (H), e_phnum @ 56 (H)
        e_phoff = struct.unpack_from(f"{endian}Q", elf_bytes, 32)[0]
        e_phentsize, e_phnum = struct.unpack_from(f"{endian}HH", elf_bytes, 54)
        align_offset, align_fmt = 48, f"{endian}Q"
    elif ei_class == 1:
        # ELF32: e_phoff @ 28 (I), e_phentsize @ 42 (H), e_phnum @ 44 (H)
        e_phoff = struct.unpack_from(f"{endian}I", elf_bytes, 28)[0]
        e_phentsize, e_phnum = struct.unpack_from(f"{endian}HH", elf_bytes, 42)
        align_offset, align_fmt = 28, f"{endian}I"
    else:
        return False, 0

    min_align: int | None = None
    for idx in range(e_phnum):
        off = e_phoff + idx * e_phentsize
        if off + align_offset + struct.calcsize(align_fmt) > len(elf_bytes):
            break
        p_type = struct.unpack_from(f"{endian}I", elf_bytes, off)[0]
        if p_type != PT_LOAD:
            continue
        p_align = struct.unpack_from(align_fmt, elf_bytes, off + align_offset)[0]
        min_align = p_align if min_align is None else min(min_align, p_align)
    return True, (min_align or 0)


def build_report(apk_path: str, title: str, require_16kb: bool = False) -> tuple[str, list[str]]:
    total_apk_bytes = os.path.getsize(apk_path)
    compressed_by_cat: dict[str, int] = defaultdict(int)
    raw_by_cat: dict[str, int] = defaultdict(int)
    entries: list[tuple[int, int, str]] = []
    so_alignments: list[tuple[str, int, int, int]] = []
    alignment_failures: list[str] = []

    with zipfile.ZipFile(apk_path, "r") as zf:
        for info in zf.infolist():
            if info.is_dir():
                continue
            cat = classify(info.filename)
            compressed_by_cat[cat] += info.compress_size
            raw_by_cat[cat] += info.file_size
            entries.append((info.compress_size, info.file_size, info.filename))
            if info.filename.startswith("lib/") and info.filename.endswith(".so"):
                is_elf, min_align = inspect_elf_load_alignment(zf.read(info.filename))
                if is_elf:
                    so_alignments.append((info.filename, info.compress_size, info.file_size, min_align))
                    parts = info.filename.split("/")
                    abi = parts[1] if len(parts) >= 3 else ""
                    if require_16kb and abi in REQUIRED_64BIT_ABIS and min_align < PAGE_ALIGN_16KB:
                        alignment_failures.append(
                            f"{info.filename}: PT_LOAD min p_align=0x{min_align:x} (< 0x{PAGE_ALIGN_16KB:x})"
                        )

    total_compressed = sum(compressed_by_cat.values()) or 1
    lines = [
        f"### {title}",
        "",
        f"- **File**: `{os.path.basename(apk_path)}`",
        f"- **Total APK Size**: **{fmt_size(total_apk_bytes)}** (`{total_apk_bytes:,}` bytes)",
        "",
        "| Category | Compressed | Uncompressed | Share |",
        "| :--- | ---: | ---: | ---: |",
    ]
    for cat in CATEGORIES:
        comp = compressed_by_cat[cat]
        raw = raw_by_cat[cat]
        if comp == 0 and raw == 0:
            continue
        pct = (comp / total_compressed) * 100.0
        lines.append(f"| {cat} | {fmt_size(comp)} | {fmt_size(raw)} | {pct:.1f}% |")

    if so_alignments:
        lines.extend(
            [
                "",
                "| Native Library | Compressed | Uncompressed | PT_LOAD Align |",
                "| :--- | ---: | ---: | ---: |",
            ]
        )
        for name, comp, raw, min_align in sorted(so_alignments):
            status = "16KB OK" if min_align >= PAGE_ALIGN_16KB else f"0x{min_align:x}"
            lines.append(f"| `{name}` | {fmt_size(comp)} | {fmt_size(raw)} | {status} |")

    entries.sort(key=lambda item: item[0], reverse=True)
    top_entries = entries[:5]
    if top_entries:
        lines.extend(
            [
                "",
                "<details>",
                "<summary>Top 5 largest entries in APK</summary>",
                "",
                "| Entry | Compressed | Uncompressed |",
                "| :--- | ---: | ---: |",
            ]
        )
        for comp, raw, name in top_entries:
            lines.append(f"| `{name}` | {fmt_size(comp)} | {fmt_size(raw)} |")
        lines.append("</details>")

    lines.append("")
    return "\n".join(lines), alignment_failures


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate Markdown APK size breakdown.")
    parser.add_argument("apk_path", help="Path to the .apk file")
    parser.add_argument("--title", default="Release APK Size Breakdown", help="Markdown section title")
    parser.add_argument(
        "--require-16kb",
        action="store_true",
        help="Fail with non-zero exit if any 64-bit native .so PT_LOAD segment is under 16KB aligned.",
    )
    args = parser.parse_args()

    if not os.path.isfile(args.apk_path):
        print(f"APK not found: {args.apk_path}", file=sys.stderr)
        return 1

    report, failures = build_report(args.apk_path, args.title, require_16kb=args.require_16kb)
    print(report)
    if failures:
        print("16KB ELF page alignment check FAILED:", file=sys.stderr)
        for failure in failures:
            print(f"  - {failure}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
