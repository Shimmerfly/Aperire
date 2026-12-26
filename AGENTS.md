# AGENTS.md

> Project-level guidance for AI coding agents working on **Aperire**.
> Focus: Architecture invariants, tiered verification workflow, coding conventions, and skill routing.

## Project Overview

Local-first, extensible Android e-book reader (`EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, `TXT` & optional user-installed third-party extensions) built with **Jetpack Compose**, **Kotlin**, and **Material 3 Expressive (MD3E)**.

- **SDK & JVM**: `Compile SDK 37` | `Target SDK 36` | `Min SDK 28` (Android 9+) | `Java 17` target (`Gradle Daemon JDK 21+`)
- **Toolchain & Library Versions (SSOT)**: See [`gradle/libs.versions.toml`](gradle/libs.versions.toml), [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties), and [`app/build.gradle.kts`](app/build.gradle.kts).

| Area | Tech Stack | Role / Scope |
| :--- | :--- | :--- |
| **UI & Design** | Jetpack Compose + MD3E, `MaterialKolor`, `Coil`, `Sora Editor` | Dynamic theme/motion/kit & icons (`core/designsystem/`), screens, covers & custom CSS editor (`app/`) |
| **Navigation** | Jetpack Navigation 3 (`NavBackStack`, `kotlinx.serialization`) | Type-safe routes, predictive back & cover transitions (`app/.../ui/navigation/`) |
| **Web Reader** | TypeScript (`web-reader/src/`) + `WebView` | Bundled automatically by Gradle (`buildWebReader`) into generated APK assets (`reader/reader-bridge.js`) |
| **Extensions** | Neutral TypeScript SDK (`extensions/sdk/`) + QuickJS runtime (`core/data/.../data/extension/`) | Zero built-in sources; users add external HTTPS extension repositories and install SHA-256 verified IIFE bundles on demand |
| **Persistence & Sync** | Room (`KSP`), DataStore Preferences, `WorkManager`, `OkHttp` | Local SSOT (`core/data/.../data/db/`, `data/preferences/`), Google Drive, OneDrive, WebDAV & S3-compatible sync |
| **Parsing & TTS** | `TxtParser`, `EpubParser` (`Jsoup`), `MobiParser`, `commons-compress`, `AndroidSVG`, `TextToSpeech` | `EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT` ingestion (`core/data/.../data/parser/`) & playback (`core/data/.../data/tts/`), plus debug-only neural TTS runtime (`:core:ai`) |

---

## Architecture & Subsystem Contracts

### Module Layout & Dependency Invariants

```mermaid
flowchart TD
    App[":app (Screens / ViewModels / Navigation 3 / Reader Engine / Services)"]
    DesignSystem[":core:designsystem (MD3E Theme / Motion / Kit / AperireIcons)"]
    Data[":core:data (Room KSP / DataStore / Parsers / QuickJS / Sync / TTS)"]
    Domain[":core:domain (Pure JVM Models / Math / Contracts)"]
    Ai[":core:ai (Debug-only Neural TTS Runtime / AIDL IPC)"]

    App -->|"UI Primitives & Theme"| DesignSystem
    App -->|"Via AppDataRegistry, Repositories & Stores"| Data
    App -->|"Uses Models, Math & Protocols"| Domain
    DesignSystem -->|"Uses Appearance & Avatar Models"| Domain
    Data -->|"Implements Contracts & Uses Domain Models"| Domain
    App -.->|"debugImplementation only"| Ai
    Ai -->|"Uses Domain Models"| Domain
```

1. **App & UI Layer (`:app` — `app/src/main/java/.../ui/**`)**:
   - Declarative Jetpack Compose screens driven by `ViewModel` `StateFlow`s, Navigation 3 (`Navigation.kt`, `Routes.kt`, `BookCoverTransition`), foreground Android services (`TransferForegroundService`, `TtsPlaybackService`), and the unified reader engine (`ReaderCanvas`, `ReaderWebCanvas`, `ReaderCoverCanvas`, `BookAssetProvider`).
   - **Invariant**: Composables and ViewModels must **never** access Room DAOs (`data/db/`) or execute raw external SAF file I/O directly; route persistence and preferences through `AppDataRegistry`, `data/repository/`, and `data/preferences/` (and reader archive/font streaming through `BookAssetProvider`).
2. **Design System Layer (`:core:designsystem` — `core/designsystem/src/main/java/.../ui/designsystem/**`)**:
   - Standalone Android Library owning MD3E theming, motion tokens, reusable kit components, `AperireIcons`, and shared UI string/drawable resources (`com.dollchestra.aperire.core.designsystem.R`); shares Compose stability rules via [`config/compose/compose_compiler_config.conf`](config/compose/compose_compiler_config.conf).
   - **Invariant**: Zero `:core:data` or feature/screen dependencies; depends only on `:core:domain` and UI/Compose libraries.
3. **Domain Layer (`:core:domain` — `core/domain/src/main/java/.../domain/**`)**:
   - Pure JVM Kotlin module (`org.jetbrains.kotlin.jvm`) covering bounded contexts: `domain/book/`, `domain/extension/`, `domain/library/`, `domain/reader/`, `domain/stats/`, and `domain/system/`.
   - **Invariant**: **100% pure Kotlin** enforced at compile time with zero Android Framework (`android.*`) or `:core:data` dependencies.
4. **Data Layer (`:core:data` — `core/data/src/main/java/.../data/**`)**:
   - Android Library isolating Room KSP (`core/data/schemas/`) without the Compose compiler; Single Source of Truth (SSOT) wired via `AppDataRegistry.configure(AppDataConfig)` for persistence (`db/`, `preferences/`), file sandboxing and backup (`storage/`), format ingestion (`parser/`: `TxtParser`, `EpubParser`, `MobiParser`, `Fb2Parser`, unified `BookArchive`, `ChineseScriptConverter`, `OpenTypeParser`), sandboxed extension runtime & caching (`extension/`: `ExtensionJsRuntime`, `ExtensionHttpBridge`, `ExtensionHtmlBridge`, `EncryptedExtensionCookieStore`, `ExtensionRepositoryManager`, `ExtensionDownloadExecutor`), orchestration (`repository/`), system TTS (`tts/`), diagnostics (`diagnostics/`), and cloud sync/transfer (`remote/google/`, `remote/onedrive/`, `remote/webdav/`, `remote/s3/`, `remote/sync/`, `remote/transfer/`), plus shared `testFixtures`.
   - **SAF Sandboxing Invariant**: Copy external SAF streams into app-private sandbox storage (`context.filesDir/books/{uuid}.*`) upon import before invoking `TxtParser`, `EpubParser`, `MobiParser`, or `Fb2Parser`.
   - **Terminal Structured Output Invariant**: Format pipelines (`EpubChapterPipeline` for `EPUB`/`MOBI`/`AZW3`/`AZW`, `Fb2HtmlConverter` for `FB2` and `TxtParser` for `TXT`) must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML (merged parts, rebased asset URLs) directly from the data layer—never semi-finished HTML requiring client-side DOM reshuffling.

### Core Subsystems

1. **Unified Web Reader Engine (`TXT` / `EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / Online Serials)**:
   - **Persistent App Shell & Control Split**: Native Compose governs outer chrome (`ReaderTopBar`, `ReaderDock`, `ReaderNavigationSheet`, `ReaderSettingsPanel`, `ReaderSearchSheet` / `ReaderSearchCapsuleFlight`, `ReaderFootnotePopover`, `ReaderTtsPanel`, `ReaderAutoTurnPanel`, `ReaderBrightnessPanel`, `ReaderProgressPanel`, `ReaderSelectionToolbar`, `ReaderStatusBar`), `DampedPullOverlay`, and `ReaderCoverCanvas` cover-to-content transitions. `ReaderWebCanvas` + `WebEngineController` (`WebEnginePhase` state machine) run a persistent App Shell (`shell.html`) over the virtual origin `https://reader.aperire.local/` (`BookAssetProvider` intercepts local/remote chapter assets and `__aperire/fonts/`), driving `web-reader/src/stage/` (two-tier `ChapterCache`, paged/scroll/vertical-RTL layouts, online streaming with conservative preloading, search & TTS highlights) via `ConfigureBook` + `Navigate` without reloading documents, and recovering from WebView render-process crashes via `webViewRecreateEpoch`.
   - **Epoch & Watchdog Resilience**: Cross-boundary seeking, progress updates, and settings persistence (`ReaderViewModel`, `ReaderSettingsViewModel`) use strictly monotonic generation epochs (`AtomicLong` / `AtomicLongArray`) with coroutine timeout watchdogs to prevent stale updates and deadlocks.
2. **Sandboxed Extension Engine & Discover (`extensions/sdk/`, `data/extension/`, `ui/discover/`)**:
   - **Zero Built-in Sources & External Repositories**: Aperire ships zero bundled site parsers and hardcodes zero repository URLs. `ExtensionRepositoryManager` persists user-added HTTPS repositories (`filesDir/extensions/repos.json`) and installed bundles (`filesDir/extensions/installed/`), enforcing public-domain HTTPS/SSRF checks, mandatory SHA-256 verification, cross-repository ID ownership guards, and explicit user confirmation on install or domain-scope expansion. The Discover bottom tab auto-hides when no extensions are installed (`DiscoverTabVisibility.Auto`, configurable in Settings).
   - **Sandboxed QuickJS Runtime**: Installed IIFE bundles execute inside QuickJS (`ExtensionJsRuntime`) with manifest-enforced domain whitelists & host rate limiting (`ExtensionHttpBridge`), cookieless public image fetching, HTML sanitization (`ExtensionHtmlBridge`), Keystore-encrypted WebView login cookies (`EncryptedExtensionCookieStore`), and Room-backed remote bindings/chapter caches (`RemoteBookDb`) plus EPUB3 offline export.
3. **Material 3 Expressive Design System (`:core:designsystem`)**:
   - **Dynamic Color & Surface Hierarchy**: Rooted in [`AperireTheme`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Theme.kt) (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, `animateColorScheme`, and `buildAppColorScheme` with Pure Dark OLED surface ramp). Main screen canvases use `MaterialTheme.colorScheme.canvasContainer` (`surfaceContainer` in light mode to elevate cards; `surface` in dark/pure-dark mode), with top-bar scroll transitions driven by content top-edge alpha dissolution (`aperireTopEdgeFade` in [`AperireScaffold.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireScaffold.kt)) rather than opaque color overlays ([`Color.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Color.kt)).
   - **Design System Kit (`core/designsystem/.../ui/designsystem/kit/`)**: Flat `AperireSegmentedList` partitioning with in-place expansion—prohibit nested card-in-card containers ([`AperireSegmentedList.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSegmentedList.kt))—alongside `AperireScaffold`, `AperireModalBottomSheet`, `FloatingDock`, `ButtonGroup`, `AperireEmptyState` (`AperireEmptySectionCard`), and `LuminousRipple`.
   - **Icons (`core/designsystem/.../ui/designsystem/icons/`)**: All monochrome UI icons use generated Material Symbols Rounded (Weight 400) `ImageVector`s via [`AperireIcons`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/icons/AperireIcons.kt) backed by [`scripts/icons-manifest.json`](scripts/icons-manifest.json) and [`scripts/icons.ts`](scripts/icons.ts) (`bun run scripts/icons.ts add <symbol_name>` / `remove` / `sync` / `check`); multi-color brand logos stay in `res/drawable/`. Never re-add `material-icons-extended` or `material-icons-core`.
   - **Tactile Physics**: Driven by [`MotionTokens`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) (`BouncyInteractiveFloat`, `SmoothPlacementFloat`, `SnappyNoBounceFloat`, `ItemReorderPlacement`, `horizontalSlideTransition`).

### Architectural Anti-Patterns (Strictly Forbidden)

1. **Split-Brain State**: Progress and active reading position belong strictly to ViewModel / Room. Web Reader canvases report positions to Native and never persist independent state.
2. **Hardcoded UI Tokens**: Never hardcode raw hex colors (`Color(0xFF...)`) or arbitrary layout paddings; resolve against `MaterialTheme.colorScheme` and design tokens.
3. **Platform Leakage into Domain**: Never pass Android `Context`, `Bitmap`, or `View` into `domain/`.
4. **Reinventing Existing Utilities**: Always search (`rg`) before creating new UI components or helper functions.
5. **Timing Speculation & Downstream Masking**: Never use physical clock delays (`delay`, `sleep`, `setTimeout`, `requestAnimationFrame`) to guess layout readiness, and never mask upstream unpreparedness with artificial opacity cuts or surrogate states.
6. **Debug-only Neural TTS Isolation**: `:core:ai` (Sherpa-ONNX neural TTS runtime in the `:ai` process) is wired only via `debugImplementation` and the variant `AiRuntimeBridge`; release and nightly build against the no-op release bridge. `:core:domain` owns the shared `AiRuntimeStatus` model.
7. **Unbounded Asynchronous Locks**: Never introduce cross-boundary locks lacking timeout cancellation or epoch guards.

---

## Build, Verification & Device Workflow

All local Gradle invocations MUST run through `./scripts/gradlew-serial.sh` (cross-process lock sharing one warm daemon on 16 GB hosts). Heavy tests, static analysis, and whole-repo Android Lint are offloaded to GitHub Actions via the `safe-ship` shadow-verify workflow:

| Tier / Purpose | Command | Execution Host & Scope |
| :--- | :--- | :--- |
| **L0: Web Reader, Extension SDK & Icons** (<2s) | `bun run --cwd web-reader typecheck` / `bun test --cwd web-reader` / `bun run --cwd extensions typecheck` / `bun run scripts/icons.ts check` | **Local** — negligible memory/CPU |
| **L1: Fast Kotlin Compile Gate** (~1–3s) | `./scripts/gradlew-serial.sh compileAllDebugKotlin` *(add `compileAllDebugUnitTestKotlin` when editing tests; pure JVM `:core:domain:test` also runs locally)* | **Local (serialized)** — syntax/type gate across all modules |
| **L2: Targeted Cloud Verify** (~2m) | `safe-ship` (`shadow-push` → `ci/verify-<slug>` → `gh run watch` → `shadow-clean`) | **GitHub Actions** ([`agent-verify.yml`](.github/workflows/agent-verify.yml)) — runs multi-module `detektDiff -PdetektBase=HEAD~1`, targeted module unit tests (auto-mapped or via `--trailer "Verify-Tests: *Name*"`), and `web-reader` |
| **L3: Mainline Regression** | Push / PR to `main` | **GitHub Actions** ([`ci.yml`](.github/workflows/ci.yml)) — full `detekt`, full `testAllUnit`, single-writer `main` cache hydration, PR-only conditional R8 |
| **L4: Nightly Full Audit & Build** | Daily 02:00 UTC+8 / manual dispatch | **GitHub Actions** ([`nightly.yml`](.github/workflows/nightly.yml)) — full `lintDebug`, full `detekt`, full `testAllUnit`, signed `assembleNightly` + failure bundle |
| **Device Run & Preview** | `./scripts/gradlew-serial.sh runDebug` / `android preview render` | **Local** — delta-install APK deployment & Compose previews |

### Tiered Verification Strategy (Cloud-Offload First)

1. **Routine Kotlin & Android edits**:
   - Run **L1** locally (`./scripts/gradlew-serial.sh compileAllDebugKotlin`, plus `compileAllDebugUnitTestKotlin` if tests changed; pure JVM `:core:domain:test` can run locally in <2s). If local compilation fails **solely in unrelated files** being edited concurrently by another agent, skip local compilation and verify on a clean baseline via **L2**.
   - Offload `detektDiff` and targeted unit tests to **L2** using `safe-ship` (`shadow-push --branch ci/verify-<slug>` → `gh run watch --exit-status` → fix on failure → `shadow-clean` on green). Pass `--trailer "Verify-Tests: *TargetTest*"` when targeting specific tests (`Verify-Tests: none` for compile/detekt-only, `Verify-Tests: all` only when explicitly needed).
   - **Do NOT run heavy full-suite Gradle tasks locally** (`testAllUnit`, `:app:testDebugUnitTest`, `lintDebug`, full `detekt`, `staticCheck`, `assembleRelease`) unless the user explicitly asks for local execution.
2. **Web Reader & Extension SDK edits (`web-reader/src/**`, `extensions/sdk/**`)**:
   - Run **L0** locally (`bun run --cwd web-reader typecheck` / `bun test --cwd web-reader`, and `bun run --cwd extensions typecheck`); run `bun run --cwd web-reader build` only when generated APK assets need updating locally.
3. **Whole-repo Android Lint (`lintDebug`)**:
   - Owned exclusively by [`nightly.yml`](.github/workflows/nightly.yml); never run locally or on PRs by default.
4. **UI Preview & Device Verification**:
   - Use standalone `android preview render` (no IDE or device required) to inspect `@Preview` layouts without APK builds; use `./scripts/gradlew-serial.sh runDebug` (or `android run` for Kotlin-only changes) for delta-install deployment, `android` CLI (`screen`, `layout`, `input`, `device hub`) for UI inspection, and `adb` only for low-level operations (`logcat`, `forward`, `run-as`, `shell`). Avoid `./gradlew clean`.

---

## Skill & Documentation Routing

Before modifying code in a specialized domain, inspect the corresponding skill or reference doc:

| Domain / Task | Core Packages / Files | Mandatory Skill / Documentation |
| :--- | :--- | :--- |
| **Motion, Gestures & Physics** | `core/designsystem/.../theme/Motion.kt`, `app/.../ui/components/`, `app/.../ui/reader/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) |
| **MD3E Design, Color & Lists** | `core/designsystem/`, `app/.../ui/components/`, `app/.../ui/settings/` | [.agents/skills/compose-motion-designer/SKILL.md](.agents/skills/compose-motion-designer/SKILL.md) · [.agents/skills/styles/SKILL.md](.agents/skills/styles/SKILL.md) · [.agents/skills/adaptive/SKILL.md](.agents/skills/adaptive/SKILL.md) · [.agents/skills/edge-to-edge/SKILL.md](.agents/skills/edge-to-edge/SKILL.md) |
| **Navigation & Predictive Back** | `app/.../ui/navigation/` | [.agents/skills/navigation-3/SKILL.md](.agents/skills/navigation-3/SKILL.md) · [.agents/skills/navigation-event/SKILL.md](.agents/skills/navigation-event/SKILL.md) |
| **Internationalization (i18n)** | `{app,core/designsystem}/src/main/res/values*/strings*.xml` | [.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md) |
| **Storage, DB, Sync, Extensions & Engine** | `core/data/`, `core/domain/`, `web-reader/`, `extensions/` | [`docs/architecture/data-persistence.md`](docs/architecture/data-persistence.md) · [`docs/architecture/cloud-sync.md`](docs/architecture/cloud-sync.md) · [`docs/architecture/extensions.md`](docs/architecture/extensions.md) · [`docs/architecture/web-reader-engine.md`](docs/architecture/web-reader-engine.md) |
| **Preview, Device & Analysis** | `@Preview`, AVD / Device, APK | `android` CLI (`android-cli` skill: `preview`, `run`, `install`, `layout`, `screen`, `input`, `device hub`, `analyze`) |
| **Bug RCA & Runtime Diagnostics** | ADB / CDP / Perfetto | [.agents/skills/runtime-debugger/SKILL.md](.agents/skills/runtime-debugger/SKILL.md) · [.agents/skills/android-profiler/SKILL.md](.agents/skills/android-profiler/SKILL.md) |
| **Testing & R8 Optimization** | `*/src/test/`, `app/proguard-rules.pro` | [.agents/skills/testing-setup/SKILL.md](.agents/skills/testing-setup/SKILL.md) · [.agents/skills/r8-analyzer/SKILL.md](.agents/skills/r8-analyzer/SKILL.md) |

---

## Aperire Coding & Testing Conventions

### 1. Kotlin, Compose KDoc & Initialization

- **No Boilerplate KDoc**: Never list trivial `@param`/`@property` tags for self-explanatory names (`viewModel`, `onBack`, `settings`, `modifier`, `onClick`, `onAction`, `title`, `id`, `size`), generic pattern labels (`"Stateless presentation layer"`, `"Action sealed interface"`), or comments on obvious `Sealed Action` branches.
- **High-Signal Comments Only**: Reserve concise 1–2 sentence comments for non-obvious invariants—implicit format/unit contracts (`#RRGGBB` without alpha, wall-clock ms vs uptime ticks), physics/geometry rationale, concurrency/epoch guarantees (`https://reader.aperire.local/` interception, Chromium JavaBridge cross-thread posting), or resource cleanup safety.
- **Constants & Top-Level Initialization**: Extract magic numbers and bare paths into `companion object` or file-private constants. Never initialize file-level `val` properties via helper calls that reference `val`s declared later in the same file (JVM `<clinit>` evaluates forward references as `null`, bypassing Kotlin null-safety); declare dependencies top-down or use `get()` / `lazy`.

### 2. File Layout & Top-Down Ordering

Organize every source file from **highest abstraction at the top to lowest-level implementation at the bottom**:
1. **Layer 1 — Entry & Contracts**: File-level constants / `Defaults`, `public` / `internal` Composables, primary class or core interfaces.
2. **Layer 2 — State & Interaction**: Child Composables, gesture/event handlers, input mapping and hit-testing.
3. **Layer 3 — Core Execution / Rendering**: Palettes, caches, primary drawing or orchestration flow.
4. **Layer 4 — Low-Level Implementation**: Procedural geometry/path builders, complex algorithms, `private` math and extension helpers.

- **`// region` Threshold**: **Prohibited** in files `< 300` lines. Only use concise `// region <N>. <Name>` / `// endregion` blocks in files `> 300` lines with heavy low-level logic; never add prose headers around regions.
- **Reorder Before Splitting**: Prefer top-down reordering and `// region` folding over splitting cohesive files into fragments unless explicitly requested.

### 3. Internationalization, Testing & Worktrees

- **i18n**: 100% of user-facing strings must use `R.string.*` across `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/` ([.agents/skills/i18n-advisor/SKILL.md](.agents/skills/i18n-advisor/SKILL.md)). Shared design-system strings live in `core/designsystem/src/main/res/values*/strings.xml` (`com.dollchestra.aperire.core.designsystem.R`).
- **Test Mapping**: Unit tests mirror production packages under each module's `src/test/java/` (`core/domain/`, `core/data/`, `core/designsystem/`, `app/`) as `{ClassName}Test.kt`; headless JVM Compose UI tests live alongside them as `{FeatureOrComponent}UiTest.kt`.
- **Robolectric Tests (`*Test.kt` & `*UiTest.kt`)**:
  - **Global SDK Config**: Default Robolectric SDK is pinned in each Android module's `src/test/resources/robolectric.properties` (`app/`, `core/data/`, `core/designsystem/`) to prevent `targetSdk` drift and split SDK caches. Do **not** hardcode `sdk` in `@Config` unless a test explicitly targets a specific API-level branch; use `@Config(...)` only for per-class overrides such as `qualifiers`, `shadows`, or `manifest`.
  - **Headless Compose UI Harness (`*UiTest.kt`)**: Annotate with `@RunWith(RobolectricTestRunner::class)` and `@Config(qualifiers = "w411dp-h915dp-xxhdpi")`, and use `androidx.compose.ui.test.junit4.v2.createComposeRule()`.
  - **Scope**: Target shared `ui/designsystem/kit/` primitives and stateless Compose `*Content` panels (`ui/reader/settings/`, `ui/reader/chrome/`, `ui/components/`, `ui/settings/`, `ui/library/`). Do **not** use Robolectric UI tests for `ui/reader/engine/` (`WebView`), `ReaderHardwareEffects`, `SoraEditor` internals, or full `ReaderScreen` hosting—cover those via `bun test --cwd web-reader`, controller unit tests, Compose Previews, or device verification.
  - **Input Reliability**: Under Robolectric + Compose BOM, use `performTouchInput` for isolated single-component gesture tests, and prefer `performSemanticsAction(SemanticsActions.OnClick / SetProgress)` inside multi-`PointerInput` lists/sheets (`LazyColumn`, modal scrims) to avoid touch-routing drift.
- **Worktree Isolation**: Keep edits, `./gradlew` tasks, and Web Reader builds strictly scoped to the current worktree; never touch files in sibling worktrees or mutate shared external configs unexpectedly.
