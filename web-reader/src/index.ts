import { initGestures } from './gestures';
import { initSelection, clearSelection } from './selection';
import { clearActiveFootnoteHighlight } from './footnote';
import { stageManager } from './stage';
import { initViewportVars, syncAllThemeToDom, applyCustomCssToDom } from './theme';
import {
    setupInboundBridge,
    markInboundReady,
    Bridge,
    type ReaderInboundCommand
} from './bridge';
import { DEFAULT_MEMORY_BUDGET, readerStore, getMetadata } from './store';
import type { ReaderMemoryBudget, ReaderPreloadScope } from './types';

function normalizeMemoryBudget(raw?: Partial<ReaderMemoryBudget>): ReaderMemoryBudget {
    if (!raw) return DEFAULT_MEMORY_BUDGET;
    const scope: ReaderPreloadScope = raw.preloadScope === 'off' ||
        raw.preloadScope === 'next_only' ||
        raw.preloadScope === 'standard' ||
        raw.preloadScope === 'expanded'
        ? raw.preloadScope
        : DEFAULT_MEMORY_BUDGET.preloadScope;
    const maxCachedChapters = typeof raw.maxCachedChapters === 'number' && Number.isFinite(raw.maxCachedChapters)
        ? Math.max(1, Math.min(24, Math.round(raw.maxCachedChapters)))
        : DEFAULT_MEMORY_BUDGET.maxCachedChapters;
    const maxCacheBytes = typeof raw.maxCacheBytes === 'number' && Number.isFinite(raw.maxCacheBytes)
        ? Math.max(256 * 1024, Math.round(raw.maxCacheBytes))
        : DEFAULT_MEMORY_BUDGET.maxCacheBytes;
    const maxPreparedSections = typeof raw.maxPreparedSections === 'number' && Number.isFinite(raw.maxPreparedSections)
        ? Math.max(0, Math.min(2, Math.round(raw.maxPreparedSections)))
        : DEFAULT_MEMORY_BUDGET.maxPreparedSections;
    return {
        maxCachedChapters,
        maxCacheBytes,
        maxPreparedSections,
        preloadScope: scope,
        prewarmImages: raw.prewarmImages ?? DEFAULT_MEMORY_BUDGET.prewarmImages,
    };
}

export function handleReaderCommand(cmd: ReaderInboundCommand): void {
    switch (cmd.type) {
        case 'CONFIGURE_BOOK': {
            const prevMeta = getMetadata();
            const isBookChanged = Boolean(prevMeta.bookUuid && prevMeta.bookUuid !== cmd.bookUuid);
            const nextLanguage = typeof cmd.language === 'string' ? cmd.language.trim() : '';
            const isLanguageChangedInPlace = !isBookChanged &&
                prevMeta.bookUuid === cmd.bookUuid &&
                (prevMeta.language || '') !== nextLanguage;
            const canReanchor = isLanguageChangedInPlace && stageManager.isStageSettled();
            const anchorBlockIndex = canReanchor ? stageManager.getVisibleBlockIndex() : -1;
            if (isBookChanged) {
                stageManager.resetStage();
            }
            readerStore.update('metadata', {
                bookUuid: cmd.bookUuid,
                totalChapters: cmd.totalChapters,
                minChapterIndex: cmd.minChapterIndex,
                chapterUrlPrefix: cmd.chapterUrlPrefix,
                memoryBudget: normalizeMemoryBudget(cmd.memoryBudget),
                conservativePreload: Boolean(cmd.conservativePreload),
                language: nextLanguage,
            });
            stageManager.applyMemoryPolicy();
            if (canReanchor && anchorBlockIndex >= 0) {
                stageManager.pagedLayout.markDirty();
                stageManager.scrollLayout.markDirty();
                stageManager.scheduleReanchor(anchorBlockIndex, false);
            }
            break;
        }
        case 'TRIM_MEMORY':
            stageManager.trimMemory();
            break;
        case 'RESET_STAGE': {
            const preserveCache = Boolean(cmd.preserveCache);
            stageManager.resetStage(preserveCache);
            if (!preserveCache) {
                readerStore.update('metadata', {
                    bookUuid: '',
                    totalChapters: 0,
                    minChapterIndex: 0,
                    chapterUrlPrefix: '',
                    conservativePreload: false,
                    language: '',
                });
            }
            break;
        }
        case 'APPLY_PALETTE':
            readerStore.update('palette', {
                bgHex: cmd.bgHex,
                fgHex: cmd.fgHex,
                imgBrightness: cmd.imgBrightness ?? 1.0,
                isDark: cmd.isDark ?? false,
                darkImageMode: cmd.darkImageMode ?? 'dimmed',
                ...(cmd.accentHex ? { accentHex: cmd.accentHex } : {}),
            });
            break;
        case 'APPLY_TYPOGRAPHY': {
            const canReanchor = stageManager.isStageSettled();
            const anchorBlockIndex = canReanchor ? stageManager.getVisibleBlockIndex() : -1;
            readerStore.update('typography', {
                fontSizePx: cmd.fontSizePx,
                lineHeight: cmd.lineHeight,
                paraSpacingPx: cmd.paraSpacingPx,
                fontFamily: cmd.fontFamily,
                fontWeight: cmd.fontWeight,
                letterSpacingPx: cmd.letterSpacingPx,
                wordSpacingPx: cmd.wordSpacingPx,
                indentEm: cmd.indentEm,
                textAlign: cmd.textAlign,
                hyphens: cmd.hyphens,
                textAutospace: cmd.textAutospace,
                textSpacingTrim: cmd.textSpacingTrim,
                styleClasses: cmd.styleClasses,
                customFonts: cmd.customFonts,
            });
            if (canReanchor && anchorBlockIndex >= 0) {
                stageManager.scheduleReanchor(anchorBlockIndex, true);
            } else {
                stageManager.cancelPendingReanchor();
            }
            break;
        }
        case 'RELOAD_CHAPTER':
            stageManager.reloadCurrentChapter().catch((err: any) => {
                console.error('[WebReader] RELOAD_CHAPTER failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
            });
            break;
        case 'APPLY_CUSTOM_CSS': {
            const canReanchor = stageManager.isStageSettled();
            const anchorBlockIndex = canReanchor ? stageManager.getVisibleBlockIndex() : -1;
            applyCustomCssToDom(cmd.cssText);
            if (canReanchor && anchorBlockIndex >= 0) {
                stageManager.pagedLayout.markDirty();
                stageManager.scrollLayout.markDirty();
                stageManager.scheduleReanchor(anchorBlockIndex, false);
            } else {
                stageManager.cancelPendingReanchor();
            }
            break;
        }
        case 'UPDATE_GESTURES':
            readerStore.update('gestures', cmd.tapConfig);
            break;
        case 'SET_PAGE_MODE': {
            const nextMode = cmd.mode === 'paged' ? 'paged' : 'scroll';
            const nextWritingMode = cmd.writingMode === 'vertical-rl' ? 'vertical-rl' : 'horizontal-tb';
            const nextProgression = cmd.progression === 'rtl' ? 'rtl' : 'ltr';
            const prevLayout = readerStore.getState().layout;
            const nextChapterTurnMode = cmd.chapterTurnMode === 'seamless' || cmd.chapterTurnMode === 'damped_pull'
                ? cmd.chapterTurnMode
                : prevLayout.chapterTurnMode;
            const nextColumnMode = cmd.columnMode === 'auto' || cmd.columnMode === 'single' || cmd.columnMode === 'double'
                ? cmd.columnMode
                : prevLayout.columnMode;
            const nextColumnTurnStep = cmd.columnTurnStep === 'column' || cmd.columnTurnStep === 'spread'
                ? cmd.columnTurnStep
                : prevLayout.columnTurnStep;
            if (
                prevLayout.mode !== nextMode ||
                prevLayout.writingMode !== nextWritingMode ||
                prevLayout.progression !== nextProgression ||
                prevLayout.columnMode !== nextColumnMode ||
                prevLayout.columnTurnStep !== nextColumnTurnStep
            ) {
                stageManager.cancelPendingReanchor();
            }
            readerStore.update('layout', {
                mode: nextMode,
                writingMode: nextWritingMode,
                progression: nextProgression,
                chapterTurnMode: nextChapterTurnMode,
                columnMode: nextColumnMode,
                columnTurnStep: nextColumnTurnStep,
                ...(cmd.animation ? { animation: cmd.animation } : {}),
                ...(typeof cmd.scrollStepFraction === 'number' && Number.isFinite(cmd.scrollStepFraction)
                    ? { scrollStepFraction: cmd.scrollStepFraction }
                    : {}),
                ...(typeof cmd.scrollGuideLine === 'boolean'
                    ? { scrollGuideLine: cmd.scrollGuideLine }
                    : {})
            });
            break;
        }
        case 'NAVIGATE':
            stageManager.navigate({
                requestId: cmd.requestId,
                chapterIndex: cmd.chapterIndex,
                url: cmd.url,
                direction: cmd.direction,
                toEnd: cmd.toEnd,
                initialProgress: cmd.initialProgress,
                initialCharOffset: cmd.initialCharOffset,
                targetImagePath: cmd.targetImagePath,
                targetAnchor: cmd.targetAnchor,
                tocAnchors: Array.isArray(cmd.tocAnchors) ? cmd.tocAnchors : undefined
            }).catch((err: any) => {
                console.error('[WebReader] NAVIGATE failed:', err);
                Bridge.reportError(err?.message || String(err), err?.stack);
                if (cmd.requestId && cmd.requestId > 0) {
                    Bridge.notifyNavAck(cmd.requestId, cmd.chapterIndex, false, err?.message || String(err));
                }
            });
            break;
        case 'TURN_PAGE': {
            const instant = Boolean(cmd.instant);
            const silent = Boolean(cmd.silent);
            if (cmd.forward) {
                stageManager.turnNextPage(0, 0, instant, silent);
            } else {
                stageManager.turnPrevPage(0, 0, instant, silent);
            }
            break;
        }
        case 'SEEK_IN_CHAPTER': {
            const mode = cmd.mode === 'commit' || cmd.mode === 'cancel' ? cmd.mode : 'preview';
            const page = typeof cmd.page === 'number' && Number.isFinite(cmd.page) && cmd.page >= 1
                ? Math.round(cmd.page)
                : undefined;
            stageManager.seekInChapter(cmd.progress, page, mode);
            break;
        }
        case 'CLEAR_SELECTION':
            clearSelection();
            break;
        case 'CLEAR_FOOTNOTE_HIGHLIGHT':
            clearActiveFootnoteHighlight();
            break;
        case 'APPLY_CHAPTER_FOOTNOTES':
            stageManager.setChapterFootnotes(cmd.chapterIndex, Array.isArray(cmd.footnotes) ? cmd.footnotes : []);
            break;
        case 'SET_SEARCH_HIGHLIGHTS':
            stageManager.setSearchHighlights({
                query: cmd.query,
                activeChapterIndex: cmd.activeChapterIndex ?? -1,
                activeBlockIndex: cmd.activeBlockIndex ?? -1,
                activeOccurrenceInBlock: cmd.activeOccurrenceInBlock ?? 0,
                activeOccurrenceInChapter: cmd.activeOccurrenceInChapter ?? -1,
                matchCase: cmd.matchCase === true,
                wholeWord: cmd.wholeWord === true,
                locateActive: cmd.locateActive === true
            });
            break;
        case 'SET_TTS_HIGHLIGHT':
            stageManager.setTtsHighlight({
                chapterIndex: cmd.chapterIndex,
                blockIndex: cmd.blockIndex,
                startOffset: cmd.startOffset,
                endOffset: cmd.endOffset,
                autoScroll: cmd.autoScroll ?? true
            });
            break;
        case 'SET_AUTO_SCROLL':
            stageManager.setAutoScroll(cmd.active, cmd.speedPxPerSec ?? 48);
            break;
        default: {
            const unknownCmd = cmd as { type?: string };
            throw new Error(`Unsupported ReaderInboundCommand type: ${unknownCmd?.type}`);
        }
    }
}

export function bootstrap(): void {
    stageManager.cancelPendingReanchor();
    syncAllThemeToDom();
    markInboundReady();
    Bridge.notifyInitReady();
}

if (typeof window !== 'undefined' && typeof document !== 'undefined' && document.head && document.documentElement) {
    initViewportVars();
    initGestures();
    initSelection();
    setupInboundBridge(handleReaderCommand);

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', () => bootstrap(), { once: true });
    } else {
        bootstrap();
    }
}
