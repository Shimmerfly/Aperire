import { THEME_MANAGED_CLASSES } from './types';

/** 段落级内容块 CSS 选择器，与 Native 端 HtmlBlockExtractor.BLOCK_SELECTOR 严格一致 */
export const BLOCK_SELECTOR = 'p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, div.paragraph, div.image-wrapper, div.center, div.illust, div:not(:has(p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, div, figure, img, svg)), figure, img, svg:has(image)';

const SIMPLE_BLOCK_SELECTOR =
    'p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, figure, img';
const LEGACY_BLOCK_CANDIDATE_SELECTOR =
    'p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, div, figure, img, svg';
const DIV_NESTED_BLOCK_SELECTOR =
    'p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, div, figure, img, svg';
const EXPLICIT_BLOCK_DIV_CLASSES = ['paragraph', 'image-wrapper', 'center', 'illust'] as const;

let hasSelectorSupported: boolean | null = null;
let instantScrollBehaviorSupported: boolean | null = null;

interface AnchorIndex {
    readonly exact: Map<string, HTMLElement>;
    readonly lower: Map<string, HTMLElement>;
    readonly childCount: number;
}

const sectionAnchorIndexCache = new WeakMap<HTMLElement, AnchorIndex>();

export function resetCompatFeatureCachesForTest(): void {
    hasSelectorSupported = null;
    instantScrollBehaviorSupported = null;
}

function matchesLegacyBlock(el: Element): boolean {
    const tag = el.tagName?.toUpperCase();
    if (tag === 'DIV') {
        for (let i = 0; i < EXPLICIT_BLOCK_DIV_CLASSES.length; i++) {
            if (el.classList?.contains(EXPLICIT_BLOCK_DIV_CLASSES[i])) return true;
        }
        return el.querySelector(DIV_NESTED_BLOCK_SELECTOR) === null;
    }
    if (tag === 'SVG') {
        return el.querySelector('image') !== null;
    }
    return typeof el.matches === 'function' ? el.matches(LEGACY_BLOCK_CANDIDATE_SELECTOR) : false;
}

/**
 * 查询容器内的段落级内容块：
 * 1. 优先命中 Rust 预标注快路径（TXT `data-mr-blocks="children"` 或 EPUB/MOBI/FB2 `data-mr-blocks="1"` + `.mr-b`）；
 * 2. 未标注内容（在线扩展/兼容测试）无 div/svg 时直走零 `:has()` 快速选择器，旧版 WebView 自动降级。
 */
export function queryBlocks(root: ParentNode | null | undefined): HTMLElement[] {
    if (!root) return [];
    const rootEl = root as Partial<HTMLElement>;
    const blockHint = typeof rootEl.getAttribute === 'function' ? rootEl.getAttribute('data-mr-blocks') : null;
    if (blockHint === 'children' && rootEl.children) {
        return Array.from(rootEl.children) as HTMLElement[];
    }
    if (blockHint === '1' && typeof rootEl.getElementsByClassName === 'function') {
        return Array.from(rootEl.getElementsByClassName('mr-b')) as HTMLElement[];
    }
    if (typeof root.querySelectorAll !== 'function') return [];
    if (
        typeof root.querySelector === 'function' &&
        hasSelectorSupported === true &&
        root.querySelector('div, svg') === null
    ) {
        return Array.from(root.querySelectorAll<HTMLElement>(SIMPLE_BLOCK_SELECTOR));
    }
    if (hasSelectorSupported !== false) {
        try {
            const matched = Array.from(root.querySelectorAll<HTMLElement>(BLOCK_SELECTOR));
            if (hasSelectorSupported === null) hasSelectorSupported = true;
            return matched;
        } catch {
            hasSelectorSupported = false;
        }
    }
    const candidates = root.querySelectorAll<HTMLElement>(LEGACY_BLOCK_CANDIDATE_SELECTOR);
    const result: HTMLElement[] = [];
    for (let i = 0; i < candidates.length; i++) {
        if (matchesLegacyBlock(candidates[i])) result.push(candidates[i]);
    }
    return result;
}

export function closestBlock(el: Element | null | undefined): HTMLElement | null {
    if (!el || typeof el.closest !== 'function') return null;
    const pretagged = el.closest<HTMLElement>('.mr-b');
    if (pretagged) return pretagged;
    const flatSection = el.closest<HTMLElement>('section[data-mr-blocks="children"]');
    if (flatSection) {
        let cur: Element | null = el;
        while (cur && cur.parentElement !== flatSection) {
            cur = cur.parentElement;
        }
        return cur && cur.parentElement === flatSection ? (cur as HTMLElement) : null;
    }
    if (hasSelectorSupported !== false) {
        try {
            const matched = el.closest<HTMLElement>(BLOCK_SELECTOR);
            if (hasSelectorSupported === null) hasSelectorSupported = true;
            return matched;
        } catch {
            hasSelectorSupported = false;
        }
    }
    let current: Element | null = el;
    while (current) {
        if (matchesLegacyBlock(current)) return current as HTMLElement;
        current = current.parentElement;
    }
    return null;
}

/**
 * 兼容旧版 WebView 的无动画即时滚动（不支持 `behavior: 'instant'` 枚举值时回退双参数调用）。
 */
export function scrollToInstant(left: number, top: number): void {
    if (typeof window === 'undefined' || typeof window.scrollTo !== 'function') return;
    if (instantScrollBehaviorSupported !== false) {
        try {
            window.scrollTo({ left, top, behavior: 'instant' });
            if (instantScrollBehaviorSupported === null) instantScrollBehaviorSupported = true;
            return;
        } catch {
            instantScrollBehaviorSupported = false;
        }
    }
    window.scrollTo(left, top);
}

export function scrollByInstant(left: number, top: number): void {
    if (typeof window === 'undefined' || typeof window.scrollBy !== 'function') return;
    if (instantScrollBehaviorSupported !== false) {
        try {
            window.scrollBy({ left, top, behavior: 'instant' });
            if (instantScrollBehaviorSupported === null) instantScrollBehaviorSupported = true;
            return;
        } catch {
            instantScrollBehaviorSupported = false;
        }
    }
    window.scrollBy(left, top);
}

export interface VisibleBlock {
    index: number;
    element: HTMLElement;
}

export interface FrameHandle {
    readonly id: number;
    readonly viaTimeout: boolean;
}

export function scheduleFrame(callback: FrameRequestCallback, fallbackDelayMs = 0): FrameHandle {
    if (typeof requestAnimationFrame === 'function') {
        return { id: requestAnimationFrame(callback), viaTimeout: false };
    }
    return {
        id: setTimeout(() => callback(Date.now()), fallbackDelayMs) as unknown as number,
        viaTimeout: true,
    };
}

export function cancelFrame(handle: FrameHandle | null | undefined): void {
    if (!handle) return;
    if (!handle.viaTimeout) {
        if (typeof cancelAnimationFrame === 'function') {
            cancelAnimationFrame(handle.id);
        }
    } else {
        clearTimeout(handle.id as unknown as ReturnType<typeof setTimeout>);
    }
}

export function syncBodyClasses(newClasses: string[], preserved: ReadonlySet<string>): void {
    const classList = document.body.classList;
    const desired = new Set<string>();
    for (let i = 0; i < newClasses.length; i++) {
        const cls = newClasses[i];
        if (cls && !preserved.has(cls) && !THEME_MANAGED_CLASSES.has(cls) && !cls.startsWith('mr-')) {
            desired.add(cls);
        }
    }
    let toRemove: string[] | null = null;
    for (const cls of classList) {
        if (!preserved.has(cls) && !THEME_MANAGED_CLASSES.has(cls) && !cls.startsWith('mr-') && !desired.has(cls)) {
            if (!toRemove) toRemove = [];
            toRemove.push(cls);
        }
    }
    if (toRemove) {
        for (let i = 0; i < toRemove.length; i++) {
            classList.remove(toRemove[i]);
        }
    }
    for (const cls of desired) {
        if (!classList.contains(cls)) {
            classList.add(cls);
        }
    }
}

export function resolveChapterIndexFromSection(
    section: HTMLElement | null | undefined,
    explicitChapterIndex?: number
): number | undefined {
    if (typeof explicitChapterIndex === 'number' && Number.isInteger(explicitChapterIndex) && explicitChapterIndex >= 0) {
        return explicitChapterIndex;
    }
    if (!section) return undefined;
    const raw = section.getAttribute('data-chapter-index');
    if (raw === null) return undefined;
    const parsed = parseInt(raw, 10);
    return !isNaN(parsed) && parsed >= 0 ? parsed : undefined;
}

export function getElementFirstRect(el: Element | Range | null | undefined): DOMRect | null {
    if (!el) return null;
    if (typeof el.getClientRects === 'function') {
        const rects = el.getClientRects();
        if (rects && rects.length > 0) {
            return rects[0];
        }
    }
    if (typeof el.getBoundingClientRect === 'function') {
        const rect = el.getBoundingClientRect();
        if (rect && (rect.width > 0 || rect.height > 0)) {
            return rect;
        }
    }
    return null;
}

export function getScrollY(): number {
    return window.scrollY || document.documentElement?.scrollTop || document.body?.scrollTop || 0;
}

export function getScrollX(): number {
    return window.scrollX || document.documentElement?.scrollLeft || document.body?.scrollLeft || 0;
}

/**
 * 读取竖排 RTL 滚动模式下的非负逻辑阅读位移（原点在最右侧为 0，向左推进为正值）。
 * 现代 Chromium/Blink 在 `writing-mode: vertical-rl` 下 `scrollLeft` 为非正数 `[0, -maxScroll]`。
 */
export function getRtlScrollOffset(): number {
    const raw = getScrollX();
    return Number.isFinite(raw) ? Math.abs(raw) : 0;
}

export function getScrollHeight(): number {
    return Math.max(
        document.documentElement?.scrollHeight || 0,
        document.body?.scrollHeight || 0,
        getViewportHeight()
    );
}

export function getScrollWidth(): number {
    return Math.max(
        document.documentElement?.scrollWidth || 0,
        document.body?.scrollWidth || 0,
        getViewportWidth()
    );
}

/**
 * 获取高精度浮点视口宽度（CSS 像素），避免 window.innerWidth 整数截断引发累计分页偏移。
 */
export function getViewportWidth(): number {
    if (typeof window === 'undefined') return 1;
    if (window.visualViewport && typeof window.visualViewport.width === 'number' && window.visualViewport.width > 0) {
        return window.visualViewport.width;
    }
    if (typeof document !== 'undefined' && document.documentElement && typeof document.documentElement.getBoundingClientRect === 'function') {
        const rectW = document.documentElement.getBoundingClientRect().width;
        if (rectW > 0) return rectW;
    }
    return window.innerWidth || 1;
}

export function getViewportHeight(): number {
    if (typeof window === 'undefined') return 1;
    if (window.visualViewport && typeof window.visualViewport.height === 'number' && window.visualViewport.height > 0) {
        return window.visualViewport.height;
    }
    if (typeof document !== 'undefined' && document.documentElement && typeof document.documentElement.getBoundingClientRect === 'function') {
        const rectH = document.documentElement.getBoundingClientRect().height;
        if (rectH > 0) return rectH;
    }
    return window.innerHeight || 1;
}

function waitForHtmlImage(img: HTMLImageElement): Promise<void> {
    if (!img.src || (img.complete && img.naturalHeight > 0)) return Promise.resolve();

    return new Promise<void>((resolve) => {
        let settled = false;
        const done = () => {
            if (!settled) {
                settled = true;
                resolve();
            }
        };

        img.addEventListener('load', done, { once: true });
        img.addEventListener('error', done, { once: true });

        if (typeof img.decode === 'function') {
            img.decode().then(done).catch(done);
        }
    });
}

function waitForSvgImage(img: SVGImageElement): Promise<void> {
    const href = img.getAttribute('href') || img.getAttribute('xlink:href');
    if (!href) return Promise.resolve();

    return new Promise<void>((resolve) => {
        let settled = false;
        const done = () => {
            if (!settled) {
                settled = true;
                resolve();
            }
        };

        img.addEventListener('load', done, { once: true });
        img.addEventListener('error', done, { once: true });
    });
}

/**
 * 确保容器内所有图片加载并由 GPU 完成位图解码；配 1500ms 看门狗与 Native 5000ms 看门狗留足预算。
 */
export function ensureImagesLoaded(container?: HTMLElement | null, timeoutMs = 1500): Promise<void> {
    const target = container || document.body;
    const htmlImgs = target.querySelectorAll<HTMLImageElement>('img');
    const svgImgs = target.querySelectorAll<SVGImageElement>('image');
    if (htmlImgs.length === 0 && svgImgs.length === 0) return Promise.resolve();

    const tasks: Promise<void>[] = [];
    for (let i = 0; i < htmlImgs.length; i++) tasks.push(waitForHtmlImage(htmlImgs[i]));
    for (let i = 0; i < svgImgs.length; i++) tasks.push(waitForSvgImage(svgImgs[i]));

    let timer: ReturnType<typeof setTimeout> | null = null;
    const allImagesPromise = Promise.all(tasks).then(() => {});
    const watchdogPromise = new Promise<void>((resolve) => {
        timer = setTimeout(resolve, timeoutMs);
    });

    return Promise.race([allImagesPromise, watchdogPromise]).finally(() => {
        if (timer !== null) clearTimeout(timer);
    });
}

function normalizeAssetPath(raw: string): string {
    return raw
        .split('?')[0]
        .split('#')[0]
        .replace(/^https?:\/\/[^/]+\//i, '')
        .replace(/^\/+/, '')
        .toLowerCase();
}

export function findImageElementByPath(
    container: HTMLElement | null | undefined,
    targetImagePath?: string | null
): Element | null {
    if (!container || !targetImagePath) return null;
    const cleanTarget = normalizeAssetPath(targetImagePath);
    if (!cleanTarget) return null;

    const candidates = container.querySelectorAll('img[src], image[href], image');
    for (let i = 0; i < candidates.length; i++) {
        const el = candidates[i];
        const rawSrc = el.getAttribute('src')
            || el.getAttribute('href')
            || el.getAttribute('xlink:href')
            || '';
        if (!rawSrc) continue;
        let decoded = rawSrc;
        try {
            decoded = decodeURIComponent(rawSrc);
        } catch {
            decoded = rawSrc;
        }
        const normSrc = normalizeAssetPath(decoded);
        if (normSrc === cleanTarget || normSrc.endsWith('/' + cleanTarget)) {
            return el;
        }
    }
    return null;
}

function getOrBuildAnchorIndex(container: HTMLElement): AnchorIndex {
    const childCount = typeof container.childElementCount === 'number' ? container.childElementCount : -1;
    const cached = sectionAnchorIndexCache.get(container);
    if (cached && cached.childCount === childCount) {
        return cached;
    }
    const exact = new Map<string, HTMLElement>();
    const lower = new Map<string, HTMLElement>();
    const allWithIdOrName = container.querySelectorAll<HTMLElement>('[id], a[name]');
    for (let i = 0; i < allWithIdOrName.length; i++) {
        const el = allWithIdOrName[i];
        const id = el.id;
        if (id) {
            if (!exact.has(id)) exact.set(id, el);
            const low = id.toLowerCase();
            if (!lower.has(low)) lower.set(low, el);
        }
        const name = el.getAttribute('name');
        if (name) {
            if (!exact.has(name)) exact.set(name, el);
            const low = name.toLowerCase();
            if (!lower.has(low)) lower.set(low, el);
        }
    }
    const index: AnchorIndex = { exact, lower, childCount };
    sectionAnchorIndexCache.set(container, index);
    return index;
}

/**
 * 在章节容器内以 $O(1)$ 索引查找指定锚点元素（兼容 `id`、`a[name]`、URL 百分号编码及大小写回退）。
 */
export function findAnchorElement(
    container: HTMLElement | null | undefined,
    targetAnchor?: string | null
): HTMLElement | null {
    if (!container || !targetAnchor) return null;
    const raw = targetAnchor.replace(/^#/, '').trim();
    if (!raw) return null;
    let decoded = raw;
    try {
        decoded = decodeURIComponent(raw);
    } catch {
        decoded = raw;
    }

    const index = getOrBuildAnchorIndex(container);
    const hit = index.exact.get(decoded)
        ?? (decoded !== raw ? index.exact.get(raw) : undefined)
        ?? index.lower.get(decoded.toLowerCase());
    if (hit && hit.isConnected !== false) {
        return hit;
    }
    if (hit) {
        sectionAnchorIndexCache.delete(container);
        const rebuilt = getOrBuildAnchorIndex(container);
        return rebuilt.exact.get(decoded)
            ?? (decoded !== raw ? rebuilt.exact.get(raw) : undefined)
            ?? rebuilt.lower.get(decoded.toLowerCase())
            ?? null;
    }
    return null;
}

/**
 * 通用 O(log N) 二分查找：在容器内找到第一个满足可见性谓词的段落块。
 */
export function findFirstVisibleBlock(
    containerOrBlocks: HTMLElement | readonly HTMLElement[],
    predicate: (rect: DOMRect) => boolean
): VisibleBlock | null {
    const blocks: readonly HTMLElement[] = Array.isArray(containerOrBlocks)
        ? containerOrBlocks
        : queryBlocks(containerOrBlocks as HTMLElement);
    const count = blocks.length;
    if (count === 0) return null;

    let low = 0;
    let high = count - 1;
    let resultIndex = -1;

    while (low <= high) {
        const mid = (low + high) >>> 1;
        if (predicate(blocks[mid].getBoundingClientRect())) {
            resultIndex = mid;
            high = mid - 1;
        } else {
            low = mid + 1;
        }
    }

    if (resultIndex === -1) resultIndex = count - 1;
    return { index: resultIndex, element: blocks[resultIndex] };
}

function readCleanBlockText(element: HTMLElement): string {
    if (typeof element.querySelector === 'function' && element.querySelector('rt, rp, br') !== null) {
        const parts: string[] = [];
        const walk = (node: Node): void => {
            if (node.nodeType === 3) {
                if (node.nodeValue) parts.push(node.nodeValue);
                return;
            }
            if (node.nodeType === 1) {
                const tag = (node as Element).tagName;
                if (tag === 'RT' || tag === 'RP') return;
                if (tag === 'BR') {
                    parts.push(' ');
                    return;
                }
                const children = node.childNodes;
                for (let i = 0; i < children.length; i++) walk(children[i]);
            }
        };
        walk(element);
        return parts.join('');
    }
    return element.textContent ?? '';
}

export function extractBlockSnippet(
    containerOrBlocks: HTMLElement | readonly HTMLElement[] | null | undefined,
    startIndex: number,
    maxLength: number = 72,
    fallbackContainer?: HTMLElement | null
): string {
    if (maxLength <= 0) return '';
    const blocks: readonly HTMLElement[] = !containerOrBlocks
        ? []
        : Array.isArray(containerOrBlocks)
            ? containerOrBlocks
            : queryBlocks(containerOrBlocks as HTMLElement);

    const count = blocks.length;
    if (count > 0) {
        const safeStart = Math.min(count - 1, Math.max(0, Math.round(startIndex)));
        const maxScan = Math.min(count, safeStart + 12);
        let collected = '';

        for (let i = safeStart; i < maxScan && collected.length < maxLength; i++) {
            const text = readCleanBlockText(blocks[i]).replace(/\s+/g, ' ').trim();
            if (!text) continue;
            collected = collected ? `${collected} ${text}` : text;
        }

        if (collected) {
            return collected.length > maxLength ? collected.slice(0, maxLength).trimEnd() : collected;
        }
    }

    const fallback = fallbackContainer ?? (
        containerOrBlocks && !Array.isArray(containerOrBlocks)
            ? (containerOrBlocks as HTMLElement)
            : null
    );
    if (!fallback) return '';
    const rawFallback = readCleanBlockText(fallback).replace(/\s+/g, ' ').trim();
    return rawFallback.length > maxLength ? rawFallback.slice(0, maxLength).trimEnd() : rawFallback;
}
