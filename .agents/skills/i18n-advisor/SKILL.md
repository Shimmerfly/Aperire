---
name: i18n-advisor
description: >-
  Standardized guidelines for internationalization (i18n) and UX writing in Aperire.
  Enforces zero-redundancy copy, clean entity-focused labels, positional placeholders,
  hierarchical namespace keys, and multi-locale synchronization (values/, values-zh-rCN/, values-zh-rTW/, values-ja/).
---

# Aperire i18n & UX Writing Guidelines

This skill guides agents and contributors in maintaining world-class **internationalization (i18n)** and **UX copy** standards across the **Aperire** application.

---

## 1. Core UX Writing Principles & Anti-Pattern Defense

### 1.1 Zero Meta-Words
UI components reside inside an active configuration screen or reader tool. Users already understand that elements represent options or styles.
- **Strictly Prohibited**: Suffixing entity labels with meta-words like "样式" (Style), "格式" (Format), "设置" (Settings), "定制" (Customizer), or "模式" (Mode).
  - ❌ `阅读状态栏定制` / `全书进度显示格式` / `章节标题样式` / `字体设置`
  - ✅ **`阅读状态栏`** / **`全书进度`** / **`章节标题`** / **`字体`**
  - ❌ `Reader Status Bar Customizer` / `Progress Display Format`
  - ✅ **`Reader Status Bar`** / **`Progress`**

### 1.2 Separation of Entity and Explanation
Main labels, segmented items, dropdown options, and slider extrema must represent the **entity itself**, not examples or subjective commentary.
- **Strictly Prohibited**: Embedding parenthetical examples or subjective notes directly into item titles or value labels.
  - ❌ `全书章节 (如 15 / 120 章)` / `标准参考页 (如 P. 124 / 450 页)`
  - ✅ **`全书章节`** / **`标准参考页`**
  - ❌ `300 字 (页数偏多)` / `2000 字 (大开本偏少)`
  - ✅ **`300 字`** / **`2000 字`**
- **Proper Placement**: If an explanation or example is necessary, place it strictly in a **subtitle** (`subtitle = ...`), an **input placeholder**, or an explicit **helper description**. Never contaminate the primary title.

### 1.3 Punctuation Discipline
- **Titles, single-line labels, buttons, chips, toast messages, and dropdown options MUST NOT end with a period (`.`) or Chinese full stop (`。`)**.
- Only multi-sentence paragraphs (2 or more full sentences) in dialogs or help sheets should use sentence-ending punctuation.
- Ellipses must strictly use the single Unicode character `…` (`\u2026`), never three consecutive periods `...`.

### 1.4 Action-Oriented Verbs
- Action buttons, menu items, and confirm dialogs must lead with concise, unambiguous imperative verbs:
  - ❌ `好的` / `确定` / `点击恢复`
  - ✅ **`恢复默认`** / **`清空槽位`** / **`导入书籍`** / **`移除`**

---

## 2. Resource Architecture & Key Naming Convention

### 2.1 Hierarchical Namespace
Keys in `strings.xml` must follow a structured 3 to 4-tier snake_case hierarchy:

$$\text{\{module\}}_{\text{\{screen/feature\}}}_{\text{\{element\}}}_{\text{\{purpose/type\}}}$$

| Pattern | Scope | Examples |
| :--- | :--- | :--- |
| `nav_*` | Navigation destinations | `nav_bookshelf`, `nav_history`, `nav_settings` |
| `bookshelf_*` | Bookshelf feature & views | `bookshelf_title`, `bookshelf_import`, `bookshelf_empty_desc` |
| `reader_*` | Reader core canvas & HUD | `reader_toc_title`, `reader_empty_chapter`, `reader_page_indicator` |
| `status_bar_*` | Reader status bar customization | `status_bar_editor_title`, `status_bar_progress_standard_pages` |
| `theme_*` | Color schemes & palettes | `theme_aurora`, `theme_parchment`, `theme_deep_sea` |
| `action_*` | Shared dialog actions | `action_confirm`, `action_cancel`, `action_delete` |

### 2.2 Semantic Stability
- Key names must express **business intent**, NOT temporary implementation details or literal formatting styles.
  - ❌ `status_bar_progress_total_percentage_decimal` (Leaked implementation detail; breaks if precision changes)
  - ✅ `status_bar_progress_total_percentage`
  - ❌ `reader_font_size_slider_14sp_label`
  - ✅ `reader_font_size_label`

### 2.3 Context Over DRY
- **Do NOT share a generic key across disparate contexts** just because English happens to use the same word (e.g. `save` or `cancel`).
- In languages like German, Russian, or Japanese, verbs take different grammatical forms, moods, or entirely different words depending on whether they mean "Save File", "Save Settings", or "Save Progress".
- Always scope keys to their respective screen or component.

---

## 3. Engineering & Technical Contracts

### 3.1 Strict Positional Placeholders
Different languages order sentence elements differently.
- **Strictly Prohibited**: Plain unindexed `%s` or `%d`.
- **Strictly Prohibited**: Kotlin string template concatenation for human-readable sentences (e.g. `"共 " + count + " 章"`).
- **Mandatory**: Always use positional arguments (`%1$s`, `%2$d`):
  ```xml
  <!-- values/strings.xml -->
  <string name="reader_page_counter">Page %1$d of %2$d</string>

  <!-- values-zh-rCN/strings.xml -->
  <string name="reader_page_counter">第 %1$d / %2$d 页</string>

  <!-- values-ja/strings.xml -->
  <string name="reader_page_counter">%1$d / %2$d ページ</string>
  ```

### 3.2 Plural Handling via `<plurals>`
When formatting counts, always use Android `<plurals>` to respect linguistic diversity (e.g. Slavic languages with 4+ plural forms):
```xml
<plurals name="bookshelf_books_count">
    <item quantity="one">%d book</item>
    <item quantity="other">%d books</item>
</plurals>
```

### 3.3 Default Fallback Guarantee & Modular Architecture
1. **`app/src/main/res/values/`** (app-level copy) and **`core/designsystem/src/main/res/values/`** (shared design-system copy such as common dialog actions, sort order, filter chips, and color picker labels) serve as the **100% complete sources of truth** in English.
2. App-level string resources are partitioned across 6 modular files per locale (`strings.xml`, `strings_bookshelf.xml`, `strings_discover.xml`, `strings_history.xml`, `strings_reader.xml`, `strings_settings.xml`) to prevent merge conflicts and isolate domain scopes; shared design-system strings live in `core/designsystem/src/main/res/values*/strings.xml` (`com.dollchestra.aperire.core.designsystem.R`). When editing keys inside one of these domain files, mirror changes to the exact same filename in all target locale directories.
3. If a user runs the app in an unsupported language (e.g. French, German), Android safely falls back to `values/`. Never allow any key to exist in `values-zh-rCN/`, `values-zh-rTW/`, or `values-ja/` without an exact match in `values/`.
4. All target locales (`values-zh-rCN/`, `values-zh-rTW/`, `values-ja/`) must maintain **absolute 1:1 file parity, identical section comments, and exact line-by-line key order** with `values/`.

### 3.4 Strong Typing in Compose & UI ViewModels
Never pass raw `String` literals or naked localized strings into composables or ViewModels when referencing UI text; pass `@StringRes Int` (or resolve via `stringResource` at the UI layer). Keep `@StringRes` out of pure `:core:domain` (which forbids Android annotations/classes)—map pure domain enums to `R.string` in a UI-layer extension/mapper:
```kotlin
@get:StringRes
fun StatusBarComponent.titleRes(): Int = when (this) {
    StatusBarComponent.BookTitle -> R.string.status_bar_component_book_title
    StatusBarComponent.ChapterTitle -> R.string.status_bar_component_chapter_title
    StatusBarComponent.ChapterPages -> R.string.status_bar_component_chapter_pages
    StatusBarComponent.ReadingProgress -> R.string.status_bar_component_reading_progress
    StatusBarComponent.TimeRemaining -> R.string.status_bar_component_time_remaining
    StatusBarComponent.ReadingTimer -> R.string.status_bar_component_reading_timer
    StatusBarComponent.Time -> R.string.status_bar_component_time
    StatusBarComponent.Battery -> R.string.status_bar_component_battery
}
```
*Note: domain `StatusBarComponent` lives in `core/domain/.../domain/reader/ReadingSettings.kt` as a pure `@Serializable` enum; `@StringRes` extension mappers belong in `:app` (`ui/reader/...`). Use `AperireIcons.*` (`com.dollchestra.aperire.ui.designsystem.icons.AperireIcons`) for icons, never `Icons.Default.*`.*

---

## 4. Self-Review Checklist

Before finalizing any changes involving UI text or string resources, verify:
- [ ] **No meta-words**: Are words like "样式", "格式", "定制", "设置" omitted from entity titles?
- [ ] **No parenthetical examples**: Are items like `(如 15/120)` or `(页数偏多)` stripped from labels?
- [ ] **Clean punctuation**: Do all button labels and single-line headers omit trailing periods?
- [ ] **Positional arguments**: Do all format strings use `%1$s` / `%1$d` syntax?
- [ ] **Complete parity**: Are all new keys present across all target files in `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/` (under `app/` or `core/designsystem/`) in identical relative order?
- [ ] **Compile check**: Did `./scripts/gradlew-serial.sh compileAllDebugKotlin` pass without resource-missing errors?
