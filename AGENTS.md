# AGENTS.md

> Project-level guidance for AI coding agents working on **Aperire**.
> Focus: Architecture invariants, tiered verification workflow, coding conventions, and skill routing.

## 1. Project & Module Invariants

Local-first, extensible Android e-book reader (`EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, `TXT` & optional user-installed third-party extensions) built with **Jetpack Compose**, **Kotlin**, and **Material 3 Expressive (MD3E)**.

- **SDK & JVM**: `Compile SDK 37` | `Target SDK 36` | `Min SDK 28` | `Java 17` target (`Gradle Daemon JDK 21+`). Versions SSOT: [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and [`app/build.gradle.kts`](app/build.gradle.kts).
- **Module Graph & Hard Boundaries**:
  - `:app` → `:core:designsystem`, `:core:data`, `:core:domain`, plus `debugImplementation(project(":core:ai"))` only.
  - `:core:data` → `:core:domain`, `:core:native` (`libaperire_core.so` via UniFFI from `core/native/rust/`).
  - `:core:designsystem` / `:core:ai` → `:core:domain`. **`:core:designsystem` must never depend on `:core:data` or `:core:native`.**
  - **`:core:domain`** is 100% pure JVM Kotlin: zero `android.*` framework types (`Context`, `Bitmap`, `View`, or AndroidX annotations) and zero `:core:data` dependencies.
  - **`:core:native` (`core/native/rust/`)**: Native Rust performance engine (`aperire-core`, `uniffi-bindgen`) for format parsing/export/injection, HTML sanitization, parallel search, Chinese script conversion, OpenType, `.aperire` streaming archives, and the `rquickjs` extension sandbox. Gradle builds host dylib + UniFFI Kotlin bindings (`build/generated/uniffi/`) and 16KB-aligned Android `.so` (`build/generated/rustJniLibs/<buildType>/`) automatically—never commit generated bindings or `.so` binaries. Android `.so` uses `debug` profile for `debug` builds and `release` for `release` (`aperireRustProfile` overrides).
  - **`:app` UI & ViewModels** must never access Room DAOs (`data/db/`), `:core:native` FFI directly, or raw SAF file streams—route persistence, native parsing/sync, and preferences through `AppDataRegistry`, repositories (`data/repository/`), and `data/preferences/` stores; reader archive/chapter/font access goes through `BookAssetProvider` and `BookSessionPool`.
  - **Neural TTS isolation**: `:core:ai` (Sherpa-ONNX in `:ai` process) is wired only in debug via variant `AiRuntimeBridge` (`app/src/{debug,release,nightly}/`); release and nightly use the no-op bridge (`AiRuntimeStatus` lives in `:core:domain`).

## 2. Core Subsystem Contracts

### Data, Storage & Persistence (`:core:data`, `:core:domain`)

- **Dual Local Source & SAF (`BookSourceOrigin`)**:
  - `LOCAL_SAF` (in-place SAF URI reference, default for `importBook` / `LocalImportRequest` / directory scans, `isReference = true`): persist read permission (`takePersistableUriPermission`), parse via read-only PFD in `BookLibraryService`, and stream through `BookStorageHelper` (`openInputStream` / `openReadChannel` → `BookReadChannel`) and `BookSessionPool`—**do not force a sandbox copy**.
  - `LOCAL_SANDBOX` (`isReference = false`, copied to `context.filesDir/books/{uuid}.{ext}`): used for external Intent imports (`ACTION_VIEW`/`ACTION_SEND`), downloaded transfers, and explicit source attachment. **`book.fileUri` (`source?.localFileUri`) may be a `content://` URI—never treat it as a `File` path or bypass `BookStorageHelper`.**
- **Book-Centric Pluggable Sources**: Bibliographic identity (`books`) is decoupled from media sources (`book_sources` 1:0..1, `BookSourceOrigin` includes local, WebDAV, S3, Google Drive, OneDrive, `ONLINE_PLUGIN`). Multi-anchor TOC entries inside one physical spine file map to **one shared `Chapter`** via `TocNode.targetChapterIndex` + `TocNode.targetAnchor` (with `collectChapterAnchors` / `resolveActiveTocNode` resolving sub-section highlight)—do not split physical spine files into duplicate chapter rows.
- **Terminal Structured Output Invariant**: Format pipelines (`core/native/rust/crates/aperire-core/src/parser/` via `BookArchive`, `EpubChapterPipeline`, `TxtParser`) must emit render-ready `<section class="mr-chapter">` HTML (merged parts, rebased asset URLs) from `:core:data`—never semi-finished HTML requiring DOM reshuffling in the client.
- **Non-Destructive Export, Lazy Parser Upgrades & Archive Ownership**: Metadata injection/export (`EpubMetadataInjector`, `Fb2MetadataInjector`, `TxtToEpubExporter`, `Epub3Builder` backed by `core/native/rust/crates/aperire-core/src/parser/export.rs`) writes temp copies under `cacheDir/export_staging`—never mutate source files in place. Extraction changes bump `ParserVersions` in lockstep across `domain/book/ParserVersions.kt` and `core/native/rust/crates/aperire-core/src/model.rs` (enforced by `RustDomainParityTest`) for **lazy per-book re-parse on open** (`ensureBookMetadataUnlocked`), never full-library disk rescans. `BookArchive` (`RustBookArchive` wrapper) and `RustNativeTxtHandle` (`TxtBookHandle` `pread` handle) are owned/refcounted by `BookSessionPool`—do not open archives ad hoc in screens/services.
- **Cloud Sync & Streaming Archives**: Cloud sync conflict resolution (`SnapshotMergeEngine`, `SyncCoordinator`), S3 SigV4 / WebDAV XML (`S3Signer`, `S3Client`, `WebDavClient`), Room transactions, Keystore secrets, and OkHttp transport run natively in `:core:data`; streaming `.aperire` backup archive codecs (`AperireArchiveIO` → `backup_archive.rs`) run in Rust to avoid JVM heap spikes.
- **Persistence Non-Destruction**: Never delete/alter released Room tables/columns in place or use `fallbackToDestructiveMigration()`. Bump `AppDatabase` version with an `AutoMigration` (`core/data/schemas/<v>.json`) or a `Migration` in `DatabaseMigrations.ALL` (`DatabaseMigrations.kt`), and extend `AppDatabaseMigrationTest`. DataStore keys, `.aperire` backups, and cloud sync schemas likewise require non-destructive migrations.

### Unified Web Reader (`web-reader/`, `app/.../ui/reader/`)

- **Persistent App Shell & Virtual Origin**: `ReaderWebCanvas` + `WebEngineController` keep one resident App Shell (`https://reader.aperire.local/__aperire/shell.html` built by `ReaderEngineWarmup`) and switch books/chapters via `ConfigureBook` + `Navigate` without document reloads. `BookAssetProvider` intercepts chapter, image, and `__aperire/fonts/` requests on `https://reader.aperire.local/`. Outer chrome lives in native Compose (`ui/reader/chrome/`, `ui/reader/settings/`).
- **Position SSOT & Epoch Guards**: Reading progress and active position belong strictly to Native ViewModel + Room—Web Reader reports positions and never persists independent state. Cross-boundary seeking, progress, and settings updates use monotonic generation epochs with coroutine timeout watchdogs; WebView render crashes recover via `webViewRecreateEpoch`.
- **Native Snapshot Page Turns**: Paged `Cover` / `Fade` / `Curl` (`PageTurnAnimation.usesNativeSnapshot` / TS `isNativePageTurnAnimation`) render via `NativePageTurnController` + `NativePageTurnOverlay`; `Slide`/`None` render in the web stage (which yields when `usesNativePageTurnAnimation()`). Cross-chapter mode `ChapterTurnMode` (`DampedPull` / `Seamless`) governs boundary pull vs seamless turns. Do not use clock delays (`delay`/`sleep`/`setTimeout`/`requestAnimationFrame`) to guess layout readiness.

### Extensions (`extensions/sdk/`, `data/extension/`, `ui/discover/`)

- **Zero Built-in Sources**: Ships zero bundled parsers and zero hardcoded repository URLs. `ExtensionRepositoryManager` manages user-added public HTTPS repositories and SHA-256-verified IIFE bundles, enforcing SSRF checks, domain whitelists, cross-repo ID guards, and explicit user confirmation on install or domain-scope expansion. Discover tab auto-hides when no extensions are installed (`DiscoverTabVisibility.Auto`).
- **Sandboxed QuickJS Runtime**: Bundles run in the native Rust `rquickjs` sandbox (`core/native/rust/crates/aperire-core/src/extension/` via `ExtensionJsRuntime`, `ExtensionHttpBridge`, `EncryptedExtensionCookieStore`; repo/download logic in `data/extension/repo/`; EPUB3 export `Epub3Builder` in `data/extension/builder/`). Remote bindings and online chapter caches live in `remote_book_bindings` / `remote_chapter_cache` via `AppDatabase.remoteBookDao()` (`RemoteBookDb.kt`).

### Design System (`:core:designsystem`)

- **Color, Surfaces & Motion**: Rooted in `AperireTheme` (`Theme.kt`, Pure Dark OLED ramp via `buildAppColorScheme`/`rememberAppColorScheme`). Main screen canvases use `MaterialTheme.colorScheme.canvasContainer` and top-bar scroll fades use `aperireTopEdgeFade`—never opaque background overlays or raw `Color(0xFF...)` hex literals. Animations use `MotionTokens` springs and specs (`Motion.kt`), not ad-hoc stiff tweens or raw hex colors/paddings.
- **Kit Lists, Modals & Drill-Down**: Use flat `AperireListGroup` partitioning—prohibit nested card-in-card containers. List primitives are split into a strict acyclic stack of 4 `AperireList*` files in `core/designsystem/.../kit/`: [`AperireListTokens.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListTokens.kt) (shapes/colors/press state), [`AperireListItems.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListItems.kt) (`AperireListItem`, `AperireNavigationItem`, `AperireSwitchItem`, `AperireDropdownItem`, `AperireRadioItem`, `AperireCheckboxItem`, `AperireTriStateCheckboxItem`, `AperireCheckboxMark`, `AperireSectionHeader`, `AperireExpandableItem`, `AperireExpandableBlock`, `AperireCollapsibleSectionHeader`, `AperireExpandChevron`), [`AperireListSlider.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListSlider.kt) (`AperireSliderItem`), and [`AperireListGroup.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListGroup.kt) (`AperireListGroup`, `listGroup`, `listSections`, `resolveAccordionListPositions`). Inside `LazyColumn`, use `listSections { section(...) { block(...) / expandableBlock(...) / listGroup(...) } }` for contract-enforced spacing and shared corner shapes; use `conditionalItem`/`conditionalItems` for in-group conditional rows (no split) and `accordionItem` inside `listGroup` for split-on-expand islands.
  - Bottom sheets must use `AperireModalBottomSheet` (never raw `material3.ModalBottomSheet`), dialogs `AperireDialog` / `AperireConfirmDialog`. Multi-level sheet drill-down uses **`AperireSheetDrillDownHost(backStack, onPop)`** (predictive-back integrated, LIFO nested stacks)—never stack modal sheets to simulate navigation depth.
- **Icons**: All monochrome UI icons use generated Material Symbols Rounded (Weight 400) vectors via `AperireIcons` backed by [`scripts/icons-manifest.json`](scripts/icons-manifest.json) and [`scripts/icons.ts`](scripts/icons.ts) (`bun run scripts/icons.ts add <symbol_name>` / `remove` / `sync` / `check`). Multi-color brand logos stay in `res/drawable/`. Never re-add `material-icons-extended` or `material-icons-core`.

## 3. Build, Verification & Device Workflow

**All local Gradle invocations MUST run through `./scripts/gradlew-serial.sh`** (cross-process lock sharing one warm daemon). Full test suites, static analysis, and whole-repo Android Lint are offloaded to GitHub Actions:

- **Local L0 — Rust Core / Web Reader / Extension SDK / Icons** (negligible cost):
  - Rust Core: `cargo test --manifest-path core/native/rust/Cargo.toml --workspace`.
  - Web Reader: `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader`.
  - Extensions: `bun run --cwd extensions typecheck` and `bun test --cwd extensions`.
  - Icons: `bun run scripts/icons.ts check`.
  - APK JS bundle (`app/build/generated/webReaderAssets/reader/reader-bridge.js`) and Rust `.so`/UniFFI bindings (`core/native/build/generated/{rustJniLibs,uniffi}/`) are produced automatically by Gradle—never copy or commit generated artifacts into source directories.
- **Local L1 — Kotlin Compile & Targeted JVM Tests**:
  - Run `./scripts/gradlew-serial.sh compileAllDebugKotlin` (append `compileAllDebugUnitTestKotlin` when tests change). If local compile fails solely in files concurrently edited by another agent, verify on a clean baseline via L2 instead.
  - Pure JVM `:core:domain:test` and single-class `--tests "*TargetTest*"` runs are allowed locally.
- **Forbidden Locally Unless User Explicitly Asks**: `testAllUnit`, full `:app:testDebugUnitTest`, `lintDebug`, full `detekt`, `staticCheck` / `staticCheckDiff` (note `staticCheck` is `:app`-only anyway), `assembleRelease`, and `./gradlew clean`.
- **Cloud L2 — Targeted Shadow Verification** ([`agent-verify.yml`](.github/workflows/agent-verify.yml)):
  - Push an isolated commit containing **only the current task's changes** (via temporary Git index/tree or a dedicated worktree—never sweep other agents' uncommitted files into `main` or switch `HEAD`) to `ci/verify-<slug>`. Watch in the background with `gh run watch --exit-status`, fix and re-push to the same branch on failure, and delete the temporary remote branch when green.
  - `agent-verify.yml` runs `android-targeted` (`compileAllDebugKotlin` + `compileAllDebugUnitTestKotlin` + `detektDiff -PdetektBase=HEAD~1` + auto-mapped tests, plus `icons.ts check` on icon changes), and `web-reader` / `extensions` jobs when their paths change. Note local `detektDiff` without `-PdetektBase` scans working-tree dirty files only.
  - Commit trailers override auto-mapping: `Verify-Tests: *Pattern*` (supports globs and `.method` suffix; `none` for compile/detekt-only; `all` only when explicitly requested) and `Verify-Lint: true` (only when explicitly requested or touching lint-critical manifest/resources; `lintDebug` is otherwise owned by `nightly.yml` and `main` CI).
- **Device & Previews**: Use `android preview render` for fast `@Preview` inspection; `./scripts/gradlew-serial.sh runDebug` for delta-install and launch (package `com.dollchestra.aperire.debug`; Nightly is `.nightly`); `android` CLI (`screen`, `layout`, `input`, `device hub`, `analyze`) for screenshots, UI hierarchy, and interaction. Kernel-level `sched` ftrace/Perfetto tracing is strictly forbidden on development devices—use `.agents/skills/runtime-debugger/configs/safe_jank_config.pftxt`. Compilation, Detekt, and Robolectric tests verify logic/semantics only—never claim UI layout, motion, or interaction is verified from them; when no device/emulator is available for a UI change, explicitly state `Device verification: not run` instead of reporting it as tested.

## 4. Skill & Documentation Routing

Read the matching skill or reference doc **when working in that specific domain** (do not bulk-read unrelated docs):

| Task Domain | Reference (Skill or Architecture Doc) |
| :--- | :--- |
| Motion tokens, gestures & physics | [`Motion.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) · [`compose-motion-designer/SKILL.md`](.agents/skills/compose-motion-designer/SKILL.md) |
| MD3E theming, colors, list groups & sheets | [`design-system.md`](docs/architecture/design-system.md) · [`AperireListGroup.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListGroup.kt) · [`AperireSheetDrillDownHost.kt`](core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSheetDrillDownHost.kt) |
| Adaptive layout / edge-to-edge insets (only when modifying those) | [`adaptive/SKILL.md`](.agents/skills/adaptive/SKILL.md) · [`edge-to-edge/SKILL.md`](.agents/skills/edge-to-edge/SKILL.md) |
| Navigation 3 routes & predictive back | [`navigation-3/SKILL.md`](.agents/skills/navigation-3/SKILL.md) · [`navigation-event/SKILL.md`](.agents/skills/navigation-event/SKILL.md) |
| i18n string resources & UX copy | [`i18n-advisor/SKILL.md`](.agents/skills/i18n-advisor/SKILL.md) |
| Room DB, migrations, SAF & cloud sync | [`data-persistence.md`](docs/architecture/data-persistence.md) · [`cloud-sync.md`](docs/architecture/cloud-sync.md) |
| Book parsers, formats & TXT pipeline | [`book-ingestion-and-parsers.md`](docs/architecture/book-ingestion-and-parsers.md) · [`txt-pipeline.md`](docs/architecture/txt-pipeline.md) |
| Web Reader bridge, stage & layouts | [`web-reader-engine.md`](docs/architecture/web-reader-engine.md) |
| Extension SDK & repository security | [`extensions.md`](docs/architecture/extensions.md) · [`docs/guides/extension-development.md`](docs/guides/extension-development.md) |
| Runtime logs, CDP DOM & Perfetto jank | [`runtime-debugger/SKILL.md`](.agents/skills/runtime-debugger/SKILL.md) |
| R8 / ProGuard keep rules | [`r8-analyzer/SKILL.md`](.agents/skills/r8-analyzer/SKILL.md) |
| PR preparation, submission, UI evidence, or responding to PR review | [`.github/CONTRIBUTING.md`](.github/CONTRIBUTING.md) — **read before any PR work** |

## 5. Coding & Testing Conventions

### Kotlin, KDoc & Initialization

- **No Boilerplate KDoc**: Never list trivial `@param`/`@property` tags for self-explanatory names (`viewModel`, `onBack`, `settings`, `modifier`, `onClick`, `title`, `id`), generic pattern labels, or comments on obvious `Sealed Action` branches. No narrative comments about visual appearance, task history, or bug backstory.
- **High-Signal Comments Only**: Concise 1–2 sentence comments only for non-obvious invariants—format/unit contracts (`#RRGGBB` without alpha, wall-clock vs uptime), physics rationale, concurrency/epoch guarantees, or resource ownership cleanup.
- **Constants & `<clinit>` Safety**: Extract magic numbers and bare paths into `private const val` (`UPPER_SNAKE_CASE`). Never initialize file-level `val` properties via helpers referencing `val`s declared later in the same file (JVM `<clinit>` resolves forward refs as `null`); order top-down or use `get()` / `lazy`.

### Compose & Detekt Contracts (`config/detekt/detekt.yml` + compose-rules)

Follow upfront so L2 `detektDiff` passes without suppressions or baseline additions:

- **Parameters & Modifier**: `modifier: Modifier = Modifier` required on UI-emitting composables, applied to the root node, never reused across siblings. Event lambdas (`onClick`, `onAction`, `content`) go last (`content` trailing). Do not pass `MutableState` or mutable collections as parameters.
- **Naming, Slots & Previews**: `@Composable` returning `Unit` uses `PascalCase`; returning a value uses `camelCase`. Content emitters return `Unit`, emit into one container (`MultipleEmitters`), and invoke a `content` slot at most once (`ContentSlotReused`). **`@Preview` composables must be `private`** (`PreviewPublic`); prefer `@PreviewAperireFormFactors`. Never use Material 2 composables (`Material2`).
- **ViewModels & State**: Create `ViewModel`s (`viewModel()` or `provideFactory`) only at screen/navigation roots and never pass them down into child composables (`ViewModelForwarding`/`ViewModelInjection`)—children take plain state + callbacks. Collect flows via `collectAsStateWithLifecycle()`. Prefer primitive state delegates (`mutableFloatStateOf`/`mutableIntStateOf`), `remember` derived values, and non-composable or appropriately visible default-parameter helpers (`DefaultsVisibility`). Line length **≤ 140**; function/constructor parameters **≤ 15** (`LongParameterList`).
- **Compiler Stability**: `app` and `core:designsystem` share [`config/compose/compose_compiler_config.conf`](config/compose/compose_compiler_config.conf) with an explicit class allowlist. Keep UI state parameters stable (or list truly immutable cross-module classes there) rather than assuming `UnstableCollections` (disabled in Detekt) will catch unstable types.

### File Layout & Top-Down Ordering

Organize source files from highest abstraction to lowest: (1) constants/defaults & public entry functions/classes → (2) child composables & event handlers → (3) core orchestration/drawing → (4) private math/geometry/extension helpers.

- **`// region` Threshold**: Prohibited in files `< 300` lines. In files `> 300` lines with heavy low-level logic, use concise `// region <N>. <Name>` / `// endregion` blocks without prose headers.
- **Reorder Before Splitting**: Prefer top-down reordering and `// region` folding over splitting cohesive files unless requested.

### Internationalization, Testing & Worktrees

- **i18n**: All user-facing strings use `R.string.*` across `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/`, preserving exact filename and key order parity. `:app` strings are split into `strings.xml` and `strings_{bookshelf,discover,history,reader,settings}.xml`—edit the matching domain file in all 4 locales (`i18n-advisor` skill has copy rules). Design-system strings live in `core/designsystem/src/main/res/values*/strings.xml` (`com.dollchestra.aperire.core.designsystem.R`). Adding settings rows requires updating `SettingsSearchIndex.kt` (`SettingsSearchIndexTest` covers it).
- **Test Mapping & Robolectric Harness**: Tests mirror production packages in `src/test/java/` as `{ClassName}Test.kt` and Compose UI tests as `{Feature}UiTest.kt`.
  - Default Robolectric `sdk` is pinned in each Android module's `src/test/resources/robolectric.properties`—do not hardcode `sdk` in `@Config` unless targeting a specific API branch.
  - Compose UI tests use `@RunWith(RobolectricTestRunner::class)` + `@Config(qualifiers = "w411dp-h915dp-xxhdpi")` + `androidx.compose.ui.test.junit4.v2.createComposeRule()` (not the non-`.v2` package), wrapping stateless `*Content` composables in `AperireTheme`.
  - Target `ui/designsystem/kit/` and stateless `*Content` panels. Do **not** use Robolectric UI tests for `ui/reader/engine/` (`WebView`), `ReaderHardwareEffects`, `SoraEditor` internals, or full `ReaderScreen`—cover those via `bun test`, controller unit tests, or device runs.
  - Prefer `performSemanticsAction(SemanticsActions.OnClick / SetProgress)` inside `LazyColumn`/modal sheets, and `performTouchInput` for isolated single-component gestures. Test non-trivial contracts and branches only—no enum-count/default-value/constant mirror assertions.

### Worktree Isolation

Keep edits, Gradle builds, and Web Reader bundles strictly scoped to the current worktree; never touch files in sibling worktrees or mutate shared external configs unexpectedly.
