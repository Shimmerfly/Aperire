import type { StageEntry, TurnPageContext, LayoutMetrics } from './types';
import { BaseLayoutEngine } from './layout-base';
import type { SearchMatchAnchor } from '../search-highlight';
import { JUMP_TO_END_SENTINEL, LAYOUT_MANAGED_CLASSES } from '../types';
import {
    getPageTurnAnimation,
    getPagedColumnMode,
    getPagedColumnTurnStep,
    isVerticalWriting,
    isRtlProgression,
    resolvePagedColumnCount
} from '../store';
import {
    syncBodyClasses,
    resolveChapterIndexFromSection,
    findFirstVisibleBlock,
    findImageElementByPath,
    findAnchorElement,
    getElementFirstRect,
    getViewportWidth,
    getViewportHeight,
    queryBlocks,
    scheduleFrame,
    cancelFrame,
    type FrameHandle,
    type VisibleBlock
} from '../utils';
import {
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
    cancelActiveAnimations,
    applyDragFollow,
    computeTransitionDuration
} from '../motion';

export const PAGED_COLUMN_GAP = 16;
export const PAGED_DOUBLE_COLUMN_GAP = 32;

export function computePagedPagination(
    currentOffset: number,
    totalExtent: number,
    pageStep: number
): { percent: number; currentPage: number; totalPages: number } {
    const step = Math.max(1, pageStep);
    const maxScroll = Math.max(0, totalExtent - step);
    const clamped = Math.min(maxScroll, Math.max(0, Number.isFinite(currentOffset) ? currentOffset : 0));
    const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clamped / maxScroll)) : 0.0;
    const totalPages = Math.max(1, Math.ceil((totalExtent - 2) / step));
    const currentPage = Math.min(totalPages, Math.max(1, Math.round(clamped / step) + 1));

    return { percent, currentPage, totalPages };
}

export function findPagedVisibleBlock(
    containerOrBlocks: HTMLElement | readonly HTMLElement[],
    viewportSize?: number,
    vertical: boolean = isVerticalWriting(),
    horizontalRtl: boolean = !vertical && isRtlProgression()
): VisibleBlock | null {
    const resolvedViewport = viewportSize ?? (vertical ? getViewportHeight() : getViewportWidth());
    return findFirstVisibleBlock(
        containerOrBlocks,
        vertical
            ? (rect) => rect.bottom > 20
            : horizontalRtl
                ? (rect) => rect.left < resolvedViewport - 20
                : (rect) => rect.right > 20
    );
}

export type AnimationPhase =
    | { readonly kind: 'idle'; readonly generation: number }
    | { readonly kind: 'animating'; readonly generation: number };

function resolveColumnLayout(vw: number, vertical: boolean): {
    columnCount: 1 | 2;
    gap: number;
    columnStride: number;
} {
    const columnCount = resolvePagedColumnCount(getPagedColumnMode(), vw, vertical);
    const gap = columnCount === 2 ? PAGED_DOUBLE_COLUMN_GAP : PAGED_COLUMN_GAP;
    const columnWidth = columnCount === 2 ? Math.max(1, (vw - gap) / 2) : vw;
    return { columnCount, gap, columnStride: columnWidth + gap };
}

/**
 * PagedLayout - 纯变换无滚动多栏分页引擎
 * 以 currentOffsetX 与 section.style.transform 为唯一坐标事实来源 (SSOT)
 */
export class PagedLayout extends BaseLayoutEngine {
    private animationGeneration = 0;
    private animationPhase: AnimationPhase = { kind: 'idle', generation: 0 };
    private blocksSection: HTMLElement | null = null;
    private currentOffsetX = 0;
    private deferredBlockSyncRaf: FrameHandle | null = null;

    private getStageElement(): HTMLElement {
        if (this.currentSection) return this.currentSection;
        if (typeof document !== 'undefined' && typeof document.querySelector === 'function') {
            return document.querySelector<HTMLElement>('section.mr-chapter') || document.body || ({ style: {} } as HTMLElement);
        }
        return { style: {} } as HTMLElement;
    }

    private cancelDeferredBlockSync(): void {
        if (this.deferredBlockSyncRaf) {
            cancelFrame(this.deferredBlockSyncRaf);
            this.deferredBlockSyncRaf = null;
        }
    }

    private scheduleDeferredBlockSync(generation: number, committedOffsetX: number, maxScroll: number): void {
        this.cancelDeferredBlockSync();
        this.deferredBlockSyncRaf = scheduleFrame(() => {
            this.deferredBlockSyncRaf = null;
            if (!this.isCurrentGeneration(generation) || !this.currentSection) return;
            const prevBlock = this.lastVisibleBlockIndex;
            const resolvedBlock = this.getVisibleBlockIndex(this.currentSection);
            if (resolvedBlock !== prevBlock) {
                this.reportProgress(committedOffsetX, maxScroll, resolvedBlock, this.currentSection, undefined, false);
            }
        });
    }

    private bumpAnimationGeneration(): number {
        this.cancelDeferredBlockSync();
        this.animationGeneration += 1;
        this.animationPhase = { kind: 'idle', generation: this.animationGeneration };
        return this.animationGeneration;
    }

    private isCurrentGeneration(generation: number): boolean {
        return generation === this.animationGeneration;
    }

    private setPhaseIfCurrent(kind: 'idle' | 'animating', generation: number): void {
        if (this.isCurrentGeneration(generation)) {
            this.animationPhase = { kind, generation };
        }
    }

    setIsAnimating(val: boolean): void {
        this.animationGeneration += 1;
        this.animationPhase = { kind: val ? 'animating' : 'idle', generation: this.animationGeneration };
    }

    getIsAnimating(): boolean {
        return this.animationPhase.kind === 'animating';
    }

    getAnimationGeneration(): number {
        return this.animationGeneration;
    }

    getAnimationPhase(): AnimationPhase {
        return this.animationPhase;
    }

    getCurrentOffsetX(): number {
        return this.currentOffsetX;
    }

    getBaseTranslate(offset: number = this.currentOffsetX): { tx: number; ty: number } {
        if (isVerticalWriting()) return { tx: 0, ty: -offset };
        return { tx: isRtlProgression() ? offset : -offset, ty: 0 };
    }

    isAtBoundary(forward: boolean): boolean {
        const { maxScroll } = this.getMetrics();
        const offset = this.getCurrentOffsetX();
        return forward ? offset >= maxScroll - 5 : offset <= 5;
    }

    private applyStageOffset(offset: number): void {
        this.bumpAnimationGeneration();
        const clamped = Math.min(this.metrics.maxScroll, Math.max(0, Number.isFinite(offset) ? offset : 0));
        this.currentOffsetX = clamped;
        const { tx, ty } = this.getBaseTranslate(clamped);
        resetAnimationLayers(this.getStageElement(), tx, ty);
    }

    private ensureBlocksCached(sec: HTMLElement): void {
        if (this.blocksSection === sec) return;
        this.cachedBlocks = queryBlocks(sec);
        this.blocksSection = sec;
    }

    measureMetrics(section?: HTMLElement): LayoutMetrics {
        const sec = section || this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');
        const vw = Math.max(1, getViewportWidth());
        const vh = Math.max(1, getViewportHeight());
        const vertical = isVerticalWriting();
        const { columnCount, gap, columnStride } = resolveColumnLayout(vw, vertical);
        if (sec) {
            this.currentSection = sec;
            this.ensureBlocksCached(sec);
        }
        const primaryViewport = vertical ? vh : vw;
        const rawExtent = vertical
            ? (sec?.scrollHeight || document.documentElement?.scrollHeight || document.body?.scrollHeight || vh)
            : (sec?.scrollWidth || document.documentElement?.scrollWidth || document.body?.scrollWidth || vw);
        const totalExtentRaw = Math.max(primaryViewport, rawExtent);
        const isSingleColumnStep = !vertical && columnCount === 2 && getPagedColumnTurnStep() === 'column';
        const step = isSingleColumnStep ? columnStride : primaryViewport + gap;
        const totalPages = isSingleColumnStep
            ? Math.max(1, Math.ceil((totalExtentRaw + gap - 2) / columnStride) - 1)
            : Math.max(1, Math.ceil((totalExtentRaw + gap - 2) / step));
        const maxScroll = Math.max(0, (totalPages - 1) * step);

        this.metrics = {
            viewportWidth: vw,
            viewportHeight: vh,
            totalExtent: maxScroll + step,
            maxScroll,
            totalPages,
            step
        };
        this.isDirty = false;

        if (this.currentOffsetX > maxScroll) {
            this.applyStageOffset(maxScroll);
        } else if (this.currentOffsetX > 0 && step > 0) {
            const alignedOffset = Math.min(totalPages - 1, Math.round(this.currentOffsetX / step)) * step;
            if (alignedOffset !== this.currentOffsetX) {
                this.applyStageOffset(alignedOffset);
            }
        }
        return this.metrics;
    }

    mount(entry: StageEntry): void {
        const prevSection = this.currentSection;
        this.bumpAnimationGeneration();
        if (prevSection && prevSection !== entry.section) {
            cancelActiveAnimations(prevSection);
        }
        this.currentSection = entry.section;
        this.currentOffsetX = 0;
        syncBodyClasses(entry.newBodyClasses, LAYOUT_MANAGED_CLASSES);
        this.blocksSection = null;
        this.ensureBlocksCached(entry.section);
        resetAnimationLayers(entry.section, 0, 0);
        this.lastVisibleBlockIndex = 0;
        this.resetSnippetCache();
        this.markDirty();
    }

    getVisibleBlockIndex(section?: HTMLElement): number {
        const sec = section || this.currentSection;
        if (!sec) return this.lastVisibleBlockIndex;
        const blocks = this.cachedBlocks.length > 0 ? this.cachedBlocks : sec;
        const vertical = isVerticalWriting();
        const idx = findPagedVisibleBlock(
            blocks,
            vertical ? this.metrics.viewportHeight : this.metrics.viewportWidth,
            vertical,
            !vertical && isRtlProgression()
        )?.index ?? 0;
        this.lastVisibleBlockIndex = idx;
        return idx;
    }

    private resolvePageOffsetForRect(rect: DOMRect, step: number, maxScroll: number): number {
        const vertical = isVerticalWriting();
        const axisStart = vertical
            ? rect.top
            : (isRtlProgression() ? (this.metrics.viewportWidth - rect.right) : rect.left);
        const targetPage = Math.max(0, Math.floor((axisStart + this.currentOffsetX + 2) / step));
        return Math.min(maxScroll, targetPage * step);
    }

    scrollToBlock(blockIndex: number): void {
        const { step, maxScroll } = this.getMetrics();
        if (blockIndex < 0 || (this.cachedBlocks.length > 0 && blockIndex >= this.cachedBlocks.length)) {
            return;
        }
        const targetOffset = (blockIndex === 0 || this.cachedBlocks.length === 0)
            ? 0
            : this.resolvePageOffsetForRect(this.cachedBlocks[blockIndex].getBoundingClientRect(), step, maxScroll);
        this.applyStageOffset(targetOffset);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, undefined, true);
    }

    seekInChapter(progress: number, page: number | undefined, report: boolean): void {
        this.bumpAnimationGeneration();
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedProgress = Math.min(1, Math.max(0, Number.isFinite(progress) ? progress : 0));
        const targetOffset = typeof page === 'number' && Number.isFinite(page) && page >= 1
            ? Math.min(maxScroll, Math.max(0, (Math.min(totalPages, Math.round(page)) - 1) * step))
            : Math.min(maxScroll, Math.max(0, Math.round(clampedProgress * Math.max(0, totalPages - 1)) * step));
        this.applyStageOffset(targetOffset);
        if (report) {
            const blockIdx = this.getVisibleBlockIndex();
            this.lastVisibleBlockIndex = blockIdx;
            this.reportProgress(targetOffset, maxScroll, blockIdx, this.currentSection, undefined, true);
        }
    }

    ensureRectVisible(rect: DOMRect, blockIndex: number, chapterIndex: number): void {
        const { step, maxScroll } = this.getMetrics();
        if (step <= 0) return;
        const targetOffset = this.resolvePageOffsetForRect(rect, step, maxScroll);
        if (Math.abs(targetOffset - this.currentOffsetX) < 1) return;
        this.applyStageOffset(targetOffset);
        this.lastVisibleBlockIndex = blockIndex;
        this.reportProgress(targetOffset, maxScroll, blockIndex, this.currentSection, chapterIndex, true);
    }

    scrollToChapter(
        section: HTMLElement,
        toEnd: boolean,
        initialProgress: number = 0,
        initialBlockIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null,
        targetAnchor?: string
    ): void {
        this.bumpAnimationGeneration();
        const { maxScroll } = this.measureMetrics(section);
        const validChIdx = resolveChapterIndexFromSection(section);

        if (toEnd) {
            this.applyStageOffset(maxScroll);
            this.reportProgress(maxScroll, maxScroll, undefined, section, validChIdx, true);
        } else if (
            searchAnchor != null ||
            (typeof targetImagePath === 'string' && targetImagePath.length > 0) ||
            (typeof targetAnchor === 'string' && targetAnchor.length > 0) ||
            initialProgress > 0 ||
            (typeof initialBlockIndex === 'number' && initialBlockIndex >= 0)
        ) {
            this.restoreProgressInternal(initialProgress, initialBlockIndex, validChIdx, targetImagePath, searchAnchor, targetAnchor);
        } else {
            this.applyStageOffset(0);
            this.reportProgress(0, Math.max(1, maxScroll), 0, section, validChIdx, true);
        }
    }

    restoreProgress(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null,
        targetAnchor?: string
    ): void {
        this.bumpAnimationGeneration();
        this.getMetrics();
        this.restoreProgressInternal(progress, blockIndex, chapterIndex, targetImagePath, searchAnchor, targetAnchor);
    }

    private restoreProgressInternal(
        progress: number,
        blockIndex?: number,
        chapterIndex?: number,
        targetImagePath?: string,
        searchAnchor?: SearchMatchAnchor | null,
        targetAnchor?: string
    ): void {
        const { step, maxScroll, totalPages } = this.metrics;
        const currentSection = this.currentSection || document.querySelector<HTMLElement>('section.mr-chapter');

        const commitOffset = (offset: number, resolvedBlock?: number) => {
            this.applyStageOffset(offset);
            if (resolvedBlock !== undefined) {
                this.lastVisibleBlockIndex = resolvedBlock;
            }
            this.reportProgress(offset, maxScroll, resolvedBlock, currentSection, chapterIndex, true);
        };

        if (blockIndex === JUMP_TO_END_SENTINEL) {
            commitOffset(maxScroll, blockIndex);
            return;
        }
        if (searchAnchor) {
            const anchorRect = searchAnchor.getClientRect();
            if (anchorRect) {
                commitOffset(this.resolvePageOffsetForRect(anchorRect, step, maxScroll), searchAnchor.blockIndex);
                return;
            }
        }
        if (currentSection && targetImagePath) {
            const targetImg = findImageElementByPath(currentSection, targetImagePath);
            if (targetImg) {
                commitOffset(this.resolvePageOffsetForRect(targetImg.getBoundingClientRect(), step, maxScroll), blockIndex ?? 0);
                return;
            }
        }
        if (currentSection && targetAnchor) {
            const anchorEl = findAnchorElement(currentSection, targetAnchor);
            const anchorRect = getElementFirstRect(anchorEl) ?? anchorEl?.getBoundingClientRect?.() ?? null;
            if (anchorRect) {
                commitOffset(this.resolvePageOffsetForRect(anchorRect, step, maxScroll), undefined);
                return;
            }
        }
        if (typeof blockIndex === 'number' && blockIndex > 0 && this.cachedBlocks[blockIndex]) {
            commitOffset(this.resolvePageOffsetForRect(this.cachedBlocks[blockIndex].getBoundingClientRect(), step, maxScroll), blockIndex);
            return;
        }

        const clamped = Math.min(1.0, Math.max(0.0, Number.isFinite(progress) ? progress : 0.0));
        const targetX = Math.min(maxScroll, Math.min(totalPages - 1, Math.floor(clamped * totalPages)) * step);
        const resolvedBlock = clamped > 0 && (!blockIndex || blockIndex <= 0) ? undefined : blockIndex;
        commitOffset(targetX, resolvedBlock);
    }

    checkScrollState(currentChapterIndex: number, immediate?: boolean): void {
        const { step, maxScroll, totalPages } = this.getMetrics();
        const clampedX = Math.min(maxScroll, Math.max(0, this.currentOffsetX));
        const percent = maxScroll > 2 ? Math.min(1.0, Math.max(0.0, clampedX / maxScroll)) : 0.0;
        const currentPage = Math.min(totalPages, Math.max(1, Math.round(clampedX / step) + 1));
        const snippet = this.resolveSnippet(this.currentSection, this.lastVisibleBlockIndex);

        this.callbacks?.onProgress({
            percent,
            blockIndex: this.lastVisibleBlockIndex,
            chapterIndex: currentChapterIndex,
            currentPage,
            totalPages,
            ...(snippet ? { snippet } : {})
        }, immediate);
    }

    reportProgress(
        current: number,
        max: number,
        blockIndex?: number,
        section?: HTMLElement | null,
        chapterIndex?: number,
        immediate?: boolean
    ): void {
        this.emitProgress(
            'PagedLayout',
            current,
            max,
            blockIndex,
            section,
            chapterIndex,
            immediate,
            (offset, _maxArg, { step, maxScroll }) => computePagedPagination(offset, maxScroll + step, step)
        );
    }

    private turnPage(direction: 'next' | 'prev', context: TurnPageContext): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        if (wasAnimating) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }

        const dragDx = context.fromX ?? 0;
        const velocity = context.velocity ?? 0;
        const { step, maxScroll, viewportWidth } = this.getMetrics();
        const fromOffsetX = this.currentOffsetX;
        const vertical = isVerticalWriting();
        const rtl = isRtlProgression();

        const isNext = direction === 'next';
        const atBoundary = isNext ? fromOffsetX >= maxScroll - 5 : fromOffsetX <= 5;
        if (atBoundary) {
            // 正文第 1 章允许回翻至第 0 章原生封面，minChapterIndex 仅约束 Web 舞台不可直接渲染封面 HTML
            const canCrossChapter = isNext
                ? (context.totalChapters === 0 || context.currentChapterIndex < context.totalChapters - 1)
                : context.currentChapterIndex > 0;
            if (canCrossChapter) {
                if (dragDx === 0) {
                    const { tx, ty } = this.getBaseTranslate(fromOffsetX);
                    resetAnimationLayers(stage, tx, ty);
                }
                this.callbacks?.onBoundary(direction);
            } else if (dragDx !== 0) {
                this.springBack(dragDx);
            }
            return;
        }

        if (!context.silent) {
            this.callbacks?.onHaptic?.('turn');
        }
        const targetOffsetX = isNext
            ? Math.min(maxScroll, fromOffsetX + step)
            : Math.max(0, fromOffsetX - step);
        this.currentOffsetX = targetOffsetX;
        const generation = this.bumpAnimationGeneration();
        const animType = context.instant ? 'none' : getPageTurnAnimation();
        const gestureSpan = vertical ? viewportWidth : step;
        const duration = computeTransitionDuration(Math.max(0, gestureSpan - Math.abs(dragDx)), velocity);

        executePageTurnTransition({
            stage,
            dragDx,
            fromOffsetX,
            toOffsetX: targetOffsetX,
            direction,
            animType,
            step,
            axis: vertical ? 'y' : 'x',
            isRtl: rtl,
            duration,
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onCommitTarget: (committedOffsetX) => {
                // 翻页第 0 帧跳过 getBoundingClientRect() 回流，先以 O(1) 数学坐标上报页码与边界；
                // 精准段落索引在动画落位或下一空闲帧补齐，保证 WAAPI 首帧与 Native postVisualStateCallback 零阻塞。
                const isBoundary = committedOffsetX <= 5 || committedOffsetX >= maxScroll - 5;
                this.reportProgress(committedOffsetX, maxScroll, this.lastVisibleBlockIndex, this.currentSection, undefined, isBoundary);
                if (animType !== 'slide') {
                    this.scheduleDeferredBlockSync(generation, committedOffsetX, maxScroll);
                }
            },
            onStartAnimation: () => this.setPhaseIfCurrent('animating', generation),
            onEndAnimation: () => {
                this.setPhaseIfCurrent('idle', generation);
                this.scheduleDeferredBlockSync(generation, targetOffsetX, maxScroll);
            }
        });
    }

    turnNextPage(context: TurnPageContext): void {
        this.turnPage('next', context);
    }

    turnPrevPage(context: TurnPageContext): void {
        this.turnPage('prev', context);
    }

    dragFollow(dx: number): void {
        const stage = this.getStageElement();
        const wasAnimating = this.animationPhase.kind === 'animating';
        this.bumpAnimationGeneration();
        const { tx, ty } = this.getBaseTranslate();
        if (wasAnimating) {
            resetAnimationLayers(stage, tx, ty);
        }
        applyDragFollow(stage, tx, dx, getPageTurnAnimation(), ty);
    }

    cancelDrag(): void {
        this.bumpAnimationGeneration();
        const stage = this.getStageElement();
        if (stage) {
            const { tx, ty } = this.getBaseTranslate();
            resetAnimationLayers(stage, tx, ty);
        }
    }

    springBack(fromX: number): void {
        const stage = this.getStageElement();
        if (!stage) return;
        const wasAnimating = this.animationPhase.kind === 'animating';
        const generation = this.bumpAnimationGeneration();
        const { tx, ty } = this.getBaseTranslate();
        if (wasAnimating) {
            resetAnimationLayers(stage, tx, ty);
        }
        executeSpringBackTransition({
            stage,
            baseTranslateX: tx,
            baseTranslateY: ty,
            dragDx: fromX,
            animType: getPageTurnAnimation(),
            isCurrentGeneration: () => this.isCurrentGeneration(generation),
            onStartAnimation: () => this.setPhaseIfCurrent('animating', generation),
            onEndAnimation: () => this.setPhaseIfCurrent('idle', generation)
        });
    }

    scrollToEnd(): void {
        this.bumpAnimationGeneration();
        this.applyStageOffset(this.getMetrics().maxScroll);
    }
}
