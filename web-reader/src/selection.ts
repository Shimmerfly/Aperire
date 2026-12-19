import { Bridge } from './bridge';
import { BLOCK_SELECTOR, scheduleFrame, cancelFrame, type FrameHandle } from './utils';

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

    const block = el.closest<HTMLElement>(BLOCK_SELECTOR);
    if (!block) return { blockIndex: 0, blockElement: null };

    const section = block.closest('section.mr-chapter') || (typeof document !== 'undefined' ? document.body : null);
    if (!section || typeof section.querySelectorAll !== 'function') {
        return { blockIndex: 0, blockElement: block };
    }
    const blocks = section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR);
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
    textPrefix?: string;
    textExact: string;
    textSuffix?: string;
}

function extractQuoteAnchor(range: Range, exactText: string): QuoteAnchor {
    const { blockIndex, blockElement } = findBlockIndex(range.startContainer);
    let startOffset = range.startOffset;
    let endOffset = range.endOffset;
    let textPrefix = '';
    let textSuffix = '';

    if (blockElement) {
        const fullBlockText = blockElement.textContent || '';
        const exactIndex = fullBlockText.indexOf(exactText);
        if (exactIndex >= 0) {
            startOffset = exactIndex;
            endOffset = exactIndex + exactText.length;
            textPrefix = fullBlockText.substring(Math.max(0, exactIndex - 16), exactIndex);
            textSuffix = fullBlockText.substring(endOffset, Math.min(fullBlockText.length, endOffset + 16));
        }
    }

    return {
        blockIndex,
        startOffset,
        endOffset,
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
