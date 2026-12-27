<div align="center">

<img src="assets/app-icon.svg" width="120" height="120" alt="Aperire Icon" />

# Aperire

**A local-first, extensible EPUB, MOBI, AZW3, AZW, FB2 & TXT reader for Android built with Jetpack Compose, Navigation 3, and Material 3 Expressive, powered by a unified TypeScript reading stage and sandboxed QuickJS source extensions.**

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

**Aperire** is a local-first, extensible Android e-book reader designed around clean typography, tactile motion, and deterministic rendering. Local `EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, and `TXT` books can be imported via folder scanning, cloud storage, or Android's **Open with** / **Share** sheet. Aperire ships with zero built-in online stores or content sources; if desired, users can optionally add external third-party extension repositories to power the sandboxed **Discover** engine (streaming and offline EPUB3 caching). Local and remote chapters alike flow through pre-structured HTML pipelines into a persistent virtual-domain WebView running a TypeScript reading stage—while native Jetpack Compose orchestrates chrome, cover transitions, library management, TTS, and persistence.

## Screenshots

<table>
  <tr>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-shelf.webp" width="100%" alt="Bookshelf and floating navigation dock" />
      <br />
      <sub><b>Bookshelf</b> · Floating Dock</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-reader-controls.webp" width="100%" alt="Paged reader with floating controls" />
      <br />
      <sub><b>Reader</b> · Paged &amp; Controls</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-panel.webp" width="100%" alt="Reading themes and WCAG contrast checker" />
      <br />
      <sub><b>Themes</b> · Contrast &amp; Palettes</sub>
    </td>
    <td align="center" width="25%">
      <img src="assets/screenshots/phone-theme-oled.webp" width="100%" alt="Vertical RTL typography with ruby annotations in Pure OLED dark mode" />
      <br />
      <sub><b>Vertical-RTL</b> · Pure OLED</sub>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td align="center" width="50%">
      <img src="assets/screenshots/tablet-reader-spread.webp" width="100%" alt="Tablet two-column spread reading layout" />
      <br />
      <sub><b>Tablet</b> · Two-Column Spread</sub>
    </td>
    <td align="center" width="50%">
      <img src="assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="Tablet vertical RTL with typography side sheet" />
      <br />
      <sub><b>Tablet</b> · Vertical-RTL &amp; Typography Side Sheet</sub>
    </td>
  </tr>
</table>

## Download

- **Stable**: Download the latest signed APK from the [Aperire Website](https://aperire.dollchestra.com) ([direct APK](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)) or [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) (includes `SHA256SUMS.txt` and SLSA build provenance attestation).
- **Nightly**: Rolling pre-release built from `main` at [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) ([direct APK](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)) — uses a separate package ID (`com.dollchestra.aperire.nightly`) and installs alongside Stable.
- **Requirements**: Android 9 (`API 28`) or newer (Android System WebView 105+ recommended).
- **Updates**: Check for and install updates in-app via **Settings → About → Check for updates** (switch release channels under **Update channel**).

## Features

- **Unified Web Reading Stage (`EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT` / Online Serials)**: Smooth chapter rendering backed by a dedicated TypeScript engine (`web-reader`) with zero client-side DOM reshuffling, supporting both local archives and on-demand online streaming with conservative preloading.
  - **Paged, Vertical Scroll & Vertical-RTL Modes**: Switch between horizontal multi-column pagination, continuous vertical scrolling, and vertical right-to-left typography with damped pull-to-switch chapter transitions and two-tier chapter caching.
  - **Reading & Study Tools**: Hierarchical TOC tree, illustration gallery (adaptive transparent/SVG artboards), full-text search, bookmarks, footnote popovers, text selection actions (copy, search, share, read aloud, and system text actions), system Text-to-Speech (TTS) with lock-screen media controls and optional stop-on-exit, auto page-turn, and Simplified/Traditional Chinese script conversion.
- **Optional Extension Engine & Discover**: Ships with zero built-in online sources; the **Discover** tab stays hidden by default until you install an extension (configurable under **Settings → Book Management → Discover tab**).
  - **Sandboxed QuickJS Runtime**: Add external HTTPS extension repositories and install third-party extensions on demand with explicit domain permission confirmation, manifest-enforced domain whitelists, host rate limiting, cookieless public asset fetching, optional Keystore-encrypted WebView login cookies, and mandatory SHA-256 verification.
- **Material 3 Expressive UI & Custom Styling**: Built with Jetpack Compose, Material 3 Expressive tokens, and Jetpack Navigation 3 (see [`gradle/libs.versions.toml`](gradle/libs.versions.toml)) with predictive back and cover-to-reader transitions.
  - **Adaptive Surfaces & Motion**: Edge-to-edge layout, unified floating reader dock capsule with seamless search/TTS transitions, segmented settings lists, dynamic color extraction (`material-kolor`), tonal palette preview, predictive back & haptic feedback toggles, and custom launcher icons with seasonal holiday auto-switching.
  - **Curated Palettes & Typography**: Built-in paired light/dark reading themes, custom theme creation, custom font import (`TTF`/`OTF`), and an integrated Sora-powered custom CSS editor.
- **Library, Metadata Editing, History & Statistics**: Open or share books directly from file managers and messaging apps (`ACTION_VIEW` / `ACTION_SEND`), edit structured multi-author and multi-role creator metadata with optional online lookup (NDL, Bangumi, Google Books), inject metadata/covers on EPUB/FB2 export or convert TXT to EPUB, group by individual authors with custom categories & auto-rules, smart TXT charset detection and chapter splitting, reading history timeline, and reading statistics.
- **Storage Management, Local Backup & Cloud Sync**: Inspect per-book storage breakdown, schedule automatic local backups, and optionally sync reading data or transfer books via **Google Drive**, **OneDrive**, **WebDAV** (supporting both `HTTPS` and local-network/NAS `HTTP` + user-installed CA certificates), or **S3-compatible storage**.
- **Multilingual Interface**: Available in English, Simplified Chinese (`zh-rCN`), Traditional Chinese (`zh-rTW`), and Japanese (`ja`).

## Requirements

| Dependency | Version / Requirement | Scope |
| :--- | :--- | :--- |
| **Android Device / Emulator** | Android 9+ (`minSdk 28`, `targetSdk 36`, `compileSdk 37`) | Runtime |
| **JDK** | JDK 21+ (Gradle Daemon; `compileOptions` targets Java 17) | Build |
| **Android Studio** | Narwhal / Otter or newer recommended | IDE |
| **Bun** | `>= 1.x` | Bundling `web-reader` (invoked automatically by Gradle) & typechecking `extensions/sdk` |

## Build & Run

### Build from Source

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. Ensure `local.properties` points to your Android SDK (`sdk.dir=...`) and `bun` is available in `PATH`.
2. Build and install the debug APK onto a connected device or emulator (`buildWebReader` runs automatically during Gradle builds):
   ```bash
   ./scripts/gradlew-serial.sh runDebug  # delta-installs & launches (or ./gradlew installDebug)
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
| **Run all Kotlin unit tests** | `./scripts/gradlew-serial.sh testAllUnit` *(heavy; runs in CI)* |
| **Run targeted test** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` *(e.g. `:core:domain:test` or `:core:data:testDebugUnitTest`)* |
| **Build Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` |
| **Install & run on device** | `./scripts/gradlew-serial.sh runDebug` *(delta-install, package `com.dollchestra.aperire.debug`)* |

### Releases & Versioning

Releases follow Semantic Versioning (`vMAJOR.MINOR.PATCH`) and are automated via [`.github/workflows/release.yml`](.github/workflows/release.yml): update `app/build.gradle.kts` `versionName` and [`CHANGELOG.md`](CHANGELOG.md), commit with `chore(release): vX.Y.Z`, and push to `main`. Once main CI passes, the release workflow runs Android Lint and builds the signed `Aperire-<version>.apk`, creates the `vX.Y.Z` tag, generates `SHA256SUMS.txt` with SLSA build provenance attestation, publishes to GitHub Releases, and syncs the release to [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest).

Want full Google Drive folder browsing (`drive.readonly`) with your own Google Cloud project? See the [Personal Build Guide](docs/personal-drive-build.md) (via [`.github/workflows/release.yml`](.github/workflows/release.yml) on adapted forks or via local build—note the stock release workflow is gated to `sayakaho/Aperire`).

## Architecture

Aperire enforces strict unidirectional boundaries across five Gradle modules paired with an isolated TypeScript reading stage:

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
   ├──► TXT (TxtParser), EPUB (EpubParser), MOBI/AZW3/AZW (MobiParser) & FB2 (Fb2Parser) pipelines
   ├──► QuickJS extension runtime, domain-whitelisted HTTP bridge, encrypted cookies & EPUB3 builder
   └──► Google Drive, OneDrive, WebDAV & S3-compatible remote sync / transfer gateways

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
│   ├── data/                       # Room KSP (schemas/), DataStore, parsers, QuickJS runtime, sync, TTS & testFixtures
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
