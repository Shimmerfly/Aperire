# 外部扩展引擎与发现架构 (Extension Engine)

[← 返回架构总览](overview.md) · [外部扩展开发指南 →](../guides/extension-development.md)

本文档遵循信息金字塔编排规范，阐述 **Aperire** 中立扩展引擎（`extensions/sdk/`、`domain/extension/`、`data/extension/` 与 `ui/discover/`）的外部多仓库管理、QuickJS 沙箱安全边界、域名权限确认、加密会话管理及离线 EPUB3 缓存架构。

> **核心隔离原则**：Aperire 主仓库、官方 APK 与官网/CDN **不包含任何内置在线书源、站点解析代码或默认扩展仓库地址**。底部「发现」标签页在未安装扩展时默认自动隐藏（可在「设置 → 书籍管理 → 发现标签页」配置），仅在用户自行添加外部 HTTPS 扩展仓库并按需安装扩展后启用。

---

## 1. 系统边界与总览图 (L1)

```mermaid
flowchart LR
    User["用户操作<br/>(设置 / 发现 / 阅读器)"]
    ExtRepo["用户自添加外部 HTTPS 仓库<br/>(manifest.json + *.js)"]
    SourceSite["扩展声明的第三方目标站点"]
    ImageCdn["外部图片 CDN<br/>(无 Cookie HTTPS)"]

    subgraph AperireApp ["Aperire App"]
        ManageUI["ExtensionManagementScreen<br/>(多仓库管理 / 权限确认 / 安装卸载)"]
        DiscoverUI["Discover & WebView Login<br/>(未装扩展时 Dock 自动隐藏)"]
        RepoMgr["ExtensionRepositoryManager<br/>(repos.json / installed / SHA-256)"]
        Bridges["Host Security Bridges<br/>(HTTP 白名单 / HTML 清洗 / Keystore Cookie)"]
        QuickJS["QuickJS Sandbox<br/>(Rust rquickjs · 已安装 IIFE 脚本)"]
        Persistence["Room & File Sandbox<br/>(RemoteBookDb / EPUB3)"]
    end

    User --> ManageUI
    User --> DiscoverUI
    ManageUI --> RepoMgr
    DiscoverUI --> RepoMgr
    RepoMgr <--> QuickJS
    QuickJS <--> Bridges
    RepoMgr --> Persistence
    RepoMgr -->|"HTTPS + 强制 SHA-256 校验"| ExtRepo
    Bridges -->|"清单域名白名单 + 限流"| SourceSite
    Bridges -->|"无 Cookie 图片拉取"| ImageCdn
    DiscoverUI -.->|"可选站内登录"| SourceSite
```

---

## 2. 内部模块分层架构图 (L2)

```mermaid
flowchart TD
    subgraph UI ["Presentation Layer (ui/discover & ui/settings)"]
        DiscoverScreen["DiscoverScreen / DiscoverFilterSheet"]
        WorkDetail["DiscoverWorkDetailScreen / AuthorScreen"]
        LoginScreen["ExtensionLoginScreen (WebView)"]
        ExtSettings["ExtensionManagementScreen (仓库/安装/权限确认)"]
        BookMgmt["BookManagementSettingsScreen (发现标签页显隐)"]
    end

    subgraph Domain ["Domain Layer (domain/extension & domain/library)"]
        Contracts["ExtensionEngine / Contracts"]
        Models["ExtensionManifest / ExtensionRepositoryConfig / DiscoverTabVisibility"]
        Errors["DomainBlocked / RateLimit Exceptions"]
    end

    subgraph Data ["Data Layer (data/extension & data/db)"]
        Manager["ExtensionRepositoryManager"]
        Runtime["ExtensionJsRuntime (Kotlin 门面 → UniFFI RustExtensionJsRuntime / rquickjs)"]
        HttpBridge["ExtensionHttpBridge & HostRateLimiter (OkHttp)"]
        HtmlBridge["Rust HTML/CSS 桥 (html5ever/scraper)<br/>QuickJS 内 __aperireBridge 原生闭包"]
        OnlineFmt["OnlineChapterBundleFormatter<br/>(Rust 在线章节格式化门面)"]
        CookieStore["EncryptedExtensionCookieStore (Keystore AES-GCM)"]
        Downloader["ExtensionDownloadExecutor & Epub3Builder (buildEpub3FileFfi → Rust export.rs)"]
        RemoteDb["RemoteBookDb (remote_book_bindings / remote_chapter_cache)"]
    end

    subgraph NeutralSdk ["Neutral TypeScript SDK (extensions/sdk)"]
        Sdk["extensions/sdk/src/index.ts (协议类型 + defineExtension + host 桥封装)"]
    end

    UI --> Contracts
    UI --> Manager
    Manager --> Runtime
    Runtime --> HttpBridge
    Runtime --> HtmlBridge
    Manager --> CookieStore
    Manager --> Downloader
    Manager --> OnlineFmt
    Downloader --> RemoteDb
    Sdk -.->|"供外部独立扩展仓库打包引用"| Runtime
```

---

## 3. 核心运行时序流图 (L3)

### 3.1 外部仓库添加、权限确认与安全安装流

```mermaid
sequenceDiagram
    autonumber
    participant User as 设置 → 扩展
    participant UI as ExtensionManagementScreen
    participant Mgr as ExtensionRepositoryManager
    participant Repo as 外部 HTTPS 扩展仓库
    participant FS as filesDir/extensions/installed

    User->>UI: 输入外部仓库 URL（HTTPS）
    UI->>Mgr: addRepository(rawUrl)
    Mgr->>Mgr: 校验 HTTPS 协议与公网域名（防 SSRF），规范化为 manifest.json
    Mgr->>Repo: GET /manifest.json
    Repo-->>Mgr: ExtensionRepositoryManifest (schemaVersion=1)
    Mgr-->>UI: 持久化 repos.json 并展示可用扩展列表
    User->>UI: 点击安装或更新
    UI-->>User: 弹出权限确认框（展示声明 domains 列表；更新新增域名时高亮警示）
    User->>UI: 确认信任并安装
    UI->>Mgr: installOrUpdateExtension(repoUrl, manifest)
    Mgr->>Mgr: 校验 apiVersion、非空 64 位 SHA-256、公网域名、跨仓归属
    Mgr->>Repo: GET /<entry>.js（防路径穿越）
    Repo-->>Mgr: 脚本字节流
    Mgr->>Mgr: 校验 actualSha256 == manifest.sha256
    Mgr->>FS: .tmp 原子落盘 + 写入 installed.json + 刷新 installedExtensions
```

### 3.2 在线阅读与离线缓存流

```mermaid
sequenceDiagram
    autonumber
    participant Asset as BookAssetProvider / 调用方
    participant Loader as OnlineChapterAssetLoader
    participant DB as Room (RemoteBookDao / remote_chapter_cache)
    participant Mgr as ExtensionRepositoryManager
    participant JS as RustExtensionJsRuntime (Rust rquickjs 上下文)
    participant HTTP as ExtensionHttpBridge (Kotlin / OkHttp)
    participant Site as 扩展声明的目标站点

    Note over Asset,DB: 在线阅读路径由 BookAssetProvider 调 OnlineChapterAssetLoader.loadChapterBundle；详情试读可直接调 Loader.loadChapterContent
    Asset->>Loader: loadChapterBundle(bookUuid, chapter) / loadChapterContent(...)
    Loader->>DB: getChapterCache(bookUuid, chapterId)
    Loader->>Loader: 校验 sanitizerVersion >= ParserVersions.REMOTE_CHAPTER_SANITIZER 并读取本地缓存文件
    alt 缓存有效
        DB-->>Loader: 缓存元数据 + 本地 JSON 缓存文件
    else 未缓存或清洗版本过期（合并并发请求 inFlightChapters 防重入）
        Loader->>Mgr: getChapterContent(extensionId, workId, chapterId)
        Note over Mgr: ExtensionRepositoryManager.getChapterContent 只做 RPC 分发，不直接读写 remote_chapter_cache
        Mgr->>JS: dispatchRaw("getChapterContent", payloadJson)
        Note over JS: Rust 注入 globalThis.__aperireBridge 与 __aperireDispatch，内部 __dispatch 包装 Promise → __onResult / __onError
        JS->>JS: 扩展脚本调用 SDK host.fetch(...) → __aperireBridge.fetch(requestJson)（JS Promise 包装 __startFetch）
        Note over JS,HTTP: __startFetch 投递到 Rust 共享抓取线程池（FETCH_POOL_WORKERS = 4，不阻塞 JS 引擎事件循环）再回调 FfiExtensionHostBridge.fetchJson
        JS->>HTTP: fetchJson(requestJson)（runBlocking 桥接至 OkHttp fetch）
        HTTP->>HTTP: 校验 manifest.domains 白名单（http/https 均可）+ 按主机限流（HostRateLimiter）
        HTTP->>Site: HTTP/HTTPS 请求（附带该扩展独立 ExtensionScopedCookieJar）
        Site-->>HTTP: HTML / JSON 响应
        HTTP->>HTTP: 二次校验重定向后 finalHost 仍在白名单内（429 按 Retry-After 退避）
        HTTP-->>JS: __resolveFetch(requestId, responseJson) 回传并 resolve JS Promise
        JS->>JS: host.htmlCleanChapter / htmlSelectAll / htmlSelectFirst 直接调用 Rust 原生闭包（同进程 html5ever/scraper，零 JNI 往返）
        JS-->>Mgr: __aperireBridge.__onResult 返回 RemoteChapterContent JSON
        Mgr-->>Loader: RemoteChapterContent
        Loader->>Loader: OnlineChapterBundleFormatter（底层 Rust extensionFormatOnlineChapter）包装终端 Bundle（语言/xml:lang 规范化与 ext-img/ 图片改写）
        Loader->>DB: persistFetchedChapter 写入本地缓存文件 + upsertChapterCache (含 contentHash / sanitizerVersion)
    end
    Loader-->>Asset: ChapterBundlePayload / RemoteChapterContent
```

---

## 4. 安全不变式与模块职责矩阵 (L4)

| 模块 | 源码位置 | 核心职责与安全不变式 |
| :--- | :--- | :--- |
| **Neutral Extension SDK** | [`extensions/sdk/src/index.ts`](../../extensions/sdk/src/index.ts) | TypeScript 协议接口、`defineExtension` 注册器与 `host` 桥封装（底层读写 `globalThis.__aperireBridge`），不含任何站点解析逻辑，供外部独立仓库实现 `apiVersion = 1` 扩展并打包为 IIFE。 |
| **Repository Manager** | [`ExtensionRepositoryManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/ExtensionRepositoryManager.kt) | 管理用户自添加 HTTPS 仓库（`repos.json`）与已安装脚本（`installed/`）；仓库与入口脚本下载强制公网 HTTPS（`entry` 为扁平文件名，匹配 `^[A-Za-z0-9._-]+\.js$`，留空默认 `${id}.js`）、64 位 SHA-256 完整性校验、跨仓同名 ID 归属保护与彻底卸载清理；`getChapterContent` 仅做 QuickJS RPC 分发，不直接操作章节缓存表。 |
| **Online Chapter Loader** | [`OnlineChapterAssetLoader.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/OnlineChapterAssetLoader.kt) | 在线章节加载与 `remote_chapter_cache` + 本地缓存文件持久化的唯一写入方：并发请求合并（`inFlightChapters`）、按 `sanitizerVersion` 判定清洗缓存失效、`OnlineChapterBundleFormatter` 终端 Bundle 包装，供阅读页 `BookAssetProvider` 调用。 |
| **QuickJS Runtime** | [`ExtensionJsRuntime.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionJsRuntime.kt)<br/>[`extension/runtime.rs`](../../core/native/rust/crates/aperire-core/src/extension/runtime.rs) | Kotlin `ExtensionJsRuntime` 是 UniFFI 薄门面（包装 `RustExtensionJsRuntime`，实现 `FfiExtensionHostBridge` 回调转发 HTTP/KV/设置/日志）。真实引擎由 Rust `rquickjs` 托管，仅注入 `globalThis.__aperireBridge`（供 SDK `host` 封装）：`htmlSelectAll` / `htmlSelectFirst` / `htmlCleanChapter` 为 Rust 同进程原生闭包，`fetch` 经 JS Promise + `__startFetch` 投递至共享 4 线程抓取池后回调宿主 `fetchJson`，KV/设置/日志走同步宿主回调；无 Node.js API、DOM、文件系统或任意反射权限。错误映射回 `ExtensionDomainBlockedException` / `ExtensionRateLimitException` 等领域异常。 |
| **HTTP Bridge & Rate Limiter** | [`ExtensionHttpBridge.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionHttpBridge.kt) | 网络传输保留在 Kotlin/OkHttp（不使用 Rust HTTP 客户端）。强校验请求 URL 与重定向终态 `finalHost` 均命中清单 `domains`（命中 `domains` 白名单的站点请求允许 `http` 或 `https`）；内置按主机令牌限流与 `429 Retry-After` 退避；未命中白名单的外部图片走无 Cookie `publicAssetClient`，且强制 `https` + 公网主机名检查（`isPublicExternalAssetHost` 为主机名字符串/后缀校验，拦截 IP 字面量与内网后缀，非 DNS 解析级内网 IP 拦截；核心网盘元数据检索另有 `SafePublicDns` 防 DNS 重绑定）。 |
| **Encrypted Cookie Store** | [`ExtensionCookieStore.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionCookieStore.kt) | `EncryptedExtensionCookieStore`（文件位于 `filesDir/extensions/cookies/*.enc`）经 Android Keystore (`AES-GCM`) 加密持久化 Cookie；`ExtensionScopedCookieJar` 按 `extensionId` 隔离挂到各扩展的 `ExtensionHttpBridge`，同时承接 WebView 站内登录会话与扩展 HTTP 请求，登出或卸载扩展时彻底清除。 |
| **HTML Sanitizer 与在线章节清洗** | [`extension/html.rs`](../../core/native/rust/crates/aperire-core/src/extension/html.rs)<br/>[`OnlineChapterBundleFormatter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/builder/OnlineChapterBundleFormatter.kt) | `html.rs` 基于 `html5ever`/`scraper` 提供 CSS 选择器快照与章节 HTML 清洗，剥离 `<script>`、内联事件与脏样式，保留 `<ruby>` 振假名与着重号语义，对齐终端结构直出契约；在线章节终态包装（`OnlineChapterBundleFormatter`）通过 `extensionFormatOnlineChapter` 等 UniFFI 函数在 Rust 完成 HTML 净化、`ext-img/` 图片哈希改写与可读字数统计（域名白名单与限流则由 Kotlin `ExtensionHttpBridge` 强制执行）。 |
| **Discover Tab Policy** | [`MainScreen.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/MainScreen.kt)<br/>[`BookManagementSettings.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/library/BookManagementSettings.kt) | 默认 `DiscoverTabVisibility.Auto`：未安装任何扩展时隐藏底部「发现」Tab（纯本地三 Tab 体验）；安装扩展后自动显示，并支持在设置中覆写为「始终显示」或「始终隐藏」。 |
| **Offline Download & EPUB3** | [`ExtensionDownloadExecutor.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/ExtensionDownloadExecutor.kt)<br/>[`Epub3Builder.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/builder/Epub3Builder.kt)<br/>[`RemoteBookDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/RemoteBookDb.kt) | 批量离线下载通过 `OnlineChapterAssetLoader` 缓存远程章节内容文件与 `remote_chapter_cache` 索引（建立 `originType = ONLINE_PLUGIN`、`localFileUri = null` 的 `BookEntity` + `book_sources` + `chapters` 行），并在 `remote_book_bindings` 中维护连载状态与未读更新角标。**EPUB3 离线包仅在用户执行「导出/分享」时按需生成**（`buildOnDemandEpub` 调 `Epub3Builder.build` → UniFFI `buildEpub3FileFfi` → Rust `parser/export.rs` 写盘，临时写入暂存目录并在导出/分享完成后删除，注入完整多作者/ISBN/封面等书目元数据），下载入架本身并不预先生成 `.epub` 文件绑定到 `localFileUri`。 |
