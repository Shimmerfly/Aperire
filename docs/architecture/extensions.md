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
        QuickJS["QuickJS Sandbox<br/>(已安装 IIFE 脚本)"]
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
        DiscoverScreen["DiscoverScreen / FilterSheet"]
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
        Runtime["ExtensionJsRuntime (QuickJS)"]
        HttpBridge["ExtensionHttpBridge & HostRateLimiter"]
        HtmlBridge["ExtensionHtmlBridge (Jsoup 清洗)"]
        CookieStore["EncryptedExtensionCookieStore (Keystore AES-GCM)"]
        Downloader["ExtensionDownloadExecutor & EPUB3 Builder"]
        RemoteDb["RemoteBookDb (remote_book_bindings / remote_chapter_cache)"]
    end

    subgraph NeutralSdk ["Neutral TypeScript SDK (extensions/sdk)"]
        Sdk["extensions/sdk/src/index.ts (纯协议类型契约)"]
    end

    UI --> Contracts
    UI --> Manager
    Manager --> Runtime
    Manager --> HttpBridge
    Manager --> HtmlBridge
    Manager --> CookieStore
    Manager --> Downloader
    Downloader --> RemoteDb
    Sdk -.->|"供外部独立扩展仓库引用"| Manager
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
    participant UI as Reader / WorkDetail
    participant Mgr as ExtensionRepositoryManager
    participant DB as RemoteBookDb
    participant JS as ExtensionJsRuntime (QuickJS)
    participant HTTP as ExtensionHttpBridge
    participant Site as 扩展声明的目标站点

    UI->>DB: 查询 remote_chapter_cache
    alt 本地已缓存
        DB-->>UI: 直接返回本地清洗章节 HTML
    else 未缓存（按需流式加载）
        UI->>Mgr: getChapterContent(extensionId, workId, chapterId)
        Mgr->>JS: dispatch("getChapterContent", payload)
        JS->>HTTP: hostHttpFetch(url)
        HTTP->>HTTP: 校验 allowedDomains 白名单 + HostRateLimiter 令牌
        HTTP->>Site: HTTPS 请求（附带该扩展独立 CookieJar）
        Site-->>HTTP: HTML / JSON 响应
        HTTP->>HTTP: 二次校验重定向后 finalHost
        HTTP-->>JS: 序列化响应 DTO
        JS->>Mgr: hostCleanChapterHtml(rawHtml)
        JS-->>Mgr: RemoteChapterContent
        Mgr->>DB: 写入本地章节文件与 remote_chapter_cache (含 contentHash)
        Mgr-->>UI: 返回终端结构化章节 HTML
    end
```

---

## 4. 安全不变式与模块职责矩阵 (L4)

| 模块 | 源码位置 | 核心职责与安全不变式 |
| :--- | :--- | :--- |
| **Neutral Extension SDK** | [`extensions/sdk/src/index.ts`](../../extensions/sdk/src/index.ts) | 纯 TypeScript 协议接口定义，不含任何站点解析逻辑或打包脚本，供外部独立仓库实现 `apiVersion = 1` 扩展。 |
| **Repository Manager** | [`ExtensionRepositoryManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/ExtensionRepositoryManager.kt) | 管理用户自添加 HTTPS 仓库（`repos.json`）与已安装脚本（`installed/`）；强制公网 HTTPS/SSRF 校验、防路径穿越、64 位 SHA-256 校验、跨仓同名 ID 归属保护与彻底卸载清理。 |
| **QuickJS Runtime** | [`ExtensionJsRuntime.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionJsRuntime.kt) | 单扩展隔离运行时，仅暴露受控 `http`、`html` 与作用域 `kv`，禁止脚本访问宿主文件系统或任意反射。 |
| **HTTP Bridge & Rate Limiter** | [`ExtensionHttpBridge.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionHttpBridge.kt) | 强校验请求 URL 与重定向终态 `finalHost` 均命中清单 `domains`；内置按主机令牌限流与 `429 Retry-After` 退避；外部图片走无 Cookie `publicAssetClient` 且拦截内网/本地地址。 |
| **Encrypted Cookie Store** | [`ExtensionCookieStore.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionCookieStore.kt) | WebView 站内登录产生的会话 Cookie 按 `extensionId` 隔离，经 Android Keystore (`AES-GCM`) 加密存储于 `filesDir/extensions/cookies/*.enc`，登出或卸载扩展时彻底清除。 |
| **HTML Sanitizer** | [`ExtensionHtmlBridge.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/runtime/ExtensionHtmlBridge.kt) | 基于 Jsoup 清洗第三方章节 HTML，剥离 `<script>`、内联事件与脏样式，保留 `<ruby>` 振假名与着重号语义，对齐终端结构直出契约。 |
| **Discover Tab Policy** | [`MainScreen.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/MainScreen.kt)<br/>[`BookManagementSettings.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/library/BookManagementSettings.kt) | 默认 `DiscoverTabVisibility.Auto`：未安装任何扩展时隐藏底部「发现」Tab（纯本地三 Tab 体验）；安装扩展后自动显示，并支持在设置中覆写为「始终显示」或「始终隐藏」。 |
| **Offline Download & EPUB3** | [`ExtensionDownloadExecutor.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/ExtensionDownloadExecutor.kt)<br/>[`OnlineChapterBundleFormatter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/builder/OnlineChapterBundleFormatter.kt)<br/>[`Epub3Builder.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/builder/Epub3Builder.kt)<br/>[`RemoteBookDb.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/db/RemoteBookDb.kt) | 批量离线缓存远程章节（`OnlineChapterBundleFormatter` 统一规范化语言标签与 `lang`/`xml:lang` 包装）、打包生成本地 EPUB3 归档（支持注入书目完整元数据、多作者、ISBN 与封面），并在 `remote_book_bindings` 中维护连载状态与未读更新角标。 |
