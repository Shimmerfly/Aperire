# 数据持久化与存储体系 (Data Persistence & Storage Architecture)

[← 返回架构总览](overview.md)

本文档详述 **Aperire** 的核心数据持久层与存储体系，围绕 **“书目档案（Work-First SSOT）与多形态阅读源解耦”** 架构构建，涵盖 14 张 Room 物理实体表（含远程书源绑定与章节缓存）、内容寻址封面库（`covers/{coverHash}.webp`）、历史指纹表（`book_fingerprints`）、双轨阅读进度、删除墓碑（`book_tombstones`）、硬件级凭证与 Cookie 加密（`CryptoEngine`）以及统一 `.aperire` 备份与多端云同步底座。

---

## 1. 核心架构不变量

1. **书目即一等公民（Work-First SSOT）**：`books` 表仅表达书目档案本身（稳定 `bookUuid`、书架意图 `shelfState`、主标题/作者聚合、封面资产、阅读快照与紧凑 `metadataJson` 出版元数据载荷），彻底脱离本地物理文件生命周期。
2. **阅读行为永不随源文件蒸发**：`reading_progress`、`reading_history`、`bookmarks`、`book_category_cross_ref` 均归属书目档案 `books(id)`，且历史与书签在落库时固化章节标题快照。释放本地缓存、移出书架（归档）、换版本或无源文件恢复 `.aperire` 备份时，全部记录与封面 100% 完整保留。
3. **阅读源即插拔附件（`book_sources`）**：本地沙箱文件、SAF 原位引用、Google Drive、OneDrive、WebDAV、S3 兼容存储及外部扩展在线书源统一抽象在 `book_sources`（1:0..1 伴生表）中；`chapters` 与 `book_manifests` 属于当前已挂载源的可重建解析缓存，远程作品的追踪状态与在线章节缓存则由 `remote_book_bindings` 与 `remote_chapter_cache` 按 `bookUuid` 关联托管。
4. **意图与可用性正交**：
   - 书架意图：`ShelfState`（`ON_SHELF` / `ARCHIVED`）
   - 源可用性：`SourceAvailability`（`READY_LOCAL` / `REMOTE_AVAILABLE` / `MISSING_LOCAL` / `UNATTACHED`）
5. **双键身份对齐**：全局同步与备份以不可变 `bookUuid` 为一级主键，同时通过 `book_fingerprints` 持久化每本书绑定过的全部物理 `fileHash`，支撑重扫自动复活、跨版本手动关联（`attachLocalSourceToBook`）与跨设备双生体确定性归并。
6. **内容寻址封面库**：所有封面统一规范化编码并提交至 `covers/{coverHash}.webp`，按数据库引用计数安全回收无引用文件，支撑 `.aperire` 备份打包与云同步按哈希差量传输。
7. **用户显式编辑优先（`editedFields`）**：用户手动编辑过的元数据字段在 `BookMetadataPayload.editedFields` 中登记，`metadataUpdatedAt` LWW 同步与导入回填均优先尊重该标记，避免后续文件重扫或跨端空值互补覆盖用户修改。

---

## 2. 数据库 ER 拓扑图（14 张实体表 · Room v6）

> Schema 导出位于 [`core/data/schemas/com.dollchestra.aperire.data.db.AppDatabase/`](../../core/data/schemas/com.dollchestra.aperire.data.db.AppDatabase/)，已配置 `AutoMigration(1 → 2)`（新增远程书目/章节缓存表）、`AutoMigration(2 → 3)`（`chapters` 新增 `remoteChapterId`）、显式无损 `MIGRATION_3_4`（为远程表挂接 `books(bookUuid)` `ON DELETE CASCADE` 外键并升级书架与全局历史复合索引）、`MIGRATION_4_5`（合并旧版按多锚点拆分的同文件 EPUB 章节并重映射关联表）与 `MIGRATION_5_6`（将 `books` 17 个非索引出版/排版扩展列收口为紧凑 `metadataJson`、`books` 表宽 35→19 列，移除零查询死索引 `book_sources(originType)`，并将 `reading_history(bookId, endedAt)` 升级为 `(bookId, endedAt, startedAt)` 覆盖排序索引）。连接打开时自动启用 WAL + `synchronous=NORMAL` / `temp_store=MEMORY` / 8 MiB `cache_size` / `busy_timeout=5000` / `PRAGMA optimize`。

```mermaid
erDiagram
    books ||--o| book_sources : "1:0..1 (CASCADE 当前绑定阅读源)"
    books ||--o{ book_fingerprints : "1:N (CASCADE 历史文件指纹集)"
    books ||--o| book_manifests : "1:0..1 (CASCADE 目录与插图缓存)"
    books ||--o{ chapters : "1:N (CASCADE 章节解析缓存)"
    books ||--o| reading_progress : "1:0..1 (CASCADE 双轨阅读进度)"
    books ||--o{ reading_history : "1:N (CASCADE 阅读会话明细)"
    books ||--o{ bookmarks : "1:N (CASCADE 书签)"
    books ||--o{ book_category_cross_ref : "1:N (CASCADE 多对多关联)"
    books ||--o| remote_book_bindings : "1:0..1 (CASCADE bookUuid 关联在线书源绑定)"
    books ||--o{ remote_chapter_cache : "1:N (CASCADE bookUuid 在线章节缓存)"
    categories ||--o{ book_category_cross_ref : "1:N (CASCADE)"
    categories ||--o| bookshelf_state : "SET_NULL 当前选中分类"

    books {
        INTEGER id PK
        TEXT bookUuid UK
        TEXT shelfState
        INTEGER shelfStateUpdatedAt
        TEXT title
        TEXT author
        TEXT description
        TEXT series
        REAL seriesPosition
        TEXT coverPath
        TEXT coverHash
        INTEGER coverUpdatedAt
        TEXT coverProbeState
        INTEGER wordCount
        INTEGER totalChapters
        TEXT metadataJson
        INTEGER metadataUpdatedAt
        INTEGER createdAt
        INTEGER lastReadAt
    }

    book_sources {
        INTEGER bookId PK, FK
        TEXT originType
        TEXT originUri
        TEXT originDisplayPath
        TEXT originMetaJson
        TEXT localFileUri
        TEXT originalFileName
        TEXT fileHash
        INTEGER fileSize
        TEXT format
        TEXT charset
        INTEGER fileLastModified
        INTEGER attachedAt
    }

    book_fingerprints {
        INTEGER bookId PK, FK
        TEXT fileHash PK
        INTEGER fileSize
        TEXT format
        INTEGER recordedAt
    }

    book_tombstones {
        TEXT bookUuid PK
        INTEGER purgedAt
    }

    book_manifests {
        INTEGER bookId PK, FK
        TEXT tocJson
        TEXT illustrationsJson
    }

    chapters {
        INTEGER bookId PK, FK
        INTEGER index PK
        TEXT title
        INTEGER startByteOffset
        INTEGER byteLength
        INTEGER charCount
        TEXT resourcePath
        TEXT anchorId
        TEXT remoteChapterId
    }

    reading_progress {
        INTEGER bookId PK, FK
        INTEGER resumeChapterIndex
        INTEGER resumeCharOffset
        REAL resumeChapterProgress
        REAL resumeProgressPercent
        INTEGER readChapterIndex
        INTEGER readCharOffset
        REAL readChapterProgress
        REAL readProgressPercent
        INTEGER updatedAt
    }

    reading_history {
        INTEGER bookId PK, FK
        INTEGER startedAt PK
        INTEGER endedAt
        INTEGER startChapterIndex
        INTEGER endChapterIndex
        TEXT startChapterTitle
        TEXT endChapterTitle
    }

    bookmarks {
        INTEGER id PK
        TEXT bookmarkUuid UK
        INTEGER bookId FK
        INTEGER chapterIndex
        INTEGER charOffset
        TEXT chapterTitle
        TEXT title
        TEXT snippet
        INTEGER createdAt
    }

    categories {
        INTEGER id PK
        TEXT name UK
        INTEGER displayOrder
        INTEGER createdAt
        TEXT autoRuleJson
        INTEGER updatedAt
    }

    book_category_cross_ref {
        INTEGER bookId PK, FK
        INTEGER categoryId PK, FK
    }

    bookshelf_state {
        INTEGER id PK
        INTEGER selectedCategoryId FK
    }

    remote_book_bindings {
        TEXT bookUuid PK
        TEXT extensionId UK
        TEXT remoteWorkId UK
        TEXT remoteUrl
        TEXT authorId
        TEXT workStatus
        TEXT remoteUpdatedAt
        INTEGER lastSyncedAt
        INTEGER latestKnownChapterCount
        INTEGER hasUnreadRemoteUpdate
    }

    remote_chapter_cache {
        TEXT bookUuid PK
        TEXT chapterId PK
        INTEGER orderIndex
        TEXT groupId
        TEXT groupTitle
        TEXT title
        TEXT remoteUpdatedAt
        TEXT localFileName
        TEXT contentHash
        INTEGER fetchedAt
    }
```

```text
metadataJson (BookMetadataPayload，v6 紧凑扩展载荷) 主要字段：
  authors / illustrators / translators / extraCreators(List<BookCreator> 含角色) · subtitle / originalTitle
  titleSort / authorSort · publisher / publishDate / extent / publicationType · isbn / language / rights
  subjects / subjectList · sourceUrl(支持多 URL) · pageProgressionDirection / primaryWritingMode · editedFields
```

---

## 3. 四大正交生命周期事务

| 动作 | 入口方法 | 数据库与磁盘效果 |
| :--- | :--- | :--- |
| **释放本地缓存** | `BookRepository.releaseLocalFiles` | 删 `chapters`/`book_manifests` 与沙箱文件；云端源保留 `origin*` 并置 `localFileUri = NULL`，纯本地源删 `book_sources` 行；**书目在架状态、封面、历史、进度、书签与指纹全保留**。 |
| **移出书架（归档）** | `BookRepository.archiveBooks` | `shelfState = ARCHIVED` + 更新 `shelfStateUpdatedAt`，默认同步释放本地文件与解析缓存；历史、统计、详情、封面与指纹全保留。 |
| **挂载 / 复活源文件** | `BookLibraryService.importBook` / `attachLocalSourceToBook` | 自动命中 `book_fingerprints` 或手动绑定指定 `bookId`；Upsert `book_sources` 与新指纹，按 **“档案元数据与封面优先，仅回填缺失项”** 合并，重置为 `ON_SHELF` 并清除同 UUID 墓碑。 |
| **彻底清除（Purge）** | `BookRepository.purgeBooks` | 写入 `book_tombstones(bookUuid, now)`，物理删除 `books`（CASCADE 清空全部附属表），回收沙箱文件及引用计数归零的封面。 |

---

## 4. 核心模块实现映射

| 组件 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **Database** | [`AppDatabase.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/AppDatabase.kt) · [`DatabaseMigrations.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/DatabaseMigrations.kt) · [`BookMetadataPayload.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/BookMetadataPayload.kt) | Room v6 数据库（WAL + SQLite PRAGMA 调优、`AutoMigration` 1→2→3 + 模块化无损 `MIGRATION_3_4` / `4_5` / `5_6` 与免迁移 `BookMetadataPayload` 扩展载荷），托管 14 个实体表与 5 个 DAO（Schema 位于 `core/data/schemas/`）。 |
| **Book DB** | [`BookDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/BookDb.kt) | `books`、`book_sources`、`book_fingerprints`、`book_tombstones`、`book_manifests`、`chapters`、`reading_progress` 与 `BookWithSource` 投影。 |
| **Category / History / Annotation DB** | [`CategoryDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/CategoryDb.kt) · [`ReadingHistoryDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/ReadingHistoryDb.kt) · [`AnnotationDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/AnnotationDb.kt) | 书架分类及自动规则、当前选中分类状态、阅读会话时间轴与书签持久化。 |
| **Remote Book DB** | [`RemoteBookDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/RemoteBookDb.kt) | `remote_book_bindings`（远程作品映射与追更角标）与 `remote_chapter_cache`（章节本地文件缓存与内容哈希）。 |
| **Book Repository** | [`BookRepository.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/repository/BookRepository.kt) | 书目生命周期事务、一级热缓存、内容寻址封面读写、双轨进度节流与阅读会话持久化。 |
| **Library Service** | [`BookLibraryService.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/repository/BookLibraryService.kt) | 并发导入管线、指纹自动复活、`attachLocalSourceToBook` 手动关联、`addCloudBookToShelf` 免下载入架与原位自愈。 |
| **Metadata Search & Export Injection** | [`BookMetadataSearchService.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/BookMetadataSearchService.kt) · [`EpubMetadataInjector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubMetadataInjector.kt) · [`Fb2MetadataInjector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2MetadataInjector.kt) · [`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt) | 在线检索补全（NDL + OpenBD / Bangumi / Google Books，`SafePublicDns` 防内网重绑定）、按用户勾选字段差异导出注入 EPUB/FB2 元数据与封面、TXT 转 EPUB3 导出（`export_staging` 临时重打包，不改写原书沙盒文件）。 |
| **Storage Helper** | [`BookStorageHelper.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/BookStorageHelper.kt) | 内容寻址 WebP 封面提交、`640px` 备份缩略图编码、SAF/沙箱流读写与物理文件探针。 |
| **Auto Backup** | [`LocalAutoBackupManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/LocalAutoBackupManager.kt) | SAF 定时自动写入 `.aperire` 归档与旧快照轮转。 |
| **Storage Inspector** | [`StorageInspector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/StorageInspector.kt) | 磁盘占用测量、临时缓存清理与基于 `coverHash` 的孤立封面清理。 |
