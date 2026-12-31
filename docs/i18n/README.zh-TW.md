<div align="center">

<img src="../../assets/app-icon.svg" width="120" height="120" alt="Aperire 圖示" />

# Aperire

**本機優先、可擴充的 Android 電子書閱讀器（支援 EPUB、MOBI、AZW3、AZW、FB2 與 TXT），基於 Jetpack Compose、Navigation 3 與 Material 3 Expressive 打造，搭載 Rust 原生核心、統一 TypeScript 閱讀引擎與沙盒化 QuickJS 書源擴充系統。**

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

**Aperire** 是一款本機優先、可擴充的 Android 電子書閱讀器，專注於俐落優雅的排版、細膩流暢的動態手感與穩定一致的算繪體驗。本機 `EPUB`、`MOBI`、`AZW3`、`AZW`、`FB2` 與 `TXT` 書籍均可透過資料夾掃描、雲端儲存空間或 Android 系統的**開啟方式** / **分享**選單直接匯入。Aperire 本身不內建任何線上書店或書源；若有需要，使用者可自行新增外部第三方擴充儲存庫，驅動沙盒化的**探索**引擎（支援線上串流閱讀與 EPUB3 離線快取）。無論本機書籍或遠端章節，皆透過 Rust 原生解析與 HTML 管線（`:core:native` / UniFFI）送入持久化虛擬網域 WebView 中的 TypeScript 閱讀引擎進行算繪，而外層介面、封面轉場、書架管理、語音朗讀（TTS）與資料持久化則由原生 Jetpack Compose 統一調度。

## 介面預覽

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/stage-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/stage-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/stage-desktop-dark.svg" />
  <img src="../../assets/readme/stage-desktop-light.svg" alt="Aperire 閱讀舞台 — 平板雙欄對開、懸浮控制膠囊與純黑 OLED 直排右翻" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/studio-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/studio-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/studio-desktop-dark.svg" />
  <img src="../../assets/readme/studio-desktop-light.svg" alt="Aperire 外觀工作室、自訂 CSS 編輯器與語音朗讀" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/ecosystem-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-desktop-dark.svg" />
  <img src="../../assets/readme/ecosystem-desktop-light.svg" alt="Aperire 自適應書架、閱讀紀錄與閱讀統計" width="100%" />
</picture>

<details>
<summary><b>更多手機端實機截圖 — 主題紙面、研讀工具、手勢與藏書管理（20 張）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-wheat.webp" width="100%" alt="暖麥紙日間閱讀主題" />
      <br /><sub><b>暖麥紙</b> · 日間主題</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-grass.webp" width="100%" alt="護眼豆綠閱讀主題" />
      <br /><sub><b>護眼豆綠</b> · 柔和紙面</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-paper.webp" width="100%" alt="晴窗白紙主題" />
      <br /><sub><b>晴窗白紙</b> · 純淨高對比</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-deepsea.webp" width="100%" alt="深海夜讀主題" />
      <br /><sub><b>深海夜讀</b> · 夜間護眼</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gallery.webp" width="100%" alt="全螢幕雙指縮放插畫藝廊" />
      <br /><sub><b>插畫藝廊</b> · 縮放欣賞</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-search.webp" width="100%" alt="跨章節全文搜尋" />
      <br /><sub><b>全文搜尋</b> · 上下文片段</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-jumptrail.webp" width="100%" alt="頁緣跳轉軌跡一鍵返回" />
      <br /><sub><b>跳轉軌跡</b> · 一鍵回原處</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-selection.webp" width="100%" alt="選字高亮度標記與詞典工具列" />
      <br /><sub><b>選字選單</b> · 標記與查詞</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gestures.webp" width="100%" alt="3×3 九宮格觸控熱區設定" />
      <br /><sub><b>觸控手勢</b> · 九宮格自訂</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-autoturn.webp" width="100%" alt="定時自動翻頁倒數膠囊" />
      <br /><sub><b>自動翻頁</b> · 定時推進</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-tts-sheet.webp" width="100%" alt="系統 TTS 朗讀控制面板" />
      <br /><sub><b>朗讀設定</b> · 語速與定時</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance-icons.webp" width="100%" alt="多款桌面圖示與季節限定圖示" />
      <br /><sub><b>桌面圖示</b> · 節日自動切換</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-metadata-editor.webp" width="100%" alt="多作者與封面詮釋資料編輯器" />
      <br /><sub><b>詮釋資料編輯</b> · 封面與標籤</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-storage.webp" width="100%" alt="五類透明儲存空間明細" />
      <br /><sub><b>儲存明細</b> · 透明盤點</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-history.webp" width="100%" alt="每日閱讀時間軸" />
      <br /><sub><b>閱讀紀錄</b> · 每日足跡</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-panel.webp" width="100%" alt="主題調色與對比度預覽" />
      <br /><sub><b>主題面板</b> · 配對調色</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-detail.webp" width="100%" alt="自適應封面光暈書籍詳情頁" />
      <br /><sub><b>書籍詳情</b> · 封面光暈</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance.webp" width="100%" alt="外觀工作室預覽舞台" />
      <br /><sub><b>外觀工作室</b> · 即時舞台</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-palette-preview.webp" width="100%" alt="Material 3 Expressive 色階調色盤預覽" />
      <br /><sub><b>調色盤預覽</b> · 動態色階</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-typography.webp" width="100%" alt="字型與間距排版抽屜" />
      <br /><sub><b>排版面板</b> · 字型與行距</sub>
    </td>
  </tr>
</table>

</details>

<details>
<summary><b>更多平板端實機截圖 — 橫向版面與雙欄詳情（1600×1000）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="平板直排右翻與側邊排版欄" />
      <br /><sub><b>直排右翻</b> · 側邊排版欄</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-vertical.webp" width="100%" alt="平板全螢幕直排右翻" />
      <br /><sub><b>直排右翻</b> · 純淨畫布</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-controls.webp" width="100%" alt="平板閱讀器懸浮膠囊控制列" />
      <br /><sub><b>控制列</b> · 統一懸浮塢</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-gallery.webp" width="100%" alt="平板全螢幕插畫藝廊" />
      <br /><sub><b>插畫藝廊</b> · 大螢幕賞圖</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-tts.webp" width="100%" alt="平板 TTS 朗讀即時高亮" />
      <br /><sub><b>語音朗讀</b> · 句段高亮</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-autoturn.webp" width="100%" alt="平板雙欄自動翻頁" />
      <br /><sub><b>自動翻頁</b> · 雙欄模式</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-detail.webp" width="100%" alt="平板雙欄書籍詳情與目錄" />
      <br /><sub><b>書籍詳情</b> · 雙欄目錄</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-stats.webp" width="100%" alt="平板閱讀統計儀表板" />
      <br /><sub><b>閱讀統計</b> · 趨勢分布</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-cloud-sync.webp" width="100%" alt="平板雲端同步設定頁" />
      <br /><sub><b>雲端同步</b> · WebDAV / S3 / Drive</sub>
    </td>
  </tr>
</table>

</details>

## 下載

- **穩定版（Stable）**：自 [Aperire 官方網站](https://aperire.dollchestra.com)（[直連 APK](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)）或 [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) 下載最新簽署 APK（隨附 `SHA256SUMS.txt` 與 SLSA 建置溯源證明）。
- **每日建置版（Nightly）**：由 `main` 分支自動建置的滾動預覽版，可至 [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) 取得（[直連 APK](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)）——採用獨立套件名稱（`com.dollchestra.aperire.nightly`），可與穩定版並存安裝。
- **系統需求**：Android 9（`API 28`）以上版本（建議 Android System WebView 105+）。
- **App 內更新**：前往 **設定 → 關於 → 檢查更新** 即可偵測並安裝更新（可在 **更新頻道** 中切換發布通道）。

## 功能特色

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/features-zh-tw-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/features-zh-tw-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/features-zh-tw-desktop-dark.svg" />
  <img src="../../assets/readme/features-zh-tw-desktop-light.svg" alt="Aperire 核心特色總覽 — 統一閱讀引擎、研讀工具、Material 3 外觀工作室與私有雲端同步" width="100%" />
</picture>

<details>
<summary><b>互動手勢、快速鍵與多語言支援</b></summary>
<br />

| 互動 / 設定 | 說明與自訂選項 |
| :--- | :--- |
| **3×3 觸控熱區** | 九宮格各區塊皆可獨立指派翻頁、懸浮列、全文搜尋、書籤或開始朗讀（支援跨章阻尼下拉） |
| **實體按鍵對應** | 可自訂 <kbd>音量 +</kbd> / <kbd>音量 -</kbd> 翻頁，並與系統 TTS 音量控制無縫銜接 |
| **非線性跳轉記憶** | 檢視目錄或腳註後，透過頁緣 <kbd>回到原處</kbd> 膠囊一鍵恢復閱讀位置 |
| **內建多語言介面** | English · 简体中文 (`zh-rCN`) · 繁體中文 (`zh-rTW`) · 日本語 (`ja`) |

</details>

<details>
<summary><b>選用沙盒化擴充引擎（零內建書源）</b></summary>
<br />

- 零內建商業書店或線上書源；在安裝任何外部擴充前，**探索**分頁預設隱藏（可至 **設定 → 書籍管理 → 探索分頁** 調整）。
- 外部 HTTPS 儲存庫於原生的 Rust **QuickJS**（`rquickjs`）沙盒中執行，強制驗證 SHA-256 完整性、強制執行清單網域白名單、顯式權限確認、主機速率限制與選用 Android Keystore 加密 Cookie 儲存。

</details>

## 系統需求

| 相依項目 | 版本／需求 | 適用範圍 |
| :--- | :--- | :--- |
| **Android 裝置／模擬器** | Android 9+（`minSdk 28`, `targetSdk 36`，建議 WebView 105+） | 執行環境 |
| **JDK** | JDK 21+（Gradle Daemon；`compileOptions` 目標為 Java 17） | 建置 |
| **Android SDK 與 NDK** | `compileSdk 37` + Android NDK（透過 `local.properties` 的 `sdk.dir` 或 `ANDROID_HOME`／`ANDROID_NDK_HOME` 設定） | 建置 |
| **Bun** | `>= 1.x` | 打包 `web-reader`（由 Gradle 自動呼叫）及對 `extensions/sdk` 執行型別檢查 |
| **Rust 工具鏈** | Stable Rust（`rust-version 1.85+`，edition 2024）+ [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) | 透過 `:core:native` 建置宿主函式庫、UniFFI 繫結與 Android `libaperire_core.so` |
| **Android CLI／IDE *（選用）*** | `android` CLI（供 `runDebug` 增量安裝與啟動）或任意編輯器／Android Studio | 開發工作流 |

- **無需依賴 IDE**：所有建置、安裝與測試皆可直接在終端機完成。若未使用獨立的 `android` CLI，請改用 `./scripts/gradlew-serial.sh installDebug`（或 `./gradlew installDebug`）取代 `runDebug`。
- **Rust 與 NDK 設定**：使用 [rustup](https://rustup.rs/) 安裝 Rust（含 `rustfmt` 與 `clippy` 元件）後，執行 `cargo install cargo-ndk` 與 `rustup target add aarch64-linux-android`（多 ABI 發布建置可再加入 `armv7-linux-androideabi` 與 `x86_64-linux-android`；本機 Debug 預設僅編譯 `arm64-v8a`）。Gradle 會從 `ANDROID_NDK_HOME` 或 `local.properties`（`ndk.dir` / `sdk.dir/ndk/`）自動偵測 NDK 與 `libclang`（供 `rquickjs` bindgen 使用），並支援透過 `-PaperireRustAbis`、`-PaperireRustProfile` 或環境變數 `APERIRE_RUST_ABIS` / `APERIRE_RUST_PROFILE` / `CARGO` 覆寫。

## 建置與執行

### 從原始碼建置

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. 確認 `local.properties` 已正確指向 Android SDK（`sdk.dir=...`），且 `bun` 與 `cargo`（含 `cargo-ndk`）可在 `PATH` 或 `~/.cargo/bin` 中使用。
2. 建置並將 Debug APK 安裝至已連線的實體裝置或模擬器（Gradle 建置過程會自動執行 `:core:native` Rust 編譯與 `buildWebReader`）：
   ```bash
   ./scripts/gradlew-serial.sh runDebug  # 透過 android CLI 增量安裝並啟動（未安裝時可用 installDebug）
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
| **Rust 格式與 Clippy 檢查** | `cargo fmt --manifest-path core/native/rust/Cargo.toml --all -- --check` / `cargo clippy --manifest-path core/native/rust/Cargo.toml --workspace --all-targets -- -D warnings` |
| **執行 Rust 核心測試** | `cargo test --manifest-path core/native/rust/Cargo.toml --workspace` |
| **執行全部 Kotlin 單元測試** | `./scripts/gradlew-serial.sh testAllUnit` |
| **執行指定單元測試** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` |
| **建置 Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` |
| **增量安裝並在裝置執行** | `./scripts/gradlew-serial.sh runDebug` |

### 版本發布與個人建置

版本發布遵循語意化版本規範（`vMAJOR.MINOR.PATCH`），由 [`.github/workflows/release.yml`](../../.github/workflows/release.yml) 自動執行：更新 `app/build.gradle.kts` 的 `versionName` 與 [`CHANGELOG.md`](../../CHANGELOG.md)，以 `chore(release): vX.Y.Z` 提交並推送到 `main`；main CI 通過後，Release 工作流將執行 Android Lint、建置並簽署按 ABI 拆分的 APK（`Aperire-<version>-{arm64-v8a,armeabi-v7a,x86_64,universal}.apk`，並附帶與 universal 包內容一致的相容別名 `Aperire-<version>.apk`）、建立 `vX.Y.Z` 標籤、產生附帶 SLSA 建置溯源證明的 `SHA256SUMS.txt`、發布至 GitHub Releases，並同步分發至 [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest)。

若想使用自己的 Google Cloud 專案啟用完整的 Google Drive 資料夾瀏覽權限（`drive.readonly`），請參閱 [個人建置指南](../personal-drive-build.md)（需 fork 後調整 `release.yml` 中的 `github.repository` 限制，或使用本機建置，詳見指南說明）。

## 架構設計

Aperire 透過 6 個 Gradle 模組在編譯時期強制落實單向依賴邊界，並搭配隔離的 TypeScript 閱讀引擎與原生 Rust 加速核心：

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/architecture-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-desktop-dark.svg" />
  <img src="../../assets/readme/architecture-desktop-light.svg" alt="Aperire 架構與特色管線總覽 — 本機匯入、Rust 解析管線、虛擬網域閱讀舞台與原生 Room 狀態源" width="100%" />
</picture>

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
   ├──► Rust 解析器的薄 UniFFI 門面與工作階段池（BookArchive、TxtParser、EpubChapterPipeline）
   ├──► Rust rquickjs 擴充橋接、OkHttp 網域白名單 HTTP 橋接、加密 Cookie 與匯出門面
   └──► Google Drive、OneDrive、WebDAV 與 S3 同步／傳輸（Kotlin LWW 合併與 SigV4/WebDAV）及 `.aperire` 編解碼橋

:core:native — Rust 原生加速核心（core/native/rust，UniFFI + JNA）
   ├──► aperire-core：EPUB/MOBI/AZW3/FB2/TXT 解碼、html5ever 清洗與 APRB 傳輸管線、rayon 平行搜尋、編碼嗅探與分章
   ├──► 簡繁轉換、OpenType 中繼資料、非破壞性匯出／注入與 `.aperire` 串流 ZIP 編解碼
   └──► 擴充引擎：rquickjs QuickJS 沙盒、html5ever/scraper CSS 與 HTML 橋、共用擷取執行緒池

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
│   ├── data/                       # Room KSP（schemas/）、DataStore、解析器／QuickJS UniFFI 門面、OkHttp 同步與 HTTP 橋、TTS
│   ├── native/                     # :core:native 模組與內嵌 Rust workspace（rust/crates/{aperire-core,uniffi-bindgen}，UniFFI）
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
