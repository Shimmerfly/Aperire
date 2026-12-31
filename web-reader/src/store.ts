import {
    isNativePageTurnAnimation,
    type ReaderState,
    type MetadataState,
    type LayoutState,
    type PageTurnAnimationType,
    type ChapterTurnMode,
    type PagedColumnMode,
    type PagedColumnTurnStep,
    type ReaderMemoryBudget,
    type TapConfig,
    type TapAction
} from './types';

export const DEFAULT_MEMORY_BUDGET: Readonly<ReaderMemoryBudget> = Object.freeze({
    maxCachedChapters: 10,
    maxCacheBytes: 2 * 1024 * 1024,
    maxPreparedSections: 2,
    preloadScope: 'standard',
    prewarmImages: true,
});

export const AUTO_DOUBLE_COLUMN_MIN_WIDTH_PX = 600;
export const MIN_SCROLL_STEP_FRACTION = 0.5;
export const MAX_SCROLL_STEP_FRACTION = 1.0;
export const DEFAULT_SCROLL_STEP_FRACTION = 0.9;

const DEFAULT_TAP_CONFIG: Readonly<TapConfig> = Object.freeze({
    tapSidesToTurn: true,
    swapTapZones: false,
    oneHandedMode: false,
    tapInstantTurn: false,
    tapZoneLayout: 'left_right',
    customTapGridX1: 0.33,
    customTapGridX2: 0.67,
    customTapGridY1: 0.33,
    customTapGridY2: 0.67,
    customTapGridActions: [
        'prev', 'prev', 'next',
        'prev', 'toggle', 'next',
        'prev', 'next', 'next'
    ] as TapAction[],
    mouseWheelTurn: true,
    reverseMouseWheel: false
});

export const DEFAULT_READER_STATE: Readonly<ReaderState> = Object.freeze({
    palette: Object.freeze({
        bgHex: '',
        fgHex: '',
        imgBrightness: 1.0,
        isDark: false,
        darkImageMode: 'dimmed' as const,
    }),
    typography: Object.freeze({
        fontSizePx: 17.5,
        lineHeight: 1.6,
        paraSpacingPx: 12,
        styleClasses: [],
    }),
    layout: Object.freeze({
        mode: 'paged',
        writingMode: 'horizontal-tb',
        progression: 'ltr',
        animation: 'slide',
        chapterTurnMode: 'damped_pull',
        columnMode: 'auto',
        columnTurnStep: 'spread',
        scrollStepFraction: DEFAULT_SCROLL_STEP_FRACTION,
        scrollGuideLine: true,
    }),
    gestures: DEFAULT_TAP_CONFIG,
    metadata: Object.freeze({
        bookUuid: '',
        totalChapters: 0,
        minChapterIndex: 0,
        chapterUrlPrefix: '',
        memoryBudget: DEFAULT_MEMORY_BUDGET,
        conservativePreload: false,
        language: '',
    }),
});

function shallowEqual<T extends Record<string, any>>(a: T, b: T): boolean {
    if (a === b) return true;
    if (!a || !b) return false;
    const keysA = Object.keys(a);
    const keysB = Object.keys(b);
    if (keysA.length !== keysB.length) return false;
    for (let i = 0; i < keysA.length; i++) {
        const key = keysA[i];
        if (a[key] !== b[key]) {
            if (Array.isArray(a[key]) && Array.isArray(b[key])) {
                if (a[key].length !== b[key].length) return false;
                for (let j = 0; j < a[key].length; j++) {
                    if (a[key][j] !== b[key][j]) return false;
                }
            } else {
                return false;
            }
        }
    }
    return true;
}

export type SliceListener<K extends keyof ReaderState> = (curr: ReaderState[K], prev: ReaderState[K]) => void;

/**
 * 单一、轻量、不可变的响应式配置与内核状态容器
 */
export class ConfigStore {
    private state: ReaderState;
    private keyListeners = new Map<keyof ReaderState, Set<SliceListener<any>>>();

    constructor(initial: ReaderState = DEFAULT_READER_STATE) {
        this.state = {
            palette: { ...initial.palette },
            typography: { ...initial.typography, styleClasses: [...(initial.typography.styleClasses || [])] },
            layout: { ...initial.layout },
            gestures: { ...initial.gestures },
            metadata: { ...initial.metadata },
        };
    }

    getState(): Readonly<ReaderState> {
        return this.state;
    }

    update<K extends keyof ReaderState>(key: K, partial: Partial<ReaderState[K]>): void {
        const prevSlice = this.state[key];
        const nextSlice = { ...prevSlice, ...partial };
        if (shallowEqual(prevSlice, nextSlice)) {
            return;
        }

        const prevState = this.state;
        this.state = {
            ...prevState,
            [key]: nextSlice,
        };

        const keySet = this.keyListeners.get(key);
        if (keySet) {
            for (const listener of keySet) {
                listener(nextSlice, prevSlice);
            }
        }
    }

    subscribeKey<K extends keyof ReaderState>(key: K, listener: SliceListener<K>): () => void {
        let set = this.keyListeners.get(key);
        if (!set) {
            set = new Set();
            this.keyListeners.set(key, set);
        }
        set.add(listener);
        return () => {
            set?.delete(listener);
        };
    }
}

export const readerStore = new ConfigStore();

export function getMetadata(): Readonly<MetadataState> {
    return readerStore.getState().metadata;
}

export function resolveChapterUrl(
    chapterIndex: number,
    meta: Readonly<MetadataState> = getMetadata()
): string | null {
    if (!meta.chapterUrlPrefix || chapterIndex < 0 || chapterIndex >= meta.totalChapters) {
        return null;
    }
    return `${meta.chapterUrlPrefix}${chapterIndex}?__chapter=${chapterIndex}`;
}

export function setMetadata(metadata: Partial<MetadataState>): void {
    readerStore.update('metadata', metadata);
}

export function getLayout(): Readonly<LayoutState> {
    return readerStore.getState().layout;
}

export function isPaged(): boolean {
    return readerStore.getState().layout.mode === 'paged';
}

export function isVerticalWriting(): boolean {
    return readerStore.getState().layout.writingMode === 'vertical-rl';
}

export function isRtlProgression(): boolean {
    return readerStore.getState().layout.progression === 'rtl';
}

export function getPageTurnAnimation(): PageTurnAnimationType {
    return readerStore.getState().layout.animation;
}

export function usesNativePageTurnAnimation(): boolean {
    return isPaged() && isNativePageTurnAnimation(getPageTurnAnimation());
}

export function getChapterTurnMode(): ChapterTurnMode {
    return readerStore.getState().layout.chapterTurnMode;
}

export function getPagedColumnMode(): PagedColumnMode {
    return readerStore.getState().layout.columnMode;
}

export function getPagedColumnTurnStep(): PagedColumnTurnStep {
    return readerStore.getState().layout.columnTurnStep;
}

export function resolvePagedColumnCount(
    columnMode: PagedColumnMode,
    viewportWidth: number,
    vertical: boolean
): 1 | 2 {
    if (vertical) return 1;
    if (columnMode === 'double') return 2;
    if (columnMode === 'single') return 1;
    return viewportWidth >= AUTO_DOUBLE_COLUMN_MIN_WIDTH_PX ? 2 : 1;
}

export function getScrollStepFraction(): number {
    return readerStore.getState().layout.scrollStepFraction;
}

export function isScrollGuideLineEnabled(): boolean {
    return Boolean(readerStore.getState().layout.scrollGuideLine);
}
