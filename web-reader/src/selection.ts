import { Bridge } from './bridge';
import { closestBlock, queryBlocks, scheduleFrame, cancelFrame, type FrameHandle } from './utils';

const SCROLL_DEBOUNCE_MS = 120;

let selectionActive = false;
let scrollDebounceTimer: ReturnType<typeof setTimeout> | null = null;
let syncRafHandle: FrameHandle | null = null;
let isCurrentlyScrolling = false;
let selectionEpoch = 0;
let activeCleanup: (() => void) | null = null;

function cancelPendingSync(): void {
    if (scrollDebounceTimer !== null) {
        clearTimeout(scrollDebounceTimer);
        scrollDebounceTimer = null;
    }
    cancelFrame(syncRafHandle);
    syncRafHandle = null;
    isCurrentlyScrolling = false;
}

function hasPendingOrActiveState(): boolean {
    return selectionActive || scrollDebounceTimer !== null || syncRafHandle !== null || isCurrentlyScrolling;
}

function deactivateSelection(notifyBridge: boolean): void {
    selectionEpoch += 1;
    selectionActive = false;
    cancelPendingSync();
    if (notifyBridge) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
    }
}

export function isSelectionActive(): boolean {
    return selectionActive;
}

/**
 * 强清选区并作废所有待执行的防抖定时器与 rAF 回调。
 * 先推进 selectionEpoch 并复位内部状态再移除 DOM Range，防止同步 selectionchange 回调重入。
 */
export function clearSelection(): void {
    const shouldNotify = hasPendingOrActiveState();
    deactivateSelection(false);

    if (typeof window !== 'undefined' && typeof window.getSelection === 'function') {
        window.getSelection()?.removeAllRanges();
    }

    if (shouldNotify) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', { active: false });
    }
}

function findBlockIndex(node: Node | null): { blockIndex: number; blockElement: HTMLElement | null } {
    if (!node) return { blockIndex: 0, blockElement: null };
    const el = (typeof Element !== 'undefined' && node instanceof Element) ? node : node.parentElement;
    if (!el || typeof el.closest !== 'function') return { blockIndex: 0, blockElement: null };

    const block = closestBlock(el);
    if (!block) return { blockIndex: 0, blockElement: null };

    const section = block.closest('section.mr-chapter') || (typeof document !== 'undefined' ? document.body : null);
    if (!section || typeof section.querySelectorAll !== 'function') {
        return { blockIndex: 0, blockElement: block };
    }
    const blocks = queryBlocks(section);
    for (let i = 0; i < blocks.length; i++) {
        if (blocks[i] === block) {
            return { blockIndex: i, blockElement: block };
        }
    }
    return { blockIndex: 0, blockElement: block };
}

export interface QuoteAnchor {
    blockIndex: number;
    startOffset: number;
    endOffset: number;
    chapterStartOffset?: number;
    chapterEndOffset?: number;
    isCrossBlock?: boolean;
    textPrefix?: string;
    textExact: string;
    textSuffix?: string;
}

const CONTEXT_SNIPPET_LENGTH = 32;
const SKIPPED_TEXT_PARENT_TAGS = new Set(['SCRIPT', 'STYLE', 'RT', 'RP']);

function shouldSkipTextNode(node: Node): boolean {
    let cur: Element | null = node.parentElement;
    while (cur) {
        const tag = cur.tagName?.toUpperCase();
        if (tag && SKIPPED_TEXT_PARENT_TAGS.has(tag)) return true;
        if (cur.classList?.contains('mr-footnote-hidden')) return true;
        if (cur.getAttribute?.('data-mr-user-footnote-node') === '1' && cur.getAttribute?.('data-mr-footnote') === 'icon') {
            return true;
        }
        cur = cur.parentElement;
    }
    return false;
}

function collectChapterTextNodes(section: Element): Array<{ node: Node; text: string; start: number; end: number }> {
    const entries: Array<{ node: Node; text: string; start: number; end: number }> = [];
    let cursor = 0;

    const walk = (node: Node): void => {
        if (node.nodeType === 3) {
            const text = node.nodeValue || '';
            if (text.length > 0 && !shouldSkipTextNode(node)) {
                entries.push({ node, text, start: cursor, end: cursor + text.length });
                cursor += text.length;
            }
            return;
        }
        if (node.nodeType !== 1) return;
        const el = node as Element;
        const tag = el.tagName?.toUpperCase();
        if (tag && SKIPPED_TEXT_PARENT_TAGS.has(tag)) return;
        if (el.classList?.contains('mr-footnote-hidden')) return;
        if (el.getAttribute?.('data-mr-user-footnote-node') === '1' && el.getAttribute?.('data-mr-footnote') === 'icon') {
            return;
        }
        for (let child = el.firstChild; child; child = child.nextSibling) {
            walk(child);
        }
    };

    walk(section);
    return entries;
}

function resolveBoundaryOffset(
    entries: Array<{ node: Node; text: string; start: number; end: number }>,
    container: Node | null | undefined,
    offset: number
): number | null {
    if (!container) return null;
    if (container.nodeType === 3) {
        const hit = entries.find((entry) => entry.node === container);
        if (!hit) return null;
        return hit.start + Math.max(0, Math.min(offset, hit.text.length));
    }
    const childCount = container.childNodes?.length ?? 0;
    const clampedIdx = Math.max(0, Math.min(offset, childCount));
    if (clampedIdx < childCount) {
        const targetChild = container.childNodes[clampedIdx];
        const hit = entries.find((entry) => targetChild === entry.node || (typeof targetChild.contains === 'function' && targetChild.contains(entry.node)));
        if (hit) return hit.start;
    }
    for (let i = clampedIdx - 1; i >= 0; i--) {
        const prevChild = container.childNodes[i];
        for (let j = entries.length - 1; j >= 0; j--) {
            const entry = entries[j];
            if (prevChild === entry.node || (typeof prevChild.contains === 'function' && prevChild.contains(entry.node))) {
                return entry.end;
            }
        }
    }
    return null;
}

function extractQuoteAnchor(range: Range, exactText: string): QuoteAnchor {
    const { blockIndex, blockElement } = findBlockIndex(range.startContainer);
    const { blockElement: endBlockElement } = findBlockIndex(range.endContainer);
    const isCrossBlock = Boolean(blockElement && endBlockElement && blockElement !== endBlockElement);

    let startOffset = range.startOffset;
    let endOffset = range.endOffset;
    let textPrefix = '';
    let textSuffix = '';
    let chapterStartOffset: number | undefined;
    let chapterEndOffset: number | undefined;

    const section = blockElement?.closest?.('section.mr-chapter') ||
        (range.startContainer instanceof Element ? range.startContainer.closest?.('section.mr-chapter') : range.startContainer?.parentElement?.closest?.('section.mr-chapter')) ||
        null;

    if (section) {
        const entries = collectChapterTextNodes(section);
        const startPos = resolveBoundaryOffset(entries, range.startContainer, range.startOffset);
        const endPos = resolveBoundaryOffset(entries, range.endContainer, range.endOffset);
        if (startPos !== null && endPos !== null && endPos >= startPos) {
            chapterStartOffset = startPos;
            chapterEndOffset = endPos;
            const fullChapterText = entries.map((e) => e.text).join('');
            textPrefix = fullChapterText.substring(Math.max(0, startPos - CONTEXT_SNIPPET_LENGTH), startPos);
            textSuffix = fullChapterText.substring(endPos, Math.min(fullChapterText.length, endPos + CONTEXT_SNIPPET_LENGTH));
        }
    }

    if (blockElement) {
        const fullBlockText = blockElement.textContent || '';
        const exactIndex = fullBlockText.indexOf(exactText);
        if (exactIndex >= 0) {
            startOffset = exactIndex;
            endOffset = exactIndex + exactText.length;
            if (!textPrefix) {
                textPrefix = fullBlockText.substring(Math.max(0, exactIndex - 16), exactIndex);
            }
            if (!textSuffix) {
                textSuffix = fullBlockText.substring(endOffset, Math.min(fullBlockText.length, endOffset + 16));
            }
        }
    }

    return {
        blockIndex,
        startOffset,
        endOffset,
        ...(chapterStartOffset !== undefined ? { chapterStartOffset } : {}),
        ...(chapterEndOffset !== undefined ? { chapterEndOffset } : {}),
        ...(isCrossBlock ? { isCrossBlock } : {}),
        textPrefix: textPrefix || undefined,
        textExact: exactText,
        textSuffix: textSuffix || undefined,
    };
}

export function syncSelectionCoordinates(isScrolling = false): void {
    if (typeof window === 'undefined' || typeof window.getSelection !== 'function') return;
    const sel = window.getSelection();
    if (!sel || sel.isCollapsed || sel.rangeCount === 0) {
        if (hasPendingOrActiveState()) deactivateSelection(true);
        return;
    }

    const text = sel.toString().trim();
    if (!text) {
        if (hasPendingOrActiveState()) deactivateSelection(true);
        return;
    }

    selectionActive = true;

    if (isScrolling) {
        Bridge.sendEvent('TEXT_SELECTION_CHANGED', {
            active: true,
            isScrolling: true,
            selectedText: text
        });
        return;
    }

    const range = sel.getRangeAt(0);
    const rect = range.getBoundingClientRect();
    const clientRects = typeof range.getClientRects === 'function' ? range.getClientRects() : [];
    const firstLine = clientRects.length > 0 ? clientRects[0] : rect;
    const lastLine = clientRects.length > 0 ? clientRects[clientRects.length - 1] : rect;
    const dpr = window.devicePixelRatio || 1;

    Bridge.sendEvent('TEXT_SELECTION_CHANGED', {
        active: true,
        isScrolling: false,
        selectedText: text,
        rect: {
            left: rect.left * dpr,
            top: rect.top * dpr,
            right: rect.right * dpr,
            bottom: rect.bottom * dpr,
            width: rect.width * dpr,
            height: rect.height * dpr,
            firstLineTop: firstLine.top * dpr,
            firstLineBottom: firstLine.bottom * dpr,
            lastLineTop: lastLine.top * dpr,
            lastLineBottom: lastLine.bottom * dpr,
        },
        anchor: extractQuoteAnchor(range, text)
    });
}

export function destroySelection(): void {
    if (activeCleanup) {
        activeCleanup();
    } else {
        clearSelection();
    }
}

export function initSelection(): () => void {
    destroySelection();
    if (typeof document === 'undefined') return () => {};

    const onSelectionChange = (): void => {
        if (!isCurrentlyScrolling) syncSelectionCoordinates(false);
    };

    const onScroll = (): void => {
        if (!selectionActive) return;

        if (!isCurrentlyScrolling) {
            isCurrentlyScrolling = true;
            syncSelectionCoordinates(true);
            if (!selectionActive) return;
        }

        if (scrollDebounceTimer !== null) {
            clearTimeout(scrollDebounceTimer);
            scrollDebounceTimer = null;
        }
        cancelFrame(syncRafHandle);
        syncRafHandle = null;

        const epoch = selectionEpoch;
        scrollDebounceTimer = setTimeout(() => {
            scrollDebounceTimer = null;
            if (epoch !== selectionEpoch || !selectionActive) {
                isCurrentlyScrolling = false;
                return;
            }
            isCurrentlyScrolling = false;
            syncRafHandle = scheduleFrame(() => {
                syncRafHandle = null;
                if (epoch === selectionEpoch && selectionActive) {
                    syncSelectionCoordinates(false);
                }
            });
        }, SCROLL_DEBOUNCE_MS);
    };

    const onPointerRelease = (): void => {
        if (!selectionActive || isCurrentlyScrolling) return;
        cancelFrame(syncRafHandle);
        const epoch = selectionEpoch;
        syncRafHandle = scheduleFrame(() => {
            syncRafHandle = null;
            if (epoch === selectionEpoch && selectionActive && !isCurrentlyScrolling) {
                syncSelectionCoordinates(false);
            }
        });
    };

    if (typeof document.addEventListener === 'function') {
        document.addEventListener('selectionchange', onSelectionChange);
        document.addEventListener('touchend', onPointerRelease, { passive: true });
        document.addEventListener('mouseup', onPointerRelease, { passive: true });
    }
    if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
        window.addEventListener('scroll', onScroll, { passive: true });
    }

    const cleanup = (): void => {
        if (activeCleanup !== cleanup) return;
        activeCleanup = null;
        if (typeof document !== 'undefined' && typeof document.removeEventListener === 'function') {
            document.removeEventListener('selectionchange', onSelectionChange);
            document.removeEventListener('touchend', onPointerRelease);
            document.removeEventListener('mouseup', onPointerRelease);
        }
        if (typeof window !== 'undefined' && typeof window.removeEventListener === 'function') {
            window.removeEventListener('scroll', onScroll);
        }
        clearSelection();
    };
    activeCleanup = cleanup;

    return cleanup;
}
