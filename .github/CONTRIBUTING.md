# Contributing to Aperire

Thank you for your interest in contributing to **Aperire**! This document provides guidelines for setting up your environment, following architectural standards, using project tools, and submitting contributions.

---

## 1. Prerequisites & Environment Setup

Ensure the following tools are installed on your workstation:

| Tool | Version / Requirement | Purpose |
| :--- | :--- | :--- |
| **JDK** | JDK 21+ (Gradle Daemon; targets Java 17 bytecode) | Kotlin / Android compilation |
| **Android SDK** | `compileSdk 37`, `targetSdk 36`, `minSdk 28` | Android framework runtime |
| **Bun** | `>= 1.0` | TypeScript compilation & testing for `web-reader` and `extensions` |
| **Rust + cargo-ndk** | Stable Rust (`rust-version 1.85+`), `cargo-ndk`, Android NDK | Native engine in `core/native/rust` (host dylib for UniFFI/JVM tests and `libaperire_core.so` built automatically by Gradle) |
| **Android Studio** *(optional)* | Narwhal / Otter or newer (or `android` CLI / command line without IDE) | Optional IDE |

Configure your local Android SDK location in `local.properties`:

```properties
sdk.dir=/path/to/your/Android/sdk
```

> **Rust toolchain**: Install via [rustup](https://rustup.rs/) and run `cargo install cargo-ndk` and `rustup target add aarch64-linux-android`. `:core:native` Gradle tasks automatically build the host library into `target/debug/` to generate UniFFI Kotlin bindings (`core/native/build/generated/uniffi/`) and cross-compile 16KB-aligned `.so` libraries into `core/native/build/generated/rustJniLibs/<variant>/`.

> **No private credentials required**: Building debug APKs and running all Kotlin and `web-reader` unit tests work out of the box without configuring any signing keystore, Google OAuth credentials, or OneDrive client IDs.

---

## 2. Git Branching Workflow

### Branch Naming Conventions

- `feature/<name>` — New capabilities or UX enhancements.
- `bugfix/<name>` — Defect resolutions and stability fixes.
- `refactor/<name>` — Code cleanup and architectural alignment without functional change.
- `docs/<name>` — Documentation updates and additions.

---

## 3. Developer Commands

For local Gradle invocations, use `./scripts/gradlew-serial.sh` (cross-process lock so parallel local agents share one warm Gradle/Kotlin daemon). TypeScript tasks use `bun` directly:

| Task | Command | Description |
| :--- | :--- | :--- |
| **Fast Kotlin Check (L1)** | `./scripts/gradlew-serial.sh compileAllDebugKotlin` | Incremental Kotlin compilation across all modules (~1–3s; append `compileAllDebugUnitTestKotlin` when editing tests) |
| **Detekt (All / Diff)** | `./scripts/gradlew-serial.sh detekt` / `./scripts/gradlew-serial.sh detektDiff` | Multi-module static analysis (`:app` and `:core:*`), or git-changed Kotlin files |
| **Android Lint** | `./scripts/gradlew-serial.sh :app:lintDebug` | Runs `:app` Android Lint (`lintDebug` is owned by CI `nightly.yml`; avoid running full lint locally by default) |
| **App Static Check** | `./scripts/gradlew-serial.sh :app:staticCheck --continue` | `:app`-only task: `:app` compile, icon check, `:app` detekt & lint (does **not** run `:core:*` detekt; use `detekt` for all modules) |
| **Web Reader Typecheck** | `bun run --cwd web-reader typecheck` | Typechecks Web Reader TypeScript code (~0.3s) |
| **Bundle Web Reader JS** | `./scripts/gradlew-serial.sh buildWebReader` | Automatically invoked by APK `merge*Assets` tasks into `app/build/generated/webReaderAssets/reader/reader-bridge.js` |
| **Web Reader Unit Tests** | `bun test --cwd web-reader` | Runs TypeScript test suite with `bun test` (~50ms) |
| **Extension SDK Typecheck & Tests** | `bun run --cwd extensions typecheck` / `bun test --cwd extensions` | Typechecks and runs unit tests for the neutral extension SDK |
| **Rust Core Tests (L0)** | `cargo test --manifest-path core/native/rust/Cargo.toml --workspace` | Runs Rust parser, search, backup archive, and extension runtime unit & Golden-corpus tests |
| **All Kotlin Tests** | `./scripts/gradlew-serial.sh testAllUnit` | Runs all JVM (`:core:domain`) and Android/Robolectric unit tests across all modules (offload to CI for full suites) |
| **Targeted Kotlin Test** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` | Runs specific test class (e.g., `:core:data:testDebugUnitTest --tests "*TxtParserTest*"` or `:core:domain:test --tests "*SeekMathTest*"`; pure JVM `:core:domain:test` runs locally in <2s) |
| **Build Debug APK** | `./scripts/gradlew-serial.sh assembleDebug` | Automatically bundles Web Reader assets and packages Debug APK |
| **Install & Relaunch** | `./scripts/gradlew-serial.sh runDebug` | Builds assets, delta-installs debug APK to connected device, and launches `MainActivity` (package ID `com.dollchestra.aperire.debug`) |

---

## 4. Architecture Invariants & Standards

Every contribution must respect the core invariants defined in [`AGENTS.md`](../AGENTS.md) and [`docs/architecture/overview.md`](../docs/architecture/overview.md):

1. **Unidirectional Dependency Flow (Compile-Time Enforced)**:
   - `:app` -> `:core:designsystem`, `:core:data`, `:core:domain` (plus `debugImplementation(project(":core:ai"))` for debug-only neural TTS via variant `AiRuntimeBridge` in `app/src/{debug,release,nightly}`); `:core:designsystem` -> `:core:domain`; `:core:data` -> `:core:domain` & `:core:native` (UniFFI bindings for `libaperire_core.so`); `:core:designsystem` -> `:core:domain` (never `:core:data` or `:core:native`); `:core:ai` -> `:core:domain` (and data TTS interfaces).
   - `:core:domain` is **100% pure JVM Kotlin** with zero Android Framework imports (`Context`, `Bitmap`, `View`).
   - Rust handles CPU/memory-hot parsing, HTML sanitization, search, export, `.aperire` codecs, and the `rquickjs` sandbox; Room, SAF permissions, OkHttp transport, Keystore, and cloud LWW merge stay in `:core:data` Kotlin.
   - UI and ViewModels must **never** touch Room DAOs or execute raw file I/O directly; route all operations through repositories.
2. **Dual Local Source (SAF Reference vs Sandbox Copy)**:
   - Local SAF files default to **`LOCAL_SAF` in-place reference** (`isReference = true`): acquire persistable URI read permission (`takePersistableUriPermission`) and parse/stream via `BookStorageHelper` (PFD / `BookReadChannel`) without copying.
   - **`LOCAL_SANDBOX` copy** into `context.filesDir/books/{uuid}.{ext}` (`isReference = false`) is used for external `ACTION_VIEW`/`ACTION_SEND` imports, downloaded transfers, or explicit copy-to-sandbox operations.
3. **Terminal Structured HTML Invariant**:
   - Rust ingestion pipelines (`parser/pipeline.rs`, `parser/txt.rs`), surfaced through Kotlin facades (`BookArchive`, `TxtParser`, `EpubChapterPipeline`), must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML directly. No intermediate AST reconstruction on the client stage.
4. **State Single Source of Truth**:
   - Reading progress and position belong strictly to ViewModel / Room. The Web Reader canvas reports positions to native code and never maintains independent persistent state.
5. **No Split-Brain or Unbounded Handshakes**:
   - Cross-boundary communication must use monotonic generation epochs and watchdogs with coroutine timeouts.

---

## 5. Coding Conventions & Quality

### Kotlin & Compose Standards

- **Top-Down File Organization**: Place highest abstractions, public Composables, and interfaces at the top; implementation details, math helpers, and private extensions at the bottom.
- **KDoc Discipline**:
  - High-signal comments only (explaining non-obvious constraints, physics rationale, or concurrency contracts).
  - Do not write boilerplate `@param` tags or restate obvious method signatures.
- **Design Tokens**: Never hardcode colors (`Color(0xFF...)`) or arbitrary paddings; always resolve via `MaterialTheme.colorScheme` and design tokens.
- **Internationalization (i18n)**: All user-facing strings must use string resources (`R.string.*`) synchronized across `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/`. Follow [`.agents/skills/i18n-advisor/SKILL.md`](../.agents/skills/i18n-advisor/SKILL.md) for UX copy and token conventions.

### Commit Message Guidelines

Aperire follows the [Conventional Commits](https://www.conventionalcommits.org/) specification:

```text
<type>(<scope>): <short imperative summary>

[optional body explaining WHY, not WHAT]
```

**Common types**:
- `feat`: A new feature or user-facing capability.
- `fix`: A bug fix.
- `perf`: Performance improvement (e.g. jank reduction, memory optimization).
- `refactor`: Code change that neither fixes a bug nor adds a feature.
- `docs`: Documentation updates.
- `test`: Adding or correcting tests.
- `chore`: Build system, dependencies, or configuration changes.

**Examples**:
- `feat(ui/history): redesign history screen into botanical zine layout`
- `fix(data/parser): resolve regex chapter split on double whitespace titles`
- `refactor(ui/reader): streamline typography controls and panel layout`

---

## 6. Pull Request Process

1. **Create a Topic Branch**: Branch off `main` with an appropriate prefix (`feature/`, `bugfix/`).
2. **Implement & Validate**:
   - Run `./scripts/gradlew-serial.sh compileAllDebugKotlin` (plus `compileAllDebugUnitTestKotlin` when tests changed) to verify static compilation across all modules.
   - Run `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader` if modifying `web-reader/`.
   - Run `bun run --cwd extensions typecheck` and `bun test --cwd extensions` if modifying `extensions/`.
   - Run `:core:domain:test` locally and targeted JVM tests via `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"`; full multi-module test suites and `lintDebug` run automatically in PR/main CI (`ci.yml`)—no need to run them locally.
3. **Ensure Clean History**: Rebase against the latest `main`. Squash noisy checkpoint commits into logical, well-described commits.
4. **Submit PR**: Provide a clear summary of changes, rationale, and manual test steps completed.

---

## 7. Release & Packaging Commands

For maintainers producing local release artifacts:

```bash
# Build signed Release APK (automatically runs buildWebReader; requires keystore.properties or SIGNING_* env vars,
# otherwise the release APK is produced unsigned)
./scripts/gradlew-serial.sh assembleRelease
# Output: app/build/outputs/apk/release/app-{arm64-v8a,armeabi-v7a,x86_64,universal}-release.apk
# (ABI splits are enabled for release; unsigned builds append -unsigned before .apk)
```

Official releases are automated via [`.github/workflows/release.yml`](workflows/release.yml): updating `app/build.gradle.kts` `versionName` and `CHANGELOG.md` in a `chore(release): vX.Y.Z` commit pushed to `main` triggers (after main CI succeeds) Android Lint, signed APK build with GitHub Repository Secrets, tag creation, and publication with `SHA256SUMS.txt` and build provenance attestation.
