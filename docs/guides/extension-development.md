# 外部扩展与仓库开发指南 (Extension Development Guide)

[← 返回文档门户](../README.md) · [扩展引擎内部架构 →](../architecture/extensions.md)

Aperire 本身**不内置任何在线书源或默认仓库地址**，所有扩展均由用户自行添加外部 HTTPS 仓库并按需安装。本指南面向独立扩展作者与仓库维护者，说明如何基于中立 TypeScript SDK（[`extensions/sdk/src/index.ts`](../../extensions/sdk/src/index.ts)）编写、打包并发布兼容 `apiVersion = 1` 的扩展仓库。

---

## 1. 仓库托管与 `manifest.json` 规范

### 1.1 托管安全前提
用户在「设置 → 书籍管理 → 扩展」添加仓库 URL 时，[`ExtensionRepositoryManager.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/extension/repo/ExtensionRepositoryManager.kt) 会执行严格校验：
- **仅允许 `https://` 与公网域名**：拒绝 `http://`、`localhost`、IPv4/IPv6 字面量以及 `.local` / `.localhost` / `.internal` / `.lan` / `.home.arpa` 等内网后缀；
- **URL 规范化**：若 URL 末段不以 `.json` 结尾，自动补全 `/manifest.json`；
- **体积上限**：`manifest.json` 最大 **`1 MB`**，单个扩展脚本最大 **`8 MB`**。

### 1.2 `manifest.json` 结构（`schemaVersion = 1`）

```json
{
  "schemaVersion": 1,
  "repositoryName": "Example Extensions",
  "extensions": [
    {
      "id": "example.source",
      "name": "Example Source",
      "version": "1.0.0",
      "apiVersion": 1,
      "lang": "en",
      "domains": ["example.com", "cdn.example.com"],
      "description": "Short description shown in the extension catalog.",
      "homepageUrl": "https://example.com",
      "icon": "data:image/webp;base64,...",
      "entry": "example-source.js",
      "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      "sizeBytes": 24576
    }
  ]
}
```

#### 字段校验规则

| 字段 | 必填 | 校验约束与说明 |
| :--- | :---: | :--- |
| `schemaVersion` | 是 | 固定为 `1` |
| `repositoryName` | 否 | 仓库展示名称，缺省时回退为仓库域名 |
| `id` | 是 | 稳定唯一标识符，必须匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`（小写字母/数字开头，2~64 位小写字母、数字或 `._-`）；同一 `id` 绑定来源仓库，禁止跨仓劫持覆盖 |
| `name` / `version` | 是 | 非空；更新检测采用点分版本号比较，同版本时对比 `sha256` 差异 |
| `apiVersion` | 是 | 必须等于 `1`（Kotlin `SUPPORTED_EXTENSION_API_VERSION` / TS SDK `EXTENSION_API_VERSION`） |
| `lang` | 是 | 语言标签（如 `zh-CN`、`ja`、`en`） |
| `domains` | 是 | 非空公网域名白名单（`domains.isNotEmpty()` 且每项均为公网主机名）；**所有 `host.fetch` 请求与重定向终态 `finalHost` 均须命中此列表**；更新时若新增域名，App 会向用户高亮弹窗二次确认 |
| `entry` | 否 | 脚本相对文件名；留空时默认回退为 `${id}.js`。非空时严格匹配 `^[A-Za-z0-9._-]+\.js$`（禁止子路径与 `..`）；仍建议显式填写 |
| `sha256` | 是 | 64 位十六进制 SHA-256 摘要，安装时与下载字节流逐字节核验 |
| `icon` | 否 | 仅接受内联 `data:image/(png|webp|jpeg);base64,...`，长度上限 `128 KB` |
| `sizeBytes` | 否 | 建议填写脚本字节大小，用于目录展示 |

---

## 2. 扩展脚本结构与 `ExtensionPlugin` 契约

扩展运行于隔离的 **QuickJS** 沙箱中，无 Node.js API、无 DOM、无直接网络/文件系统权限。入口脚本必须打包为**单文件 IIFE**，并在顶层调用 `defineExtension(...)` 注册插件实例。

### 2.1 最小可运行示例

```ts
import {
  EXTENSION_API_VERSION,
  defineExtension,
  host,
  type ExtensionPlugin,
} from "@aperire/extension-sdk"; // 或直接引用 extensions/sdk/src/index.ts

const plugin: ExtensionPlugin = {
  manifest: {
    id: "example.source",
    name: "Example Source",
    version: "1.0.0",
    apiVersion: EXTENSION_API_VERSION,
    lang: "en",
    domains: ["example.com"],
    description: "Minimal example extension.",
  },

  matchUrl(url) {
    const m = url.match(/^https:\/\/example\.com\/works\/(\d+)/);
    return m ? { type: "work", workId: m[1] } : null;
  },

  getCapabilities() {
    return {
      feeds: [
        {
          id: "latest",
          label: "Latest",
          filters: [
            {
              key: "sort",
              label: "Sort",
              type: "select",
              role: "sort",
              placement: "bar",
              defaultValue: "updated",
              options: [
                { value: "updated", label: "Recently Updated" },
                { value: "popular", label: "Popular" },
              ],
            },
          ],
        },
      ],
      searchFilters: [],
      supportsSearch: true,
      supportsAuthorPage: true,
      supportsChapterPreview: true,
    };
  },

  async getFeed({ feedId, page }) {
    const res = await host.fetch({ url: `https://example.com/${feedId}?page=${page}` });
    const cards = host.htmlSelectAll(res.body, ".work-card");
    const items = cards.map((card) => ({
      workId: card.attrs["data-id"] ?? "",
      title: host.htmlSelectFirst(card.html, ".title")?.text.trim() ?? "",
      authorName: host.htmlSelectFirst(card.html, ".author")?.text.trim() ?? "",
      status: "ongoing" as const,
      metrics: [],
      badges: [],
      tags: [],
      webUrl: `https://example.com/works/${card.attrs["data-id"] ?? ""}`,
    }));
    return { items, page, hasNextPage: items.length > 0 };
  },

  async search({ query, page }) {
    const res = await host.fetch({
      url: `https://example.com/search?q=${encodeURIComponent(query)}&page=${page}`,
    });
    return { items: [], page, hasNextPage: false };
  },

  async getAuthor(authorId, page) {
    return {
      authorId,
      name: "",
      webUrl: `https://example.com/authors/${authorId}`,
      works: [],
      hasNextPage: false,
    };
  },

  async getWorkDetail(workId) {
    return {
      workId,
      title: "",
      authorName: "",
      description: "",
      language: "en",
      writingMode: "auto",
      status: "ongoing",
      metrics: [],
      badges: [],
      tags: [],
      extraSections: [],
      webUrl: `https://example.com/works/${workId}`,
    };
  },

  async getToc(workId, page) {
    return { items: [], page, hasNextPage: false };
  },

  async getChapterContent(workId, chapterId) {
    const res = await host.fetch({
      url: `https://example.com/works/${workId}/chapters/${chapterId}`,
    });
    const rawBody = host.htmlSelectFirst(res.body, "article.chapter")?.html ?? "";
    return {
      chapterId,
      title: host.htmlSelectFirst(res.body, "h1")?.text.trim() ?? "",
      bodyHtml: host.htmlCleanChapter(rawBody),
      imageUrls: [],
    };
  },
};

defineExtension(plugin);
```

### 2.2 必需与可选方法一览

| 方法 | 必需 | 说明 |
| :--- | :---: | :--- |
| `manifest` | 是 | 与仓库 `manifest.json` 对齐的元信息对象 |
| `matchUrl(url)` | 是 | 将分享链接识别为 `{ type: "work" \| "episode" \| "author", ... }` 或 `null` |
| `getCapabilities()` | 是 | 声明频道（`feeds`）、筛选器（`select`/`multi`/`range`/`date_range`/`toggle`/`text`）、登录（`auth`）与扩展设置项（`settings`） |
| `getFeed(req)` / `search(req)` | 是 | 返回分页 `PagedResult<RemoteWorkSummary>`（支持 `page` 或 `cursor` 游标翻页） |
| `getAuthor(authorId, page, cursor?)` | 是 | 返回作者资料与作品分页列表 |
| `getWorkDetail(workId)` | 是 | 返回详情、语义指标（`metrics`）、徽章（`badges`）、可点标签（`tags`）与书写模式提示（`vertical-rl`/`horizontal-tb`/`auto`） |
| `getToc(workId, page, cursor?)` | 是 | 返回目录分页（宿主拉取上限 `MAX_TOC_PAGES = 200` 页）；卷/分部节点设 `isGroup: true` |
| `getChapterContent(workId, chapterId)` | 是 | 返回清洗后的 `bodyHtml`、可选 `authorNoteBefore`/`authorNoteAfter` 及插图 `imageUrls` |
| `getFilterOptions(scope, fieldKey, ctx?)` | 否 | 动态筛选选项或远端搜索联想 |
| `checkAuthStatus()` / `getUserCollection(...)` | 否 | 配合 `capabilities.auth` 实现站内 WebView 登录态探测与收藏夹同步 |
| `onSettingsChanged(changedKeys)` | 否 | 用户在扩展设置页修改配置后的回调 |

> **封面约定**：`coverUrl` 仅填写竖版图书封面 URL；若站点仅提供横版 OGP/分享图，请留空 `undefined`，避免在竖版书架卡片中裁切失真。

---

## 3. 宿主桥接 API（`host`）与运行时限制

所有外部能力通过 `host`（底层绑定 `globalThis.__aperireBridge`）提供：

| API | 用途与限制 |
| :--- | :--- |
| `host.fetch({ url, method?, headers?, body? })` | SDK 类型限定 `GET` / `POST`（Native `buildOkHttpRequest` 中非 `POST` 的方法回退为 `GET`）；请求及重定向终态域名必须命中 `manifest.domains`；单主机默认最小请求间隔 **`450ms`**；遇 `429` 自动按 `Retry-After` 指数退避重试最多 3 次（上限 `15s`）；单次连接超时 `15s` / 读取超时 `25s` |
| `host.htmlSelectAll(html, selector)` / `host.htmlSelectFirst(...)` | 宿主原生 Rust (`html5ever`/`scraper`) CSS 选择器解析，避免在 QuickJS 中引入笨重的纯 JS HTML 解析器 |
| `host.htmlCleanChapter(html)` | 使用宿主白名单清洗章节 HTML，剥离 `<script>` 与危险事件属性，保留 `<ruby>`、`<rt>`、着重号与基础段落语义 |
| `host.storageGet(key)` / `host.storageSet(key, value)` | 按 `extensionId` 隔离的持久化 KV 存储（`filesDir/extensions/kv/<id>.json`）；传 `null` 删除键 |
| `host.getSetting(key)` / `host.getSettings()` | 读取用户在扩展设置页保存的配置（底层经 Android Keystore AES-GCM 加密落盘，支持 `secret` 敏感字段） |
| `host.log(level, message)` | 输出诊断日志（`debug` / `info` / `warn` / `error`） |

**运行时执行约束**：
- 单次异步分发默认执行超时 **`30,000ms`**（`DEFAULT_EXECUTION_TIMEOUT_MS`）；
- WebView 登录后宿主自动按 `auth.cookieDomains` 提取会话 Cookie 并隔离加密注入对应扩展的 `OkHttp` `CookieJar`；脚本无法直接窃取其他扩展的 Cookie；
- 外部插图与封面由宿主无 Cookie `publicAssetClient` 拉取（单文件上限 `15 MB`），拦截内网地址。

---

## 4. 打包、校验与发布清单

推荐使用 `bun build`（或 `esbuild`）将每个扩展打包为单文件 ES2020 IIFE：

```bash
bun build src/example-source.ts \
  --outfile dist/example-source.js \
  --format iife \
  --target browser \
  --minify
```

生成 SHA-256 与字节大小并写入 `dist/manifest.json`：

```bash
shasum -a 256 dist/example-source.js
stat -f "%z" dist/example-source.js   # Linux: stat -c "%s" dist/example-source.js
```

发布前自检：
1. `bun run --cwd extensions typecheck` 与 `bun test --cwd extensions`（若在本地对接 SDK）通过；
2. `dist/manifest.json` 与 `dist/*.js` 部署于同一 HTTPS 静态目录（如 GitHub Pages / Cloudflare Pages）；
3. `manifest.json` 中的 `id`（匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`）、`version`、`apiVersion: 1`、非空 `domains`、非空时匹配 `^[A-Za-z0-9._-]+\.js$` 的 `entry`、`sha256` 与实际产出的脚本严格一致；
4. 在 Aperire「设置 → 书籍管理 → 扩展」添加该仓库 URL，验证安装权限弹窗、发现页浏览、章节阅读及离线 EPUB3 导出流程。
