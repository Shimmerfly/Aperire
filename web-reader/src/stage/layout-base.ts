import type {
    StageEntry,
    LayoutEngine,
    TurnPageContext,
    LayoutEngineCallbacks,
    LayoutMetrics
} from './types';
import type { SearchMatchAnchor } from '../search-highlight';
import { resolveChapterIndexFromSection, extractBlockSnippet } from '../utils';

/**
 * PagedLayout 与 ScrollLayout 的共享轻量底座：
 * 收拢 metrics 脏标记缓存、段落块缓存、摘要缓存与进度上报骨架。
 */
export abstract class BaseLayoutEngine implements LayoutEngine {
    protected callbacks?: LayoutEngineCallbacks;
    protected currentSection: HTMLElement | null = null;
    protected cachedBlocks: HTMLElement[] = [];
    protected lastVisibleBlockIndex = 0;
    protected isDirty = true;
    protected metrics: LayoutMetrics = {
        viewportWidth: 1,
        viewportHeight: 1,
        totalExtent: 1,
        maxScroll: 0,
        totalPages: 1,
        step: 1
    };

    private cachedSnippetSection: HTMLElement | null = null;
    private cachedSnippetBlockIndex = -1;
    private cachedSnippet = '';

    setCallbacks(callbacks: LayoutEngineCallbacks): void {
        this.callbacks = callbacks;
    }

    markDirty(): void {
        this.isDirty = true;
    }

    getMetrics(): LayoutMetrics {
        if (this.isDirty) {
            this.measureMetrics();
        }
        return this.metrics;
    }

    updateMetrics(section?: HTMLElement): LayoutMetrics {
        return this.measureMetrics(section);
    }

    getCachedBlocks(): readonly HTMLElement[] {
        return this.cachedBlocks;
    }

    protected resetSnippetCache(): void {
        this.cachedSnippetSection = null;
        this.cachedSnippetBlockIndex = -1;
        this.cachedSnippet = '';
    }

    protected resolveSnippet(section: HTMLElement | null, blockIndex: number): string {
        if (this.cachedSnippetSection === section && this.cachedSnippetBlockIndex === blockIndex) {
            return this.cachedSnippet;
        }
        const snippet = extractBlockSnippet(
            this.cachedBlocks.length > 0 ? this.cachedBlocks : section,
            blockIndex,
            72,
            section
        );
        this.cachedSnippetSection = section;
        this.cachedSnippetBlockIndex = blockIndex;
        this.cachedSnippet = snippet;
        return snippet;
    }

    protected emitProgress(
        logTag: string,
        current: number,
        max: number,
        blockIndex: number | undefined,
        section: HTMLElement | null | undefined,
        chapterIndex: number | undefined,
        immediate: boolean | undefined,
        computePagination: (
            offset: number,
            maxArg: number,
            metrics: LayoutMetrics
        ) => { percent: number; currentPage: number; totalPages: number }
    ): void {
        if (this.callbacks?.shouldEmitProgress && !this.callbacks.shouldEmitProgress()) {
            return;
        }
        const targetSection = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const resolvedChapterIndex = resolveChapterIndexFromSection(targetSection, chapterIndex);
        if (resolvedChapterIndex === undefined) {
            console.warn(`[${logTag}] reportProgress: missing valid chapterIndex, dropped`);
            return;
        }

        let resolvedBlockIndex = blockIndex;
        if (resolvedBlockIndex === undefined && targetSection) {
            resolvedBlockIndex = this.getVisibleBlockIndex(targetSection);
        } else if (resolvedBlockIndex !== undefined) {
            this.lastVisibleBlockIndex = resolvedBlockIndex;
        }

        const { percent, currentPage, totalPages } = computePagination(current, max, this.getMetrics());
        const snippet = this.resolveSnippet(targetSection, resolvedBlockIndex ?? 0);

        this.callbacks?.onProgress({
            percent,
            blockIndex: resolvedBlockIndex ?? 0,
            chapterIndex: resolvedChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        }, immediate);
    }

    abstract measureMetrics(section?: HTMLElement): LayoutMetrics;
    abstract mount(entry: StageEntry): void;
    abstract getVisibleBlockIndex(section?: HTMLElement): number;
    abstract scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress?: number,
        initialBlockIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null,
        targetAnchor?: string
    ): void;
    abstract restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null,
        targetAnchor?: string
    ): void;
    abstract checkScrollState(currentChapterIndex: number, immediate?: boolean): void;
    abstract reportProgress(
        current: number,
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number,
        immediate?: boolean
    ): void;
    abstract turnNextPage(context: TurnPageContext): void;
    abstract turnPrevPage(context: TurnPageContext): void;
    abstract seekInChapter(progress: number, page: number | undefined, report: boolean): void;
    abstract scrollToBlock(blockIndex: number): void;
    abstract scrollToEnd(): void;
}
