import type {
    PaletteState,
    TypographyState,
    LayoutState,
    CustomFontDto
} from './types';
import { THEME_MANAGED_CLASSES } from './types';
import { readerStore, resolvePagedColumnCount } from './store';
import { getViewportWidth, getViewportHeight } from './utils';
import { refreshAdaptiveColors } from './adaptive-color';

function parseHexToRgbTriplet(hex?: string | null): string | null {
    if (!hex) return null;
    const raw = hex.trim().replace(/^#/, '');
    if (raw.length === 3 || raw.length === 4) {
        const r = parseInt(raw[0] + raw[0], 16);
        const g = parseInt(raw[1] + raw[1], 16);
        const b = parseInt(raw[2] + raw[2], 16);
        return Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b) ? null : `${r}, ${g}, ${b}`;
    }
    if (raw.length === 6 || raw.length === 8) {
        const r = parseInt(raw.slice(0, 2), 16);
        const g = parseInt(raw.slice(2, 4), 16);
        const b = parseInt(raw.slice(4, 6), 16);
        return Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b) ? null : `${r}, ${g}, ${b}`;
    }
    return null;
}

export function applyPaletteToDom(palette: PaletteState): void {
    if (typeof document === 'undefined' || !document.documentElement) return;
    if (!palette.bgHex && !palette.fgHex) return;
    const root = document.documentElement;
    const isDark = Boolean(palette.isDark ?? (palette.imgBrightness < 0.9));
    const darkImageMode = palette.darkImageMode ?? 'dimmed';
    if (typeof root.style?.setProperty === 'function') {
        if (palette.bgHex) root.style.setProperty('--reader-bg', palette.bgHex, 'important');
        if (palette.fgHex) {
            root.style.setProperty('--reader-fg', palette.fgHex, 'important');
            const fgRgb = parseHexToRgbTriplet(palette.fgHex);
            if (fgRgb) root.style.setProperty('--reader-fg-rgb', fgRgb, 'important');
        }
        if (palette.accentHex) {
            root.style.setProperty('--reader-accent', palette.accentHex, 'important');
            const accentRgb = parseHexToRgbTriplet(palette.accentHex);
            if (accentRgb) root.style.setProperty('--reader-accent-rgb', accentRgb, 'important');
        }
        root.style.setProperty('--reader-img-brightness', `${palette.imgBrightness ?? 1.0}`, 'important');
        root.style.setProperty('color-scheme', isDark ? 'dark' : 'light');
    }

    root.setAttribute?.('data-dark-image-mode', darkImageMode);
    root.classList?.toggle?.('dark-mode', isDark);

    if (document.body) {
        document.body.classList?.toggle?.('dark-mode', isDark);
        if (typeof document.body.style?.setProperty === 'function' && palette.fgHex) {
            document.body.style.setProperty('color', palette.fgHex, 'important');
        }
    }

    refreshAdaptiveColors(palette);
}

export function applyTypographyToDom(typography: TypographyState): void {
    if (typeof document === 'undefined' || !document.documentElement) return;
    updateViewportVars();
    const root = document.documentElement;
    if (typeof root.style?.setProperty === 'function') {
        root.style.setProperty('--reader-font-size', `${typography.fontSizePx}px`, 'important');
        root.style.setProperty('--reader-line-height', typography.lineHeight.toString(), 'important');
        root.style.setProperty('--reader-para-spacing', `${typography.paraSpacingPx}px`, 'important');

        if (typography.fontFamily) root.style.setProperty('--reader-font-family', typography.fontFamily, 'important');
        if (typography.fontWeight !== undefined) root.style.setProperty('--reader-font-weight', `${typography.fontWeight}`, 'important');
        if (typography.letterSpacingPx !== undefined) root.style.setProperty('--reader-letter-spacing', `${typography.letterSpacingPx}px`, 'important');
        if (typography.wordSpacingPx !== undefined) root.style.setProperty('--reader-word-spacing', `${typography.wordSpacingPx}px`, 'important');
        if (typography.indentEm !== undefined) root.style.setProperty('--reader-indent', `${typography.indentEm}em`, 'important');
        if (typography.textAlign) {
            const cssAlign = typography.textAlign === 'auto'
                ? 'initial'
                : (typography.textAlign === 'left' ? 'start' : typography.textAlign);
            root.style.setProperty('--reader-text-align', cssAlign, 'important');
        }
        if (typography.hyphens) root.style.setProperty('--reader-hyphens', typography.hyphens, 'important');
        if (typography.textAutospace) root.style.setProperty('--reader-text-autospace', typography.textAutospace, 'important');
        if (typography.textSpacingTrim) root.style.setProperty('--reader-text-spacing-trim', typography.textSpacingTrim, 'important');
    }

    if (typography.styleClasses) {
        setStyleClasses(typography.styleClasses);
    }

    if (typography.customFonts) {
        applyCustomFontsToDom(typography.customFonts);
        prewarmActiveCustomFonts(typography.fontFamily, typography.fontWeight, typography.customFonts);
    }
}

const prewarmedFontSignatures = new Set<string>();

function prewarmActiveCustomFonts(
    fontFamily: string | undefined,
    fontWeight: number | undefined,
    customFonts: CustomFontDto[]
): void {
    if (!fontFamily || customFonts.length === 0) return;
    if (typeof document === 'undefined' || typeof document.fonts?.load !== 'function') return;

    for (let i = 0; i < customFonts.length; i++) {
        const activeFont = customFonts[i];
        if (!activeFont.id || !fontFamily.includes(activeFont.id)) continue;

        const weight = fontWeight ?? activeFont.nativeWeight ?? 400;
        const signature = `${activeFont.id}:${activeFont.url}:${weight}`;
        if (prewarmedFontSignatures.has(signature)) continue;
        prewarmedFontSignatures.add(signature);

        document.fonts.load(`${weight} 16px '${activeFont.id}'`).catch(() => {
            prewarmedFontSignatures.delete(signature);
        });
    }
}

export function upsertHeadStyle(id: string, cssText: string): void {
    if (typeof document === 'undefined' || !document.head) return;
    let styleEl = document.getElementById?.(id) as HTMLStyleElement | null;
    if (!cssText) {
        if (styleEl && styleEl.textContent !== '') styleEl.textContent = '';
        return;
    }
    if (!styleEl) {
        styleEl = document.createElement('style');
        styleEl.id = id;
        document.head.appendChild(styleEl);
    }
    if (styleEl.textContent !== cssText) {
        styleEl.textContent = cssText;
    }
}

export function applyCustomFontsToDom(fonts?: CustomFontDto[]): void {
    if (!fonts || fonts.length === 0) {
        upsertHeadStyle('mr-custom-fonts', '');
        return;
    }
    const rules = fonts.map((font) => {
        const weightDesc = font.isVariable
            ? `font-weight: ${font.minWeight ?? 100} ${font.maxWeight ?? 900};`
            : (font.nativeWeight ? `font-weight: ${font.nativeWeight};` : '');
        return `@font-face {\n  font-family: '${font.id}';\n  src: url('${font.url}') format('${font.format}');\n  font-display: swap;\n  ${weightDesc}\n}`;
    }).join('\n');
    upsertHeadStyle('mr-custom-fonts', rules);
}

export function applyCustomCssToDom(cssText: string): void {
    upsertHeadStyle('mr-custom-css', cssText);
}

export function applyLayoutClassesToDom(
    layout: Pick<LayoutState, 'mode' | 'writingMode' | 'progression' | 'columnMode'>,
    viewportWidth: number = getViewportWidth()
): void {
    if (typeof document === 'undefined' || !document.documentElement) return;
    const html = document.documentElement;
    const body = document.body;
    const paged = layout.mode === 'paged';
    const vertical = layout.writingMode === 'vertical-rl';
    const rtl = layout.progression === 'rtl';
    const doubleColumn = paged && resolvePagedColumnCount(layout.columnMode, viewportWidth, vertical) === 2;
    const touchAction = paged ? '' : (vertical ? 'pan-x' : 'pan-y');

    const syncTarget = (el: HTMLElement | null) => {
        if (!el) return;
        el.classList?.toggle?.('paged-mode', paged);
        el.classList?.toggle?.('scroll-mode', !paged);
        el.classList?.toggle?.('paged-double-column', doubleColumn);
        el.classList?.toggle?.('writing-vertical-rl', vertical);
        el.classList?.toggle?.('writing-horizontal', !vertical);
        el.classList?.toggle?.('progression-rtl', rtl);
        el.classList?.toggle?.('progression-ltr', !rtl);
        if (el.style) {
            el.style.touchAction = touchAction;
        }
    };

    syncTarget(html);
    syncTarget(body);
    if (!vertical && rtl) {
        html.setAttribute?.('dir', 'rtl');
    } else {
        html.removeAttribute?.('dir');
    }
}

export function setStyleClasses(classes: string[]): void {
    if (typeof document === 'undefined' || !document.body || !Array.isArray(classes)) return;
    const body = document.body;
    if (!body.classList) return;
    const prevFilterColors = body.classList.contains?.('filter-colors') ?? false;
    for (const cls of THEME_MANAGED_CLASSES) {
        body.classList.remove?.(cls);
    }
    for (let i = 0; i < classes.length; i++) {
        if (classes[i]) body.classList.add?.(classes[i]);
    }
    const nextFilterColors = body.classList.contains?.('filter-colors') ?? false;
    if (prevFilterColors !== nextFilterColors) {
        refreshAdaptiveColors();
    }
}

export function applyDocumentLanguageToDom(language?: string | null): void {
    if (typeof document === 'undefined' || !document.documentElement) return;
    const root = document.documentElement;
    const normalized = typeof language === 'string' ? language.trim() : '';
    if (normalized) {
        root.setAttribute?.('lang', normalized);
    } else {
        root.removeAttribute?.('lang');
    }
}

export function syncAllThemeToDom(): void {
    if (typeof document === 'undefined') return;
    const state = readerStore.getState();
    applyPaletteToDom(state.palette);
    applyTypographyToDom(state.typography);
    applyLayoutClassesToDom(state.layout);
    applyDocumentLanguageToDom(state.metadata.language);
}

readerStore.subscribeKey('palette', applyPaletteToDom);
readerStore.subscribeKey('typography', applyTypographyToDom);
readerStore.subscribeKey('layout', (curr) => applyLayoutClassesToDom(curr));
readerStore.subscribeKey('metadata', (curr, prev) => {
    if (curr.language !== prev.language) {
        applyDocumentLanguageToDom(curr.language);
    }
});

let lastViewportW = 0;
let lastViewportH = 0;
const viewportResizeListeners = new Set<() => void>();

export function subscribeViewportResize(listener: () => void): () => void {
    viewportResizeListeners.add(listener);
    return () => {
        viewportResizeListeners.delete(listener);
    };
}

export const updateViewportVars = (): void => {
    if (typeof document === 'undefined' || !document.documentElement) return;
    const root = document.documentElement;
    if (typeof root.style?.setProperty !== 'function') return;
    const w = getViewportWidth();
    const h = getViewportHeight();
    if (w <= 0 || h <= 0) return;
    if (w === lastViewportW && h === lastViewportH) return;
    lastViewportW = w;
    lastViewportH = h;
    root.style.setProperty('--reader-viewport-height', `${h}px`);
    root.style.setProperty('--reader-viewport-width', `${w}px`);
    applyLayoutClassesToDom(readerStore.getState().layout, w);
    for (const listener of viewportResizeListeners) {
        listener();
    }
};

let viewportObserverInitialized = false;

export function initViewportVars(): () => void {
    updateViewportVars();
    if (
        viewportObserverInitialized ||
        typeof window === 'undefined' ||
        typeof document === 'undefined' ||
        !document.documentElement
    ) {
        return () => {};
    }
    viewportObserverInitialized = true;

    const handleResize = () => updateViewportVars();
    window.addEventListener('resize', handleResize, { passive: true });
    let observer: ResizeObserver | null = null;
    if (typeof ResizeObserver !== 'undefined') {
        observer = new ResizeObserver(handleResize);
        observer.observe(document.documentElement);
    }

    return () => {
        window.removeEventListener('resize', handleResize);
        observer?.disconnect();
        viewportObserverInitialized = false;
    };
}
