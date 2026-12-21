# Contributing to Aperire

Thank you for your interest in contributing to **Aperire**! This document provides guidelines for setting up your environment, following architectural standards, using project tools, and submitting contributions.

---

## 1. Prerequisites & Environment Setup

Ensure the following tools are installed on your workstation:

| Tool | Version / Requirement | Purpose |
| :--- | :--- | :--- |
| **JDK** | JDK 21+ (Gradle Daemon; targets Java 17 bytecode) | Kotlin / Android compilation |
| **Android SDK** | `compileSdk 37`, `targetSdk 36`, `minSdk 31` | Android framework runtime |
| **Bun** | `>= 1.0` | TypeScript compilation & testing for `web-reader` and `extensions` |
| **Android Studio** | Narwhal / Otter or newer recommended | Recommended IDE |

Configure your local Android SDK location in `local.properties`:

```properties
sdk.dir=/path/to/your/Android/sdk
```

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

All build, test, and static analysis tasks run directly via `./gradlew` and `bun`:

| Task | Command | Description |
| :--- | :--- | :--- |
| **Fast Kotlin Check** | `./gradlew compileAllDebugKotlin` | Incremental Kotlin compilation across all modules (~1–3s) |
| **Detekt (All / Diff)** | `./gradlew detekt` / `./gradlew detektDiff` | Multi-module or git-changed Kotlin static analysis |
| **Android Lint** | `./gradlew lintDebug` | Full Android Lint with stdout text report |
| **Full Static Check** | `./gradlew staticCheck --continue` | Runs Kotlin compilation, icon check, Detekt, and Android Lint |
| **Web Reader Typecheck** | `bun run --cwd web-reader typecheck` | Typechecks Web Reader TypeScript code (~0.3s) |
| **Bundle Web Reader JS** | `./gradlew buildWebReader` | Automatically invoked by APK builds into `app/build/generated/webReaderAssets/reader/reader-bridge.js` |
| **Web Reader Unit Tests** | `bun test --cwd web-reader` | Runs TypeScript test suite with `bun test` (~50ms) |
| **Extension SDK Typecheck** | `bun run --cwd extensions typecheck` | Typechecks the neutral extension SDK contract (~0.3s) |
| **All Kotlin Tests** | `./gradlew testAllUnit` | Runs all JVM (`:core:domain`) and Android/Robolectric unit tests across all modules |
| **Targeted Kotlin Test** | `./gradlew :<module>:<testTask> --tests "*<Name>*"` | Runs specific test class (e.g., `:core:data:testDebugUnitTest --tests "*TxtParserTest*"` or `:core:domain:test --tests "*SeekMathTest*"`) |
| **Build Debug APK** | `./gradlew assembleDebug` | Automatically bundles Web Reader assets and packages Debug APK |
| **Install & Relaunch** | `./gradlew runDebug` | Builds assets, installs debug APK to connected device, and launches `MainActivity` |

---

## 4. Architecture Invariants & Standards

Every contribution must respect the core invariants defined in [`AGENTS.md`](../AGENTS.md) and [`docs/architecture/overview.md`](../docs/architecture/overview.md):

1. **Unidirectional Dependency Flow (Compile-Time Enforced)**:
   - `:app` -> `:core:designsystem`, `:core:data`, `:core:domain`; `:core:designsystem` -> `:core:domain`; `:core:data` -> `:core:domain`.
   - `:core:domain` is **100% pure JVM Kotlin** with zero Android Framework imports (`Context`, `Bitmap`, `View`).
   - UI and ViewModels must **never** touch Room DAOs or execute raw file I/O directly; route all operations through repositories.
2. **SAF Sandboxing Invariant**:
   - External SAF streams must be copied to app-private storage (`context.filesDir/books/{uuid}.*`) during import before parsing.
3. **Terminal Structured HTML Invariant**:
   - Ingestion parsers (`TxtParser`, `EpubChapterPipeline`) must deliver pre-structured, render-ready `<section class="mr-chapter">` HTML directly. No intermediate AST reconstruction on the client stage.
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
   - Run `./gradlew compileAllDebugKotlin` to verify static compilation across all modules.
   - Run `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader` if modifying `web-reader/`.
   - Run `bun run --cwd extensions typecheck` if modifying `extensions/`.
   - Run relevant unit tests (`./gradlew :<module>:<testTask> --tests "*<Name>*"` or `./gradlew testAllUnit`).
3. **Ensure Clean History**: Rebase against the latest `main`. Squash noisy checkpoint commits into logical, well-described commits.
4. **Submit PR**: Provide a clear summary of changes, rationale, and manual test steps completed.

---

## 7. Release & Packaging Commands

For maintainers producing local release artifacts:

```bash
# Build signed Release APK (automatically runs buildWebReader; requires keystore.properties or SIGNING_* env vars)
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```

Official releases are automated via [`.github/workflows/release.yml`](workflows/release.yml): updating `app/build.gradle.kts` `versionName` and `CHANGELOG.md` in a `chore(release): vX.Y.Z` commit pushed to `main` triggers (after main CI succeeds) Android Lint, signed APK build with GitHub Repository Secrets, tag creation, and publication with `SHA256SUMS.txt` and build provenance attestation.
