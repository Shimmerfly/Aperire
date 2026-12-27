# Aperire Cross-Platform Schema & Protocol Freeze (Phase 0)

本目录定义全平台共享的数据契约基线，作为 Android (Room)、Apple (GRDB.swift)、Windows (SQLite) 与 Rust 计算核的唯一对齐规范。

## 1. Canonical SQLite Schema (`canonical-v7.sql`)

- **当前冻结版本**：`v7`（与 `core/data/schemas/com.dollchestra.aperire.data.db.AppDatabase/7.json` 严格一致，共 13 张表）。
- **核心不变量**：
  - 书目身份（`books.bookUuid`）与媒体来源（`book_sources` 1:0..1）解耦。
  - 多锚点 TOC（单物理 Spine 文件内含多个 `#anchor`）只对应一条共享 `chapters` 行（`anchorId = NULL`），子节通过 `book_manifests.tocJson` 的 `targetChapterIndex` + `targetAnchor` 映射。
  - 所有平台打开连接时必须启用 `PRAGMA foreign_keys = ON;` 与 WAL 日志模式。
  - 任何后续 Schema 变更必须递增版本号并提供非破坏性迁移，同步更新 Room Schema JSON 与本目录的 `canonical-vN.sql`。

## 2. Parser & Terminal HTML Contract

- **ParserVersions**（与 `core/domain/.../ParserVersions.kt` 一致）：`EPUB = 1`、`MOBI = 1`、`FB2 = 1`、`TXT = 1`、`REMOTE_CHAPTER_SANITIZER = 1`。
- **终端输出契约**：所有格式经解析管线输出的章节载荷必须直接符合 `ChapterBundlePayload`：
  - `chapterIndex`、`externalCssUrls`、`inlineCss`、`bodyClasses`、`sectionHtml`（根元素 `<section class="mr-chapter" ...>`）、`isFixedLayout`、`viewportWidth`、`viewportHeight`。
- **Web Reader 虚拟源**：`https://reader.aperire.local/`（App Shell `/__aperire/shell.html`、字体 `/__aperire/fonts/`、书籍资源 `/books/{bookUuid}/...`），沿用 `ConfigureBook` + `Navigate` 持久 Shell 协议。
- **跨端回归基线**：详见 `core-rust/tests/fixtures/` 与 `core-rust/tests/golden/`。
