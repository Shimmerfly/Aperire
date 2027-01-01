/** Kotlin Int.MAX_VALUE 跳转末尾哨兵，与 EpubBridgeProtocol 的 initialCharOffset 契约对齐 */
export const JUMP_TO_END_SENTINEL = 2147483647;

export type PageMode = 'paged' | 'scroll';
export type WritingMode = 'horizontal-tb' | 'vertical-rl';
export type ReadingProgression = 'ltr' | 'rtl';
export type PageTurnAnimationType = 'slide' | 'cover' | 'fade' | 'curl' | 'none';

export function isNativePageTurnAnimation(anim: PageTurnAnimationType): boolean {
    return anim === 'slide' || anim === 'cover' || anim === 'fade' || anim === 'curl';
}
export type PagedColumnMode = 'auto' | 'single' | 'double';
export type ChapterTurnMode = 'damped_pull' | 'seamless';
export type PagedColumnTurnStep = 'spread' | 'column';

/** 布局引擎管理的 html/body 保留类名集合，章节切换与 DOM 清洗时受统一白名单保护 */
export const LAYOUT_MANAGED_CLASSES: ReadonlySet<string> = new Set([
    'paged-mode', 'scroll-mode', 'paged-double-column',
    'writing-horizontal', 'writing-vertical-rl',
    'progression-ltr', 'progression-rtl',
    'dark-mode', 'hide-scrollbar'
]);

export type TapAction =
    | 'none'
    | 'prev'
    | 'next'
    | 'toggle'
    | 'toggle_bookmark'
    | 'toggle_theme'
    | 'toggle_tts'
    | 'toggle_auto_turn';

export interface TapConfig {
    tapSidesToTurn: boolean;
    swapTapZones: boolean;
    oneHandedMode: boolean;
    tapInstantTurn?: boolean;
    tapZoneLayout: 'left_right' | 'up_down' | 'edge_only' | 'right_handed_l' | 'left_handed_l' | 'custom';
    customTapGridX1?: number;
    customTapGridX2?: number;
    customTapGridY1?: number;
    customTapGridY2?: number;
    customTapGridActions?: TapAction[];
    doubleTapAction?: 'none' | 'toggle_bookmark' | 'toggle_auto_turn' | 'toggle_theme';
    mouseWheelTurn?: boolean;
    reverseMouseWheel?: boolean;
}

/** 主题样式管理的 body 类名集合，章节切换与 DOM 清洗时强制受白名单保护 */
export const THEME_MANAGED_CLASSES: ReadonlySet<string> = new Set([
    'override-font', 'override-layout', 'collapse-blank-lines',
    'strip-leading-spaces', 'align-auto',
    'filter-colors', 'filter-fonts', 'filter-sizes',
    'filter-margins', 'filter-align', 'filter-decorations'
]);

export type DarkImageMode = 'original' | 'dimmed' | 'deep_dimmed' | 'invert';
export type ReaderPreloadScope = 'off' | 'next_only' | 'standard' | 'expanded';

export interface ReaderMemoryBudget {
    readonly maxCachedChapters: number;
    readonly maxCacheBytes: number;
    readonly maxPreparedSections: number;
    readonly preloadScope: ReaderPreloadScope;
    readonly prewarmImages: boolean;
}

export interface PaletteState {
    bgHex: string;
    fgHex: string;
    imgBrightness: number;
    isDark?: boolean;
    darkImageMode?: DarkImageMode;
    accentHex?: string;
}

export interface CustomFontDto {
    id: string;
    url: string;
    format: string;
    isVariable?: boolean;
    minWeight?: number;
    maxWeight?: number;
    nativeWeight?: number;
}

export interface TypographyState {
    fontSizePx: number;
    lineHeight: number;
    paraSpacingPx: number;
    fontFamily?: string;
    fontWeight?: number;
    letterSpacingPx?: number;
    wordSpacingPx?: number;
    indentEm?: number;
    textAlign?: string;
    hyphens?: string;
    textAutospace?: string;
    textSpacingTrim?: string;
    styleClasses?: string[];
    customFonts?: CustomFontDto[];
}

export interface LayoutState {
    mode: PageMode;
    writingMode: WritingMode;
    progression: ReadingProgression;
    animation: PageTurnAnimationType;
    chapterTurnMode: ChapterTurnMode;
    columnMode: PagedColumnMode;
    columnTurnStep: PagedColumnTurnStep;
    scrollStepFraction: number;
    scrollGuideLine: boolean;
}

export interface MetadataState {
    bookUuid: string;
    totalChapters: number;
    minChapterIndex: number;
    chapterUrlPrefix: string;
    memoryBudget?: ReaderMemoryBudget;
    conservativePreload?: boolean;
    language?: string;
}

export interface ReaderState {
    palette: PaletteState;
    typography: TypographyState;
    layout: LayoutState;
    gestures: TapConfig;
    metadata: MetadataState;
}

export interface ChapterBundlePayload {
    chapterIndex: number;
    externalCssUrls: string[];
    inlineCss: string;
    bodyClasses: string[];
    sectionHtml: string;
    isFixedLayout?: boolean;
    viewportWidth?: number;
    viewportHeight?: number;
    preAnnotated?: boolean;
    hasInlineColors?: boolean;
    hasFootnoteCandidates?: boolean;
    hasStylesheetColors?: boolean;
}
