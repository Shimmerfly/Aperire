<div align="center">

<img src="assets/app-icon.svg" width="120" height="120" alt="Aperire Icon" />

# Aperire

**A local-first, extensible EPUB, MOBI, AZW3, AZW, FB2 & TXT reader for Android built with Jetpack Compose, Navigation 3, and Material 3 Expressive, powered by a native Rust core, a unified TypeScript reading stage, and sandboxed QuickJS source extensions.**

[![Release](https://img.shields.io/github/v/release/sayakaho/Aperire?sort=semver&label=Release)](https://github.com/sayakaho/Aperire/releases/latest)
[![Stars](https://img.shields.io/github/stars/sayakaho/Aperire?label=Stars)](https://github.com/sayakaho/Aperire/stargazers)
[![Nightly](https://img.shields.io/badge/Nightly-Pre--release-0F766E)](https://github.com/sayakaho/Aperire/releases/tag/nightly)
[![CI](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml/badge.svg)](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml)
[![Telegram](https://img.shields.io/badge/Telegram-Community-26A5E4?logo=telegram&logoColor=white)](https://t.me/aperire_app)
[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-6750A4.svg)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**English** · [简体中文](docs/i18n/README.zh-CN.md) · [繁體中文](docs/i18n/README.zh-TW.md) · [日本語](docs/i18n/README.ja.md)

[Website](https://aperire.dollchestra.com) · [Overview](#overview) · [Screenshots](#screenshots) · [Download](#download) · [Features](#features) · [Requirements](#requirements) · [Build & Run](#build--run) · [Architecture](#architecture) · [Privacy](#privacy) · [License](#license)

<br />

<img src="assets/screenshots/cover.jpg" width="840" alt="Aperire — Open a page, as a blossom unfolds." />

</div>

## Overview

**Aperire** is a local-first, extensible Android e-book reader designed around clean typography, tactile motion, and deterministic rendering. Local `EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, and `TXT` books can be imported via folder scanning, cloud storage, or Android's **Open with** / **Share** sheet. Aperire ships with zero built-in online stores or content sources; if desired, users can optionally add external third-party extension repositories to power the sandboxed **Discover** engine (streaming and offline EPUB3 caching). Local and remote chapters alike flow through native Rust parsing and HTML pipelines (`:core:native` via UniFFI) into a persistent virtual-domain WebView running a TypeScript reading stage—while native Jetpack Compose orchestrates chrome, cover transitions, library management, TTS, and persistence.

## Screenshots

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="assets/readme/stage-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="assets/readme/stage-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="assets/readme/stage-desktop-dark.svg" />
  <img src="assets/readme/stage-desktop-light.svg" alt="Aperire Reading Stage — Tablet two-column spread, floating dock, and Pure OLED Vertical-RL" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="assets/readme/studio-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="assets/readme/studio-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="assets/readme/studio-desktop-dark.svg" />
  <img src="assets/readme/studio-desktop-light.svg" alt="Aperire Appearance Studio, Custom CSS editor, and Read Aloud" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="assets/readme/ecosystem-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="assets/readme/ecosystem-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="assets/readme/ecosystem-desktop-dark.svg" />
  <img src="assets/readme/ecosystem-desktop-light.svg" alt="Aperire Bookshelf, Reading History, and Reading Statistics" width="100%" />
</picture>

<details>
<summary><b>More Phone Previews — Themes, Study Tools, Gestures &amp; Curation (20 screens)</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-wheat.webp" width="100%" alt="Wheat day reading palette" />
      <br /><sub><b>Wheat</b> · Day Paper</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-grass.webp" width="100%" alt="Grass soft green reading palette" />
      <br /><sub><b>Grass</b> · Soft Green</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-paper.webp" width="100%" alt="Paper crisp daylight palette" />
      <br /><sub><b>Paper</b> · Crisp White</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-deepsea.webp" width="100%" alt="Deep Sea night reading palette" />
      <br /><sub><b>Deep Sea</b> · Night Palette</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-gallery.webp" width="100%" alt="Full-screen EPUB illustration gallery" />
      <br /><sub><b>Gallery</b> · Zoomable Plates</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-search.webp" width="100%" alt="Full-text search across chapters" />
      <br /><sub><b>Search</b> · Full-Text Snippets</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-jumptrail.webp" width="100%" alt="Edge Jump Trail breadcrumb" />
      <br /><sub><b>Jump Trail</b> · One-Tap Return</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-selection.webp" width="100%" alt="Contextual text selection toolbar" />
      <br /><sub><b>Selection</b> · Highlight &amp; Lookup</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-gestures.webp" width="100%" alt="3x3 tap zones and keybinds" />
      <br /><sub><b>Gestures</b> · 3×3 Tap Zones</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-autoturn.webp" width="100%" alt="Hands-free auto page turn" />
      <br /><sub><b>Auto-Turn</b> · Timed Paging</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-tts-sheet.webp" width="100%" alt="System Read Aloud TTS sheet" />
      <br /><sub><b>TTS Sheet</b> · Rate &amp; Timer</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-appearance-icons.webp" width="100%" alt="Adaptive and seasonal launcher icons" />
      <br /><sub><b>Icons</b> · Seasonal Editions</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-metadata-editor.webp" width="100%" alt="Structured metadata and cover editor" />
      <br /><sub><b>Metadata</b> · Cover &amp; Tags</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-storage.webp" width="100%" alt="Five-category storage breakdown" />
      <br /><sub><b>Storage</b> · Clear Accounting</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-history.webp" width="100%" alt="Reading chronicle timeline" />
      <br /><sub><b>Chronicle</b> · Daily Timeline</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-panel.webp" width="100%" alt="Theme contrast and palette panel" />
      <br /><sub><b>Themes</b> · Contrast &amp; Editor</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-detail.webp" width="100%" alt="Book detail with adaptive cover aura and TOC" />
      <br /><sub><b>Book Detail</b> · Cover Aura</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-appearance.webp" width="100%" alt="Appearance studio stage" />
      <br /><sub><b>Appearance</b> · Live Stage</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-palette-preview.webp" width="100%" alt="Material 3 Expressive tonal palette preview" />
      <br /><sub><b>MD3E Palette</b> · Color Tokens</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-typography.webp" width="100%" alt="Typography bottom sheet controls" />
      <br /><sub><b>Typography</b> · Font &amp; Spacing</sub>
    </td>
  </tr>
</table>

</details>

<details>
<summary><b>More Tablet Previews — Landscape Layouts &amp; Two-Pane Screens (1600×1000)</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="Tablet Vertical-RL with docked typography side sheet" />
      <br /><sub><b>Vertical-RL</b> · Docked Side Sheet</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-vertical.webp" width="100%" alt="Tablet clean Vertical-RL full screen" />
      <br /><sub><b>Vertical-RL</b> · Full Canvas</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-controls.webp" width="100%" alt="Tablet reader floating capsule controls" />
      <br /><sub><b>Controls</b> · Floating Dock</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-gallery.webp" width="100%" alt="Tablet full-screen illustration gallery" />
      <br /><sub><b>Gallery</b> · Tablet Lightbox</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-tts.webp" width="100%" alt="Tablet Read Aloud with floating TTS capsule" />
      <br /><sub><b>Read Aloud</b> · Live Highlight</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-reader-autoturn.webp" width="100%" alt="Tablet hands-free auto-turn" />
      <br /><sub><b>Auto-Turn</b> · Spread Mode</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-detail.webp" width="100%" alt="Tablet two-pane book detail and TOC" />
      <br /><sub><b>Book Detail</b> · Two-Pane TOC</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-stats.webp" width="100%" alt="Tablet reading statistics bento dashboard" />
      <br /><sub><b>Statistics</b> · Vine Trends</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="assets/screenshots/tablet-cloud-sync.webp" width="100%" alt="Tablet cloud sync configuration" />
      <br /><sub><b>Cloud Sync</b> · WebDAV / S3 / Drive</sub>
    </td>
  </tr>
</table>

</details>

## Download

- **Stable**: Download the latest signed APK from the [Aperire Website](https://aperire.dollchestra.com) ([direct APK](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)) or [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) (includes `SHA256SUMS.txt` and SLSA build provenance attestation).
- **Nightly**: Rolling pre-release built from `main` at [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) ([direct APK](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)) — uses a separate package ID (`com.dollchestra.aperire.nightly`) and installs alongside Stable.
- **Requirements**: Android 9 (`API 28`) or newer (Android System WebView 105+ recommended).
- **Updates**: Check for and install updates in-app via **Settings → About → Check for updates** (switch release channels under **Update channel**).

## Features

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="assets/readme/features-en-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="assets/readme/features-en-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="assets/readme/features-en-desktop-dark.svg" />
  <img src="assets/readme/features-en-desktop-light.svg" alt="Aperire Features Overview — Unified TypeScript Reading Stage, Study Tools, Material 3 Expressive Studio, and Library with Private Cloud Sync" width="100%" />
</picture>

<details>
<summary><b>Interactive Controls, Shortcuts &amp; Quick Paths</b></summary>
<br />

| Control / Setting | Action &amp; Customization |
| :--- | :--- |
| **3×3 Touch Grid** | Assign any zone to Next / Previous page, Floating Dock, Search, Bookmarks, or TTS (`Damped Pull` cross-chapter supported) |
| **Hardware Keys** | <kbd>Vol +</kbd> / <kbd>Vol -</kbd> customizable page turn and TTS audio handoff |
| **Edge Breadcrumb** | Floating **Jump Trail** <kbd>Return</kbd> pill restores your exact reading offset after inspecting TOC or footnotes |
| **Interface Languages** | English · 简体中文 (`zh-rCN`) · 繁體中文 (`zh-rTW`) · 日本語 (`ja`) |

</details>

<details>
<summary><b>Optional Sandboxed Extension Engine (Zero Built-in Sources)</b></summary>
<br />

- Ships with zero bundled online stores or sources; the **Discover** tab stays hidden until an extension is installed (**Settings → Book Management → Discover tab**).
- External HTTPS repositories run inside a native Rust **QuickJS** (`rquickjs`) sandbox enforcing SHA-256 bundle integrity, manifest domain whitelists, explicit permission prompts, host rate limits, cookieless public image fetches, and optional Android Keystore-encrypted login cookies.

</details>

## Requirements

| Dependency | Version / Requirement | Scope |
| :--- | :--- | :--- |
| **Android Device / Emulator** | Android 9+ (`minSdk 28`, `targetSdk 36`; WebView 105+ recommended) | Runtime |
| **JDK** | JDK 21+ (Gradle Daemon; `compileOptions` targets Java 17) | Build |
| **Android SDK & NDK** | `compileSdk 37` + Android NDK (`sdk.dir` in `local.properties` or `ANDROID_HOME` / `ANDROID_NDK_HOME`) | Build |
| **Bun** | `>= 1.x` | Bundling `web-reader` (invoked automatically by Gradle) & checking `extensions/sdk` |
| **Rust Toolchain** | Stable Rust (`rust-version 1.85+`, edition 2024) + [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) | Building `core/native/rust` host library, UniFFI bindings & `libaperire_core.so` via `:core:native` |
| **Android CLI / IDE *(optional)*** | `android` CLI (for `runDebug` delta-install & launch) or any editor / Android Studio | Workflow |

- **No IDE required**: Everything builds, installs, and tests directly from the terminal. If you don't use the standalone `android` CLI, use `./scripts/gradlew-serial.sh installDebug` (or `./gradlew installDebug`) instead of `runDebug`.
- **Rust & NDK setup**: Install Rust via [rustup](https://rustup.rs/) (with `rustfmt` and `clippy`), then run `cargo install cargo-ndk` and `rustup target add aarch64-linux-android` (add `armv7-linux-androideabi` and `x86_64-linux-android` for multi-ABI releases; local debug defaults to `arm64-v8a`). Gradle auto-detects the NDK and its `libclang` (needed by `rquickjs` bindgen) from `ANDROID_NDK_HOME` or `local.properties` (`ndk.dir` / `sdk.dir/ndk/`), and supports overrides via `-PaperireRustAbis`, `-PaperireRustProfile`, or `APERIRE_RUST_ABIS` / `APERIRE_RUST_PROFILE` / `CARGO`.

## Build & Run

### Build from Source

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. Ensure `local.properties` points to your Android SDK (`sdk.dir=...`) and both `bun` and `cargo` (with `cargo-ndk`) are available in `PATH` (or `~/.cargo/bin`, which `:core:native` adds automatically).
2. Build and install the debug APK onto a connected device or emulator (`:core:native` Rust builds and `buildWebReader` run automatically during Gradle builds):
   ```bash
   ./scripts/gradlew-serial.sh runDebug  # delta-installs & launches via android CLI (or installDebug without it)
   ```
3. *(Optional)* If you want to run TypeScript typechecking or unit tests on `web-reader/` or `extensions/` SDK contracts, install their dev dependencies once:
   ```bash
   bun install --cwd web-reader && bun run --cwd web-reader typecheck && bun test --cwd web-reader
   bun install --cwd extensions && bun run --cwd extensions typecheck
   ```

### Development Commands

Locally, run Gradle tasks through `./scripts/gradlew-serial.sh` (cross-process lock sharing one warm daemon; plain `./gradlew` also works for one-off runs and in CI) and TypeScript checks via `bun`:

| Purpose | Command |
| :--- | :--- |
| **Fast Kotlin typecheck** | `./scripts/gradlew-serial.sh compileAllDebugKotlin` |
| **Detekt + Compose rules** | `./scripts/gradlew-serial.sh detekt` / `./scripts/gradlew-serial.sh detektDiff` |
| **Android Lint (`:app`)** | `./scripts/gradlew-serial.sh :app:lintDebug` *(heavy; normally run in CI)* |
| **App static check (`:app` scope)** | `./scripts/gradlew-serial.sh :app:staticCheck --continue` *(runs `:app` compile + icon check + `:app` detekt & lint; run `detekt` for all modules)* |
| **Web Reader typecheck** | `bun run --cwd web-reader typecheck` *(or `./scripts/gradlew-serial.sh checkWebReader`)* |
| **Bundle Web Reader JS** | `./scripts/gradlew-serial.sh buildWebReader` *(runs automatically during APK builds)* |
| **Run Web Reader tests** | `bun test --cwd web-reader` *(or `./scripts/gradlew-serial.sh testWebReader`)* |
| **Extension SDK typecheck & tests** | `bun run --cwd extensions typecheck` / `bun test --cwd extensions` *(or `./scripts/gradlew-serial.sh checkExtensions` for typecheck)* |
| **Run Rust fmt & Clippy** | `cargo fmt --manifest-path core/native/rust/Cargo.toml --all -- --check` / `cargo clippy --manifest-path core/native/rust/Cargo.toml --workspace --all-targets -- -D warnings` |
| **Run Rust core tests** | `cargo test --manifest-path core/native/rust/Cargo.toml --workspace` |
| **Run all Kotlin unit tests** | `./scripts/gradlew-serial.sh testAllUnit` *(heavy; runs in CI)* |
| **Run targeted test** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` *(e.g. `:core:domain:test` or `:core:data:testDebugUnitTest`)* |
| **Build Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` |
| **Install & run on device** | `./scripts/gradlew-serial.sh runDebug` *(delta-install, package `com.dollchestra.aperire.debug`)* |

### Releases & Versioning

Releases follow Semantic Versioning (`vMAJOR.MINOR.PATCH`) and are automated via [`.github/workflows/release.yml`](.github/workflows/release.yml): update `app/build.gradle.kts` `versionName` and [`CHANGELOG.md`](CHANGELOG.md), commit with `chore(release): vX.Y.Z`, and push to `main`. Once main CI passes, the release workflow runs Android Lint and builds signed ABI-split APKs (`Aperire-<version>-arm64-v8a.apk`, `-armeabi-v7a.apk`, `-x86_64.apk`, `-universal.apk`, plus `Aperire-<version>.apk` as a universal alias), creates the `vX.Y.Z` tag, generates `SHA256SUMS.txt` with SLSA build provenance attestation, publishes to GitHub Releases, and syncs the release to [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest).

Want full Google Drive folder browsing (`drive.readonly`) with your own Google Cloud project? See the [Personal Build Guide](docs/personal-drive-build.md) (via [`.github/workflows/release.yml`](.github/workflows/release.yml) on adapted forks or via local build—note the stock release workflow is gated to `sayakaho/Aperire`).

## Architecture

Aperire enforces strict unidirectional boundaries across six Gradle modules paired with an isolated TypeScript reading stage and a native Rust acceleration core:

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="assets/readme/architecture-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="assets/readme/architecture-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="assets/readme/architecture-desktop-dark.svg" />
  <img src="assets/readme/architecture-desktop-light.svg" alt="Aperire Architecture Pipeline — Ingest, Rust Parse Pipeline, Virtual TypeScript Stage, and Compose/Room SSOT" width="100%" />
</picture>

```text
:app — Application Shell, Compose Screens & Reader Engine
   ├──► Navigation 3 routes, predictive back, cover transitions & external import
   ├──► Bookshelf, history, discover feeds, WebView site login, settings & foreground services
   └──► ReaderWebCanvas, WebEngineController, BookAssetProvider & TTS/search chrome

:core:designsystem — Material 3 Expressive Design System (Android Library)
   ├──► Dynamic color engine, MotionTokens, segmented lists, floating dock & shared UI strings
   └──► Generated Material Symbols Rounded icons (AperireIcons)

:core:domain — 100% Pure JVM Kotlin Domain Core (Zero Android dependencies)
   ├──► Book, BookFormat, Chapter, Bookmark & storage exceptions
   ├──► ReadingSettings, SeekMath, GestureMath & BridgeProtocol
   ├──► ExtensionContracts, ExtensionModels & RemoteBookBinding
   └──► Bookshelf categories, ReadingStatistics, CloudSync & VersionMath

:core:data — Single Source of Truth (SSOT) & Room KSP (Android Library)
   ├──► Room (KSP) + DataStore Preferences + Keystore AES-GCM encryption
   ├──► App-private sandbox storage, local auto-backup & system TTS
   ├──► Thin UniFFI facades & BookSessionPool over Rust parsers (BookArchive, TxtParser, EpubChapterPipeline)
   ├──► Extension runtime bridge to Rust rquickjs, OkHttp domain-whitelisted HTTP bridge, encrypted cookies & export facades
   └──► Google Drive, OneDrive, WebDAV & S3-compatible sync/transfer (Kotlin LWW merge & SigV4/WebDAV) + .aperire codec bridge

:core:native — Rust Acceleration Core (core/native/rust, UniFFI + JNA)
   ├──► aperire-core: EPUB/MOBI/AZW3/FB2/TXT parsers, html5ever HTML & APRB wire pipeline, rayon parallel search, charset/TXT chaptering
   ├──► Chinese script conversion, OpenType metadata, non-destructive export/injection & .aperire streaming ZIP codec
   └──► Extension engine: rquickjs QuickJS sandbox, html5ever/scraper CSS & HTML bridges, shared fetch worker pool

:core:ai — Isolated Neural TTS Runtime (`:ai` process, AIDL + Sherpa-ONNX; Debug builds only)
   └──► Wired via debugImplementation only; release & nightly use the no-op AiRuntimeBridge (system TTS)

web-reader/ — TypeScript Reading Stage (Bundled automatically via Gradle + Bun)
   └──► app/build/generated/webReaderAssets/reader/reader-bridge.js
           ├── Persistent App Shell, byte-budgeted ChapterCache & stage lifecycle
           ├── Paged multi-column, continuous vertical scroll & vertical-RTL layouts
           └── Touch gestures, damped overscroll, search/TTS highlights & selection bridge

extensions/ — Neutral Extension SDK TypeScript Contracts (Zero built-in sources)
   └──► sdk/src/index.ts
           └── Typed host bridge, manifest schema, feed/search/detail/chapter & auth interfaces
```

<details>
<summary>Repository Structure</summary>

```text
Aperire/
├── .github/                        # CI/release workflows, templates & community docs (CONTRIBUTING, SECURITY, CODE_OF_CONDUCT)
├── app/
│   ├── src/main/java/com/dollchestra/aperire/
│   │   ├── data/                   # Foreground services (TransferForegroundService, TtsPlaybackService with MediaSession)
│   │   ├── ui/                     # Compose screens, navigation, discover, library, history, settings & reader
│   │   ├── AperireApplication.kt
│   │   ├── AppWarmupCoordinator.kt
│   │   └── MainActivity.kt
│   ├── src/main/assets/reader/     # Static Web Reader assets (reader-theme.css)
│   ├── src/main/res/               # App multilingual strings (en / zh-rCN / zh-rTW / ja), xml configs & drawables
│   ├── src/main/baseline-prof.txt  # ART AOT Baseline Profile rules
│   ├── src/test/                   # App JUnit / Robolectric unit & headless Compose UI tests
│   ├── proguard-rules.pro          # R8 shrinking & obfuscation rules
│   └── build.gradle.kts
├── core/
│   ├── domain/                     # Pure JVM Kotlin models, reader math/protocol, extension contracts & stats
│   ├── ai/                         # Isolated neural TTS runtime process (:ai, Sherpa-ONNX) — debug builds
│   ├── data/                       # Room KSP (schemas/), DataStore, parser/QuickJS UniFFI facades, OkHttp sync & HTTP bridges, TTS
│   ├── native/                     # :core:native wrapper + embedded Rust workspace (rust/crates/{aperire-core,uniffi-bindgen}, UniFFI)
│   └── designsystem/               # MD3E theme, MotionTokens, reusable kit, AperireIcons & shared UI resources
├── assets/                         # App icon & showcase screenshots
├── config/
│   ├── compose/                    # Shared Compose compiler stability configuration
│   └── detekt/                     # Detekt & Compose static analysis rules & baseline
├── docs/
│   ├── architecture/               # System & subsystem architecture specifications
│   ├── guides/                     # External extension development & contributor guides
│   ├── i18n/                       # Localized READMEs (zh-CN / zh-TW / ja)
│   └── personal-drive-build.md     # Personal Google Drive OAuth build guide
├── extensions/
│   ├── sdk/                        # Neutral extension TypeScript SDK & protocol contracts
│   └── package.json
├── fastlane/metadata/              # Store & F-Droid release metadata
├── gradle/libs.versions.toml       # Centralized dependency catalog (Compose BOM, M3E, Nav3, Room, etc.)
├── scripts/                        # Material Symbols icon generator (icons.ts), serialized Gradle wrapper & CI scripts
├── web-reader/
│   ├── src/                        # Stage orchestrator, layouts, cache, gestures, selection, bridge & tests
│   └── package.json
├── AGENTS.md                       # AI coding agent architectural rules & verification policy
├── CHANGELOG.md                    # Curated release changelog (EN / zh-CN)
├── LICENSE                         # GNU GPL v3.0 or later
├── PRIVACY.md                      # Privacy policy & Google API Limited Use disclosure
└── THIRD_PARTY_NOTICES.md          # Third-party open-source license notices
```

</details>

### Documentation

Comprehensive architectural documentation, technical specifications, and contributor guides are cataloged in the [Documentation Portal](docs/README.md):

- **Architecture**: [System Overview](docs/architecture/overview.md) · [Directory Structure](docs/architecture/directory-structure.md) · [Book Ingestion & Parsers](docs/architecture/book-ingestion-and-parsers.md) · [TXT Pipeline](docs/architecture/txt-pipeline.md) · [Web Reader Engine](docs/architecture/web-reader-engine.md) · [Extension Engine](docs/architecture/extensions.md) · [Data Persistence](docs/architecture/data-persistence.md) · [Cloud Sync](docs/architecture/cloud-sync.md) · [Design System](docs/architecture/design-system.md)
- **Guides**: [Extension Development](docs/guides/extension-development.md) · [Personal Google Drive Build](docs/personal-drive-build.md)

See [`CONTRIBUTING.md`](.github/CONTRIBUTING.md) for contribution guidelines and [`AGENTS.md`](AGENTS.md) for coding agent rules and invariants.

## Privacy

Aperire is local-first, ships zero built-in online sources, operates zero developer backend servers, and collects no analytics or telemetry. See [`PRIVACY.md`](PRIVACY.md) for full details on local storage, optional user-installed third-party extensions (HTTPS repository fetches, domain-whitelisted QuickJS sandbox, optional Keystore-encrypted WebView login cookies, and mandatory SHA-256 verification), optional cloud sync providers (Google Drive, OneDrive, WebDAV, and S3-compatible storage), online cover & metadata lookup, and app update checks.

## License

Released under the [GNU General Public License v3.0 or later](LICENSE) (`GPL-3.0-or-later`).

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
