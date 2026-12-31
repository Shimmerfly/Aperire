# TXT 纯文本数据流与 HTML 管道 (TXT Pipeline)

[← 返回架构总览](overview.md) · [格式解析与导入管线总览 →](book-ingestion-and-parsers.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **TXT 纯文本编码探测、双层评分分章引擎、统一会话池与 $O(1)$ 字节寻址切片管道**。在统一阅读器架构下，TXT 与 EPUB / MOBI / AZW3 / AZW / FB2 / 外部扩展在线连载统一收敛至 Web Reader 渲染微内核，TXT 管道专注于 **“低内存流式分章、超长章安全切块、SAF/沙盒统一无锁 `pread` 寻址与终端规范 HTML 直出”**。

> **实现边界**：编码嗅探、流式字节行扫描、双层分章、64KB 切块、终端 HTML 包装与并行搜索全部在 Rust [`txt.rs`](../../core/native/rust/crates/aperire-core/src/parser/txt.rs) / [`charset.rs`](../../core/native/rust/crates/aperire-core/src/parser/charset.rs) / [`search.rs`](../../core/native/rust/crates/aperire-core/src/parser/search.rs) 中执行。Kotlin 侧 [`TxtParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtParser.kt) 为 UniFFI 调用门面，句柄生命周期由 `BookSessionPool` 的 `RustNativeTxtHandle`（封装 UniFFI `TxtBookHandle`）托管。

---

## 1. 系统边界与数据流拓扑图 (L1)

本地 TXT 文件（应用沙盒副本或 SAF `content://` 原位引用）从导入分章到运行时章节供给，经历以下端到端管道：

```mermaid
flowchart TD
    DiskFile["本地 TXT 文件<br/>(应用沙盒 / dup'd SAF OwnedFd)"]
    RustScan["Rust txt.rs 流式扫描<br/>(detect_txt_charset_name · 流式字节行读取 · 双层评分分章 · 64KB 切块)"]
    RoomDB["Room 数据库 (chapters)<br/>(startByteOffset / byteLength / resourcePath)"]
    SessionPool["BookSessionPool & BookSession<br/>(RustNativeTxtHandle → TxtBookHandle pread · 4MB 字节预算 LRU)"]
    AssetProvider["BookAssetProvider<br/>(虚拟域 https://reader.aperire.local/ 拦截)"]
    RustBundle["TxtBookHandle.loadChapterBundle<br/>(Rust pread 切片 + parse_content_to_html)"]
    WebEngine["Web Reader 渲染微内核<br/>(常驻 App Shell · ChapterBundlePayload)"]

    DiskFile --> RustScan
    RustScan -->|"持久化章节索引 (FfiTxtChaptersResult)"| RoomDB
    WebEngine -->|"请求 chapter_X.html (bundle)"| AssetProvider
    AssetProvider -->|"查询字节偏移"| RoomDB
    AssetProvider -->|"复用会话与原生句柄"| SessionPool
    SessionPool -->|"未命中时按偏移读取与包装"| RustBundle
    RustBundle -->|"CachedChapterBundle"| SessionPool
    SessionPool -->|"ChapterBundlePayload JSON"| AssetProvider
    AssetProvider -->|"200 OK 响应 (按需简繁转换)"| WebEngine
```

---

## 2. 内部处理模块架构图 (L2)

```mermaid
flowchart TB
    subgraph RustIngestion ["1. Rust 导入与索引构建期 (parser/txt.rs · charset.rs · word_counter.rs)"]
        CharsetDetector["detect_txt_charset_name<br/>(BOM / 8192B 严格 UTF-8 严检 / encoding_rs 多候选统计评分 / GB18030 回退)"]
        ByteLines["流式字节行扫描 (STREAM_CHUNK_BYTES = 64KB)<br/>(CRLF 跨块处理 · UTF-16 对齐 · >=512KB 大文件并行扫描)"]
        PrimaryTier["Primary 规则匹配<br/>(中文章回 / 英文 Chapter / 序言番外)"]
        Tier2Scorer["Tier2 候选统计评分<br/>(数字/中文序号 · 间隔中位数 · 覆盖率打分)"]
        TocFilter["TOC 连续目录块过滤<br/>(>=5 行且字节间隔 <=160B 自动跳过)"]
        Checkpoints["BoundaryCheckpoints<br/>(4KB 段落锚点 · 超 64KB 章节切块 · 40KB 回退分块)"]
        WordCount["word_counter.rs<br/>(全书与单章密集词素统计)"]
    end

    subgraph TxtHandleOps ["2. Rust 运行时切片 (TxtBookHandle · parser/txt.rs)"]
        Pread["RandomAccessSource 无锁 pread<br/>(沙盒 FileSource / SAF dup'd OwnedFd / MemorySource)"]
        ToHtml["parse_content_to_html<br/>(XSS 转义 · 标题 h2 去重 · 包装 <section class='mr-chapter'>)"]
        Bundle["TxtBookHandle.load_chapter_bundle<br/>(直出 FfiChapterBundle → ChapterBundlePayload)"]
    end

    subgraph KotlinRuntime ["3. Kotlin 会话池与交付 (BookSessionPool · TxtParser · BookAssetProvider)"]
        TxtParserApi["TxtParser (UniFFI 门面)<br/>(parseBook / loadChapterBundle / parseContentToHtml / detectCharset)"]
        ByteLru["txtChapterCache<br/>(按字节计费 LruCache · 默认 4MB)"]
        SnippetSearch["快速摘要与并行搜索<br/>(loadChapterSnippet 4KB 采样 · searchChapters / search_txt_*)"]
        ScriptConv["ChineseScriptConverter<br/>(Rust chinese.rs · 序列化时实时简繁转换)"]
        AssetInterceptor["BookAssetProvider<br/>(窗口预载 · 虚拟域供给)"]
    end

    CharsetDetector --> ByteLines --> PrimaryTier --> TocFilter --> Checkpoints --> WordCount
    PrimaryTier -.->|"无 Primary 命中时"| Tier2Scorer --> TocFilter
    TxtParserApi -.->|"parse_txt_fd / extract_txt_chapters_bytes"| RustIngestion
    Pread --> ToHtml --> Bundle --> TxtParserApi
    TxtParserApi --> ByteLru --> AssetInterceptor
    SessionPoolLink["BookSessionPool.resolveTxtHandle()"] --> Pread
    AssetInterceptor -->|"bundle.toUtf8Bytes(chineseConversionProvider())"| ScriptConv
    Pread --> SnippetSearch
```

---

## 3. 核心机制深潜 (L4)

### 3.1 编码嗅探与零内存暴涨流式扫描（Rust `txt.rs` + `charset.rs`）
1. **编码嗅探（`detect_txt_charset_name` / `TxtParser.detectCharset`）**：
   - 优先识别 UTF-8 / UTF-16LE / UTF-16BE BOM（并在解码后统一剥离正文开头的 BOM 字符）；
   - 无 BOM 时采样前 **`8192` 字节 (`CHARSET_SAMPLE_SIZE`)** 执行严格 UTF-8 解码；非纯 ASCII 且严格 UTF-8 失败时，委托 `charset.rs` 基于 `encoding_rs` 对 `GB18030`、`Shift-JIS`、`Big5`、`EUC-JP`、`EUC-KR`、`windows-1251`、`KOI8-R`、`windows-1252` 等候选做严格解码与语言特征评分，仅在候选均不可信时回退 `GB18030`。
2. **流式字节行扫描**：
   - 在 Rust 内使用 `64KB` (`STREAM_CHUNK_BYTES`) 缓冲区直接在原始字节上扫描 `\n`，妥善处理 CRLF 跨块边界与 UTF-16 宽字符对齐；
   - 全程仅保存候选标题与稀疏段落检查点，不将整书正文载入 JVM/Rust 堆内存；对 `>= 512KB`（`PARALLEL_TXT_MIN_BYTES`）的文件按 `>= 256KB` 块在 `rayon` 上并行扫描标题候选再归并，超大 TXT 不会 OOM。

### 3.2 双层分章引擎与超长章保护（[`txt.rs`](../../core/native/rust/crates/aperire-core/src/parser/txt.rs)）
1. **两级标题识别**：
   - **Primary 级**：匹配中文章节（`第X章/节/回/卷/折/篇/集/幕/部/话/讲`，支持装饰前缀与正文误匹配粒子过滤）、英文章节（`Chapter/Part/Book/Section/Act/Episode/Volume/Prologue/Epilogue`）以及特例节（`楔子/序章/前言/引子/尾声/终章/后记/番外/外传/完本感言/大结局`）。
   - **Tier2 统计回退级**：当 Primary 未覆盖全文时，对数字分隔（`1. 标题`）、裸数字行、括号数字、中文数字序号等候选族进行统计打分（校验最少候选数 `>= 3`、间隔中位数 `>= 600B`、全文覆盖率 `>= 45%` 与综合得分 `>= 55.0`），避免把正文里的编号列表误判为章节。
2. **连续目录块过滤 (TOC Block Suppression)**：
   - 某些网络 TXT 开头内嵌整段“目录列表”；当检测到连续 `>= 5` 个候选行且相邻间距 `<= 160B` 时，自动识别为内嵌目录块并过滤，避免产生大量空白假章节。
3. **超长章切块与无章节回退（`BoundaryCheckpoints`）**：
   - 扫描期间每 `4KB` (`CHECKPOINT_INTERVAL_BYTES`) 记录一次自然段落边界偏移与累计字数；
   - 单章超过 **`64KB` (`MAX_CHAPTER_BYTES`)** 时，利用二分查找在最近段落边界切分为子分片，防止超长单章拖垮 WebView 排版与显存；
   - 若全文未命中任何有效章节标题，自动按 **`~40KB` (`TARGET_FALLBACK_CHUNK_BYTES`)** 的目标块长在段落边界切分。

### 3.3 统一会话池、$O(1)$ 字节寻址与多通道支持
1. **确定性虚拟资源路径**：
   - 分章为每章分配确定性相对路径 `resourcePath = "chapter_${index}.html"`，由 `BookAssetProvider` 映射至虚拟域 `https://reader.aperire.local/books/${bookUuid}/...`。
2. **SAF 与沙盒统一原生句柄（[`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) 的 `RustNativeTxtHandle`）**：
   - `BookSession.resolveTxtHandle()` 懒打开 `RustNativeTxtHandle.open(context, fileUri, charset)`：沙盒文件走 `TxtBookHandle.openFile`，可寻址 SAF PFD 经 `dup` 后以 `TxtBookHandle.openFd` 将独立 `OwnedFd` 所有权移交 Rust；不可寻址的 SAF 管道流回退 `spoolPfdToTempFile` 临时落盘，必要时另有 `resolveTxtChannel()` 的 `FileChannel` 兼容路径。
   - 底层 `FileSource` 通过位置读取（Unix `FileExt::read_at` / Windows `seek_read`）实现无锁并发 `pread`，Chromium 并发章节预取无需加互斥锁；单次读取上限由 `MAX_CHAPTER_READ_BYTES = 16MB` 兜底防护。
   - `txtChapterCache` 为默认 `4MB` 字节计费 LRU；`BookSessionPool` 全局暖会话上限为 `2`（`MAX_WARM_SESSIONS`），`onTrimMemory` 时收缩缓存（低内存 TXT 预算 `1MB`）并释放空闲会话句柄。
3. **快速摘要、全书搜索与段落块提取**：
   - `loadChapterSnippet` 直接从 `startByteOffset` 局部读取至多 `4096B` 提取摘要；
   - **全书并行搜索**走 Rust `search.rs`（`TxtBookHandle.searchChapters` 或顶层 `search_txt_file` / `search_txt_fd`，`rayon` 并行分章 + 零 DOM 流式预筛 + `memchr`/`memmem` 查找 + `Cow` 借用投影），与领域层 `BookSearchMatcher` 及 Web 端高亮范围语义对齐；单章检索块经 `BookSessionPool` → `RustNativeTxtHandle.extractChapterBlocks`（或 `TxtParser.extractSearchBlocks`）获取。

### 3.4 规范终端 HTML5 包装与样式解耦
- 终端 HTML 包装由 Rust `parse_content_to_html` 执行（Kotlin `TxtParser.parseContentToHtml` 仅是调用 `parseTxtContentToHtml` 的内部门面），再封装为 `ChapterBundlePayload` JSON：
  - 外层包裹 `<section class="mr-chapter" id="chapter-$index" data-chapter-index="$index">`；
  - 首行标题经 `resolve_heading_for_first_line` 判定后转义为 `<h2>`（与预期章节标题比对去重），正文非空行去除首尾空白后转义为 `<p>`；
  - 不注入全角空格 `　　` 或内联像素样式，段首缩进与空白行策略由 Web Reader CSS（`--reader-indent`）与排版配置统一接管；`CachedChapterBundle`（定义于 `ChineseScriptConverter.kt`）在 `txtChapterCache` 中缓存**未转换简繁的原文 Bundle**，简繁转换延后至 `BookAssetProvider.buildBundleResponse` 序列化响应字节时通过 `bundle.toUtf8Bytes(chineseConversionProvider())`（底层调用 `ChineseScriptConverter.convertBundlePayload` → Rust `chinese.rs`）实时完成，因此同一 LRU 缓存可同时服务简体与繁体显示。

### 3.5 TXT 转 EPUB3 导出

- **TXT 转 EPUB3 导出（[`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt) → `exportTxtToEpubFileFfi`）**：
  - Kotlin 仅把书籍元数据、目标编码与章节 `(startByteOffset, byteLength)` 区间规格序列化为 JSON 请求传给 Rust `export.rs`；Rust 直接对源 TXT 按章 `pread` 并流式写出合规 EPUB3 容器（OPF 注入标题、多作者、语言、封面与 `page-progression-direction`），零跨 FFI 正文拷贝；
  - 导出文件仅写入导出暂存目录（`cacheDir/export_staging`），完成后交付调用方并清理临时副本，绝不改动原 TXT。

---

## 4. 源码映射

| 层 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **Rust TXT 引擎** | [`txt.rs`](../../core/native/rust/crates/aperire-core/src/parser/txt.rs) · [`charset.rs`](../../core/native/rust/crates/aperire-core/src/parser/charset.rs) · [`word_counter.rs`](../../core/native/rust/crates/aperire-core/src/parser/word_counter.rs) · [`search.rs`](../../core/native/rust/crates/aperire-core/src/parser/search.rs) | `encoding_rs` 编码嗅探、流式字节扫描、双层评分分章、64KB 超长章切块、词素统计、终端 HTML 包装、无锁 `pread` `TxtBookHandle` 与 `rayon` 全书并行搜索 |
| **Kotlin 解析门面** | [`TxtParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtParser.kt) | `parse_txt_file` / `parse_txt_fd` / `parse_txt_bytes`、编码检测与 HTML 包装的 UniFFI 薄封装及字符集名称解析 |
| **TXT→EPUB3 导出** | [`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt)（底层 `export.rs`） | 传递字节区间与元数据请求，由 Rust 无跨 FFI 正文拷贝地流式导出 EPUB3 |
| **统一会话池** | [`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) | `RustNativeTxtHandle` 封装 `TxtBookHandle`（`File` / SAF dup'd `OwnedFd` 所有权管理）、暖会话 LRU 淘汰、`4MB` 字节预算缓存与 `onTrimMemory` 回收 |
| **虚拟域资产网关** | [`BookAssetProvider.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookAssetProvider.kt) | 虚拟域名拦截、相邻章节窗口预载、响应序列化时实时简繁转换与 WebView 资源响应供给 |
