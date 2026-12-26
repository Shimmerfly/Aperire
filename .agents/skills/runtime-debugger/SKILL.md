---
name: runtime-debugger
description: >-
  Standardized protocol and single-shot tools for non-intrusive, read-only runtime diagnostics
  (ADB logcat, Room DB dump, Web Reader headless CDP inspection) in Aperire.
  Trigger whenever user asks to debug runtime issues, check logs, inspect DOM/WebView state,
  or trace unexpected app behavior.
---

# Runtime Debugger & Headless Diagnostic Protocol

This skill codifies the **battle-tested, hypothesis-driven, non-intrusive runtime diagnostic workflow** for **Aperire**.
It eliminates shotgun debugging, avoids multi-turn "toothpaste-squeezing" interruptions, and prevents agents from writing defensive workaround patches for unverified root causes.

---

## 1. 核心诊断哲学 (Core Diagnostic Philosophy)

### ① 错误优先法则 (Error-First Detection)
当出现“界面内容不变”、“背景色丢失”、“手势穿透滑动”等多个表象 Bug 时：
- **绝不要针对每个表象分别打补丁**（严禁盲目猜想“是不是 CSS 权重不够”、“是不是指令发太早”）；
- 90% 的连带反常源于核心执行流在入口处发生了 **单点未捕获异常（Fatal Crash / Uncaught Exception）**，导致后续流水线全部夭折！
- **第一动作永远是拉取日志**，检查控制台报错与系统崩溃。

### ② 双探针互证黄金组合 (The Golden Diagnostic Pair)
- **Logcat 抓“因”**：捕获 Web Console 报错（`ReaderConsole: Uncaught TypeError...`）、Kotlin 异常堆栈、序列化失败；
- **CDP 看“果”**：探查运行时 DOM 状态、CSS 变量、挂载对象（`window.onReaderCommand`）、当前章节 Stage；
- **两者天然互补，绝不人为互斥**：以 Logcat 捕获的异常点为锚，用 CDP 快速检验该异常对全局状态造成的实际破坏，形成因果互证的闭环。

### ③ 主动触发与瞬态捕获 (Action-Triggered Transient Capture)
- 当系统处于静止待命状态、静态日志无报错，但“**用户执行特定交互（如阻尼切章、翻页、切换主题）时必定出 Bug**”：
- **切忌静止盲猜**！通过 CDP 精准触发该业务动作，并在动作发生瞬间捕获瞬态 Logcat 日志与前后 DOM 差量（Delta），使偶现或时序缺陷 100% 确定性现形。

### ④ 闭环溯源直达源头，拒绝“挤牙膏”式汇报
- 在接到用户诊断指令后，应在单次任务中高效完成：
  $$\text{Logcat 异常捕获} \longrightarrow \text{CDP 状态现场检验} \longrightarrow \text{定位源码缺陷最初源头}$$
- 直接向用户交付**包含完整证据链（报错行号、运行时快照、缺陷源头代码与最小根治解）的高质量结论**，坚决杜绝每敲一条命令就中断问用户的低效行为。

### ⑤ 绝对反防御性代码法则 (Anti-Defensive Invariant)
- **警惕掩盖上游缺陷**：在排查过程中，一旦发现自己想写 `window.__PENDING_QUEUE__`、写内联 `element.style.xxx` 暴力覆盖、或在 Cache 层反向修改元数据，**必须立即刹车**！
- 问自己：**这是不是在为上游的崩溃或生命周期倒置买单？**
- 根治问题必须直达产生缺陷的最初源头（如解决脚本执行时机 `defer`、增加就绪状态门禁），严禁在消费端、展现层增设中间状态或防御性补丁。

---

## 2. 标准排查工作流 (Standard Diagnostic Workflow)

```mermaid
flowchart TD
    A["步骤 1: 基础日志探查 (Error-First)<br/>(拉取进程控制台报错与未捕获异常)"] --> B{"静止态是否存在致命报错?"}
    B -- "是 (抓到异常行号)" --> C["步骤 2: CDP 现场状态互证<br/>(核验 window、DOM、CSS 变量破坏情况)"]
    B -- "否 (静止态无日志)" --> D["高阶排查: 主动动作触发与瞬态捕获<br/>(logcat -c -> CDP 触发业务指令 -> 抓取瞬态日志)"]
    D --> C
    C --> E["步骤 3: 源码链路溯源<br/>(直达抛错与生命周期倒置的最初源头)"]
    E --> F["步骤 4: 最小化源头根治<br/>(剔除一切防御实体，仅做最小源头修复)"]
```

### 步骤 1：Logcat 错误捕获 (Error-First Probe)
诊断的第一步，单命令检索当前 App 进程的全部错误与 WebView Console 输出。
> **包名注意**：Debug 构建（`runDebug`）的 `applicationId` 为 `com.dollchestra.aperire.debug`，Nightly 为 `com.dollchestra.aperire.nightly`，正式版为 `com.dollchestra.aperire`。`pidof` 必须使用当前实际运行的变体包名（下例自动优先匹配 `.debug`）：
```bash
PKG=$(adb shell pm list packages 'com.dollchestra.aperire*' | sed 's/^package://' | rg -x 'com\.dollchestra\.aperire(\.debug|\.nightly)?$' | head -1 | tr -d '\r')
adb logcat -d --pid="$(adb shell pidof "${PKG:-com.dollchestra.aperire.debug}" | tr -d '\r')" "*:E" "AndroidRuntime:E" | tail -n 100
```
> CDP 脚本 `cdp_snapshot.ts` 默认按 `.debug` → `.nightly` → release 顺序自动定位运行中的包 PID，也可通过环境变量 `APP_PACKAGE` 显式指定。
> [!TIP]
> 重点过滤关键词：`ReaderConsole`（Web 控制台）、`AndroidRuntime`（原生崩溃）、`FATAL`。
> 若发现形如 `Uncaught TypeError: Cannot read properties of null (reading 'appendChild') -- line 1`，立即标记出抛错位置与上下文。

### 步骤 2：CDP 状态与现场互证 (CDP Snapshot Probe)
利用 Bun 探针脚本，传入评估表达式，核验当前 WebView 的实际内存与 DOM 现场：
```bash
bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "<expr>"
```
**常用快照表达式模板**：
1. **排查脚本挂载与全局上下文**：
   ```bash
   bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "JSON.stringify({ hasBody: !!document.body, hasBridge: !!window.onReaderCommand, htmlClasses: document.documentElement.className, bodyClasses: document.body?.className, url: window.location.href })"
   ```
2. **排查样式与 CSS 变量是否生效**：
   ```bash
   bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "JSON.stringify({ bgVar: getComputedStyle(document.documentElement).getPropertyValue('--reader-bg'), htmlBg: getComputedStyle(document.documentElement).backgroundColor, bodyBg: document.body ? getComputedStyle(document.body).backgroundColor : null })"
   ```
3. **排查章节 Stage 挂载与当前章节状态**（常驻 App Shell `https://reader.aperire.local/__aperire/shell.html` 内章节节点为 `section.mr-chapter[data-chapter-index]`，**不存在 `#mr-active-stage` 包装节点**）：
   ```bash
   bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "JSON.stringify({ shellUrl: location.href, activeSections: Array.from(document.querySelectorAll('section.mr-chapter[data-chapter-index]')).map(el => ({ index: el.getAttribute('data-chapter-index'), height: el.offsetHeight, text: el.innerText.slice(0, 60) })) })"
   ```

---

## 3. 高阶排查：主动动作触发与瞬态捕获 (Action-Triggered Transient Capture)

当静态日志无异常，但特定交互（如切章停滞、翻页卡顿、主题失效）必现反常时，使用此闭环将时序黑盒完全透明化：

```mermaid
sequenceDiagram
    participant Host as 诊断控制端 (Agent)
    participant Logcat as Android Logcat 缓冲区
    participant CDP as WebView 运行时 (CDP)
    
    Host->>Logcat: 1. adb logcat -c (排空历史干扰日志)
    Host->>CDP: 2. 精准触发业务动作 (如 window.onReaderCommand)
    CDP-->>Logcat: 产生瞬态 Console 输出 / 异常报错
    Host->>Logcat: 3. adb logcat -d (捕获该动作直接诱发的第一手报错)
    Host->>CDP: 4. cdp_snapshot.ts (核验前后 DOM/状态差量 Delta)
```

### 闭环实施四步走：
1. **排空日志干扰 (Flush Buffer)**：
   ```bash
   adb logcat -c
   ```
   *清除历史日志，保证后续日志 100% 对应即将触发的业务动作。*

2. **CDP 精准动作触发 (Precision Action Trigger)**：
   在用户授权下，通过 CDP 模拟下发业务指令或事件（避免外部物理输入的不确定性）：
   - **模拟跨章跳转指令**（桥接入口 `window.onReaderCommand` 校验 `InboundNavigateCommand`，`type` 必须为 `'NAVIGATE'`，必需字段 `requestId` 与 `chapterIndex >= 0`，`url` 必须使用虚拟源 `https://reader.aperire.local/...`；跨章 `NAVIGATE` 会同时触发 Native 进度/位置回写，非只读操作）：
     ```bash
     bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "window.onReaderCommand && window.onReaderCommand(JSON.stringify({ type: 'NAVIGATE', chapterIndex: 1, url: 'https://reader.aperire.local/books/current/ch1.xhtml', direction: 'jump', toEnd: false, requestId: 999 }))"
     ```
   - **模拟滚动或边界到达**：
     ```bash
     bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "window.scrollTo({ top: document.body.scrollHeight, behavior: 'instant' }); 'scrolled'"
     ```

3. **瞬态错误捕获 (Transient Capture)**：
   触发后立即拉取该动作产生的第一手日志：
   ```bash
   adb logcat -d --pid="$(adb shell pidof "${PKG:-com.dollchestra.aperire.debug}" | tr -d '\r')" | tail -n 80
   ```
   *重点观察：指令反序列化是否通过？Promise 是否抛出 Unhandled Rejection？网络 fetch 是否遭遇 404？*

4. **状态差量核验 (State Delta Verification)**：
   再次执行 CDP 快照，对比触发前后的状态差量：
   - 目标章节的 Stage 是否已挂载到 DOM？
   - 滚动条位置是否变化？
   - 若状态零变化且日志中断，直接定位断流函数。

---

## 4. 源码精准溯源与反防御审查 (Source Tracing & Anti-Defensive Audit)

### 溯源定位
将日志抓到的异常、CDP 抓到的现场与源码结合：
1. **追溯触发时机**：代码是在什么生命周期被调用的？（例如：脚本注入在 `<head>` 时，`document.body` 尚不存在；Store 刚初始化就触发了订阅监听导致顺序颠倒）；
2. **直达最初发生地**：定位导致数据为空、未初始化就调用的源头函数。

### 反防御自检清单 (必须 100% 达标)
在编写修复代码前，严格自检：
- [ ] **直达源头**：修复是否从最初产生缺陷处根治？（如：调整加载时机 `defer`、增加就绪状态门禁 `isStageInitialized`）；
- [ ] **无缓冲队列**：是否新增了用于向下兼容或防御上游错误的无意义队列（如 `pendingQueue`）？**若有，彻底删除**；
- [ ] **无内联暴力覆盖**：是否在展现层写了硬编码暴力覆盖（如内联 `style.backgroundColor = ...`）？**若有，彻底删除，恢复原生 CSS 变量机制**；
- [ ] **单一信任源**：是否在缓存层私自改写全局元数据？**若有，彻底删除**。

---

## 5. 设备交互与可控性准则 (Device Interaction Discipline)

为准确复现 UI 缺陷且避免破坏用户当前工作现场，遵守以下约束：
1. **UI 检查优先 `android` CLI**：截屏与布局层级优先使用 `android screen` / `android layout`，点击、滑动与文本输入优先使用 `android input`（避免直接裸用 `adb shell input` / `adb exec-out screencap`）；复现用户描述的特定交互时可直接使用 `screen`/`layout`/`input` 做闭环验证（执行后及时退出全屏/弹窗等临时状态）。仅在用户要求猴子压测等特殊场景才使用 `monkey`。
2. **生命周期操作需克制**：如需重启 App 清空状态，说明原因后执行（`adb shell am force-stop <pkg>` 后配合 `runDebug` 或 `adb shell am start`），但不要未经许可卸载、清数据（`pm clear`）或刷写非当前仓库构建的 APK。
