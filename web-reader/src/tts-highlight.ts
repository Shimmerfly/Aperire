import { queryBlocks, getElementFirstRect } from './utils';
import { buildBlockTextModel, supportsCustomHighlightApi } from './search-highlight';

export interface TtsHighlightTarget {
    chapterIndex: number;
    blockIndex: number;
    startOffset: number;
    endOffset: number;
    autoScroll: boolean;
}

export interface TtsHighlightAnchor {
    blockIndex: number;
    getClientRect: () => DOMRect | null;
}

const TTS_HIGHLIGHT_NAME = 'mr-tts-active';

export function clearTtsHighlight(): void {
    if (supportsCustomHighlightApi()) {
        CSS.highlights.delete(TTS_HIGHLIGHT_NAME);
    }
}

export function applyTtsHighlightToSection(
    section: HTMLElement | null | undefined,
    chapterIndex: number,
    target: TtsHighlightTarget | null | undefined,
    cachedBlocks?: readonly HTMLElement[]
): TtsHighlightAnchor | null {
    clearTtsHighlight();

    if (
        !section ||
        !target ||
        !supportsCustomHighlightApi() ||
        target.chapterIndex !== chapterIndex ||
        target.blockIndex < 0 ||
        target.endOffset <= target.startOffset
    ) {
        return null;
    }

    const blocks = cachedBlocks && cachedBlocks.length > 0
        ? cachedBlocks
        : queryBlocks(section);
    if (target.blockIndex >= blocks.length) return null;

    const blockSet = new Set(blocks);
    const model = buildBlockTextModel(blocks[target.blockIndex], blockSet);
    if (!model || model.normalized.length === 0) return null;

    const start = Math.max(0, Math.min(target.startOffset, model.normalized.length - 1));
    const end = Math.max(start + 1, Math.min(target.endOffset, model.normalized.length));
    const range = model.locateRange(start, end);
    if (!range) return null;

    CSS.highlights.set(TTS_HIGHLIGHT_NAME, new Highlight(range));
    return {
        blockIndex: target.blockIndex,
        getClientRect: () => getElementFirstRect(range)
    };
}
