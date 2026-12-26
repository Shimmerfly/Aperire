# TXT 纯文本数据流与 HTML 管道 (TXT Pipeline)

[← 返回架构总览](overview.md) · [格式解析与导入管线总览 →](book-ingestion-and-parsers.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **TXT 纯文本编码探测、双层评分分章引擎、统一会话池与 $O(1)$ 字节寻址切片管道**。在统一阅读器架构下，TXT 与 EPUB / MOBI / AZW3 / AZW / FB2 / 外部扩展在线连载统一收敛至 Web Reader 渲染微内核，TXT 管道专注于 **“低内存流式分章、超长章安全切块、SAF/沙盒统一无锁寻址与终端规范 HTML 直出”**。

---

## 1. 系统边界与数据流拓扑图 (L1)

本地 TXT 文件（应用沙盒副本或 SAF `content://` 原位引用）从导入分章到运行时章节供给，经历以下端到端管道：

```mermaid
flowchart TD
    DiskFile["本地 TXT 文件<br/>(应用沙盒 / SAF content://)"]
    ByteReader["ByteLineReader & detectCharset<br/>(BOM / 8KB UTF-8 严检 / LegacyCharsetSniffer 评分 / GB18030 回退)"]
    Splitter["TxtChapterSplitter<br/>(Primary + Tier2 评分 · 目录块过滤 · 64KB 超长章切分)"]
    RoomDB["Room 数据库 (chapters)<br/>(startByteOffset / byteLength / resourcePath)"]
    SessionPool["BookSessionPool & BookSession<br/>(BookReadChannel 复用 · 4MB 字节预算 LRU)"]
    AssetProvider["BookAssetProvider<br/>(虚拟域 https://reader.aperire.local/ 拦截)"]
    HtmlPipeline["TxtParser.loadChapterBundle<br/>(FileChannel 局部切片 · parseContentToHtml)"]
    WebEngine["Web Reader 渲染微内核<br/>(常驻 App Shell · ChapterBundlePayload)"]

    DiskFile --> ByteReader --> Splitter
    Splitter -->|"持久化章节索引"| RoomDB
    WebEngine -->|"请求 chapter_X.html (bundle)"| AssetProvider
    AssetProvider -->|"查询字节偏移"| RoomDB
    AssetProvider -->|"复用会话与通道"| SessionPool
    SessionPool -->|"未命中时局部读取与包装"| HtmlPipeline
    HtmlPipeline -->|"CachedChapterBundle"| SessionPool
    SessionPool -->|"ChapterBundlePayload JSON"| AssetProvider
    AssetProvider -->|"200 OK 响应"| WebEngine
```

---

## 2. 内部处理模块架构图 (L2)

TXT 数据管道源码收敛于 [`core/data/.../data/parser/`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/)，核心由三大阶段协作：

```mermaid
flowchart TB
    subgraph IngestionStage ["1. 导入与索引构建期 (TxtParser & TxtChapterSplitter)"]
        CharsetDetector["detectCharset + LegacyCharsetSniffer<br/>(BOM / 8KB UTF-8 严检 / CJK·西里尔·西欧多候选统计评分)"]
        PrimaryTier["Primary 规则匹配<br/>(中文章回 / 英文 Chapter / 序言番外)"]
        Tier2Scorer["Tier2 候选统计评分<br/>(数字/中文序号 · 间隔中位数 · 覆盖率打分)"]
        TocFilter["TOC 连续目录块过滤<br/>(>=5 行且字节间隔 <=160B 自动跳过)"]
        Checkpoints["BoundaryCheckpoints<br/>(4KB 段落锚点 · 超 64KB 章节切块 · 40KB 回退分块)"]
        WordCount["WordCounter.countWords<br/>(全书与单章密集词素统计)"]
    end

    subgraph RuntimeStage ["2. 运行时通道与终端结构生成 (BookSession & TxtParser)"]
        ReadChannel["BookReadChannel / FileChannel<br/>(兼容沙盒与 SAF · 无锁位置读取)"]
        HtmlEscape["appendEscapedHtml<br/>(XSS 字符转义)"]
        SectionWrapper["parseContentToHtml<br/>(包装为 <section class='mr-chapter'>)"]
        BundleEncoder["loadChapterBundle / ChapterBundlePayload<br/>(直出统一章节载荷 JSON)"]
        ScriptConv["ChineseScriptConverter<br/>(可选实时简繁转换)"]
    end

    subgraph CacheAndDelivery ["3. 会话池缓存与辅助能力 (BookSessionPool & BookAssetProvider)"]
        ByteLru["txtChapterCache<br/>(按字节计费 LruCache · 默认 4MB)"]
        SnippetLoader["loadChapterSnippet<br/>(首部 4KB 局部采样 O(1) 摘要提取)"]
        SearchBlock["extractSearchBlocks / extractChapterBlocks<br/>(全文检索经 extractSearchBlocks · 原始分行导出经 extractChapterBlocks)"]
        AssetInterceptor["BookAssetProvider<br/>(窗口预载 · 虚拟域供给)"]
    end

    CharsetDetector --> PrimaryTier --> TocFilter --> Checkpoints --> WordCount
    PrimaryTier -.->|"无 Primary 命中时"| Tier2Scorer --> TocFilter
    ReadChannel --> HtmlEscape --> SectionWrapper --> BundleEncoder
    BundleEncoder --> ByteLru --> AssetInterceptor
    AssetInterceptor -->|"响应序列化时按 chineseConversionProvider 实时转换（不改写 LRU 原文缓存）"| ScriptConv
    ReadChannel --> SnippetLoader
    ReadChannel --> SearchBlock
```

---

## 3. 核心机制深潜 (L4)

### 3.1 编码嗅探与零内存暴涨流式扫描
1. **编码嗅探 (`TxtParser.detectCharset` + `LegacyCharsetSniffer`)**：
   - 优先识别 UTF-8 / UTF-16LE / UTF-16BE BOM（并统一剥离正文开头的 BOM 字符）；
   - 无 BOM 时采样前 **`8192` 字节 (`CHARSET_SAMPLE_SIZE`)** 执行严格 UTF-8 解码；非纯 ASCII 且严格 UTF-8 失败时，委托 `LegacyCharsetSniffer.detect` 对 `GB18030`、`Shift-JIS`、`Big5`、`EUC-JP`、`EUC-KR`、`windows-1251`、`KOI8-R`、`windows-1252` 等候选做严格解码与按非 ASCII 字节归一化评分，仅在候选均不可信时回退 `GB18030`。
2. **流式字节行读取 (`ByteLineReader`)**：
   - 使用 `64KB` (`LINE_READER_BUFFER_SIZE`) 滑动缓冲区直接在原始字节上扫描 `\n`，妥善处理 CRLF 跨块边界与 UTF-16 宽字符低位对齐；
   - 全程仅保存候选标题与稀疏段落检查点，不将整书正文载入堆内存，数百 MB 超大 TXT 亦不会 OOM。

### 3.2 双层分章引擎与超长章保护 ([`TxtChapterSplitter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtChapterSplitter.kt))
1. **两级标题识别**：
   - **Primary 级**：匹配中文章节（`第X章/节/回/卷/折/篇/集/幕/部/话/讲`，支持装饰前缀与正文误匹配粒子过滤）、英文章节（`Chapter/Part/Book/Section/Act/Episode/Volume/Prologue/Epilogue`）以及特例节（`楔子/序章/前言/引子/尾声/终章/后记/番外/外传/完本感言/大结局`）。
   - **Tier2 统计回退级**：当 Primary 未覆盖全文时，对数字分隔（`1. 标题`）、裸数字行、括号数字、中文数字序号等候选族进行统计打分（校验最少候选数 `>= 3`、间隔中位数 `>= 600B`、全文覆盖率 `>= 45%` 与综合得分 `>= 55.0`），避免把正文里的编号列表误判为章节。
2. **连续目录块过滤 (TOC Block Suppression)**：
   - 某些网络 TXT 开头内嵌整段“目录列表”；当检测到连续 `>= 5` 个候选行且相邻间距 `<= 160B` 时，自动识别为内嵌目录块并过滤，避免产生大量空白假章节。
3. **超长章切块与无章节回退 (`BoundaryCheckpoints`)**：
   - 扫描期间每 `4KB` (`CHECKPOINT_INTERVAL_BYTES`) 记录一次自然段落边界偏移与累计字数；
   - 单章超过 **`64KB` (`MAX_CHAPTER_BYTES`)** 时，利用二分查找在最近段落边界切分为子分片，防止超长单章拖垮 WebView 排版与显存；
   - 若全文未命中任何有效章节标题，自动按 **`~40KB` (`TARGET_FALLBACK_CHUNK_BYTES`)** 的目标块长在段落边界切分。

### 3.3 统一会话池、$O(1)$ 字节寻址与多通道支持
1. **确定性虚拟资源路径**：
   - 分章为每章分配确定性相对路径 `resourcePath = "chapter_${index}.html"`，由 `BookAssetProvider` 映射至虚拟域 `https://reader.aperire.local/books/${bookUuid}/...`。
2. **SAF 与沙盒统一通道 ([`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt))**：
   - 通过 `BookStorageHelper.openReadChannel(context, book.fileUri)` 统一封装本地沙盒文件与 SAF `content://` 描述符（`BookReadChannel`）；
   - `BookSession` 托管延迟打开的 `FileChannel` 与 `txtChapterCache`（按字节计费 `4MB` LRU，避免超大章节撑爆固定条数缓存）；支持引用计数复用与 `onTrimMemory` 压力分级回收。
   - 利用 `FileChannel.read(ByteBuffer, long position)` 的位置读取无锁并发特性，Chromium 并发章节预取无需加互斥锁；单次读取上限由 `MAX_CHAPTER_READ_BYTES = 16MB` 兜底防护。
3. **快速摘要、全文搜索与 TTS 段落提取**：
   - `loadChapterSnippet` 直接从 `startByteOffset` 局部读取至多 `4096B` 提取摘要，耗时 $< 0.1\text{ms}$；
   - **全文搜索**走 `TxtParser.extractSearchBlocks(channel, charsetName, chapter, conversionMode)`：按字节偏移局部读取文本后执行可选 `ChineseScriptConverter.convertText` 简繁归一，再按非空行切分为段落块；`BookRepository` 负责调度并借助 `BookSession.searchBlocksCache` 缓存检索块，最终交由领域层 `BookSearchMatcher`（Unicode 折叠投影 + 原文索引映射 + 整词边界判定）完成匹配计数，与 Web 端高亮范围对齐。
   - **原始段落切片** `extractChapterBlocks` 仅做原始文本按非空行切分（不做简繁转换），用于 `TxtToEpubExporter` 等需保留原文逐行结构的导出场景（注意 `TxtParser` 不存在 `searchChapter` 方法；EPUB 侧另有 `EpubParser.searchChapter`）。

### 3.4 规范终端 HTML5 包装与样式解耦
- `TxtParser.parseContentToHtml` 将纯文本直接转换为符合 Web Reader 舞台契约的终端结构，再包装为 `ChapterBundlePayload` JSON：
  - 外层包裹 `<section class="mr-chapter" id="chapter-$index" data-chapter-index="$index">`；
  - 首行标题转义为 `<h2>`（与预期章节标题比对去重），正文非空行去除首尾空白后转义为 `<p>`；
  - 不注入全角空格 `　　` 或内联像素样式，段首缩进与空白行策略由 Web Reader CSS（`--reader-indent`）与排版配置统一接管；`loadChapterBundle` 产出的 `CachedChapterBundle` 在 `txtChapterCache` 中缓存**未转换简繁的原始文本 HTML**，简繁转换延后至 `BookAssetProvider.buildBundleResponse` 序列化响应字节时通过 `bundle.toUtf8Bytes(chineseConversionProvider())`（底层调用 `ChineseScriptConverter.convertBundlePayload`）实时完成，因此同一 LRU 缓存可同时服务简体与繁体显示。

### 3.5 TXT 转 EPUB3 导出

- **TXT 转 EPUB3 导出 ([`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt))**：
   - 基于同一分章结果生成合规 EPUB3 容器（OPF 注入编辑后的标题、多作者、语言、封面与 `page-progression-direction`），仅在导出暂存目录生成副本，不改动原 TXT。

---

## 4. 源码映射

| 模块 | 源码文件 | 职责 |
| :--- | :--- | :--- |
| **TXT 解析与切片** | [`TxtParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtParser.kt) | 编码探测、`ByteLineReader`、局部字节读取、终端 HTML / `ChapterBundlePayload` 封装、摘要与搜索 |
| **编码与检索辅助** | [`CharsetSniffer.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/CharsetSniffer.kt) · [`TxtToEpubExporter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtToEpubExporter.kt) | `LegacyCharsetSniffer` 多候选统计编码评分、XML 声明编码解析与 TXT 转 EPUB3 导出 |
| **双层分章引擎** | [`TxtChapterSplitter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/TxtChapterSplitter.kt) | Primary/Tier2 标题分级评分、目录块过滤、`BoundaryCheckpoints` 超长章与无章切块 |
| **统一会话池** | [`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt) | 跨页面复用 `BookReadChannel` / `BookArchive`、`4MB` 字节预算 TXT LRU 缓存与内存回收 |
| **虚拟域资产网关** | [`BookAssetProvider.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookAssetProvider.kt) | 虚拟域名拦截、相邻章节窗口预载、实时简繁转换与 WebView 资源响应供给 |
