# 多格式解析、统一会话池与入库管线 (Book Ingestion & Parsers)

[← 返回架构总览](overview.md) · [TXT 专项管道 →](txt-pipeline.md) · [统一 Web 阅读引擎 →](web-reader-engine.md)

本文档遵循信息金字塔编排规范，阐述 **Aperire** 从外部文件发现、传输队列下载、多格式底层解码（`EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT`）到运行时统一会话池（`BookSessionPool`）与终端结构直出的全链路架构。

> **分层边界（SSOT）**：底层二进制解析、HTML 清洗、并行搜索、字体元数据、简繁转换、导出/注入与 TXT 流式分章均收敛于单一 Rust crate `core/native/rust/crates/aperire-core`（UniFFI 绑定到 `:core:native`）。Kotlin 侧（`:core:data` 的 `data/parser/`）只保留薄门面、UniFFI 模型映射、句柄生命周期（`BookSessionPool`）与 LRU 缓存协调，不再维护平行的 Kotlin 解码器实现。

---

## 1. 端到端扫描、导入与解析系统边界 (L1)

```mermaid
flowchart LR
    LocalSAF["本地目录 / SAF<br/>(BookScanner)"]
    CloudDrives["云端网盘<br/>(Google Drive / OneDrive / WebDAV / S3)"]
    TransferQ["云端扫描与统一传输队列<br/>(CloudDirectoryScanner · TransferManager)"]
    LibSvc["并发入库中枢<br/>(BookLibraryService)"]
    Parsers["统一解析门面<br/>(BookArchiveOpener / TxtParser)"]
    RustCore["Rust aperire-core<br/>(UniFFI: RustBookArchive / TxtBookHandle)"]
    Sandbox["沙盒文件与内容寻址封面库<br/>(filesDir/books · covers/{hash}.webp)"]
    RoomDB["Room v7 SSOT<br/>(books / book_sources / book_fingerprints / chapters)"]
    SessionPool["统一会话池<br/>(BookSessionPool)"]
    Reader["阅读器 / 详情 / 搜索 / TTS"]

    LocalSAF --> LibSvc
    CloudDrives --> TransferQ --> LibSvc
    LibSvc -->|"并发解析 (上限 4) & 魔数探测<br/>(SAF PFD 原位 或 沙盒 File)"| Parsers
    Parsers --> RustCore
    LibSvc -->|"isReference=false 沙盒拷贝 & 内容寻址封面"| Sandbox
    LibSvc -->|"指纹去重 / 自动复活 / 原子写库"| RoomDB
    RoomDB --> SessionPool
    Sandbox --> SessionPool
    LocalSAF -->|"LOCAL_SAF 原位通道<br/>(dup'd OwnedFd / SAF PFD)"| SessionPool
    SessionPool -->|"BookArchive / TxtBookHandle / 章节 Bundle"| Reader
```

---

## 2. 解析内核与 Kotlin 门面分层图 (L2)

```mermaid
flowchart TB
    subgraph KotlinLayer ["Kotlin 薄门面与会话层 (:core:data · data/parser/)"]
        ArchiveApi["BookArchive / BookArchiveOpener<br/>(统一只读归档接口 · RustNativeBookArchive)"]
        TxtApi["TxtParser<br/>(UniFFI 纯函数与 TxtBookHandle 调用门面)"]
        PipeApi["EpubChapterPipeline<br/>(8MB 默认 Bundle LRU 与单飞去重协调器)"]
        SessionPool["BookSessionPool<br/>(MAX_WARM_SESSIONS=2 · 签名匹配 · 引用计数 · onTrimMemory 分级回收)"]
        ExportApi["EpubMetadataInjector · Fb2MetadataInjector<br/>TxtToEpubExporter · OpenTypeParser · ChineseScriptConverter"]
    end

    subgraph RustLayer ["Rust 原生核心 (core/native/rust/crates/aperire-core)"]
        Ffi["ffi.rs · model.rs<br/>(UniFFI 导出 · catch_unwind 异常转换 · ParserVersions 奇偶校验)"]
        Epub["parser/epub/{archive,metadata,toc}.rs<br/>(EPUB 2/3 ZIP 容错 · OPF/NCX/Nav · 8 切片/96KB 合并 · 封面探测)"]
        Mobi["parser/mobi/{binary,archive}.rs<br/>(MOBI/AZW3/AZW · PalmDOC/HUFF-CDIC · SKEL/FRAG/INDX)"]
        Fb2["parser/fb2.rs<br/>(FB2 XML 编码嗅探 · section 分章 · poem/cite · 内嵌 binary 图片)"]
        Txt["parser/txt.rs · charset.rs · word_counter.rs<br/>(encoding_rs 编码嗅探 · 双层评分分章 · 64KB 切块 · 词素统计)"]
        Shared["parser/{zip_reader,pipeline,html_dom,search,export,opentype,chinese,image_header}.rs<br/>(ZIP pread · html5ever 终态清洗 · rayon 搜索 · 导出注入 · 字体 · 简繁)"]
        ArchiveHandles["RustBookArchive · TxtBookHandle · AssetStreamHandle<br/>(无锁 RandomAccessSource pread · STORED/DEFLATED 流式 AssetStream)"]
    end

    ArchiveApi --> ArchiveHandles
    TxtApi --> Txt
    PipeApi --> Shared
    ExportApi --> Shared
    SessionPool --> ArchiveApi
    SessionPool --> TxtApi
    SessionPool --> PipeApi

    ArchiveHandles --> Ffi
    Ffi --> Epub & Mobi & Fb2
    Epub & Mobi & Fb2 --> Shared
    Txt --> Shared
```

---

## 3. 多格式解析核心机制深潜 (L4)

### 3.1 EPUB 2 / 3 容错解码与终端清洗（Rust `parser/epub/` + `parser/pipeline.rs`）
1. **高容错归档容器 ([`epub/archive.rs`](../../core/native/rust/crates/aperire-core/src/parser/epub/archive.rs) / [`zip_reader.rs`](../../core/native/rust/crates/aperire-core/src/parser/zip_reader.rs))**：
   - 基于 `RandomAccessSource`（沙盒 `FileSource`、dup 后的 SAF `OwnedFd` 或内存切片）实现无锁位置读取，构造期建立不可变路径索引，过滤系统噪声条目，非 Range 资源通过 `AssetStreamHandle` 支持 `STORED` 直读与 `DEFLATED` 真流式增量拉取；
   - 针对未置 UTF-8 标志位（EFS）的旧版 Windows/日文打包工具，自动注册 Unicode NFC 及 `GB18030` / `Shift-JIS` 路径别名；
   - 按 `META-INF/encryption.xml` 自动识别 **IDPF / Adobe 字体混淆** 并按需透明反混淆，同时检测不支持的商业 DRM 条目（`hasUnsupportedDrm`）在导入阶段明确拦截；
   - 保留含 `#` 的合法文件名并进行 RFC 3986 路径段编码，补全字体/图片/SVG 等 MIME 类型；内部维护有界小资源缓存并响应 `trimCache` 回收。
2. **元数据与 TOC 区间分桶（`epub/metadata.rs` / `epub/toc.rs`）**：
   - 当标准 `META-INF/container.xml` 缺失或异常时，回退嗅探 OPF / NCX / HTML Spine；忽略 `idref` 大小写差异；
   - 以 EPUB 2 NCX / EPUB 3 Nav 目录项作为逻辑边界合并相邻 Spine 切片，但严格施加 **`MAX_MERGED_SLICE_COUNT = 8`** 与 **`MAX_MERGED_CHAPTER_BYTES = 96KB`** 合并上限，防止粗粒度目录把数十个大章节合并成单个巨型 DOM 拖慢渲染。
   - **同一 Spine 内的多锚点子章节（Multi-Anchor TOC）**：当单个物理 Spine 文件对应多个 `#anchor` 目录项时，只生成**一个 `anchorId = null` 的共享 `Chapter` 行**（DB v4→v5 迁移 `consolidateSplitSpineChapters` 也将旧版按多锚点拆出的多行合并为单行），子标题通过 `TocNode.targetChapterIndex`（指向同一章）+ `TocNode.targetAnchor`（锚点 ID）挂在目录树上，由 `collectChapterAnchors` 与 `resolveActiveTocNode(chapterIndex, activeAnchorId)` 负责定位与高亮当前子节；`Chapter.anchorId` 仅用于单条目带锚点章自身的锚点，切勿再把一个物理文件拆成多行章节。
3. **单遍终态清洗管道（[`pipeline.rs`](../../core/native/rust/crates/aperire-core/src/parser/pipeline.rs) / Kotlin 门面 [`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt)）**：
   - `EpubChapterPipeline`（Kotlin）负责单飞去重与 `processedBundleCache` LRU（默认 `DEFAULT_MAX_CACHE_BYTES = 16MB`，`BookAssetProvider` 会话内通常使用 `8MB`），HTML/CSS/插图抽取全部经 `BookArchive.processChapterBundle` 下发到 Rust `ChapterPipeline`；
   - 将以 `|` 拼接的多物理切片在 Rust `html5ever` 管线单遍清洗并合并为标准 `<section class="mr-chapter">`，将 `<style>` 与内联样式聚合进 `ChapterBundlePayload.inlineCss`；
   - 自动展开自闭合非空 XHTML 标签、提升 `<body>` 样式、变基相对与根相对链接/CSS URL、剥离 `<script>` 与事件属性、将单图 SVG 包装归一化为 `<img>` 并经 `image_header.rs` 注入固有宽高；
   - 同步抽取高质量插图清单（按最小尺寸、面积、宽高比与跨章重复次数过滤装饰小图），由 `EpubChapterPipeline.aggregateBookIllustrations` 汇总。
4. **封面提取与编码**：
   - 封面路径定位与原始字节读取在 Rust 内完成（`epub/metadata.rs` 封面探测、`read_epub_cover_bytes` → `RustBookArchive.readCoverBytes` → `BookLibraryService`）；
   - Kotlin 侧 `BookStorageHelper` 统一负责把原始封面字节规范化为 `covers/{coverHash}.webp`（支持光栅图及 AndroidSVG 渲染 SVG 封面，支持从 KF8 单图 SVG 包装中抽取内嵌位图）；运行时首屏封面由 `ReaderCoverCanvas` 从封面库加载，不直接调解析器。

### 3.2 MOBI / AZW3 / AZW 解码与管道收敛（Rust `parser/mobi/`）
- 由 Rust `mobi/binary.rs` 与 `mobi/archive.rs` 解析原生二进制容器（PalmDOC / HUFF-CDIC、`FDST`/`SKEL`/`FRAG`/`INDX`，同时覆盖 `MOBI`、`AZW3` 与 `AZW`），在 Kotlin 侧统一包装为 `RustNativeBookArchive`（`BookArchive` 接口）；
- 解析 EXTH 语言（含 Kindle 数字语言码映射为 BCP-47）、`primaryWritingMode`（EXTH 525）与 `pageProgressionDirection`（EXTH 527），驱动排版方向自动推导；
- 按 NCX 索引构建逻辑章节，同样施加 **`8` 切片 / `96KB`** 合并封顶并将封面节独立；
- 运行时直接复用 Rust `ChapterPipeline` 输出标准 `ChapterBundlePayload`，与 EPUB 共享同一套 Web Reader 渲染、插图浏览、全书并行搜索与 TTS 基础设施。

### 3.3 FB2 / FB2.ZIP 解码与章节渲染（Rust `parser/fb2.rs`）
- `Fb2Archive`（Rust）将单文件或 ZIP 内 FB2 XML 映射为只读虚拟归档：`chapters/chNNNN.xhtml`、`styles/fb2.css` 与按需懒解码的 `<binary>` 图片，Kotlin 侧统一经 `BookArchive` 读取；
- 先探测 BOM / XML 声明的编码（无声明时严格 UTF-8 检测，失败回退 Windows-1251），容错 XML 解析并处理畸形实体与未闭合标签；
- 将 `<body>`/`<section>` 转换为逻辑章节、渲染 `poem`/`cite`/`epigraph`/`table` 等结构，分离尾注 body 并生成跳转映射，同时产出目录树与封面路径（章节 HTML 清洗直接复用 Rust `ChapterPipeline`）；
- `Fb2MetadataInjector`（Kotlin 门面调用 `injectFb2MetadataFileFfi` / `export.rs` 区间直通注入）在导出阶段跳过 `<body>`/`<binary>` 完整解析，以极低堆开销写回 `<title-info>` / `<document-info>` 与封面；
- 复用 `BookSessionPool`、`BookAssetProvider` 与 Rust `ChapterPipeline` 清洗能力。

### 3.4 多语言编码嗅探、BCP-47 语言传播与导出注入
- **非 UTF-8 统计编码嗅探（[`charset.rs`](../../core/native/rust/crates/aperire-core/src/parser/charset.rs)）**：在无 BOM 且严格 UTF-8 校验失败时，基于 `encoding_rs` 对 `8192` 字节采样窗口执行候选编码严格解码与语言特征评分（`GB18030`、`Shift-JIS`、`Big5`、`EUC-JP`、`EUC-KR`、`windows-1251`、`KOI8-R`、`windows-1252` 等），不可信时回退 `GB18030`。Kotlin 侧通过 `TxtParser.detectCharset`（底层 `detectTxtCharset`）调用。
- **BCP-47 语言与书写方向传播**：EPUB `dc:language` / OPF `page-progression-direction`、FB2 `<lang>`、MOBI EXTH 语言码经规范化后写入 `Book.language` 与 `BookMetadataPayload`，阅读器 `ConfigureBook.language` 将其下发至 WebView DOM `html[lang]`，配合 `primaryWritingMode` 与 `pageProgressionDirection` 驱动横排 RTL（如阿拉伯语）与竖排排版。
- **元数据导出注入（非破坏性）**：导出/分享入口写入 `cacheDir/export_staging` 下的一次性临时副本，绝不修改原书：
  - `EpubMetadataInjector`（`injectEpubMetadataFileFfi` / `patchEpubOpfXmlFfi`）与 `Fb2MetadataInjector`（`injectFb2MetadataFileFfi`）通过 JSON 请求把 `dirtyFields` 指定的差异字段与封面 JPEG 传给 Rust `export.rs`，按用户勾选字段修补 OPF/XML 并无重压缩直通重打包，`.tmp` 完成后原子重命名；
  - `TxtToEpubExporter`（`exportTxtToEpubFileFfi`）把章节字节区间表与元数据传给 Rust，由 Rust 按章 `pread` 源 TXT 并流式写 EPUB3，零跨 FFI 正文拷贝；
  - 扩展离线导出 `Epub3Builder`（`buildEpub3FileFfi`）同样走 Rust `export.rs` 生成 EPUB3 容器。

### 3.5 TXT 管道与 OpenType 字体解析
- **TXT 管道**：编码嗅探、双层评分分章与 `64KB` 超长章切块均由 Rust `txt.rs` 实现，Kotlin `TxtParser` 只是 UniFFI 门面，详见 [txt-pipeline.md](txt-pipeline.md)。
- **OpenType 字体解析（[`OpenTypeParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/OpenTypeParser.kt) → `parser/opentype.rs`）**：Kotlin `OpenTypeParser` 是薄封装，通过 `parseFontMetadataFile` 调用 Rust 解析 `OS/2`、`name`、`ttcf` 与 `fvar` 可变字重轴并映射字体分类（Serif / SansSerif / Script 等），驱动自定义字体列表展示与 Web Reader 字重映射。
- **简繁实时转换（`ChineseScriptConverter.kt` → `parser/chinese.rs`）**：基于 `chinese_tables.rs` 预编译 1:1 映射表与 FFI `convertScriptText` / `convertScriptHtml` 执行转换。

---

## 4. 统一会话池 (`BookSessionPool`)

[`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) 收敛了阅读器（`BookAssetProvider`）、书籍详情页、书内全文搜索与 TTS 服务的物理文件生命周期，消除重复解压与句柄泄漏：

- **有界暖会话集合**：进程级 `BookSessionPool` 最多保留 `MAX_WARM_SESSIONS = 2` 本最近使用的暖会话，超出时按 `lastUsedElapsedMs` 淘汰空闲会话。
- **签名一致性校验 (`matchesSignature`)**：按 `(id, bookUuid, fileUri, fileSize, fileLastModified, fileHash)` 校验会话有效性；文件替换或重新导入时自动淘汰旧会话。
- **引用计数与按需延迟打开**：`acquire` / `release` 维护 `refCount`；归档句柄（`BookArchive` → UniFFI `RustBookArchive`，支持 EPUB/MOBI/FB2）与 TXT 原生句柄（`RustNativeTxtHandle` → UniFFI `TxtBookHandle`，基于 `pread` 无锁位置读）均按需懒打开，不可寻址的 SAF 管道流回退 `spoolPfdToTempFile` 落临时文件。非原生回退路径另有 `BookStorageHelper.openReadChannel` 的 `BookReadChannel` 备用。
- **内存预算与系统回收**：
  - 每会话 TXT `txtChapterCache` 默认 `4MB` 字节计费 LRU，搜索块 `searchBlocksCache` 默认 `8MB` LRU；
  - 章节 HTML 清洗本身由 Rust `ChapterPipeline` 执行缓存，Kotlin `EpubChapterPipeline` 协调器默认 `16MB` LRU（`BookAssetProvider` 会话参数默认 `8MB`）；
  - `onTrimMemory` 时将会话外置预算下调（EPUB/TXT/归档缓存降至 `1~2MB` 档），并调用 `BookArchive.trimCache` / `clearPipelineCache` 释放 Rust 侧缓存。

---

## 5. 端到端扫描、传输与并发入库管线 (L3)

```mermaid
sequenceDiagram
    autonumber
    participant UI as BookImportScreen / ViewModel
    participant Scanner as BookScanner / CloudDirectoryScanner
    participant Transfer as TransferManager
    participant Lib as BookLibraryService
    participant Parser as BookArchiveOpener / TxtParser (UniFFI)
    participant DB as Room v7 (book_fingerprints / books)

    alt 本地目录扫描
        UI->>Scanner: 扫描已授权 SAF 目录 (最多 4 路并发目录查询 · 100ms 进度节流)
        Scanner-->>UI: 返回 ScannedFile 列表 (5 分钟内存快照缓存)
    else 云端网盘浏览
        UI->>Scanner: 子树增量扫描 + CloudScanCacheStore 命中
        Scanner-->>UI: 展示远端书目列表 (依据 Room 指纹实时推导在架状态)
        UI->>Transfer: 提交选中文件至持久化传输队列 (TransferQueueStore)
        Transfer->>Lib: 下载完成交接本地临时文件
    end

    UI->>Lib: 批量导入请求 (BATCH_PARSE_CONCURRENCY_MAX = 4)
    Lib->>Parser: 魔数格式嗅探 → open(pfd/file) 或 parseBook(fd)<br/>(isReference=true 原位 SAF PFD；isReference=false 落盘 filesDir/books 沙盒)
    Parser-->>Lib: FfiParsedBook (章节 / 目录 / 语言 / 元数据 / 封面字节)
    Lib->>DB: 在 importMutex 临界区查 book_fingerprints
    alt 命中历史指纹
        Lib->>DB: 自动复活既有 bookUuid 档案 · 仅回填缺失元数据/封面 · 清除同 UUID 墓碑
    else 全新书目
        Lib->>DB: 原子事务写入 books / book_sources / book_fingerprints / chapters / book_manifests
    end
    Note over Lib: 若解析或事务失败，回滚并清理本次创建的沙盒副本与临时封面（原位 SAF 源文件不删）
```

### 关键并发与一致性不变量
1. **在架状态单一真相源**：导入页的“已在书架”状态严格从 Room `book_fingerprints` / `book_sources` 推导，绝不依赖历史传输完成队列记录，避免删书/归档后状态失真。
2. **并发解析 + 串行入库临界区**：[`BookLibraryService.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/repository/BookLibraryService.kt) 将 CPU/IO 密集的解析阶段限制为最多 `4` 并发（`Semaphore`），数据库落库与挂接由 `importMutex` 串行化，单书元数据回填与原位自愈则按 `bookId` 分片至 `64` 槽 `bookLocks` 避免跨书互相阻塞。
3. **SAF 原位引用与沙盒双轨来源（`BookSourceOrigin`）**：
   - `LOCAL_SAF`（`isReference = true`，默认方式，覆盖目录扫描、导入页单文件导入及 `LocalImportRequest`）：不复制原文件，通过 `takeReadPermissionIfContent`（`takePersistableUriPermission`）持有持久读权限，导入时基于只读 PFD（`openReadOnlyPfd` + `calculateFastFingerprint(pfd)` + `BookArchiveOpener.open(pfd, format)` / `TxtParser.parseBook(fd, ...)`）解析，阅读时由 `BookArchiveOpener`（`detachFd` 移交 Rust）或 `RustNativeTxtHandle.open` 原位寻址；`book_sources.localFileUri` 保存 `content://` URI。
   - `LOCAL_SANDBOX`（`isReference = false`）：将外部流拷贝至应用私有沙盒 `filesDir/books/{uuid}.{ext}` 后按本地文件解析，适用于外部 Intent（打开方式/分享，`ExternalBookImport`）、下载传输队列落盘及 `attachLocalSourceToBook`（书籍详情页手动关联源文件，`BookDetailViewModel.attachLocalSource` 传 `false`）等场景；`book_sources.localFileUri` 保存沙盒文件绝对路径。
   - **零残留回滚**：入库或解析失败时自动回滚事务并清理本次未提交入库的沙盒副本与临时封面，原位引用的外部 SAF 源文件不会被删除；`isReference` 是否默认原位取决于调用方，严禁假设 `book.fileUri` 一定是本地文件路径。
4. **懒重解析与版本奇偶校验（`ParserVersions`）**：解析/抽取行为变更时同步递增 [`ParserVersions.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/book/ParserVersions.kt) 与 Rust [`model.rs`](../../core/native/rust/crates/aperire-core/src/model.rs) 中的版本号，二者由 `RustDomainParityTest` 强约束一致（同时校验 `protocolVersion == 1`）。升级后不做全库扫盘，由 `BookLibraryService.ensureBookMetadataUnlocked` 在单书打开时按 `book_sources.parserVersion` 懒触发重解析；在线章节清洗缓存则按 `ParserVersions.REMOTE_CHAPTER_SANITIZER` 失效。运行时 `AppWarmupCoordinator` 在后台 IO 协程调用 `NativeCoreRuntime.initialize(isDebug)` 完成原生库初始化与协议版本握手。

---

## 6. 核心源码映射

| 层 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **Rust 多格式与导出核心** | [`core/native/rust/crates/aperire-core/src/`](../../core/native/rust/crates/aperire-core/src/)（`ffi.rs`、`model.rs`、`parser/{epub,mobi,fb2,txt,pipeline,html_dom,search,export,charset,chinese,opentype,zip_reader,image_header}.rs`） | 全格式解码、终端 HTML 清洗、并行搜索、简繁转换、字体元数据、非破坏性元数据注入与 EPUB3 导出；UniFFI 对象 `RustBookArchive` / `TxtBookHandle` / `AssetStreamHandle` |
| **Rust 测试与 Golden 语料** | [`core/native/rust/crates/aperire-core/tests/`](../../core/native/rust/crates/aperire-core/tests/) · [`core/native/rust/tests/golden/`](../../core/native/rust/tests/golden/) · `core/data/.../parser/GoldenCorpusExportTest.kt` | Rust `golden_corpus.rs` / `edge_cases.rs` 快照回归，Kotlin `GoldenCorpusExportTest` 生成/对齐基线 |
| **统一归档门面与运行时** | [`BookArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookArchive.kt) · [`NativeCoreRuntime.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/NativeCoreRuntime.kt) · [`FfiModelMappers.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/FfiModelMappers.kt) · [`ExportMetadataFfi.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/ExportMetadataFfi.kt) | `BookArchive` 接口、`RustNativeBookArchive` 包装、PFD `dup`/`detachFd` 与不可寻址流临时落盘、FFI 模型转换与原生运行时初始化 |
| **统一会话池** | [`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) | 托管 `RustNativeBookArchive`、`RustNativeTxtHandle`（内含 UniFFI `TxtBookHandle`）与 `BookReadChannel` 回退通道，维护引用计数与字节预算 LRU |
| **格式桥接与导出门面** | [`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt) · [`EpubMetadataInjector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubMetadataInjector.kt) · [`Fb2MetadataInjector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2MetadataInjector.kt) · [`TxtParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtParser.kt) · [`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt) | 章节 Bundle LRU 协调、Rust 元数据注入与 TXT→EPUB3 导出的薄 UniFFI 门面 |
| **字体与简繁桥接** | [`OpenTypeParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/OpenTypeParser.kt) · [`ChineseScriptConverter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/ChineseScriptConverter.kt) | `opentype.rs` 字体元数据门面与 `chinese.rs` CLDR 1:1 简繁转换门面（`CachedChapterBundle` 亦定义于此） |
| **本地扫描与存储** | [`BookScanner.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/BookScanner.kt) · [`BookStorageHelper.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/BookStorageHelper.kt) | 并发 SAF 目录扫描、内容寻址封面提交（含 SVG 封面渲染 WebP）、`BookReadChannel` 封装与物理文件探针 |
| **统一传输与入库中枢** | [`TransferManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/transfer/TransferManager.kt) · [`BookLibraryService.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/repository/BookLibraryService.kt) | 统一传输队列调度、指纹自动复活、免下载入架、懒重解析与原子入库 |
