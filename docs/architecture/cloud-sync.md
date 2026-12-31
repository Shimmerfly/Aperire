# 本地 `.aperire` 备份与多设备云同步架构 (Backup & Cloud Sync Architecture)

[← 返回架构总览](overview.md)

本文档详述 **Aperire** 的统一快照与多端收敛体系：本地手动/定时备份（`.aperire` 自包含冷备归档）与多设备云同步（Google Drive / OneDrive / WebDAV / S3 兼容存储高频热同步）共用同一套 `SnapshotPayload` 契约与 `SyncCoordinator` / `SnapshotMergeEngine`（原生 Kotlin）收敛内核，按存储介质分流传输封装。

> **职责边界**：只有 `.aperire` ZIP 容器的流式字节编解码（`manifest.json` / `snapshot.json` / `covers/*` 读写与预检大小防护）下沉到 Rust `core/native/rust/crates/aperire-core/src/backup_archive.rs`（经 `AperireArchiveIO` 调用）以避免 JVM 大堆内存峰值；快照模型序列化（`SyncMetadata.kt`）、多端冲突合并算法（`SnapshotMergeEngine.kt` / `SyncCoordinator.kt`）以及网盘协议（`S3Signer`/`S3Client` SigV4、`WebDavClient` XML、Google Drive / OneDrive 客户端，均基于 OkHttp）全部保留在 `:core:data` Kotlin 层（云同步合并与网络协议不在 Rust 侧实现）。

---

## 1. 统一内核与介质分流拓扑

```mermaid
flowchart TD
    Engine["统一快照与合并内核 (SyncCoordinator / SyncMetadata)"]

    subgraph Local ["本地冷备 (.aperire ZIP 归档)"]
        ArchiveIO["AperireArchiveIO"]
        AutoBackup["LocalAutoBackupManager (WorkManager)"]
        ManualBackup["StorageSettingsViewModel (手动导出/恢复)"]
    end

    subgraph Cloud ["多端热同步 (CloudSyncRepository)"]
        SnapJson["sync_snapshot.json (纯 JSON 双向收敛 · 不经 ZIP 容器)"]
        CoverDelta["按 coverHash 增量同步封面 (WebDAV / S3 covers/ · GDrive / OneDrive 封面同步)"]
    end

    subgraph LocalSSOT ["本地单一真相源 (Room + 沙盒封面库)"]
        DB[("AppDatabase (books / book_sources / book_fingerprints / tombstones / progress / history / bookmarks / categories)")]
        Covers["filesDir/covers/{coverHash}.webp"]
    end

    ManualBackup --> ArchiveIO
    AutoBackup --> ArchiveIO
    ArchiveIO --> Engine
    Cloud --> Engine
    Engine <--> DB
    ArchiveIO <--> Covers
    CoverDelta <--> Covers
```

---

## 2. `.aperire` 归档规范（Cold Snapshot）

本地手动备份与定时自动备份统一导出为 **`.aperire`**（标准 ZIP 容器，`application/zip`）：

```text
Aperire_Backup_yyyyMMdd_HHmmss.aperire
├── manifest.json             # DEFLATE (<1KB)，恢复预检毫秒级读取摘要
├── snapshot.json             # DEFLATE，全量业务快照 (SnapshotPayload)
└── covers/                   # 可选 (scope.includeCovers = true，默认开启)
    └── {coverHash}.webp      # STORED 存储，以 coverHash 为键的重编码缩略图（<= 640px · quality 82）
```

> 流式写入经 `cacheDir/export_staging` 临时文件中转后拷贝至目标流（SAF `OutputStream`），避免一次性在 JVM 内存中拼装完整归档；读取时预检有界（`manifest.json` / `snapshot.json` 单 JSON 条目上限 `32MB`、封面单条上限 `8MB`、条目数上限 `10,000`、全量解压总量上限 `512MB`），对非可寻址输入流先落临时文件再随机访问。

### 安全与脱敏边界
- **严禁写入快照**：本地沙箱绝对路径 `localFileUri`、设备专属 SAF `content://` URI、扫描目录配置、WebDAV 密码、S3 Secret Access Key 与 Google / OneDrive OAuth Token。
- **保留便携远端源**：`WEBDAV` / `GOOGLE_DRIVE` / `ONEDRIVE` / `S3` / `ONLINE_PLUGIN` 的规范化 `originUri` 与 `originDisplayPath` 随 `SnapshotPortableSource` 写入快照，换机恢复后云端书籍即可一键拉取正文。
- **结构化创作者与扩展字段**：`SnapshotBookRecord` 除传统字符串字段外同步携带 `authors` / `illustrators` / `translators` / `extraCreators` / `subjectList` / `editedMetadataFields`（`schemaVersion = 1` 向后兼容可选字段），与 Room `BookMetadataPayload`（当前 Room v7；快照字段 `editedMetadataFields` ↔ `BookMetadataPayload.editedFields`）双向转换。本地封面库保存最长边 ≤ `2048px` WebP，而 `.aperire` 归档内嵌由 `BookStorageHelper.encodeBackupCoverWebp` 重编码的 ≤ `640px` / quality 82 备份缩略图（沿用原 `coverHash` 命名，落盘按 `coverHash` 去重）。

---

## 3. 确定性多端冲突收敛机制

| 维度 | 收敛策略 | 说明 |
| :--- | :--- | :--- |
| **书目身份对齐** | 二级对齐：`bookUuid` 优先，未命中时用 `fingerprints.fileHash` 反查本地 `book_fingerprints` | 两台设备独立导入同一文件产生不同 UUID 时，按 `createdAt` 更早者（平手取字典序更小者）确定性收敛至同一 `bookUuid`。 |
| **彻底删除墓碑** | `book_tombstones`（90 天自动修剪） | 若 `purgedAt > max(lastReadAt, metadataUpdatedAt, shelfStateUpdatedAt, createdAt)` 则清理本地记录；新重新导入的书自动覆盖旧墓碑。 |
| **在架意图** | `shelfStateUpdatedAt` LWW | 在架（`ON_SHELF`）与归档（`ARCHIVED`）双向同步，互不破坏历史与进度。 |
| **书目详情** | `metadataUpdatedAt` LWW + `editedFields` 显式编辑优先 + 空字段互补 | 较新的用户编辑胜出；胜方在 `editedFields` 中显式修改过的字段以胜方值为准（即使被清空），其余字段补全空白。 |
| **封面资产** | `coverUpdatedAt` LWW + 按 `coverHash` 差量传输 | 本地 `.aperire` 恢复直接落盘；云同步阶段 2 仅下载本地缺失封面、仅上传远端缺失封面，单张失败不阻塞主元数据同步。 |
| **双轨阅读进度** | 续读轨 `resume*` 以 `updatedAt` LWW 为主并叠加「60 秒时钟漂移 + 进度显著倒退」否决保护；已读轨 `read*` 走 `(readChapterIndex, readChapterProgress, readCharOffset)` 严格单调元组比较 | 60s 守卫（`CLOCK_DRIFT_WINDOW_MS = 60_000L`）仅在远端 `updatedAt` 仅领先本地 `max(lastReadAt, progress.updatedAt)` 1~60 秒且远端 `resumeProgressPercent` 显著落后本地（`isRemoteSignificantlyBehind`）时否决覆盖续读轨；通过守卫时 `mergedReadPercent` 还会吸收续读轨百分比。无本地源文件时依然完整落库，后续导入或关联源文件时无缝续读。 |
| **阅读历史** | `(bookId, startedAt)` 并集 + 同主键时长/章节名补全 | 绝不覆盖丢失另一端阅读会话。 |
| **书签** | `bookmarkUuid` + `(bookId, chapterIndex, charOffset)` 双重去重并集 | 随快照保留 `chapterTitle` 快照。 |
| **分类与规则** | 按 `name` 对齐，`displayOrder` 与 `autoRuleJson` 按 `updatedAt` LWW；归属并集 | 完整备份并同步分类排序及自动归类规则。 |

---

## 4. 云端书库扫描与传输队列 (`data/remote/transfer/`)

除元数据热同步外，Aperire 通过独立的云端传输子系统支撑 Google Drive / OneDrive / WebDAV / S3 目录浏览、免下载入架（`addCloudBookToShelf`）与按需拉取导入：

- **子树增量扫描与缓存**：`CloudDirectoryScanner` 按网盘类型分派至 `GoogleDriveClient`（`changes.list` 增量变更 + 顶层函数 `applyDriveChangesToSubtree` 子树合并）、`OneDriveSubtreeScanner`、`S3SubtreeScanner` 与 `WebDavClient`，并通过 `CloudScanCacheStore` 缓存扫描快照；
- **持久化传输队列与前台服务**：`TransferManager` 联合 `TransferQueueStore` 与 `TransferForegroundService` 调度并发下载、本地批量导入、云盘上传与扩展离线下载；书架在架状态统一由 Room `books.shelfState`（`ON_SHELF` / `ARCHIVED`）与 `book_sources` 源挂载状态推导，而不依赖历史传输完成队列。

---

## 5. 核心代码映射

| 组件 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **Rust 流式归档引擎** | [`backup_archive.rs`](../../core/native/rust/crates/aperire-core/src/backup_archive.rs) | 基于自研 `zip_reader` / `flate2` / `crc32fast` 的 `.aperire` ZIP 流式备份归档编解码、`manifest.json` 预检与解压字节上限防护（不处理同步合并逻辑） |
| **统一快照模型** | [`SyncMetadata.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/SyncMetadata.kt) | 统一 `SnapshotPayload`、`SnapshotPortableSource` 与版本化序列化契约 |
| **`.aperire` 归档桥接** | [`AperireArchiveIO.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/AperireArchiveIO.kt) | 托管 File / PFD `OwnedFd` / `InputStream` 流式桥接 Rust `backup_archive.rs` 读写（`readManifest` / `writeArchive` / `readArchive`） |
| **快照构建与内存合并引擎** | [`SyncCoordinator.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/SyncCoordinator.kt)<br/>[`SnapshotMergeEngine.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/SnapshotMergeEngine.kt) | Room 快照采集、双键对齐与 LWW 冲突收敛的原生 Kotlin 内存合并与事务落库 |
| **云同步门面与自动调度** | [`CloudSyncRepository.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/CloudSyncRepository.kt)<br/>[`CloudAutoSyncManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/CloudAutoSyncManager.kt) · [`CloudSyncWorker.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/CloudSyncWorker.kt) | 本地冷备/云端热同步门面、封面差量同步与 WorkManager 定时调度 |
| **云端扫描与传输队列** | [`TransferManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/transfer/TransferManager.kt)<br/>[`CloudDirectoryScanner.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/transfer/CloudDirectoryScanner.kt) · [`CloudScanCacheStore.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/transfer/CloudScanCacheStore.kt) · [`TransferQueueStore.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/transfer/TransferQueueStore.kt) | 多网盘子树扫描缓存、持久化统一传输队列与入库衔接 |
