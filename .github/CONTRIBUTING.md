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

### Starting Clean

Create a topic branch from the latest `origin/main` (`git fetch origin && git checkout -b bugfix/<name> origin/main`).

- PRs from a branch named `main` (e.g. on a fork) are also accepted—diffs and squash merges are computed against `main` cleanly regardless of the source branch name.
- **Do not stack unrelated work onto a branch that already has an open PR.** Each open PR should focus on a single concern; new tasks go in a separate branch.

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

This document is the single source of truth for PR scope, evidence, and review expectations.

### 6.1 Scope & Direction

- **One concern per PR**: Keep fixes and visual changes focused. Do not bundle UI styling changes with unrelated navigation rewrites, state-management rewrites, file renaming sweeps, or repo-wide formatting. Standalone bug fixes should be submitted as their own small PRs—if a bundled visual change has to be reverted later, everything mixed into it gets reverted too.
- **Directional UI / interaction changes require prior alignment**: Changes that replace the project's established visual language or interaction model must be discussed in an issue or discussion first and agreed on by a maintainer **before** implementation. This covers:
  - Global theme tokens (`Type.kt` font families / type scale, `Color.kt`, `Motion.kt` spring curves, shapes);
  - Kit container & layout contracts (`AperireList*` items and groups, `AperirePopoverMenu` positioning/sizing/animation, `AperireSwitch`, `AperireDock`, `AperireScaffold`, `AperireModalBottomSheet`);
  - Main navigation shell structure, and reader text-selection or page-turn architecture (`PageTurnMath`, `usesNativeSnapshot`).
- **No unmotivated replacements**: "Matches Material Guidelines" or "another app does it this way" is not by itself a reason to replace existing Kit components or override project defaults. Refactors that preserve behavior should use the `refactor` type and keep visual contracts intact. PRs that replace working custom components with stock/other-app styles without a user-facing benefit or maintainer agreement may be closed without line-by-line code review.
- **Local validation before submission**:
  - Run `./scripts/gradlew-serial.sh compileAllDebugKotlin` (plus `compileAllDebugUnitTestKotlin` when tests change).
  - Run `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader` if modifying `web-reader/`; `bun run --cwd extensions typecheck` and `bun test --cwd extensions` if modifying `extensions/`.
  - Run targeted JVM tests via `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` and pure JVM `:core:domain:test` where relevant. Full multi-module suites and `lintDebug` run in `ci.yml`.

### 6.2 PR Description, Commits & Verification

- **Fill the PR template**: Keep all six headings from `.github/PULL_REQUEST_TEMPLATE.md`. Fill `Summary` and `Verification` with real content (do not leave them containing only HTML template comments). Do not delete checklist items.
- **Honest, specific titles and summaries**:
  - PR titles must follow Conventional Commits (`feat(scope): ...`, `fix(scope): ...`, `refactor(scope): ...`) and accurately describe the net change. PRs are squash-merged using the PR title as the commit subject, so vague titles like `small update`, `misc`, or `fix` on a large redesign pollute `main`.
  - `Summary` must list **all user-perceivable behavior changes and removals** (e.g., removed custom toolbars or settings options, changed navigation flow), not just abstract goals like "improve menu experience".
- **Real `Verification` entries**: Fill in the exact local commands you ran, the physical device or emulator model + Android API level, and the concrete manual steps you executed. **Compilation, Detekt, and Robolectric tests do not prove visual or motion correctness.** If you could not run the app on a device or emulator, state `Device verification: not run` explicitly in `Verification`—never report untested behavior as tested.
- **i18n parity**: When editing `app/src/main/res/values/strings*.xml`, apply the matching key changes to `values-zh-rCN`, `values-zh-rTW`, and `values-ja` in the same file (and vice versa for design-system strings in `core/designsystem/src/main/res/values*/strings.xml`). CI enforces file-level locale parity on `app` string files.
- **Feature issue links**: PRs with a `feat` title must reference an existing issue number or URL in `Related Issues` (verified by CI).
- **Do not carry ghost commits from previously squash-merged PRs**: Because `main` uses squash merges, continuing on a branch after its previous PR was squash-merged leaves your old commit SHAs in `origin/main..HEAD` ancestry. GitHub then lists all those old commits on your new PR page even though their code is already in `main`. `PR Policy` detects and blocks this ancestry-only residue (`git fetch`/`merge` does not remove it). Clean it without losing any code, closing the PR, or losing review comments:
  ```bash
  git fetch origin main
  git reset --soft $(git merge-base origin/main HEAD)
  git commit -m "<accurate commit message for net change>"
  git push <your-remote> <your-branch> --force-with-lease
  ```
- **Test preservation**: Do not delete existing test files or weaken assertions to make CI pass. When a change intentionally alters an established contract, update the affected assertions and explain in the PR body which test changed and why the old contract changed.

### 6.3 UI Evidence Standard

The `UI Evidence` section must clearly show (or justify the absence of) visual impact. CI checks for media links on visual changes; a maintainer's review approval is required when media is omitted on visual/motion diffs or when non-test diff churn exceeds **3,000 lines** (generated icons, lockfiles, fonts, and Room schemas excluded).

**When evidence is NOT required (`N/A`)**:
- Pure string copy edits, translations, or wording refinements in `strings*.xml`;
- Pure business, data, parser, sync, or algorithm logic changes with no visual change;
- Test-only, build, CI, script, or documentation changes.

**When screenshots ARE required (Before / After)**:
- Changes to visible color, typography (font family / weight / size), shapes, icons, component appearance, or layout spacing/structure.
- For global theme tokens or core Kit component changes, include **light and dark** Before/After screenshots showing the affected components and any new/changed strings.

**When screen recordings (video / GIF) ARE required**:
- Changes to open/close animations, spring motion, gestures, drag-following, page turns, transitions, anchor placement/follow, or touch interruption.
- Static start/end screenshots cannot prove an animation does not flicker or fail to interrupt. Use `adb shell screenrecord` (or screen capture tools) and include rapid interaction tests in the recording, such as rapid open/close taps and mid-gesture reversal/cancellation.

**Capturing reliable evidence**:
- Build and install with `./scripts/gradlew-serial.sh runDebug`.
- Use `android screen` for screenshots and `android layout` to verify exact anchor and spacing bounds (coordinates beat eyeballing pixels for alignment checks).
- Verify touch interactions and rapid gestures on device using `android input` or `adb shell input`.
- **Never commit screenshots, screen recordings, `.png`, `.gif`, or `.mp4` files into a git branch.** Keep capture files outside the repository (e.g. `/tmp`) and attach them to the PR by uploading them into the GitHub web comment/editor so they become `https://github.com/user-attachments/assets/...` links in `UI Evidence`. Never paste local filesystem paths (such as `/Users/...`) into a PR body as evidence.

### 6.4 Review Etiquette & Resolution

- **Reproduce before disagreeing**: When a reviewer reports an on-device visual or interaction defect, reproduce it on a device or emulator and find the root cause before responding. Do not dismiss feedback as "expected behavior under Material Guidelines" without testing it yourself—if a genuine spec trade-off exists, present the evidence and leave the product decision to the maintainer.
- **Verify before claiming "fixed"**: Only reply that an issue is fixed after re-running the exact reproduction path that failed (e.g. rapid open/close toggling or boundary drags, not just a single static tap), and state how you re-tested.
- **Minimal-scope review changes**: Fix the review finding and its direct root cause only. Do not bundle unrelated file reformatting, symbol renames, or opportunistic style rewrites into review commits.
- **Incremental commits during review**: Push new commits addressing review feedback rather than repeatedly force-pushing rewritten history, so reviewers can use incremental `Compare` views. Do not worry about internal PR commit titles during iteration—merges into `main` use squash merge.
- **Do not grow PR scope mid-review**: Once a PR is in review, new commits should address review feedback or resolve conflicts with `main`. Do not append unrelated new features, module rewrites, or new visual directions to an in-progress PR; propose them in a separate issue and PR.

### 6.5 Maintainer Close Conditions

Review bandwidth is finite. A maintainer may close a PR—stating the reason and next steps, without line-by-line review—when any of the following applies:

1. **Unaligned directional UI rewrite**: It rewrites established visual or interaction contracts without prior maintainer agreement, and the author declines to reduce scope or open an alignment issue first.
2. **Missing or mismatched UI evidence**: Required screenshots/recordings or device verification are missing or clearly unrelated to the diff, and the author does not supply them after a maintainer request.
3. **Mixed-concern bundle**: The PR bundles bug fixes, visual rewrites, and unrelated module refactors, and the author declines to split them into separate reviewable PRs.
4. **Misrepresented scope or unverified claims**: The PR title or summary materially misstates the diff (e.g. labeling thousands of lines of cross-module changes as `small update`), claims device verification that cannot be reproduced, or fails basic startup on current `main` data.
5. **Unbounded rolling PR**: The author continues stacking new unagreed changes onto an open PR after the maintainer asks to land the agreed scope first. In that case the maintainer may close the rolling PR and ask for a fresh PR containing only the agreed change.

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
