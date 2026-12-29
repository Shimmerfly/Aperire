import type { NormalizedImageRect } from './bridge';
import { findAnchorElement, getViewportHeight, getViewportWidth } from './utils';

export interface FootnotePayload {
    text: string;
    label?: string;
    anchorId?: string;
    rect?: NormalizedImageRect;
}

export interface ResolvedFootnoteHit {
    payload: FootnotePayload;
    trigger: Element;
}

const MAX_FOOTNOTE_TEXT_LENGTH = 8000;
const MAX_LABEL_LENGTH = 16;
const MAX_BADGE_TEXT_LENGTH = 4;
const MAX_BACKLINK_TEXT_LENGTH = 16;
export const DEFAULT_FOOTNOTE_SNAP_RADIUS_PX = 12;

const FOOTNOTE_DECORATED_ATTR = 'data-mr-footnotes-decorated';
const FOOTNOTE_KIND_ATTR = 'data-mr-footnote';
const FOOTNOTE_ACTIVE_CLASS = 'mr-footnote-active';
const FOOTNOTE_WRAP_CLASS = 'mr-footnote-wrap';
const FOOTNOTE_FALLBACK_CLASS = 'mr-footnote-fallback';

const INLINE_FOOTNOTE_CLASS_RE = /(?:^|[\s_-])(?:qqreader-footnote|wr-footnote|zhangyue-footnote|epub-footnote|reader_footer_note|js_readerFooterNote)(?:$|[\s_-])/i;
const FOOTNOTE_ICON_CLASS_RE = /(?:^|[\s_-])(?:duokan-footnote|qqreader-footnote|wr-footnote|zhangyue-footnote|epub-footnote|reader_footer_note|js_readerFooterNote|footnote-icon|footnote-img|noteref)(?:$|[\s_-])/i;
const NOTEREF_CLASS_RE = /(?:^|[\s_-])(?:duokan-footnote|noteref|footnote|footnote-ref|fn-ref|endnote|note-ref|qqreader-footnote|wr-footnote|zhangyue-footnote|epub-footnote|reader_footer_note|js_readerFooterNote|biblio-ref|glossref)(?:$|[\s_-])/i;
const NUMERIC_LINK_TEXT_RE = /^[\s　]*[（(［\[【〔〈〖]?[\s　]*[0-9０-９]+(?:[〜～~-][0-9０-９]+)?[\s　]*[）)］\]】〕〉〗]?[\s　]*$/;
const NAV_LIST_SIBLING_THRESHOLD = 2;
const NAV_LIST_ANCESTOR_DEPTH = 3;
const BACKLINK_CLASS_RE = /(?:^|[\s_-])(?:duokan-footnote-link|backlink|footnote-back|footnote-backref|reversefootnote|note-back)(?:$|[\s_-])/i;
const NOTE_TARGET_HINT_RE = /(?:^|[\s_-])(?:duokan-footnote-item|duokan-footnote-content|footnote|endnote|rearnote|note|fn|zhushi|zhu|biblioentry|glossdef)(?:$|[\s_\d-])/i;
const SHORT_NOTEREF_TEXT_RE = /^(?:[\[\(（【〔*†‡§¶#注註]*\d{1,4}[\]\)）】〕*†‡§¶]*|[*†‡§¶]+|[①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮⑯⑰⑱⑲⑳]|[⑴⑵⑶⑷⑸⑹⑺⑻⑼⑽⑾⑿⒀⒁⒂⒃⒄⒅⒆⒇]|[\[\(（【〔]?[注註][\]\)）】〕]?)$/;
const BACKLINK_TEXT_RE = /^(?:[↩↵↑⇧^←↖⤴]+|\[?(?:返回|回正文|回到正文|back|return|top|назад|вернуться|戻る|zurück|retour|volver)\]?|\[\d+\]|\(\d+\)|\d+)$/i;
const ZERO_WIDTH_RE = /[\u200B-\u200D\uFEFF]/g;
const BLOCK_TAGS = new Set(['P', 'DIV', 'LI', 'BLOCKQUOTE', 'ASIDE', 'DD', 'DT', 'TR', 'H1', 'H2', 'H3', 'H4', 'H5', 'H6']);
const HEADING_TAGS = new Set(['H1', 'H2', 'H3', 'H4', 'H5', 'H6']);

let activeFootnoteTrigger: Element | null = null;
const noFootnoteSections = new WeakSet<HTMLElement>();

export function markSectionNoFootnotes(section: HTMLElement | null | undefined): void {
    if (section) noFootnoteSections.add(section);
}

function safeGetAttribute(el: Element | null | undefined, name: string): string | null {
    if (!el || typeof el.getAttribute !== 'function') return null;
    return el.getAttribute(name);
}

function safeHasAttribute(el: Element | null | undefined, name: string): boolean {
    if (!el) return false;
    if (typeof el.hasAttribute === 'function') return el.hasAttribute(name);
    return safeGetAttribute(el, name) !== null;
}

function getClassString(el: Element | null | undefined): string {
    if (!el) return '';
    const attr = safeGetAttribute(el, 'class');
    if (attr !== null) return attr;
    const rawClassName = (el as { className?: unknown }).className;
    return typeof rawClassName === 'string' ? rawClassName : '';
}

function getEpubTypeTokens(el: Element | null | undefined): string[] {
    if (!el) return [];
    const raw = safeGetAttribute(el, 'epub:type') || safeGetAttribute(el, 'data-epub-type') || '';
    return raw.trim().toLowerCase().split(/\s+/).filter(Boolean);
}

function toNormalizedRect(el: Element): NormalizedImageRect | undefined {
    if (typeof el.getBoundingClientRect !== 'function') return undefined;
    const rect = el.getBoundingClientRect();
    const vw = getViewportWidth();
    const vh = getViewportHeight();
    if (vw <= 1 || vh <= 1 || rect.width <= 0 || rect.height <= 0) return undefined;
    return {
        left: rect.left / vw,
        top: rect.top / vh,
        right: rect.right / vw,
        bottom: rect.bottom / vh
    };
}

function cleanFootnoteText(raw: string): string {
    return raw
        .replace(ZERO_WIDTH_RE, '')
        .replace(/\r\n?/g, '\n')
        .replace(/[ \t\f\v]+/g, ' ')
        .replace(/ *\n */g, '\n')
        .replace(/\n{3,}/g, '\n\n')
        .trim();
}

function readInlineFootnoteAttr(el: Element): string | null {
    const candidates = [
        safeGetAttribute(el, 'zy-footnote'),
        safeGetAttribute(el, 'data-wr-footernote'),
        safeGetAttribute(el, 'alt'),
        safeGetAttribute(el, 'data-footnote'),
        safeGetAttribute(el, 'data-note'),
        safeGetAttribute(el, 'title')
    ];
    for (const raw of candidates) {
        if (!raw) continue;
        const cleaned = cleanFootnoteText(raw);
        if (cleaned.length > 0 && cleaned.length <= MAX_FOOTNOTE_TEXT_LENGTH) {
            return cleaned;
        }
    }
    return null;
}

function isInlineFootnoteElement(el: Element | null): boolean {
    if (!el) return false;
    if (el.classList?.contains(FOOTNOTE_WRAP_CLASS)) return true;
    const cls = getClassString(el);
    if (INLINE_FOOTNOTE_CLASS_RE.test(cls)) return true;
    const tag = el.tagName?.toUpperCase() || '';
    if (
        tag === 'A' &&
        /(?:^|[\s_-])duokan-footnote(?:$|[\s_-])/i.test(cls) &&
        !safeGetAttribute(el, 'href')?.trim()
    ) {
        return true;
    }
    if (
        safeHasAttribute(el, 'data-footnote') ||
        safeHasAttribute(el, 'data-note') ||
        safeHasAttribute(el, 'zy-footnote') ||
        safeHasAttribute(el, 'data-wr-footernote')
    ) {
        if (tag === 'IMG' || tag === 'SPAN' || tag === 'SUP' || tag === 'A') {
            return true;
        }
    }
    return false;
}

export function isFootnoteIconElement(el: Element | null): boolean {
    if (!el) return false;
    if (el.classList?.contains('mr-footnote-icon')) return true;
    if (FOOTNOTE_ICON_CLASS_RE.test(getClassString(el))) return true;
    const parent = el.parentElement;
    if (!parent) return false;
    if (parent.classList?.contains(FOOTNOTE_WRAP_CLASS)) return true;
    if (safeGetAttribute(parent, FOOTNOTE_KIND_ATTR) === 'icon') return true;
    if (FOOTNOTE_ICON_CLASS_RE.test(getClassString(parent))) return true;
    if (parent.tagName?.toUpperCase() === 'A') {
        const parentTypes = getEpubTypeTokens(parent);
        if (parentTypes.some((t) => t === 'noteref' || t === 'biblioref' || t === 'glossref')) return true;
        const parentRole = safeGetAttribute(parent, 'role')?.toLowerCase() || '';
        if (parentRole === 'doc-noteref' || parentRole === 'doc-biblioref' || parentRole === 'doc-glossref') return true;
    }
    return false;
}

export function isFootnoteTriggerElement(target: EventTarget | null): boolean {
    if (!target || !(target instanceof Element)) return false;
    if (safeHasAttribute(target, FOOTNOTE_KIND_ATTR)) return true;
    if (typeof target.closest === 'function' && target.closest(`[${FOOTNOTE_KIND_ATTR}]`)) return true;
    return findInlineFootnoteTrigger(target) !== null;
}

export function setActiveFootnoteTrigger(el: Element | null): void {
    if (activeFootnoteTrigger === el) return;
    if (activeFootnoteTrigger) {
        activeFootnoteTrigger.classList?.remove?.(FOOTNOTE_ACTIVE_CLASS);
    }
    activeFootnoteTrigger = el;
    if (activeFootnoteTrigger) {
        activeFootnoteTrigger.classList?.add?.(FOOTNOTE_ACTIVE_CLASS);
    }
}

export function clearActiveFootnoteHighlight(): void {
    setActiveFootnoteTrigger(null);
}

export function getActiveFootnoteTrigger(): Element | null {
    return activeFootnoteTrigger;
}

function findInlineFootnoteTrigger(target: Element): { trigger: Element; text: string; label?: string } | null {
    let cur: Element | null = target;
    let depth = 0;
    while (cur && depth < 4) {
        if (isInlineFootnoteElement(cur)) {
            const text = readInlineFootnoteAttr(cur);
            if (text) {
                const isIconElement =
                    cur.tagName?.toUpperCase() === 'IMG' ||
                    cur.classList?.contains(FOOTNOTE_WRAP_CLASS) ||
                    safeGetAttribute(cur, FOOTNOTE_KIND_ATTR) === 'icon';
                const trigger =
                    cur.tagName?.toUpperCase() === 'IMG' && cur.parentElement?.classList?.contains(FOOTNOTE_WRAP_CLASS)
                        ? cur.parentElement
                        : cur;
                const rawLabel = isIconElement ? '' : cleanFootnoteText(cur.textContent || '');
                const label = rawLabel.length > 0 && rawLabel.length <= MAX_LABEL_LENGTH ? rawLabel : undefined;
                return { trigger, text, label };
            }
            const nestedImg = typeof cur.querySelector === 'function' ? cur.querySelector('img') : null;
            if (nestedImg) {
                const nestedText = readInlineFootnoteAttr(nestedImg);
                if (nestedText) {
                    return { trigger: cur, text: nestedText };
                }
            }
        }
        cur = cur.parentElement;
        depth++;
    }
    return null;
}

function isBacklinkAnchor(anchor: Element, triggerId?: string): boolean {
    const cls = getClassString(anchor);
    const epubTypes = getEpubTypeTokens(anchor);
    const role = safeGetAttribute(anchor, 'role')?.toLowerCase() || '';
    const href = safeGetAttribute(anchor, 'href')?.trim() || '';
    const pointsToTrigger = Boolean(triggerId && href === `#${triggerId}`);
    const hasBacklinkMarker =
        BACKLINK_CLASS_RE.test(cls) ||
        epubTypes.includes('backlink') ||
        role === 'doc-backlink';

    if (!pointsToTrigger && !hasBacklinkMarker) return false;

    const text = cleanFootnoteText(anchor.textContent || '');
    if (text.length === 0) return true;
    // Duokan wraps the entire footnote sentence in `<a class="duokan-footnote-link" href="#noteref_1">...</a>`;
    // only skip anchors whose text is a short backlink symbol/label rather than the footnote body.
    return text.length <= MAX_BACKLINK_TEXT_LENGTH && BACKLINK_TEXT_RE.test(text);
}

function isNumericNavListLink(anchor: Element): boolean {
    if (!NUMERIC_LINK_TEXT_RE.test(cleanFootnoteText(anchor.textContent || ''))) return false;
    let container = anchor.parentElement;
    for (let depth = 0; depth < NAV_LIST_ANCESTOR_DEPTH && container; depth++) {
        if (typeof container.querySelectorAll === 'function') {
            const links = container.querySelectorAll('a');
            let count = 0;
            for (let i = 0; i < links.length; i++) {
                if (links[i] === anchor) continue;
                if (NUMERIC_LINK_TEXT_RE.test(cleanFootnoteText(links[i].textContent || ''))) {
                    count++;
                    if (count >= NAV_LIST_SIBLING_THRESHOLD) return true;
                }
            }
        }
        container = container.parentElement;
    }
    return false;
}

function hasExplicitNoterefSemantics(anchor: Element): boolean {
    const epubTypes = getEpubTypeTokens(anchor);
    if (
        epubTypes.some((t) =>
            t === 'noteref' || t === 'biblioref' || t === 'glossref'
        )
    ) {
        return true;
    }
    const role = safeGetAttribute(anchor, 'role')?.toLowerCase() || '';
    if (role === 'doc-noteref' || role === 'doc-biblioref' || role === 'doc-glossref') return true;
    const cls = getClassString(anchor);
    if (NOTEREF_CLASS_RE.test(cls) && !BACKLINK_CLASS_RE.test(cls)) return true;
    const img = typeof anchor.querySelector === 'function' ? anchor.querySelector('img') : null;
    if (img && isFootnoteIconElement(img)) return true;
    return false;
}

function hasHeuristicNoterefShape(anchor: Element): boolean {
    if (BACKLINK_CLASS_RE.test(getClassString(anchor))) return false;
    const parentTag = anchor.parentElement?.tagName?.toUpperCase();
    if (parentTag === 'SUP' || parentTag === 'SUB') return true;
    if (typeof anchor.querySelector === 'function' && anchor.querySelector('sup, sub')) return true;
    const text = cleanFootnoteText(anchor.textContent || '');
    if (text.length > 0 && text.length <= MAX_LABEL_LENGTH && SHORT_NOTEREF_TEXT_RE.test(text)) {
        return true;
    }
    if (text.length === 0 && typeof anchor.querySelector === 'function' && anchor.querySelector('img')) {
        return true;
    }
    return false;
}

function resolveFootnoteContainer(targetEl: HTMLElement, section: HTMLElement): HTMLElement | null {
    const tag = targetEl.tagName.toUpperCase();
    const ownText = cleanFootnoteText(targetEl.textContent || '');

    if ((tag === 'A' || tag === 'SPAN') && ownText.length < 4) {
        let cur: HTMLElement | null = targetEl.parentElement;
        while (cur && cur !== section) {
            const curTag = cur.tagName.toUpperCase();
            if (curTag === 'LI' || curTag === 'ASIDE' || curTag === 'P' || curTag === 'DD' || curTag === 'DIV') {
                return cur;
            }
            cur = cur.parentElement;
        }
    }

    if (tag === 'SECTION' && targetEl === section) return null;
    return targetEl;
}

function looksLikeFootnoteTarget(
    container: HTMLElement,
    targetEl: HTMLElement,
    triggerId: string | undefined
): boolean {
    const tag = container.tagName.toUpperCase();
    if (HEADING_TAGS.has(tag)) return false;

    const elementsToCheck: (Element | null)[] = [targetEl, container, container.parentElement];
    for (const el of elementsToCheck) {
        if (!el) continue;
        const epubTypes = getEpubTypeTokens(el);
        if (
            epubTypes.some(
                (t) =>
                    t === 'footnote' ||
                    t === 'endnote' ||
                    t === 'rearnote' ||
                    t === 'note' ||
                    t === 'biblioentry' ||
                    t === 'glossdef'
            )
        ) {
            return true;
        }
        const role = safeGetAttribute(el, 'role')?.toLowerCase() || '';
        if (
            role === 'doc-footnote' ||
            role === 'doc-endnote' ||
            role === 'doc-rearnote' ||
            role === 'doc-biblioentry' ||
            role === 'doc-glossdef' ||
            role === 'note'
        ) {
            return true;
        }
        if (NOTE_TARGET_HINT_RE.test(getClassString(el)) || NOTE_TARGET_HINT_RE.test(el.id || '')) {
            return true;
        }
        if (el.tagName.toUpperCase() === 'ASIDE') {
            return true;
        }
    }

    if (triggerId) {
        const links = container.querySelectorAll('a[href]');
        for (let i = 0; i < links.length; i++) {
            const href = safeGetAttribute(links[i], 'href')?.trim();
            if (href === `#${triggerId}`) return true;
        }
    }

    return false;
}

function extractReadableText(root: Element, triggerId?: string): string {
    const parts: string[] = [];

    const walk = (node: Node): void => {
        if (node.nodeType === 3) {
            if (node.nodeValue) parts.push(node.nodeValue);
            return;
        }
        if (node.nodeType !== 1) return;
        const el = node as Element;
        const tag = el.tagName.toUpperCase();
        if (tag === 'RT' || tag === 'RP' || tag === 'SCRIPT' || tag === 'STYLE') return;
        if (tag === 'BR') {
            parts.push('\n');
            return;
        }
        if (tag === 'A' && isBacklinkAnchor(el, triggerId)) {
            return;
        }

        const isBlock = el !== root && BLOCK_TAGS.has(tag);
        if (isBlock && parts.length > 0 && !parts[parts.length - 1].endsWith('\n')) {
            parts.push('\n');
        }
        for (let child = el.firstChild; child; child = child.nextSibling) {
            walk(child);
        }
        if (isBlock && parts.length > 0 && !parts[parts.length - 1].endsWith('\n')) {
            parts.push('\n');
        }
    };

    walk(root);
    return cleanFootnoteText(parts.join(''));
}

function extractTriggerLabel(anchor: Element): string | undefined {
    const text = cleanFootnoteText(anchor.textContent || '');
    if (text.length === 0 || text.length > MAX_LABEL_LENGTH) return undefined;
    return text;
}

function classifyTextTriggerKind(text: string): 'badge' | 'phrase' {
    if (text.length <= MAX_BADGE_TEXT_LENGTH && SHORT_NOTEREF_TEXT_RE.test(text)) {
        return 'badge';
    }
    return 'phrase';
}

function resolveAnchorFootnote(anchorEl: Element, section: HTMLElement): ResolvedFootnoteHit | null {
    const rawHref = safeGetAttribute(anchorEl, 'href')?.trim() || '';
    if (!rawHref.startsWith('#') || rawHref.length <= 1) return null;

    const explicit = hasExplicitNoterefSemantics(anchorEl);
    if (!explicit && (isNumericNavListLink(anchorEl) || !hasHeuristicNoterefShape(anchorEl))) return null;

    const targetId = rawHref.slice(1);
    const targetEl = findAnchorElement(section, targetId);
    if (!targetEl || targetEl === anchorEl || targetEl.contains(anchorEl)) return null;

    const container = resolveFootnoteContainer(targetEl, section);
    if (!container || container.contains(anchorEl)) return null;

    const triggerId = anchorEl.id || anchorEl.parentElement?.id || undefined;
    if (!explicit && !looksLikeFootnoteTarget(container, targetEl, triggerId)) {
        return null;
    }

    const text = extractReadableText(container, triggerId);
    if (text.length === 0 || text.length > MAX_FOOTNOTE_TEXT_LENGTH) return null;

    const label = extractTriggerLabel(anchorEl);
    return {
        trigger: anchorEl,
        payload: {
            text,
            ...(label ? { label } : {}),
            anchorId: targetId,
            rect: toNormalizedRect(anchorEl)
        }
    };
}

export function resolveFootnoteHit(
    target: EventTarget | null,
    section: HTMLElement | null | undefined
): ResolvedFootnoteHit | null {
    if (!target || !(target instanceof Element)) return null;

    const inlineHit = findInlineFootnoteTrigger(target);
    if (inlineHit) {
        return {
            trigger: inlineHit.trigger,
            payload: {
                text: inlineHit.text,
                ...(inlineHit.label ? { label: inlineHit.label } : {}),
                rect: toNormalizedRect(inlineHit.trigger)
            }
        };
    }

    if (!section) return null;

    const anchorEl = typeof target.closest === 'function' ? target.closest('a[href]') : null;
    if (!anchorEl) return null;
    return resolveAnchorFootnote(anchorEl, section);
}

export function resolveFootnoteAtElement(
    target: EventTarget | null,
    section: HTMLElement | null | undefined
): FootnotePayload | null {
    return resolveFootnoteHit(target, section)?.payload ?? null;
}

function bindIconFallbackGuard(host: Element, img: Element): void {
    const rawSrc = safeGetAttribute(img, 'src')?.trim() || '';
    if (!rawSrc) {
        host.classList?.add?.(FOOTNOTE_FALLBACK_CLASS);
        return;
    }
    const htmlImg = img as HTMLImageElement;
    if (htmlImg.complete && htmlImg.naturalWidth === 0) {
        host.classList?.add?.(FOOTNOTE_FALLBACK_CLASS);
        return;
    }
    if (typeof img.addEventListener === 'function') {
        img.addEventListener('error', () => {
            host.classList?.add?.(FOOTNOTE_FALLBACK_CLASS);
        }, { once: true });
    }
}

/**
 * 为章节内真实可弹注的触发器打上统一语义标记：
 * - 图标型（多看 `note.gif`、微信读书 `note.png`）完整保留原书图标，并在底部添加极细强调色提示短线；
 *   仅在空 `src` 或图片加载失败时降级显示内置兜底微章；
 * - 短标号型（`[1]`、`①`、`*`）标记为轻柔无边框上标底晕，保留原编号；
 * - 词句包裹型标记为柔和主题色点状下划线。
 */
export function decorateFootnotesInSection(section: HTMLElement | null | undefined): void {
    if (!section || typeof section.querySelectorAll !== 'function') return;
    if (noFootnoteSections.has(section)) return;
    if (safeGetAttribute(section, FOOTNOTE_DECORATED_ATTR) === '1') return;
    section.setAttribute?.(FOOTNOTE_DECORATED_ATTR, '1');

    const anchors = section.querySelectorAll('a[href]');
    for (let i = 0; i < anchors.length; i++) {
        const anchor = anchors[i];
        if (!resolveAnchorFootnote(anchor, section)) continue;
        const text = cleanFootnoteText(anchor.textContent || '');
        const img = typeof anchor.querySelector === 'function' ? anchor.querySelector('img') : null;
        if (img && text.length === 0) {
            anchor.setAttribute?.(FOOTNOTE_KIND_ATTR, 'icon');
            bindIconFallbackGuard(anchor, img);
        } else {
            anchor.setAttribute?.(FOOTNOTE_KIND_ATTR, classifyTextTriggerKind(text));
        }
    }

    const inlineCandidates = section.querySelectorAll(
        'img.qqreader-footnote, img.wr-footnote, img.zhangyue-footnote, img.epub-footnote, [zy-footnote], [data-wr-footernote], [class*="qqreader-footnote"], [class*="wr-footnote"], [class*="zhangyue-footnote"], [class*="epub-footnote"], [class*="reader_footer_note"], [class*="js_readerFooterNote"], [data-footnote], [data-note], a.duokan-footnote:not([href])'
    );
    for (let i = 0; i < inlineCandidates.length; i++) {
        const el = inlineCandidates[i];
        if (el.classList?.contains(FOOTNOTE_WRAP_CLASS) || safeHasAttribute(el, FOOTNOTE_KIND_ATTR)) continue;
        if (typeof el.closest === 'function' && el.closest(`[${FOOTNOTE_KIND_ATTR}]`)) continue;

        const noteText =
            readInlineFootnoteAttr(el) ??
            (typeof el.querySelector === 'function'
                ? (() => {
                      const nestedImg = el.querySelector('img');
                      return nestedImg ? readInlineFootnoteAttr(nestedImg) : null;
                  })()
                : null);
        if (!noteText) continue;

        if (el.tagName?.toUpperCase() === 'IMG') {
            if (el.parentElement?.classList?.contains(FOOTNOTE_WRAP_CLASS)) continue;

            const ownerDoc = el.ownerDocument ?? (typeof document !== 'undefined' ? document : null);
            const parent = el.parentNode;
            if (!ownerDoc || typeof ownerDoc.createElement !== 'function' || !parent) continue;

            const wrap = ownerDoc.createElement('span');
            wrap.className = FOOTNOTE_WRAP_CLASS;
            wrap.setAttribute(FOOTNOTE_KIND_ATTR, 'icon');
            wrap.setAttribute('data-footnote', noteText);
            wrap.setAttribute('role', 'button');
            wrap.setAttribute('aria-label', 'Note');
            parent.insertBefore(wrap, el);
            wrap.appendChild(el);
            bindIconFallbackGuard(wrap, el);
        } else {
            const text = cleanFootnoteText(el.textContent || '');
            const img = typeof el.querySelector === 'function' ? el.querySelector('img') : null;
            if (img && text.length === 0) {
                el.setAttribute?.(FOOTNOTE_KIND_ATTR, 'icon');
                bindIconFallbackGuard(el, img);
            } else if (text.length === 0) {
                el.setAttribute?.(FOOTNOTE_KIND_ATTR, 'icon');
                el.classList?.add?.(FOOTNOTE_FALLBACK_CLASS);
            } else {
                el.setAttribute?.(FOOTNOTE_KIND_ATTR, classifyTextTriggerKind(text));
            }
        }
    }
}

function pointToRectDistance(x: number, y: number, rect: DOMRect): number {
    const dx = x < rect.left ? rect.left - x : (x > rect.right ? x - rect.right : 0);
    const dy = y < rect.top ? rect.top - y : (y > rect.bottom ? y - rect.bottom : 0);
    return Math.hypot(dx, dy);
}

/**
 * 在手指轻点偏离小注标边缘时，按半径吸附当前章节内最近的弹注触发器，减少误翻页。
 */
export function findNearestFootnoteTriggerAtPoint(
    clientX: number,
    clientY: number,
    section: HTMLElement | null | undefined,
    radiusPx: number = DEFAULT_FOOTNOTE_SNAP_RADIUS_PX
): Element | null {
    if (!section || noFootnoteSections.has(section) || typeof section.querySelectorAll !== 'function' || radiusPx <= 0) {
        return null;
    }
    const triggers = section.querySelectorAll(`[${FOOTNOTE_KIND_ATTR}]`);
    let nearest: Element | null = null;
    let bestDist = radiusPx;

    for (let i = 0; i < triggers.length; i++) {
        const trigger = triggers[i];
        if (typeof trigger.getBoundingClientRect !== 'function') continue;
        const rect = trigger.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) continue;
        const dist = pointToRectDistance(clientX, clientY, rect);
        if (dist <= bestDist) {
            bestDist = dist;
            nearest = trigger;
        }
    }
    return nearest;
}
