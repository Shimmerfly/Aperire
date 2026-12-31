<div align="center">

<img src="../../assets/app-icon.svg" width="120" height="120" alt="Aperire 图标" />

# Aperire

**本地优先、可扩展的 Android 电子书阅读器（支持 EPUB、MOBI、AZW3、AZW、FB2 与 TXT），基于 Jetpack Compose、Navigation 3 与 Material 3 Expressive 构建，搭载 Rust 原生核心、统一 TypeScript 阅读舞台与沙箱化 QuickJS 书源扩展引擎。**

[![Release](https://img.shields.io/github/v/release/sayakaho/Aperire?sort=semver&label=Release)](https://github.com/sayakaho/Aperire/releases/latest)
[![Stars](https://img.shields.io/github/stars/sayakaho/Aperire?label=Stars)](https://github.com/sayakaho/Aperire/stargazers)
[![Nightly](https://img.shields.io/badge/Nightly-Pre--release-0F766E)](https://github.com/sayakaho/Aperire/releases/tag/nightly)
[![CI](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml/badge.svg)](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml)
[![Telegram](https://img.shields.io/badge/Telegram-Community-26A5E4?logo=telegram&logoColor=white)](https://t.me/aperire_app)
[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-6750A4.svg)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-GPLv3-blue.svg)](../../LICENSE)

[English](../../README.md) · **简体中文** · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md)

[官方网站](https://aperire.dollchestra.com) · [简介](#简介) · [界面预览](#界面预览) · [下载](#下载) · [功能特性](#功能特性) · [环境要求](#环境要求) · [构建与运行](#构建与运行) · [架构设计](#架构设计) · [隐私说明](#隐私说明) · [开源许可](#开源许可)

<br />

<img src="../../assets/screenshots/cover.jpg" width="840" alt="Aperire — 翻开书页，如花轻绽。" />

</div>

## 简介

**Aperire** 是一款本地优先、可扩展的 Android 电子书阅读器，专注于克制优雅的排版、顺滑的物理触感与确定性的渲染体验。本地 `EPUB`、`MOBI`、`AZW3`、`AZW`、`FB2` 与 `TXT` 书籍均可通过目录扫描、云端存储或 Android 系统的**打开方式** / **分享**面板直接导入。Aperire 本身不内置任何在线书城或内容书源；如有需要，用户可自行添加外部第三方扩展仓库，驱动沙箱化的**发现**引擎（支持在线流式阅读与 EPUB3 离线缓存）。无论是本地书籍还是远程章节，均经由 Rust 原生解析与 HTML 管线（`:core:native` / UniFFI）输入持久化虚拟域名 WebView 中的 TypeScript 阅读舞台渲染，而外层界面、封面转场、书架管理、朗读（TTS）与数据持久化则由原生 Jetpack Compose 统一编排。

## 界面预览

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/stage-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/stage-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/stage-desktop-dark.svg" />
  <img src="../../assets/readme/stage-desktop-light.svg" alt="Aperire 阅读舞台 — 平板双栏对开、悬浮控制胶囊与纯黑 OLED 竖排右翻" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/studio-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/studio-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/studio-desktop-dark.svg" />
  <img src="../../assets/readme/studio-desktop-light.svg" alt="Aperire 外观工作室、自定义 CSS 编辑器与系统朗读" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/ecosystem-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-desktop-dark.svg" />
  <img src="../../assets/readme/ecosystem-desktop-light.svg" alt="Aperire 自适应书架、阅读历史与阅读统计" width="100%" />
</picture>

<details>
<summary><b>更多手机端实机截图 — 主题纸面、研读工具、手势与藏书管理（20 张）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-wheat.webp" width="100%" alt="暖麦纸日间阅读主题" />
      <br /><sub><b>暖麦纸</b> · 日间主题</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-grass.webp" width="100%" alt="护眼豆绿阅读主题" />
      <br /><sub><b>护眼豆绿</b> · 柔和纸面</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-paper.webp" width="100%" alt="晴窗白纸主题" />
      <br /><sub><b>晴窗白纸</b> · 纯净高对比</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-deepsea.webp" width="100%" alt="深海夜读主题" />
      <br /><sub><b>深海夜读</b> · 夜间护眼</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gallery.webp" width="100%" alt="全屏双指缩放插画画廊" />
      <br /><sub><b>插画画廊</b> · 缩放欣赏</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-search.webp" width="100%" alt="跨章节全文搜索" />
      <br /><sub><b>全文搜索</b> · 上下文片段</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-jumptrail.webp" width="100%" alt="页缘跳转轨迹一键返回" />
      <br /><sub><b>跳转轨迹</b> · 一键回原处</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-selection.webp" width="100%" alt="划词高亮与词典工具条" />
      <br /><sub><b>划词菜单</b> · 高亮与查词</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gestures.webp" width="100%" alt="3×3 九宫格触控热区设置" />
      <br /><sub><b>触控手势</b> · 九宫格自定义</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-autoturn.webp" width="100%" alt="定时自动翻页倒计时胶囊" />
      <br /><sub><b>自动翻页</b> · 定时朗读</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-tts-sheet.webp" width="100%" alt="系统 TTS 朗读控制抽屉" />
      <br /><sub><b>朗读设置</b> · 语速与定时</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance-icons.webp" width="100%" alt="多款桌面图标与季节限定图标" />
      <br /><sub><b>桌面图标</b> · 节日自动切换</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-metadata-editor.webp" width="100%" alt="多作者与封面元数据编辑器" />
      <br /><sub><b>元数据编辑</b> · 封面与标签</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-storage.webp" width="100%" alt="五类透明存储空间明细" />
      <br /><sub><b>存储明细</b> · 透明盘点</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-history.webp" width="100%" alt="每日阅读时间线" />
      <br /><sub><b>阅读历史</b> · 每日足迹</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-panel.webp" width="100%" alt="主题调色与对比度预览" />
      <br /><sub><b>主题面板</b> · 配对调色</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-detail.webp" width="100%" alt="自适应封面光晕书籍详情页" />
      <br /><sub><b>书籍详情</b> · 封面光晕</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance.webp" width="100%" alt="外观工作室预览舞台" />
      <br /><sub><b>外观工作室</b> · 实时舞台</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-palette-preview.webp" width="100%" alt="Material 3 Expressive 色调色板预览" />
      <br /><sub><b>色板预览</b> · 莫奈色调</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-typography.webp" width="100%" alt="字体与间距排版抽屉" />
      <br /><sub><b>排版面板</b> · 字体与行距</sub>
    </td>
  </tr>
</table>

</details>

<details>
<summary><b>更多平板端实机截图 — 横屏布局与双栏详情（1600×1000）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="平板竖排右翻与侧边排版栏" />
      <br /><sub><b>竖排右翻</b> · 侧边排版栏</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-vertical.webp" width="100%" alt="平板全屏竖排右翻" />
      <br /><sub><b>竖排右翻</b> · 纯净画布</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-controls.webp" width="100%" alt="平板阅读器悬浮胶囊控制栏" />
      <br /><sub><b>控制栏</b> · 统一悬浮坞</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-gallery.webp" width="100%" alt="平板全屏插画画廊" />
      <br /><sub><b>插画画廊</b> · 大屏看图</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-tts.webp" width="100%" alt="平板 TTS 朗读实时高亮" />
      <br /><sub><b>听书朗读</b> · 句段高亮</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-autoturn.webp" width="100%" alt="平板双栏自动翻页" />
      <br /><sub><b>自动翻页</b> · 双栏模式</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-detail.webp" width="100%" alt="平板双栏书籍详情与目录" />
      <br /><sub><b>书籍详情</b> · 双栏目录</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-stats.webp" width="100%" alt="平板阅读统计面板" />
      <br /><sub><b>阅读统计</b> · 趋势分布</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-cloud-sync.webp" width="100%" alt="平板云端同步配置页" />
      <br /><sub><b>云端同步</b> · WebDAV / S3 / Drive</sub>
    </td>
  </tr>
</table>

</details>

## 下载

- **稳定版（Stable）**：从 [Aperire 官方网站](https://aperire.dollchestra.com)（[直链 APK](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)）或 [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) 下载最新签名 APK（附带 `SHA256SUMS.txt` 与 SLSA 构建溯源证明）。
- **每日构建（Nightly）**：基于 `main` 分支自动构建的滚动预览版，可于 [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) 获取（[直链 APK](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)）——采用独立包名（`com.dollchestra.aperire.nightly`），可与稳定版共存安装。
- **系统要求**：Android 9（`API 28`）及以上版本（推荐 Android System WebView 105+）。
- **应用内更新**：在应用内前往 **设置 → 关于 → 检查更新** 即可检测并安装更新（可在 **更新渠道** 中切换发布分支）。

## 功能特性

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/features-zh-cn-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/features-zh-cn-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/features-zh-cn-desktop-dark.svg" />
  <img src="../../assets/readme/features-zh-cn-desktop-light.svg" alt="Aperire 核心特性总览 — 统一阅读舞台、研读工具、Material 3 外观工作室与私有云端同步" width="100%" />
</picture>

<details>
<summary><b>交互手势、快捷键与多语言支持</b></summary>
<br />

| 交互 / 配置 | 说明与自定义选项 |
| :--- | :--- |
| **3×3 触控热区** | 九宫格每个区域均可独立绑定翻页、悬浮栏、全文搜索、书签或开始朗读（支持跨章阻尼下拉） |
| **实体按键映射** | 支持自定义 <kbd>音量 +</kbd> / <kbd>音量 -</kbd> 翻页，并与系统 TTS 音量控制无缝协同 |
| **非线形跳转记忆** | 查看目录或脚注后，通过页缘 <kbd>回到原处</kbd> 胶囊一键恢复阅读位置 |
| **内置多语言界面** | English · 简体中文 (`zh-rCN`) · 繁體中文 (`zh-rTW`) · 日本語 (`ja`) |

</details>

<details>
<summary><b>可选沙箱化扩展引擎（零内置书源）</b></summary>
<br />

- 零内置商业书城或在线书源；在安装任何外部扩展前，**发现**标签页默认隐藏（可在 **设置 → 书籍管理 → 发现标签页** 调整）。
- 外部 HTTPS 仓库运行在原生的 Rust **QuickJS**（`rquickjs`）沙箱中，强制验证包体 SHA-256、执行清单级域名白名单、显式弹窗授权、主机限流及可选 Android Keystore 加密 Cookie 存储。

</details>

## 环境要求

| 依赖项 | 版本 / 要求 | 适用范围 |
| :--- | :--- | :--- |
| **Android 设备 / 模拟器** | Android 9+（`minSdk 28`, `targetSdk 36`，推荐 WebView 105+） | 运行时 |
| **JDK** | JDK 21+（Gradle Daemon；`compileOptions` 目标为 Java 17） | 构建 |
| **Android SDK 与 NDK** | `compileSdk 37` + Android NDK（通过 `local.properties` 的 `sdk.dir` 或 `ANDROID_HOME` / `ANDROID_NDK_HOME` 配置） | 构建 |
| **Bun** | `>= 1.x` | 打包 `web-reader`（由 Gradle 自动调用）及对 `extensions/sdk` 进行类型检查 |
| **Rust 工具链** | Stable Rust（`rust-version 1.85+`，edition 2024）+ [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) | 通过 `:core:native` 构建宿主库、UniFFI 绑定与 Android `libaperire_core.so` |
| **Android CLI / IDE *(可选)*** | `android` CLI（供 `runDebug` 增量安装与拉起）或任意编辑器 / Android Studio | 开发工作流 |

- **无需强依赖 IDE**：全部构建、安装与测试均可直接在终端完成。如未安装独立 `android` CLI，可用 `./scripts/gradlew-serial.sh installDebug`（或 `./gradlew installDebug`）替代 `runDebug`。
- **Rust 与 NDK 配置**：使用 [rustup](https://rustup.rs/) 安装 Rust（含 `rustfmt` 与 `clippy` 组件）后，执行 `cargo install cargo-ndk` 与 `rustup target add aarch64-linux-android`（多 ABI 发布构建可再添加 `armv7-linux-androideabi` 与 `x86_64-linux-android`；本地 Debug 默认仅编 `arm64-v8a`）。Gradle 会从 `ANDROID_NDK_HOME` 或 `local.properties`（`ndk.dir` / `sdk.dir/ndk/`）自动探测 NDK 及 `libclang`（供 `rquickjs` bindgen 使用），并支持 `-PaperireRustAbis`、`-PaperireRustProfile` 或环境变量 `APERIRE_RUST_ABIS` / `APERIRE_RUST_PROFILE` / `CARGO` 覆盖。

## 构建与运行

### 从源码构建

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. 确保 `local.properties` 已正确指向 Android SDK（`sdk.dir=...`），且 `bun` 与 `cargo`（含 `cargo-ndk`）在 `PATH` 或 `~/.cargo/bin` 中可用。
2. 构建并将 Debug APK 安装至已连接的真机或模拟器（Gradle 构建过程中会自动执行 `:core:native` Rust 编译与 `buildWebReader`）：
   ```bash
   ./scripts/gradlew-serial.sh runDebug  # 通过 android CLI 增量安装并启动（未安装时可用 installDebug）
   ```
3. *（可选）* 如需对 `web-reader/` 或 `extensions/` SDK 契约执行 TypeScript 类型检查或单元测试，先安装一次开发依赖：
   ```bash
   bun install --cwd web-reader && bun run --cwd web-reader typecheck && bun test --cwd web-reader
   bun install --cwd extensions && bun run --cwd extensions typecheck
   ```

### 常用开发命令

本地执行 Gradle 任务统一通过 `./scripts/gradlew-serial.sh`（跨进程锁复用同一个 Gradle 守护进程；CI 或一次性运行也可直接用 `./gradlew`），TypeScript 检查通过 `bun` 执行：

| 用途 | 命令 |
| :--- | :--- |
| **快速 Kotlin 类型检查** | `./scripts/gradlew-serial.sh compileAllDebugKotlin` |
| **Detekt + Compose 规则检查** | `./scripts/gradlew-serial.sh detekt` / `./scripts/gradlew-serial.sh detektDiff` |
| **Android Lint** | `./scripts/gradlew-serial.sh :app:lintDebug` |
| **全量静态诊断** | `./scripts/gradlew-serial.sh :app:staticCheck --continue` |
| **Web Reader 类型检查** | `bun run --cwd web-reader typecheck` *(`./scripts/gradlew-serial.sh checkWebReader`)* |
| **打包 Web Reader JS** | `./scripts/gradlew-serial.sh buildWebReader` |
| **运行 Web Reader 单元测试** | `bun test --cwd web-reader` *(`./scripts/gradlew-serial.sh testWebReader`)* |
| **扩展 SDK 类型检查** | `bun run --cwd extensions typecheck` / `bun test --cwd extensions` |
| **Rust 格式与 Clippy 检查** | `cargo fmt --manifest-path core/native/rust/Cargo.toml --all -- --check` / `cargo clippy --manifest-path core/native/rust/Cargo.toml --workspace --all-targets -- -D warnings` |
| **运行 Rust 核心测试** | `cargo test --manifest-path core/native/rust/Cargo.toml --workspace` |
| **运行全部 Kotlin 单元测试** | `./scripts/gradlew-serial.sh testAllUnit` |
| **运行指定单元测试** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` |
| **构建 Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` |
| **增量安装并在设备运行** | `./scripts/gradlew-serial.sh runDebug` |

### 版本发布与个人构建

版本发布遵循语义化版本规范（`vMAJOR.MINOR.PATCH`），通过 [`.github/workflows/release.yml`](../../.github/workflows/release.yml) 自动完成：更新 `app/build.gradle.kts` 的 `versionName` 与 [`CHANGELOG.md`](../../CHANGELOG.md)，以 `chore(release): vX.Y.Z` 提交并推送到 `main`；main CI 通过后，Release 工作流将运行 Android Lint、构建并签名按 ABI 拆分的 APK（`Aperire-<version>-{arm64-v8a,armeabi-v7a,x86_64,universal}.apk`，并附带内容与 universal 包一致的兼容别名 `Aperire-<version>.apk`）、创建 `vX.Y.Z` 标签、生成附带 SLSA 构建溯源证明的 `SHA256SUMS.txt`、发布至 GitHub Releases，并同步分发至 [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest)。

如需使用自己的 Google Cloud 项目启用完整的 Google Drive 目录浏览权限（`drive.readonly`），请参阅 [个人构建指南](../personal-drive-build.md)（需 fork 后调整 `release.yml` 中的 `github.repository` 限制，或使用本地构建，详见指南说明）。

## 架构设计

Aperire 通过 6 个 Gradle 模块在编译期强制约束单向边界，并搭配隔离的 TypeScript 阅读舞台引擎与原生 Rust 加速核心：

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/architecture-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-desktop-dark.svg" />
  <img src="../../assets/readme/architecture-desktop-light.svg" alt="Aperire 架构与特性管线全景 — 本地导入、Rust 解析管线、虚拟域阅读舞台与原生 Room 状态源" width="100%" />
</picture>

```text
:app — 应用宿主、Compose 页面与阅读器引擎
   ├──► Navigation 3 路由、预测性返回、封面转场与外部导入
   ├──► 书架、历史、发现源信息流、WebView 站点登录、设置与前台服务
   └──► ReaderWebCanvas、WebEngineController、BookAssetProvider 及 TTS/搜索面板

:core:designsystem — Material 3 Expressive 设计系统（Android Library）
   ├──► 动态色彩引擎、MotionTokens、分段列表、悬浮导航栏与共享 UI 文案
   └──► Material Symbols Rounded 生成矢量图标（AperireIcons）

:core:domain — 100% 纯 JVM Kotlin 领域核心（零 Android 依赖）
   ├──► Book、BookFormat、Chapter、Bookmark 与存储异常契约
   ├──► ReadingSettings、SeekMath、GestureMath 与 BridgeProtocol
   ├──► ExtensionContracts、ExtensionModels 与 RemoteBookBinding
   └──► 书架分类、ReadingStatistics、CloudSync 与 VersionMath

:core:data — 单一真实源（SSOT）与独立 Room KSP（Android Library）
   ├──► Room（KSP）+ DataStore Preferences + Keystore AES-GCM 加密
   ├──► 应用私有沙箱存储、本地自动备份与系统 TTS
   ├──► Rust 解析器的薄 UniFFI 门面与会话池（BookArchive、TxtParser、EpubChapterPipeline）
   ├──► Rust rquickjs 扩展桥接、OkHttp 域名白名单 HTTP 桥、加密 Cookie 与导出门面
   └──► Google Drive、OneDrive、WebDAV 与 S3 同步/传输（Kotlin LWW 合并与 SigV4/WebDAV）及 `.aperire` 编解码桥

:core:native — Rust 原生加速核心（core/native/rust，UniFFI + JNA）
   ├──► aperire-core：EPUB/MOBI/AZW3/FB2/TXT 解码、html5ever 清洗与 APRB 线协议管线、rayon 并行搜索、编码嗅探与分章
   ├──► 简繁转换、OpenType 元数据、非破坏性导出/注入与 `.aperire` 流式 ZIP 编解码
   └──► 扩展引擎：rquickjs QuickJS 沙箱、html5ever/scraper CSS 与 HTML 桥、共享抓取线程池

:core:ai — 隔离神经 TTS 运行时（`:ai` 进程，AIDL + Sherpa-ONNX；仅 Debug 构建）
   └──► 仅通过 debugImplementation 引入；Release 与 Nightly 使用空实现 AiRuntimeBridge（系统 TTS）

web-reader/ — TypeScript 阅读舞台（由 Gradle + Bun 自动打包）
   └──► app/build/generated/webReaderAssets/reader/reader-bridge.js
           ├── 持久化 App Shell、双层 ChapterCache 与舞台生命周期管理
           ├── 横向多栏分页、连续纵向滚动与竖排右翻布局引擎
           └── 触摸手势、阻尼越界拉伸、搜索/TTS 高亮与划词桥接

extensions/ — 中立扩展 SDK TypeScript 契约（零内置书源）
   └──► sdk/src/index.ts
           └── 强类型宿主桥接、清单 Schema、信息流/搜索/详情/章节与鉴权接口
```

<details>
<summary>仓库目录结构</summary>

```text
Aperire/
├── .github/                        # CI/发布流水线、模板与社区治理文档（CONTRIBUTING / SECURITY / CODE_OF_CONDUCT）
├── app/
│   ├── src/main/java/com/dollchestra/aperire/
│   │   ├── data/                   # 前台服务（TransferForegroundService、TtsPlaybackService）
│   │   ├── ui/                     # Compose 页面、导航、发现、书架、历史、设置与阅读器
│   │   ├── AperireApplication.kt
│   │   ├── AppWarmupCoordinator.kt
│   │   └── MainActivity.kt
│   ├── src/main/assets/reader/     # 静态 Web Reader 资源（reader-theme.css）
│   ├── src/main/res/               # 应用多语言资源（en / zh-rCN / zh-rTW / ja）、XML 配置与图标资源
│   ├── src/main/baseline-prof.txt  # ART AOT Baseline Profile 规则
│   ├── src/test/                   # 应用层 JUnit / Robolectric 单元测试与无头 Compose UI 测试
│   ├── proguard-rules.pro          # R8 裁剪与混淆规则
│   └── build.gradle.kts
├── core/
│   ├── domain/                     # 纯 JVM Kotlin 模型、阅读数学/协议、扩展契约与统计领域层
│   ├── ai/                         # 隔离神经 TTS 运行时（`:ai` 进程，Sherpa-ONNX）— 仅 debugImplementation
│   ├── data/                       # Room KSP（schemas/）、DataStore、解析器/QuickJS UniFFI 门面、OkHttp 同步与 HTTP 桥、TTS
│   ├── native/                     # :core:native 模块与内嵌 Rust workspace（rust/crates/{aperire-core,uniffi-bindgen}，UniFFI）
│   └── designsystem/               # MD3E 主题、MotionTokens、通用组件、AperireIcons 与共享 UI 资源
├── assets/                         # 应用图标与展示截图
├── config/
│   ├── compose/                    # 共享 Compose 编译器稳定性配置
│   └── detekt/                     # Detekt 与 Compose 静态分析规则与基线
├── docs/
│   ├── architecture/               # 系统与子系统架构设计文档
│   ├── guides/                     # 外部扩展开发与实操指南
│   ├── i18n/                       # 多语言 README（简体中文 / 繁体中文 / 日文）
│   └── personal-drive-build.md     # 个人 Google Drive OAuth 构建指南
├── extensions/
│   ├── sdk/                        # 中立扩展 TypeScript SDK 与协议契约
│   └── package.json
├── fastlane/metadata/              # 应用商店与 F-Droid 发布元数据
├── gradle/libs.versions.toml       # 集中依赖版本目录（Compose BOM、M3E、Nav3、Room 等）
├── scripts/                        # Material Symbols 图标生成器（icons.ts）、串行 Gradle 封装与 CI 脚本
├── web-reader/
│   ├── src/                        # 舞台编排、布局、缓存、手势、划词、通信桥接与测试
│   └── package.json
├── AGENTS.md                       # AI 编程助手架构规范与验证策略
├── CHANGELOG.md                    # 精选版本更新日志（英文 / 简体中文）
├── LICENSE                         # GNU GPL v3.0 或更高版本
├── PRIVACY.md                      # 隐私政策与 Google API 受限使用披露
└── THIRD_PARTY_NOTICES.md          # 第三方开源组件许可声明
```

</details>

### 相关文档

完整的架构设计文档、技术规范与贡献指南均收录于 [文档入口](../README.md)：

- **架构文档**：[系统概览](../architecture/overview.md) · [目录结构](../architecture/directory-structure.md) · [多格式解析与入库管线](../architecture/book-ingestion-and-parsers.md) · [TXT 解析管线](../architecture/txt-pipeline.md) · [Web 阅读引擎](../architecture/web-reader-engine.md) · [扩展引擎](../architecture/extensions.md) · [数据持久化](../architecture/data-persistence.md) · [云端同步](../architecture/cloud-sync.md) · [设计系统](../architecture/design-system.md)
- **开发指南**：[外部扩展开发指南](../guides/extension-development.md) · [个人 Google Drive 构建指南](../personal-drive-build.md)

另请参阅 [`CONTRIBUTING.md`](../../.github/CONTRIBUTING.md) 了解贡献规范，以及 [`AGENTS.md`](../../AGENTS.md) 了解 AI 编程助手架构不变量与开发约定。

## 隐私说明

Aperire 坚持本地优先原则：不内置任何在线书源，不运营任何开发者后端服务器，亦不收集任何统计分析或遥测数据。关于本地存储、用户可选安装的第三方扩展（HTTPS 仓库拉取、域名白名单 QuickJS 沙箱、可选 Keystore 加密 WebView 登录 Cookie 及强制 SHA-256 校验）、可选云同步服务（Google Drive、OneDrive、WebDAV 及 S3 兼容存储）、在线封面搜索与应用更新检查的完整说明，请参阅 [`PRIVACY.md`](../../PRIVACY.md)。

## 开源许可

本项目基于 [GNU General Public License v3.0 or later](../../LICENSE)（`GPL-3.0-or-later`）协议开源发布。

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
