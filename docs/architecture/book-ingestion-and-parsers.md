# 多格式解析、统一会话池与入库管线 (Book Ingestion & Parsers)

[← 返回架构总览](overview.md) · [TXT 专项管道 →](txt-pipeline.md) · [统一 Web 阅读引擎 →](web-reader-engine.md)

本文档遵循信息金字塔编排规范，阐述 **Aperire** 从外部文件发现、传输队列下载、多格式底层解码（`EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT`）到运行时统一会话池（`BookSessionPool`）与终端结构直出的全链路架构。

---

## 1. 端到端扫描、导入与解析系统边界 (L1)

```mermaid
flowchart LR
    LocalSAF["本地目录 / SAF<br/>(BookScanner)"]
    CloudDrives["云端网盘<br/>(Google Drive / OneDrive / WebDAV / S3)"]
    TransferQ["云端扫描与统一传输队列<br/>(CloudDirectoryScanner · TransferManager)"]
    LibSvc["并发入库中枢<br/>(BookLibraryService)"]
    Parsers["多格式解析引擎<br/>(EpubParser / MobiParser / Fb2Parser / TxtParser)"]
    Sandbox["沙盒文件与内容寻址封面库<br/>(filesDir/books · covers/{hash}.webp)"]
    RoomDB["Room v7 SSOT<br/>(books / book_sources / book_fingerprints / chapters)"]
    SessionPool["统一会话池<br/>(BookSessionPool)"]
    Reader["阅读器 / 详情 / 搜索 / TTS"]

    LocalSAF --> LibSvc
    CloudDrives --> TransferQ --> LibSvc
    LibSvc -->|"并发解析 (上限 4) & 魔数探测<br/>(SAF PFD 原位 或 沙盒 File)"| Parsers
    LibSvc -->|"isReference=false 沙盒拷贝 & 内容寻址封面"| Sandbox
    LibSvc -->|"指纹去重 / 自动复活 / 原子写库"| RoomDB
    RoomDB --> SessionPool
    Sandbox --> SessionPool
    LocalSAF -->|"LOCAL_SAF 原位通道<br/>(BookStorageHelper / SAF PFD)"| SessionPool
    SessionPool -->|"Archive / FileChannel / 章节 Bundle 缓存"| Reader
```

---

## 2. 解析内核与统一抽象分层图 (L2)

```mermaid
flowchart TB
    subgraph Abstraction ["统一归档与会话抽象 (data/parser/)"]
        BookArchive["BookArchive / BookArchiveOpener<br/>(统一只读归档接口 · 路径归一化 · 50MB 单条目预检)"]
        SessionPool["BookSessionPool & BookSession<br/>(引用计数复用 · 签名校验 · onTrimMemory 分级回收)"]
        SharedUtils["CharsetSniffer · LegacyCharsetSniffer · OpenTypeParser · ChineseScriptConverter<br/>(多编码统计嗅探 · 字体元数据/可变字重解析 · 简繁实时转换)"]
    end

    subgraph EpubStack ["EPUB 2 / 3 管道 (data/parser/epub/)"]
        EpubArc["EpubArchive<br/>(ZIP 宽容读取 · GB18030/Shift-JIS 别名 · 字体反混淆 · DRM 探测)"]
        EpubMeta["EpubMetadataParser · EpubCreatorExtractor · EpubPublicationExtractor<br/>(OPF / 元数据回退 · 书写/翻页方向 · 系列与出版信息)"]
        EpubToc["EpubTocParser<br/>(NCX / Nav 权威区间分桶 · 8 切片 / 96KB 合并上限)"]
        EpubPipe["EpubChapterPipeline & EpubImageHeaderParser · HtmlBlockExtractor<br/>(单遍清洗 · 路径变基 · SVG/语言/书写方向 · 统一检索块抽取 · 8MB Bundle LRU)"]
        EpubCover["EpubCoverSniffer<br/>(封面探测 · SVG 封面光栅化)"]
        EpubInject["EpubMetadataInjector<br/>(导出重打包注入 OPF 元数据与封面)"]
    end

    subgraph MobiStack ["MOBI / AZW3 (KF8) 管道 (data/parser/mobi/)"]
        Pdb["PdbReader & MobiHeader & MobiCompression<br/>(PDB 记录解码 · PalmDOC / HUFF/CDIC 解压)"]
        Indx["IndxParser<br/>(NCX 目录与索引记录解析)"]
        MobiArc["MobiArchive<br/>(实现 BookArchive · 虚拟切片与内嵌图映射)"]
        MobiP["MobiParser<br/>(逻辑章节合并 · 8 切片 / 96KB 上限 · 封面节隔离)"]
    end

    subgraph Fb2Stack ["FB2 / FB2.ZIP 管道 (data/parser/fb2/)"]
        Fb2Arc["Fb2Archive<br/>(XML 编码嗅探 · 虚拟章节 XHTML · 懒解码内嵌图片)" ]
        Fb2Conv["Fb2HtmlConverter & Fb2SectionRenderer<br/>(section 分章 · poem/cite 渲染 · 尾注章节)" ]
        Fb2P["Fb2Parser<br/>(元数据提取 · 目录树与封面路径)" ]
    end

    subgraph TxtStack ["TXT 流式管道 (data/parser/)"]
        TxtP["TxtParser & TxtChapterSplitter<br/>(双层评分分章 · 64KB 超长章切分 · 4MB 字节 LRU)"]
    end

    SessionPool --> BookArchive
    SessionPool --> EpubPipe
    SessionPool --> TxtP
    SessionPool --> Fb2Arc
    EpubArc -.->|"implements"| BookArchive
    MobiArc -.->|"implements"| BookArchive
    Fb2Arc -.->|"implements"| BookArchive
    Fb2Arc --> Fb2Conv --> Fb2P
    EpubMeta --> EpubToc --> EpubPipe
    Pdb --> Indx --> MobiArc --> MobiP
    MobiP -.->|"复用终态清洗管道"| EpubPipe
```

---

## 3. 多格式解析核心机制深潜 (L4)

### 3.1 EPUB 2 / 3 容错解码与终端清洗 (`data/parser/epub/`)
1. **高容错归档容器 ([`EpubArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubArchive.kt))**：
   - 底层启用 `ignoreLocalFileHeader` 兼容非标准压缩包，构造期建立不可变路径索引（带 `MAX_ARCHIVE_ENTRIES` 上限防护与系统噪声条目过滤）；
   - 针对未置 UTF-8 标志位（EFS）的旧版 Windows/日文打包工具，自动注册 Unicode NFC 及 `GB18030` / `Shift-JIS` 路径别名；
   - 按 `META-INF/encryption.xml` 自动识别 **IDPF / Adobe 字体混淆** 并按需透明反混淆，同时检测不支持的商业 DRM 条目（`hasUnsupportedDrm`）在导入阶段明确拦截；
   - 保留含 `#` 的合法文件名并进行 RFC 3986 路径段编码，补全字体/图片/SVG 等 MIME 类型；内部维护带锁 `smallResourceCache` 并响应 `trimCache` 回收。
2. **元数据与 TOC 区间分桶 (`EpubMetadataParser` / `EpubTocParser`)**：
   - 当标准 `META-INF/container.xml` 缺失或异常时，回退嗅探 OPF / NCX / HTML Spine；忽略 `idref` 大小写差异；
   - 以 EPUB 2 NCX / EPUB 3 Nav 目录项作为逻辑边界合并相邻 Spine 切片，但严格施加 **`MAX_MERGED_SLICE_COUNT = 8`** 与 **`MAX_MERGED_CHAPTER_BYTES = 96KB`** 合并上限，防止粗粒度目录把数十个大章节合并成单个巨型 DOM 拖慢渲染。
   - **同一 Spine 内的多锚点子章节（Multi-Anchor TOC）**：当单个物理 Spine 文件对应多个 `#anchor` 目录项（`meta.tocItems.size > 1`）时，`EpubTocParser.stepTocGuidedDraft` 只生成**一个 `anchorId = null` 的共享 `Chapter` 行**（DB v4→v5 迁移 `consolidateSplitSpineChapters` 也将旧版按多锚点拆出的多行合并为单行），子标题通过 `TocNode.targetChapterIndex`（指向同一章）+ `TocNode.targetAnchor`（锚点 ID）挂在目录树上，由 `collectChapterAnchors` 与 `resolveActiveTocNode(chapterIndex, activeAnchorId)` 负责定位与高亮当前子节；`Chapter.anchorId` 仅用于单条目带锚点章自身的锚点，切勿再把一个物理文件拆成多行章节。
3. **单遍终态清洗管道 ([`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt))**：
   - 将以 `|` 拼接的多物理切片在内存单遍清洗并合并为标准 `<section class="mr-chapter">` 与作用域内联 CSS；
   - 自动展开自闭合非空 XHTML 标签、提升 `<body>` 样式、变基相对与根相对链接/CSS URL、剥离 `<script>` 与事件属性、将单图 SVG 包装归一化为 `<img>` 并经 `EpubImageHeaderParser` 注入固有宽高；
   - 同步抽取高质量插图清单（按最小尺寸 `120px`、面积 `36_000`、宽高比 `<= 5.5` 与跨章重复次数过滤装饰小图）；
   - 内置 `8MB` (`DEFAULT_CACHE_BYTES`) `processedBundleCache` 字节预算 LRU。

### 3.2 MOBI / AZW3 / AZW 解码与管道收敛 (`data/parser/mobi/`)
- 由 `PdbReader`、`MobiHeader`、`MobiCompression`（PalmDOC / HUFF/CDIC）与 `IndxParser` 解析原生二进制容器（同时覆盖 `MOBI`、`AZW3` 与 `AZW`），封装为实现统一 `BookArchive` 契约的 [`MobiArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/MobiArchive.kt)；
- [`MobiHeaderParser`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/MobiHeader.kt) 解析 EXTH 语言（含 Kindle 数字语言码映射为 BCP-47）、`primaryWritingMode`（EXTH 525）与 `pageProgressionDirection`（EXTH 527），驱动排版方向自动推导；
- [`MobiParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/MobiParser.kt) 按 NCX 索引构建逻辑章节，同样施加 **`8` 切片 / `96KB`** 合并封顶并将封面节独立；
- 运行时直接复用 `EpubChapterPipeline` 输出标准 `ChapterBundlePayload`，与 EPUB 共享同一套 Web Reader 渲染、插图浏览、搜索与 TTS 基础设施。

### 3.3 FB2 / FB2.ZIP 解码与章节渲染 (`data/parser/fb2/`)
- [`Fb2Archive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2Archive.kt) 将单文件或 ZIP 内 FB2 XML 映射为只读虚拟归档：`chapters/chNNNN.xhtml`、`styles/fb2.css` 与按需懒解码的 `<binary>` 图片；
- `Fb2XmlReader` 先探测 BOM / XML 声明的编码（无声明时严格 UTF-8 检测，失败回退 Windows-1251），优先 `XmlPullParser` 解析，异常时回退 Jsoup XML 解析；
- `Fb2HtmlConverter` / `Fb2SectionRenderer` 将 `<body>`/`<section>` 转换为逻辑章节（上限 2000 章）、渲染 `poem`/`cite`/`epigraph`/`table` 等结构，分离尾注 body 并生成跳转映射，同时产出目录树与封面路径；
- `Fb2MetadataInjector` 支持在导出阶段将编辑后的标题、作者、出版社、ISBN、封面等写回 FB2 XML `<title-info>` / `<document-info>` 并重打包；
- 实现统一 `BookArchive` 契约，复用 `BookSessionPool`、`BookAssetProvider` 与 `EpubChapterPipeline` 清洗能力。

### 3.4 多语言编码嗅探、BCP-47 语言传播与导出注入
- **非 UTF-8 统计编码嗅探 (`LegacyCharsetSniffer` / [`CharsetSniffer.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/CharsetSniffer.kt))**：在无 BOM 且严格 UTF-8 校验失败时，对首个非 ASCII 字节附近 `8KB` 窗口执行候选编码严格解码 + 语言特征评分（`GB18030`、`Shift-JIS`、`Big5`、`EUC-JP`、`EUC-KR`、`windows-1251`、`KOI8-R`、`windows-1252`），低于可信阈值时才回退默认编码；同时提供 `detectXmlDeclaredCharset` 供 EPUB/FB2 XML 编码声明对齐。
- **BCP-47 语言与书写方向传播**：EPUB `dc:language` / OPF `page-progression-direction`、FB2 `<lang>`、MOBI EXTH 语言码经规范化后写入 `Book.language` 与 `BookMetadataPayload`，阅读器 `ConfigureBook.language` 将其下发至 WebView DOM `html[lang]`，配合 `primaryWritingMode` 与 `pageProgressionDirection` 驱动横排 RTL（如阿拉伯语）与竖排排版。
- **元数据导出注入**：导出/分享入口支持在 `cacheDir/export_staging` 生成一次性重打包副本（`EpubMetadataInjector` / `Fb2MetadataInjector` 按用户勾选字段注入 OPF/XML 与封面，`TxtToEpubExporter` 将 TXT 转为带目录的 EPUB3），全程不修改本地原书文件。

### 3.5 TXT 管道与 OpenType 字体解析
- **TXT 管道**：编码嗅探、双层评分分章（`TxtChapterSplitter`）与 `64KB` 超长章切块详见 [txt-pipeline.md](txt-pipeline.md)。
- **OpenType 字体解析 ([`OpenTypeParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/OpenTypeParser.kt))**：解析用户导入字体的 `OS/2`、`name`、`ttcf`（TrueType Collection）与 `fvar`/`wght` 可变字重轴信息，驱动自定义字体列表展示与 Web Reader 字重映射。

---

## 4. 统一会话池 (`BookSessionPool`)

[`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) 收敛了阅读器（`BookAssetProvider`）、书籍详情页、书内全文搜索与 TTS 服务的物理文件生命周期，消除重复解压与句柄泄漏：

- **签名一致性校验 (`matchesSignature`)**：按 `(id, bookUuid, fileUri, fileSize, fileLastModified, fileHash)` 校验会话有效性；文件替换或重新导入时自动淘汰旧会话。
- **引用计数与按需延迟打开**：`acquire` / `release` 维护 `refCount`；底层的 `BookArchive`（EPUB/MOBI/FB2）与 `BookReadChannel`（TXT）均按需懒打开。
- **统一内存预算与系统回收**：单个 `BookSession` 托管 `EpubChapterPipeline`（`8MB` Bundle LRU）与 TXT `txtChapterCache`（`4MB` 字节 LRU）；响应 `onTrimMemory` 回收空闲会话与归档缓存。

---

## 5. 端到端扫描、传输与并发入库管线 (L3)

```mermaid
sequenceDiagram
    autonumber
    participant UI as BookImportScreen / ViewModel
    participant Scanner as BookScanner / CloudDirectoryScanner
    participant Transfer as TransferManager
    participant Lib as BookLibraryService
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
    Lib->>Lib: 魔数格式嗅探 + 计算文件哈希 + 并发解析元数据/封面<br/>(isReference=true 原位读取 SAF PFD；isReference=false 落盘 filesDir/books 沙盒)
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
   - `LOCAL_SAF`（`isReference = true`，默认方式，覆盖目录扫描、导入页单文件导入及 `LocalImportRequest`）：不复制原文件，通过 `takeReadPermissionIfContent`（`takePersistableUriPermission`）持有持久读权限，导入时基于只读 PFD（`openReadOnlyPfd` + `calculateFastFingerprint(pfd)` + `parsePfdContent`）解析，阅读时由 `BookStorageHelper` / `BookSessionPool` 通过 SAF 描述符原位寻址；`book_sources.localFileUri` 保存 `content://` URI。
   - `LOCAL_SANDBOX`（`isReference = false`）：将外部流拷贝至应用私有沙盒 `filesDir/books/{uuid}.{ext}` 后按本地文件解析，适用于外部 Intent（打开方式/分享，`ExternalBookImport`）、下载传输队列落盘及 `attachLocalSourceToBook`（书籍详情页手动关联源文件，`BookDetailViewModel.attachLocalSource` 传 `false`）等场景；`book_sources.localFileUri` 保存沙盒文件绝对路径。
   - **零残留回滚**：入库或解析失败时自动回滚事务并清理本次未提交入库的沙盒副本与临时封面，原位引用的外部 SAF 源文件不会被删除；`isReference` 是否默认原位取决于调用方，严禁假设 `book.fileUri` 一定是本地文件路径。

---

## 6. 核心源码映射

| 模块 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **统一归档与会话池** | [`BookArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookArchive.kt) · [`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) | 统一归档契约、跨模块会话复用与分级内存回收 |
| **EPUB 解析套件** | [`EpubArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubArchive.kt) · [`EpubParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubParser.kt) · [`EpubTocParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubTocParser.kt) · [`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt) | 容错 ZIP 归档、字体反混淆、TOC 分桶与单遍终端 HTML 清洗 |
| **MOBI/AZW3/AZW 套件** | [`MobiArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/MobiArchive.kt) · [`MobiParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/MobiParser.kt) · [`IndxParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/mobi/IndxParser.kt) | PDB/PalmDOC/HUFF-CDIC 解码、EXTH 语言与书写方向提取、KF8 虚拟归档与逻辑章节合并 |
| **FB2 套件** | [`Fb2Archive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2Archive.kt) · [`Fb2HtmlConverter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2HtmlConverter.kt) · [`Fb2Parser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2Parser.kt) · [`Fb2MetadataInjector.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/fb2/Fb2MetadataInjector.kt) | FB2 XML 编码嗅探、虚拟章节 XHTML、富结构渲染、尾注章节与导出元数据注入 |
| **编码与检索块工具** | [`CharsetSniffer.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/CharsetSniffer.kt) · [`HtmlBlockExtractor.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/HtmlBlockExtractor.kt) | 遗留多字节/单字节编码统计嗅探、XML 编码声明解析、跨格式统一可见段落块抽取（与 Web `BLOCK_SELECTOR` 对齐） |
| **TXT 与 EPUB3 导出套件** | [`TxtParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtParser.kt) · [`TxtChapterSplitter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtChapterSplitter.kt) · [`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt) | 编码探测、双层评分分章、$O(1)$ 字节切片与 TXT 转 EPUB3 导出 |
| **本地扫描与存储** | [`BookScanner.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/BookScanner.kt) · [`BookStorageHelper.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/storage/BookStorageHelper.kt) | 并发 SAF 目录扫描、内容寻址封面提交与 `BookReadChannel` 封装 |
| **统一传输与入库中枢** | [`TransferManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/transfer/TransferManager.kt) · [`BookLibraryService.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/repository/BookLibraryService.kt) | 统一传输队列调度、指纹自动复活、免下载入架与原子入库 |
