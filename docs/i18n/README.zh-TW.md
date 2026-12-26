<div align="center">

<img src="../../assets/app-icon.svg" width="120" height="120" alt="Aperire 圖示" />

# Aperire

**本機優先、可擴充的 Android 電子書閱讀器（支援 EPUB、MOBI、AZW3、AZW、FB2 與 TXT），基於 Jetpack Compose、Navigation 3 與 Material 3 Expressive 打造，搭載統一 TypeScript 閱讀引擎與沙盒化 QuickJS 書源擴充系統。**

[![Release](https://img.shields.io/github/v/release/sayakaho/Aperire?sort=semver&label=Release)](https://github.com/sayakaho/Aperire/releases/latest)
[![Stars](https://img.shields.io/github/stars/sayakaho/Aperire?label=Stars)](https://github.com/sayakaho/Aperire/stargazers)
[![Nightly](https://img.shields.io/badge/Nightly-Pre--release-0F766E)](https://github.com/sayakaho/Aperire/releases/tag/nightly)
[![CI](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml/badge.svg)](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml)
[![Telegram](https://img.shields.io/badge/Telegram-Community-26A5E4?logo=telegram&logoColor=white)](https://t.me/aperire_app)
[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-6750A4.svg)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-GPLv3-blue.svg)](../../LICENSE)

[English](../../README.md) · [简体中文](README.zh-CN.md) · **繁體中文** · [日本語](README.ja.md)

[官方網站](https://aperire.dollchestra.com) · [簡介](#簡介) · [介面預覽](#介面預覽) · [下載](#下載) · [功能特色](#功能特色) · [系統需求](#系統需求) · [建置與執行](#建置與執行) · [架構設計](#架構設計) · [隱私權說明](#隱私權說明) · [開源授權](#開源授權)

<br />

<img src="../../assets/screenshots/cover.jpg" width="840" alt="Aperire — 翻開書頁，如花輕綻。" />

</div>

## 簡介

**Aperire** 是一款本機優先、可擴充的 Android 電子書閱讀器，專注於俐落優雅的排版、細膩流暢的動態手感與穩定一致的算繪體驗。本機 `EPUB`、`MOBI`、`AZW3`、`AZW`、`FB2` 與 `TXT` 書籍均可透過資料夾掃描、雲端儲存空間或 Android 系統的**開啟方式** / **分享**選單直接匯入。Aperire 本身不內建任何線上書店或書源；若有需要，使用者可自行新增外部第三方擴充儲存庫，驅動沙盒化的**探索**引擎（支援線上串流閱讀與 EPUB3 離線快取）。無論本機書籍或遠端章節，皆透過預結構化 HTML 管線送入持久化虛擬網域 WebView 中的 TypeScript 閱讀引擎進行算繪，而外層介面、封面轉場、書架管理、語音朗讀（TTS）與資料持久化則由原生 Jetpack Compose 統一調度。

## 介面預覽

<table>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-shelf.webp" width="100%" alt="書架與懸浮導覽列" />
      <br />
      <sub><b>書架</b> · 懸浮導覽列</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-controls.webp" width="100%" alt="分頁閱讀與懸浮控制面板" />
      <br />
      <sub><b>閱讀器</b> · 分頁與控制面板</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-panel.webp" width="100%" alt="閱讀主題與 WCAG 對比度檢測" />
      <br />
      <sub><b>主題</b> · 對比度與配色方案</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-oled.webp" width="100%" alt="純黑 OLED 深色模式下的直排右翻與注音排版" />
      <br />
      <sub><b>直排右翻</b> · 純黑 OLED</sub>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td align="center" width="50%">
      <img src="../../assets/screenshots/tablet-reader-spread.webp" width="100%" alt="平板雙欄對開閱讀版面" />
      <br />
      <sub><b>平板</b> · 雙欄對開版面</sub>
    </td>
    <td align="center" width="50%">
      <img src="../../assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="平板直排右翻與側邊排版設定欄" />
      <br />
      <sub><b>平板</b> · 直排右翻與側邊排版欄</sub>
    </td>
  </tr>
</table>

## 下載

- **穩定版（Stable）**：自 [Aperire 官方網站](https://aperire.dollchestra.com)（[直連 APK](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)）或 [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) 下載最新簽署 APK（隨附 `SHA256SUMS.txt` 與 SLSA 建置溯源證明）。
- **每日建置版（Nightly）**：由 `main` 分支自動建置的滾動預覽版，可至 [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) 取得（[直連 APK](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)）——採用獨立套件名稱（`com.dollchestra.aperire.nightly`），可與穩定版並存安裝。
- **系統需求**：Android 9（`API 28`）以上版本（建議 Android System WebView 105+）。
- **App 內更新**：前往 **設定 → 關於 → 檢查更新** 即可偵測並安裝更新（可在 **更新頻道** 中切換發布通道）。

## 功能特色

- **統一 Web 閱讀引擎（`EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT` / 線上連載）**：由獨立 TypeScript 引擎（`web-reader`）驅動的高流暢度章節算繪，用戶端零 DOM 重排，同時支援本機檔案與按需線上串流載入及保守預載。
  - **分頁、上下捲動與直排右翻（Vertical-RTL）模式**：自由切換橫排多欄分頁、連續直向捲動與直排由右至左排版，搭配阻尼下拉換章手勢與雙層章節快取。
  - **閱讀與研讀工具**：多層目錄樹、全書插畫藝廊（自適應透明/SVG 畫板）、全文搜尋、書籤、腳註彈窗、選取文字操作（複製、搜尋、分享、朗讀與系統文字選單）、支援鎖定畫面媒體控制與離開自動停止選項的系統文字轉語音（TTS）朗讀、自動翻頁及繁簡中文轉換。
- **選用擴充引擎與「探索」**：零內建線上書源；在安裝擴充功能前，**探索**分頁預設隱藏（可至 **設定 → 書籍管理 → 探索分頁** 自訂顯示方式）。
  - **沙盒化 QuickJS 執行環境**：按需新增外部 HTTPS 擴充儲存庫並安裝第三方擴充功能，具備明確網域權限確認、清單層級網域白名單限制、主機請求速率限制、無 Cookie 公開圖片擷取、選用 Keystore 加密 WebView 登入 Cookie 及強制 SHA-256 完整性驗證。
- **Material 3 Expressive 介面與深度自訂**：以 Jetpack Compose、Material 3 Expressive 設計系統與 Jetpack Navigation 3 打造（相依版本見 [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)），支援預測性返回手勢與封面展開閱讀轉場。
  - **自適應視覺層級與動效**：滿版 Edge-to-Edge 版面、統一膠囊式閱讀懸浮塢與無縫搜尋/TTS 過場、分段式設定清單、動態取色（`material-kolor`）、色階調色盤預覽、預測性返回與觸感回饋開關，以及支援節日自動切換的自訂桌面圖示。
  - **精選主題與自訂排版**：內建成對淺色／深色閱讀主題、自訂主題編輯、外部字型匯入（`TTF`/`OTF`），以及整合 Sora 編輯器的自訂 CSS 樣式編輯。
- **書架、詮釋資料編輯、紀錄與統計**：支援從檔案管理員與通訊軟體直接開啟或分享匯入書籍（`ACTION_VIEW` / `ACTION_SEND`），支援結構化多作者與多角色創作者詮釋資料編輯及線上檢索補全（NDL、Bangumi、Google Books），匯出 EPUB/FB2 時注入詮釋資料與封面或將 TXT 轉為 EPUB；支援按獨立作者分組、自訂分類與自動分類規則、智慧 TXT 編碼偵測與分章、閱讀紀錄時間軸及閱讀數據統計。
- **儲存空間管理、本機備份與雲端同步**：檢視單本書籍儲存空間佔用明細、排程本機自動備份，並可選擇透過 **Google Drive**、**OneDrive**、**WebDAV**（支援 `HTTPS` 與區域網路／NAS `HTTP` 及使用者自訂 CA 憑證）或 **S3 相容儲存服務**同步閱讀資料與傳輸書籍。
- **多語言介面**：原生支援英文、簡體中文（`zh-rCN`）、繁體中文（`zh-rTW`）與日文（`ja`）。

## 系統需求

| 相依項目 | 版本／需求 | 適用範圍 |
| :--- | :--- | :--- |
| **Android 裝置／模擬器** | Android 9+（`minSdk 28`, `targetSdk 36`, `compileSdk 37`） | 執行環境 |
| **JDK** | JDK 21+（Gradle Daemon；`compileOptions` 目標為 Java 17） | 建置 |
| **Android Studio** | 建議 Narwhal / Otter 以上版本 | IDE |
| **Bun** | `>= 1.x` | 打包 `web-reader`（由 Gradle 自動呼叫）及對 `extensions/sdk` 執行型別檢查 |

## 建置與執行

### 從原始碼建置

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. 確認 `local.properties` 已正確指向 Android SDK（`sdk.dir=...`），且 `bun` 可在 `PATH` 中使用。
2. 建置並將 Debug APK 安裝至已連線的實體裝置或模擬器（Gradle 建置過程會自動執行 `buildWebReader`）：
   ```bash
   ./scripts/gradlew-serial.sh runDebug
   ```
3. *（選用）* 若需對 `web-reader/` 或 `extensions/` SDK 契約執行 TypeScript 型別檢查或單元測試，請先安裝一次開發相依套件：
   ```bash
   bun install --cwd web-reader && bun run --cwd web-reader typecheck && bun test --cwd web-reader
   bun install --cwd extensions && bun run --cwd extensions typecheck
   ```

### 常用開發指令

本機執行 Gradle 任務統一透過 `./scripts/gradlew-serial.sh`（跨程序鎖重用單一 Gradle Daemon；CI 或單次執行也可直接用 `./gradlew`），TypeScript 檢查透過 `bun` 執行：

| 用途 | 指令 |
| :--- | :--- |
| **快速 Kotlin 型別檢查** | `./scripts/gradlew-serial.sh compileAllDebugKotlin` |
| **Detekt + Compose 規則檢查** | `./scripts/gradlew-serial.sh detekt` / `./scripts/gradlew-serial.sh detektDiff` |
| **Android Lint** | `./scripts/gradlew-serial.sh :app:lintDebug` |
| **完整靜態診斷** | `./scripts/gradlew-serial.sh :app:staticCheck --continue` |
| **Web Reader 型別檢查** | `bun run --cwd web-reader typecheck` *(`./scripts/gradlew-serial.sh checkWebReader`)* |
| **打包 Web Reader JS** | `./scripts/gradlew-serial.sh buildWebReader` |
| **執行 Web Reader 單元測試** | `bun test --cwd web-reader` *(`./scripts/gradlew-serial.sh testWebReader`)* |
| **擴充 SDK 型別檢查** | `bun run --cwd extensions typecheck` / `bun test --cwd extensions` |
| **執行全部 Kotlin 單元測試** | `./scripts/gradlew-serial.sh testAllUnit` |
| **執行指定單元測試** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` |
| **建置 Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` |
| **增量安裝並在裝置執行** | `./scripts/gradlew-serial.sh runDebug` |

### 版本發布與個人建置

版本發布遵循語意化版本規範（`vMAJOR.MINOR.PATCH`），由 [`.github/workflows/release.yml`](../../.github/workflows/release.yml) 自動執行：更新 `app/build.gradle.kts` 的 `versionName` 與 [`CHANGELOG.md`](../../CHANGELOG.md)，以 `chore(release): vX.Y.Z` 提交並推送到 `main`；main CI 通過後，Release 工作流將執行 Android Lint、建置並簽署 `Aperire-<version>.apk`、建立 `vX.Y.Z` 標籤、產生附帶 SLSA 建置溯源證明的 `SHA256SUMS.txt`、發布至 GitHub Releases，並同步分發至 [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest)。

若想使用自己的 Google Cloud 專案啟用完整的 Google Drive 資料夾瀏覽權限（`drive.readonly`），請參閱 [個人建置指南](../personal-drive-build.md)（需 fork 後調整 `release.yml` 中的 `github.repository` 限制，或使用本機建置，詳見指南說明）。

## 架構設計

Aperire 透過 5 個 Gradle 模組在編譯時期強制落實單向依賴邊界，並搭配隔離的 TypeScript 閱讀引擎：

```text
:app — 應用程式外殼、Compose 畫面與閱讀器引擎
   ├──► Navigation 3 路由、預測性返回、封面轉場與外部匯入
   ├──► 書架、紀錄、探索書源動態、WebView 網站登入、設定與前景服務
   └──► ReaderWebCanvas、WebEngineController、BookAssetProvider 與 TTS／搜尋面板

:core:designsystem — Material 3 Expressive 設計系統（Android Library）
   ├──► 動態色彩引擎、MotionTokens、分段清單、懸浮導覽列與共用 UI 文案
   └──► Material Symbols Rounded 自動產生向量圖示（AperireIcons）

:core:domain — 100% 純 JVM Kotlin 領域核心（零 Android 相依）
   ├──► Book、BookFormat、Chapter、Bookmark 與儲存例外契約
   ├──► ReadingSettings、SeekMath、GestureMath 與 BridgeProtocol
   ├──► ExtensionContracts、ExtensionModels 與 RemoteBookBinding
   └──► 書架分類、ReadingStatistics、CloudSync 與 VersionMath

:core:data — 單一真相來源（SSOT）與獨立 Room KSP（Android Library）
   ├──► Room（KSP）+ DataStore Preferences + Keystore AES-GCM 加密
   ├──► App 私有沙盒儲存、本機自動備份與系統 TTS
   ├──► TXT（TxtParser）、EPUB（EpubParser）、MOBI/AZW3/AZW（MobiParser）與 FB2（Fb2Parser）解析管線
   ├──► QuickJS 擴充執行環境、網域白名單 HTTP 橋接、加密 Cookie 與 EPUB3 建構器
   └──► Google Drive、OneDrive、WebDAV 與 S3 相容遠端同步／傳輸閘道

:core:ai — 隔離神經 TTS 執行環境（`:ai` 處理序，AIDL + Sherpa-ONNX；僅 Debug 建置）
   └──► 僅透過 debugImplementation 引入；Release 與 Nightly 使用空實作 AiRuntimeBridge（系統 TTS）

web-reader/ — TypeScript 閱讀引擎（由 Gradle + Bun 自動打包）
   └──► app/build/generated/webReaderAssets/reader/reader-bridge.js
           ├── 持久化 App Shell、雙層 ChapterCache 與舞台生命週期管理
           ├── 橫排多欄分頁、連續直向捲動與直排右翻版面引擎
           └── 觸控手勢、阻尼越界拉伸、搜尋／TTS 標記與選字橋接

extensions/ — 中立擴充 SDK TypeScript 契約（零內建書源）
   └──► sdk/src/index.ts
           └── 強型別宿主橋接、清單 Schema、動態／搜尋／詳情／章節與驗證介面
```

<details>
<summary>儲存庫目錄結構</summary>

```text
Aperire/
├── .github/                        # CI／發布工作流程、範本與社群文件（CONTRIBUTING / SECURITY / CODE_OF_CONDUCT）
├── app/
│   ├── src/main/java/com/dollchestra/aperire/
│   │   ├── data/                   # 前景服務（TransferForegroundService、TtsPlaybackService）
│   │   ├── ui/                     # Compose 畫面、導覽、探索、書架、紀錄、設定與閱讀器
│   │   ├── AperireApplication.kt
│   │   ├── AppWarmupCoordinator.kt
│   │   └── MainActivity.kt
│   ├── src/main/assets/reader/     # 靜態 Web Reader 資源（reader-theme.css）
│   ├── src/main/res/               # App 多語言資源（en / zh-rCN / zh-rTW / ja）、XML 設定與圖示資源
│   ├── src/main/baseline-prof.txt  # ART AOT Baseline Profile 規則
│   ├── src/test/                   # App 層 JUnit / Robolectric 單元測試與無頭 Compose UI 測試
│   ├── proguard-rules.pro          # R8 精簡與混淆規則
│   └── build.gradle.kts
├── core/
│   ├── domain/                     # 純 JVM Kotlin 模型、閱讀數學／協定、擴充契約與統計領域層
│   ├── ai/                         # 隔離神經 TTS 執行環境（`:ai` 處理序，Sherpa-ONNX）— 僅 debugImplementation
│   ├── data/                       # Room KSP（schemas/）、DataStore、解析器、QuickJS 執行環境、雲端同步、TTS 與 testFixtures
│   └── designsystem/               # MD3E 主題、MotionTokens、通用元件、AperireIcons 與共用 UI 資源
├── assets/                         # App 圖示與展示截圖
├── config/
│   ├── compose/                    # 共用 Compose 編譯器穩定性設定
│   └── detekt/                     # Detekt 與 Compose 靜態分析規則與基線
├── docs/
│   ├── architecture/               # 系統與子系統架構設計文件
│   ├── guides/                     # 外部擴充開發與實作指南
│   ├── i18n/                       # 多語言 README（簡體中文 / 繁體中文 / 日文）
│   └── personal-drive-build.md     # 個人 Google Drive OAuth 建置指南
├── extensions/
│   ├── sdk/                        # 中立擴充 TypeScript SDK 與協定契約
│   └── package.json
├── fastlane/metadata/              # 應用程式商店與 F-Droid 發布中繼資料
├── gradle/libs.versions.toml       # 集中相依版本目錄（Compose BOM、M3E、Nav3、Room 等）
├── scripts/                        # Material Symbols 圖示產生器（icons.ts）、序列 Gradle 封裝與 CI 腳本
├── web-reader/
│   ├── src/                        # 引擎調度、版面、快取、手勢、選字、通訊橋接與測試
│   └── package.json
├── AGENTS.md                       # AI 程式設計代理架構規範與驗證策略
├── CHANGELOG.md                    # 精選版本更新日誌（英文 / 簡體中文）
├── LICENSE                         # GNU GPL v3.0 或更新版本
├── PRIVACY.md                      # 隱私權政策與 Google API 受限使用揭露
└── THIRD_PARTY_NOTICES.md          # 第三方開源元件授權聲明
```

</details>

### 相關文件

完整的架構設計文件、技術規格與貢獻指南皆收錄於 [文件入口](../README.md)：

- **架構文件**：[系統概覽](../architecture/overview.md) · [目錄結構](../architecture/directory-structure.md) · [多格式解析與匯入管線](../architecture/book-ingestion-and-parsers.md) · [TXT 解析管線](../architecture/txt-pipeline.md) · [Web 閱讀引擎](../architecture/web-reader-engine.md) · [擴充引擎](../architecture/extensions.md) · [資料持久化](../architecture/data-persistence.md) · [雲端同步](../architecture/cloud-sync.md) · [設計系統](../architecture/design-system.md)
- **開發指南**：[外部擴充開發指南](../guides/extension-development.md) · [個人 Google Drive 建置指南](../personal-drive-build.md)

另請參閱 [`CONTRIBUTING.md`](../../.github/CONTRIBUTING.md) 了解貢獻規範，以及 [`AGENTS.md`](../../AGENTS.md) 了解 AI 程式設計代理架構不變量與開發約定。

## 隱私權說明

Aperire 堅持本機優先原則：不內建任何線上書源，不營運任何開發者後端伺服器，亦不蒐集任何統計分析或遙測資料。關於本機儲存、使用者選用安裝的第三方擴充功能（HTTPS 儲存庫擷取、網域白名單 QuickJS 沙盒、選用 Keystore 加密 WebView 登入 Cookie 及強制 SHA-256 驗證）、選用雲端同步服務（Google Drive、OneDrive、WebDAV 及 S3 相容儲存服務）、線上封面搜尋與 App 更新檢查的完整說明，請參閱 [`PRIVACY.md`](../../PRIVACY.md)。

## 開源授權

本專案採用 [GNU General Public License v3.0 or later](../../LICENSE)（`GPL-3.0-or-later`）授權條款開源發布。

## Star History

<div align="center">
  <a href="https://www.star-history.com/#sayakaho/Aperire&Date">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date&theme=dark" />
      <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date" />
      <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date" />
    </picture>
  </a>
</div>
