# Aperire Documentation Portal

Welcome to the **Aperire** technical documentation. This portal provides an exhaustive reference to the system architecture, core subsystem designs, developer guides, and structural invariants across the Kotlin, Rust, and TypeScript layers.

---

## Documentation Index

### 1. Architecture

Core subsystem designs, lifecycle contracts, and structural invariants across the Kotlin, Rust, and TypeScript layers:

- [**System Overview**](architecture/overview.md) — High-level architecture, dependency rules, Kotlin/Rust responsibility split, layered contracts, and subsystem roles.
- [**Directory Structure**](architecture/directory-structure.md) — Multi-module package topology, `core/native/rust` workspace layout, package invariants, placement decision tree, and test mirroring.
- [**Book Ingestion & Parsers**](architecture/book-ingestion-and-parsers.md) — Rust `aperire-core` format engines (EPUB / MOBI / AZW3 / AZW / FB2 / TXT), Kotlin `BookArchive` / `TxtParser` UniFFI facades, unified `BookSessionPool`, and concurrent ingestion.
- [**TXT Pipeline**](architecture/txt-pipeline.md) — Rust `txt.rs` charset sniffing & two-tier chapter scoring, 64KB chunking, `TxtBookHandle` lock-free `pread` via `BookSessionPool`, and terminal structured HTML generation.
- [**Web Reader Engine**](architecture/web-reader-engine.md) — Persistent App Shell (`__aperire/shell.html` over `https://reader.aperire.local/`), Native page turns (`NativePageTurnController`), bounded `ChapterCache`, online streaming chapters, and monotonic generation epochs.
- [**Extension Engine**](architecture/extensions.md) — Neutral TypeScript Extension SDK, user-managed external HTTPS repositories, Rust `rquickjs` QuickJS sandbox with native `html5ever` bridges, OkHttp domain-whitelisted HTTP bridge, Keystore-encrypted cookies, and EPUB3 offline caching.
- [**Data Persistence & Database Architecture**](architecture/data-persistence.md) — 14-table Room v7 ER diagram (compact `metadataJson` payload, remote book bindings & chapter cache), schema migrations, content-addressed cover store, and dual-track progress.
- [**Cloud Synchronization & Convergence**](architecture/cloud-sync.md) — `.aperire` cold backups, multi-device convergence protocol, clock-drift guarded LWW, and Google Drive / OneDrive / WebDAV / S3-compatible sync & transfer queues.
- [**Design System & Motion**](architecture/design-system.md) — `:core:designsystem` MD3E dynamic color & Pure Dark OLED ramp, `ThemeReveal`, `MotionTokens`, `AperireIcons` codegen workflow, and core kit contracts.

### 2. Guides

- [**Extension Development Guide**](guides/extension-development.md) — Authoring, bundling, SHA-256 integrity hashing, and hosting external HTTPS extension repositories targeting `apiVersion = 1`.
- [**Personal Build with Full Google Drive Browsing**](personal-drive-build.md) — Building a personal signed APK with `drive.readonly` via your own Google Cloud OAuth project and GitHub Actions.

---

## Meta Documents

- [**README**](../README.md) ([简体中文](i18n/README.zh-CN.md) · [繁體中文](i18n/README.zh-TW.md) · [日本語](i18n/README.ja.md)) — Project overview, feature showcase, and quick start.
- [**AGENTS.md**](../AGENTS.md) — AI coding agent rules, architectural invariants, and verification boundaries.
- [**CONTRIBUTING.md**](../.github/CONTRIBUTING.md) — Contribution workflow, code conventions, and pull request procedures.
