import { readerStore } from './store';
import type { PaletteState } from './types';

export interface RgbaColor {
    readonly r: number;
    readonly g: number;
    readonly b: number;
    readonly a: number;
}

export interface OklchColor {
    readonly l: number;
    readonly c: number;
    readonly h: number;
}

export const ADAPTIVE_COLOR_STYLE_ID = 'mr-adaptive-colors';

const MIN_TEXT_CONTRAST = 4.5;
const TARGET_ADAPTED_CONTRAST = 4.65;
const ACHROMATIC_CHROMA = 0.035;
const PAPER_BG_MAX_CHROMA = 0.015;
const DARK_THEME_MAX_L = 0.38;
const PAPER_BG_MIN_L = 0.78;
const COLORED_CARD_DARK_TRIGGER_L = 0.52;
const EXTREME_DARK_INK_MAX_L = 0.38;
const EXTREME_LIGHT_INK_MIN_L = 0.85;
const MIN_ALPHA = 0.05;

const INLINE_COLOR_SELECTOR = '[style*="color" i], [style*="background" i], font[color]';
const DARK_MEDIA_REGEX = /prefers-color-scheme\s*:\s*dark/i;

const ORIG_COLOR_ATTR = 'data-mr-orig-color';
const ORIG_COLOR_PRIO_ATTR = 'data-mr-orig-color-prio';
const ORIG_BG_ATTR = 'data-mr-orig-bg';
const ORIG_BG_PRIO_ATTR = 'data-mr-orig-bg-prio';
const ADAPTED_INLINE_ATTR = 'data-mr-adaptive-inline';

const noInlineColorSections = new WeakSet<HTMLElement>();
const noStylesheetColorSections = new WeakSet<HTMLElement>();

export function markSectionNoInlineColors(section: HTMLElement | null | undefined): void {
    if (section) noInlineColorSections.add(section);
}

export function markSectionNoStylesheetColors(section: HTMLElement | null | undefined): void {
    if (section) noStylesheetColorSections.add(section);
}

const NAMED_COLORS: Record<string, string> = {
    black: '#000000',
    white: '#ffffff',
    silver: '#c0c0c0',
    gray: '#808080',
    grey: '#808080',
    dimgray: '#696969',
    dimgrey: '#696969',
    darkgray: '#a9a9a9',
    darkgrey: '#a9a9a9',
    lightgray: '#d3d3d3',
    lightgrey: '#d3d3d3',
    gainsboro: '#dcdcdc',
    whitesmoke: '#f5f5f5',
    snow: '#fffafa',
    ivory: '#fffff0',
    linen: '#faf0e6',
    beige: '#f5f5dc',
    cornsilk: '#fff8dc',
    oldlace: '#fdf5e6',
    floralwhite: '#fffaf0',
    ghostwhite: '#f8f8ff',
    aliceblue: '#f0f8ff',
    lavender: '#e6e6fa',
    red: '#ff0000',
    darkred: '#8b0000',
    crimson: '#dc143c',
    firebrick: '#b22222',
    maroon: '#800000',
    brown: '#a52a2a',
    saddlebrown: '#8b4513',
    sienna: '#a0522d',
    chocolate: '#d2691e',
    orange: '#ffa500',
    darkorange: '#ff8c00',
    gold: '#ffd700',
    yellow: '#ffff00',
    lightyellow: '#ffffe0',
    olive: '#808000',
    green: '#008000',
    darkgreen: '#006400',
    forestgreen: '#228b22',
    seagreen: '#2e8b57',
    teal: '#008080',
    darkcyan: '#008b8b',
    cyan: '#00ffff',
    aqua: '#00ffff',
    blue: '#0000ff',
    darkblue: '#00008b',
    mediumblue: '#0000cd',
    navy: '#000080',
    midnightblue: '#191970',
    royalblue: '#4169e1',
    steelblue: '#4682b4',
    dodgerblue: '#1e90ff',
    deepskyblue: '#00bfff',
    skyblue: '#87ceeb',
    lightblue: '#add8e6',
    indigo: '#4b0082',
    purple: '#800080',
    darkviolet: '#9400d3',
    darkmagenta: '#8b008b',
    magenta: '#ff00ff',
    fuchsia: '#ff00ff',
    violet: '#ee82ee',
    pink: '#ffc0cb',
    deeppink: '#ff1493',
    slategray: '#708090',
    slategrey: '#708090',
    darkslategray: '#2f4f4f',
    darkslategrey: '#2f4f4f',
    transparent: '#00000000',
};

const SKIP_KEYWORDS = new Set([
    'inherit',
    'initial',
    'unset',
    'revert',
    'revert-layer',
    'currentcolor',
    'none',
]);

// ============================================================================
// 1. Pure Color Space & Contrast Math (sRGB <-> OKLCH, WCAG 2.1)
// ============================================================================

function clamp(v: number, min: number, max: number): number {
    return v < min ? min : v > max ? max : v;
}

function clampByte(v: number): number {
    return Math.round(clamp(v, 0, 255));
}

function parseRgbChannel(token: string): number | null {
    const trimmed = token.trim();
    if (!trimmed) return null;
    if (trimmed.endsWith('%')) {
        const pct = parseFloat(trimmed.slice(0, -1));
        return Number.isFinite(pct) ? clamp((pct / 100) * 255, 0, 255) : null;
    }
    const val = parseFloat(trimmed);
    return Number.isFinite(val) ? clamp(val, 0, 255) : null;
}

function parseAlpha(token: string | undefined): number | null {
    if (token === undefined) return 1;
    const trimmed = token.trim();
    if (!trimmed) return null;
    if (trimmed.endsWith('%')) {
        const pct = parseFloat(trimmed.slice(0, -1));
        return Number.isFinite(pct) ? clamp(pct / 100, 0, 1) : null;
    }
    const val = parseFloat(trimmed);
    return Number.isFinite(val) ? clamp(val, 0, 1) : null;
}

function parseHueDegrees(token: string): number | null {
    const trimmed = token.trim().toLowerCase();
    let deg: number;
    if (trimmed.endsWith('deg')) deg = parseFloat(trimmed.slice(0, -3));
    else if (trimmed.endsWith('rad')) deg = (parseFloat(trimmed.slice(0, -3)) * 180) / Math.PI;
    else if (trimmed.endsWith('grad')) deg = parseFloat(trimmed.slice(0, -4)) * 0.9;
    else if (trimmed.endsWith('turn')) deg = parseFloat(trimmed.slice(0, -4)) * 360;
    else deg = parseFloat(trimmed);
    if (!Number.isFinite(deg)) return null;
    return ((deg % 360) + 360) % 360;
}

function hslToRgb(h: number, s: number, l: number): [number, number, number] {
    const c = (1 - Math.abs(2 * l - 1)) * s;
    const hp = h / 60;
    const x = c * (1 - Math.abs((hp % 2) - 1));
    let r1 = 0, g1 = 0, b1 = 0;
    if (hp < 1) { r1 = c; g1 = x; }
    else if (hp < 2) { r1 = x; g1 = c; }
    else if (hp < 3) { g1 = c; b1 = x; }
    else if (hp < 4) { g1 = x; b1 = c; }
    else if (hp < 5) { r1 = x; b1 = c; }
    else { r1 = c; b1 = x; }
    const m = l - c / 2;
    return [(r1 + m) * 255, (g1 + m) * 255, (b1 + m) * 255];
}

export function parseCssColor(raw: string | null | undefined): RgbaColor | null {
    if (!raw) return null;
    const cleaned = raw.replace(/!important/i, '').trim().toLowerCase();
    if (!cleaned || SKIP_KEYWORDS.has(cleaned) || cleaned.startsWith('var(')) return null;

    const named = NAMED_COLORS[cleaned];
    const str = named ?? cleaned;

    if (str.startsWith('#')) {
        const hex = str.slice(1);
        if (hex.length === 3 || hex.length === 4) {
            const r = parseInt(hex[0] + hex[0], 16);
            const g = parseInt(hex[1] + hex[1], 16);
            const b = parseInt(hex[2] + hex[2], 16);
            const a = hex.length === 4 ? parseInt(hex[3] + hex[3], 16) / 255 : 1;
            if (Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b) || Number.isNaN(a)) return null;
            return { r, g, b, a };
        }
        if (hex.length === 6 || hex.length === 8) {
            const r = parseInt(hex.slice(0, 2), 16);
            const g = parseInt(hex.slice(2, 4), 16);
            const b = parseInt(hex.slice(4, 6), 16);
            const a = hex.length === 8 ? parseInt(hex.slice(6, 8), 16) / 255 : 1;
            if (Number.isNaN(r) || Number.isNaN(g) || Number.isNaN(b) || Number.isNaN(a)) return null;
            return { r, g, b, a };
        }
        return null;
    }

    const fnMatch = /^(rgba?|hsla?)\(([^)]+)\)$/.exec(str);
    if (!fnMatch) return null;

    const fn = fnMatch[1];
    const body = fnMatch[2].trim();
    const slashParts = body.split('/');
    const mainPart = slashParts[0].trim();
    const tokens = mainPart.includes(',')
        ? mainPart.split(',').map((t) => t.trim()).filter(Boolean)
        : mainPart.split(/\s+/).filter(Boolean);

    if (tokens.length < 3) return null;
    const alphaToken = slashParts.length > 1 ? slashParts[1] : tokens[3];
    const a = parseAlpha(alphaToken);
    if (a === null) return null;

    if (fn === 'rgb' || fn === 'rgba') {
        const r = parseRgbChannel(tokens[0]);
        const g = parseRgbChannel(tokens[1]);
        const b = parseRgbChannel(tokens[2]);
        if (r === null || g === null || b === null) return null;
        return { r, g, b, a };
    }

    const h = parseHueDegrees(tokens[0]);
    if (h === null || !tokens[1].endsWith('%') || !tokens[2].endsWith('%')) return null;
    const s = parseFloat(tokens[1].slice(0, -1)) / 100;
    const l = parseFloat(tokens[2].slice(0, -1)) / 100;
    if (!Number.isFinite(s) || !Number.isFinite(l)) return null;
    const [r, g, b] = hslToRgb(h, clamp(s, 0, 1), clamp(l, 0, 1));
    return { r, g, b, a };
}

function srgbToLinear(channel255: number): number {
    const c = clamp(channel255 / 255, 0, 1);
    return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
}

function linearToSrgb(linear: number): number {
    const c = clamp(linear, 0, 1);
    const s = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
    return clamp(s * 255, 0, 255);
}

export function compositeOver(fg: RgbaColor, bg: RgbaColor): RgbaColor {
    if (fg.a >= 0.999) return { r: fg.r, g: fg.g, b: fg.b, a: 1 };
    const a = clamp(fg.a, 0, 1);
    const inv = 1 - a;
    return {
        r: fg.r * a + bg.r * inv,
        g: fg.g * a + bg.g * inv,
        b: fg.b * a + bg.b * inv,
        a: 1,
    };
}

export function relativeLuminance(rgb: RgbaColor): number {
    return 0.2126 * srgbToLinear(rgb.r) + 0.7152 * srgbToLinear(rgb.g) + 0.0722 * srgbToLinear(rgb.b);
}

export function contrastRatio(fg: RgbaColor, bg: RgbaColor): number {
    const effectiveFg = fg.a < 0.999 ? compositeOver(fg, bg) : fg;
    const l1 = relativeLuminance(effectiveFg);
    const l2 = relativeLuminance(bg);
    const lighter = Math.max(l1, l2);
    const darker = Math.min(l1, l2);
    return (lighter + 0.05) / (darker + 0.05);
}

export function rgbToOklch(rgb: RgbaColor): OklchColor {
    const r = srgbToLinear(rgb.r);
    const g = srgbToLinear(rgb.g);
    const b = srgbToLinear(rgb.b);

    const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
    const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
    const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);

    const L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
    const A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
    const B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;

    const C = Math.hypot(A, B);
    const H = C < 1e-6 ? 0 : ((Math.atan2(B, A) * 180) / Math.PI + 360) % 360;
    return { l: clamp(L, 0, 1), c: C, h: H };
}

function oklchToLinearRgbRaw(l: number, c: number, h: number): [number, number, number] {
    const rad = (h * Math.PI) / 180;
    const a = c * Math.cos(rad);
    const b = c * Math.sin(rad);

    const l_ = l + 0.3963377774 * a + 0.2158037573 * b;
    const m_ = l - 0.1055613458 * a - 0.0638541728 * b;
    const s_ = l - 0.0894841775 * a - 1.2914855480 * b;

    const l3 = l_ * l_ * l_;
    const m3 = m_ * m_ * m_;
    const s3 = s_ * s_ * s_;

    return [
        +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
        -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
        -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
    ];
}

function inGamut(rgb: [number, number, number]): boolean {
    return rgb[0] >= -1e-4 && rgb[0] <= 1.0001 &&
        rgb[1] >= -1e-4 && rgb[1] <= 1.0001 &&
        rgb[2] >= -1e-4 && rgb[2] <= 1.0001;
}

/**
 * Converts OKLCH to in-gamut sRGB by reducing chroma along constant lightness and hue when out of gamut.
 */
export function oklchToRgb(l: number, c: number, h: number, a = 1): RgbaColor {
    const clampedL = clamp(l, 0, 1);
    const clampedC = Math.max(0, c);
    let raw = oklchToLinearRgbRaw(clampedL, clampedC, h);
    if (!inGamut(raw) && clampedC > 0) {
        let lo = 0;
        let hi = clampedC;
        for (let i = 0; i < 10; i++) {
            const mid = (lo + hi) * 0.5;
            const candidate = oklchToLinearRgbRaw(clampedL, mid, h);
            if (inGamut(candidate)) {
                lo = mid;
                raw = candidate;
            } else {
                hi = mid;
            }
        }
        raw = oklchToLinearRgbRaw(clampedL, lo, h);
    }
    return {
        r: linearToSrgb(raw[0]),
        g: linearToSrgb(raw[1]),
        b: linearToSrgb(raw[2]),
        a,
    };
}

export function formatCssColor(color: RgbaColor): string {
    const r = clampByte(color.r);
    const g = clampByte(color.g);
    const b = clampByte(color.b);
    if (color.a >= 0.995) {
        return `#${r.toString(16).padStart(2, '0')}${g.toString(16).padStart(2, '0')}${b.toString(16).padStart(2, '0')}`;
    }
    const alpha = Math.round(clamp(color.a, 0, 1) * 1000) / 1000;
    return `rgba(${r}, ${g}, ${b}, ${alpha})`;
}

// ============================================================================
// 2. Adaptive Color Decision Policy
// ============================================================================

export interface AdaptedBackgroundResult {
    readonly cssValue: string | null;
    readonly effectiveBg: RgbaColor;
}

/**
 * Adapts a book-declared background color for the current reader theme.
 * Returns `cssValue: null` when the original background should stay untouched.
 */
export function adaptBackgroundColor(
    elBg: RgbaColor,
    themeBg: RgbaColor,
    isDark: boolean
): AdaptedBackgroundResult {
    if (elBg.a < MIN_ALPHA) {
        return { cssValue: null, effectiveBg: themeBg };
    }

    if (!isDark) {
        return { cssValue: null, effectiveBg: compositeOver(elBg, themeBg) };
    }

    const bgLch = rgbToOklch(compositeOver(elBg, themeBg));
    if (bgLch.c < PAPER_BG_MAX_CHROMA && bgLch.l >= PAPER_BG_MIN_L) {
        return { cssValue: 'transparent', effectiveBg: themeBg };
    }

    if (bgLch.l > COLORED_CARD_DARK_TRIGGER_L) {
        const themeL = rgbToOklch(themeBg).l;
        const targetL = clamp(Math.max(themeL + 0.08, 1 - bgLch.l * 0.72), 0.22, 0.34);
        const targetC = bgLch.c < PAPER_BG_MAX_CHROMA ? bgLch.c : clamp(bgLch.c * 1.25, 0.025, 0.1);
        const adapted = oklchToRgb(targetL, targetC, bgLch.h, elBg.a);
        return {
            cssValue: formatCssColor(adapted),
            effectiveBg: compositeOver(adapted, themeBg),
        };
    }

    return { cssValue: null, effectiveBg: compositeOver(elBg, themeBg) };
}

/**
 * Adapts a book-declared foreground color against its effective background.
 * Returns `null` when contrast is already readable (preserving author intent verbatim).
 */
export function adaptForegroundColor(
    fg: RgbaColor,
    effectiveBg: RgbaColor,
    themeFg: RgbaColor
): string | null {
    if (fg.a < MIN_ALPHA) return null;
    if (contrastRatio(fg, effectiveBg) >= MIN_TEXT_CONTRAST) return null;

    const fgLch = rgbToOklch(fg);
    const bgLch = rgbToOklch(effectiveBg);
    const themeFgLch = rgbToOklch(themeFg);
    const bgIsDark = bgLch.l < 0.5;

    if (fgLch.c < ACHROMATIC_CHROMA) {
        const isExtremePaperInk = bgIsDark
            ? fgLch.l <= EXTREME_DARK_INK_MAX_L
            : fgLch.l >= EXTREME_LIGHT_INK_MIN_L;
        if (isExtremePaperInk && fg.a >= 0.995) {
            return 'var(--reader-fg)';
        }
        const targetL = findReadableLightness(0, 0, effectiveBg, bgIsDark, themeFgLch.l, fg.a);
        return formatCssColor(oklchToRgb(targetL, 0, 0, fg.a));
    }

    const maxLightness = bgIsDark ? Math.max(0.86, themeFgLch.l) : 0.42;
    const targetL = findReadableLightness(fgLch.c, fgLch.h, effectiveBg, bgIsDark, maxLightness, fg.a);
    return formatCssColor(oklchToRgb(targetL, fgLch.c, fgLch.h, fg.a));
}

function findReadableLightness(
    chroma: number,
    hue: number,
    effectiveBg: RgbaColor,
    lighten: boolean,
    softBoundL: number,
    alpha: number
): number {
    const startL = clamp(rgbToOklch(effectiveBg).l, 0, 1);
    let lo = lighten ? startL : 0.05;
    let hi = lighten ? clamp(Math.max(softBoundL, 0.92), 0.7, 0.98) : startL;

    const extreme = quantizeRgb(oklchToRgb(lighten ? hi : lo, chroma, hue, alpha));
    if (contrastRatio(extreme, effectiveBg) < TARGET_ADAPTED_CONTRAST) {
        return lighten ? 0.96 : 0.08;
    }

    let best = lighten ? hi : lo;
    for (let i = 0; i < 12; i++) {
        const mid = (lo + hi) * 0.5;
        const candidate = quantizeRgb(oklchToRgb(mid, chroma, hue, alpha));
        if (contrastRatio(candidate, effectiveBg) >= TARGET_ADAPTED_CONTRAST) {
            best = mid;
            if (lighten) hi = mid;
            else lo = mid;
        } else {
            if (lighten) lo = mid;
            else hi = mid;
        }
    }
    return best;
}

function quantizeRgb(color: RgbaColor): RgbaColor {
    return { r: clampByte(color.r), g: clampByte(color.g), b: clampByte(color.b), a: color.a };
}

// ============================================================================
// 3. Stylesheet & Inline Style Engine (Zero Full-Tree DOM Walk)
// ============================================================================

function getAdaptiveStyleElement(): HTMLStyleElement | null {
    if (typeof document === 'undefined' || !document.head) return null;
    let el = document.getElementById?.(ADAPTIVE_COLOR_STYLE_ID) as HTMLStyleElement | null;
    if (!el && typeof document.createElement === 'function') {
        el = document.createElement('style');
        el.id = ADAPTIVE_COLOR_STYLE_ID;
        const customCss = document.getElementById?.('mr-custom-css');
        if (customCss && customCss.parentNode === document.head && typeof document.head.insertBefore === 'function') {
            document.head.insertBefore(el, customCss);
        } else {
            document.head.appendChild(el);
        }
    }
    return el;
}

function setAdaptiveCss(cssText: string): void {
    const existing = typeof document !== 'undefined'
        ? (document.getElementById?.(ADAPTIVE_COLOR_STYLE_ID) as HTMLStyleElement | null)
        : null;
    if (!cssText) {
        if (existing && existing.textContent !== '') existing.textContent = '';
        return;
    }
    const el = existing ?? getAdaptiveStyleElement();
    if (el && el.textContent !== cssText) {
        el.textContent = cssText;
    }
}

function collectChapterSheets(): CSSStyleSheet[] {
    if (typeof document === 'undefined' || !document.head) return [];
    const sheets: CSSStyleSheet[] = [];
    if (typeof document.head.querySelectorAll === 'function') {
        const links = document.head.querySelectorAll<HTMLLinkElement>('link[data-mr-chapter-css="true"]');
        for (let i = 0; i < links.length; i++) {
            const sheet = links[i].sheet;
            if (sheet) sheets.push(sheet);
        }
    }
    const chapterStyle = document.getElementById?.('mr-chapter-style') as HTMLStyleElement | null;
    if (chapterStyle?.sheet) {
        sheets.push(chapterStyle.sheet);
    }
    return sheets;
}

function hasNativeDarkMediaRules(rules: ArrayLike<CSSRule>, visited: Set<CSSStyleSheet>): boolean {
    for (let i = 0; i < rules.length; i++) {
        const rule = rules[i] as CSSRule & {
            conditionText?: string;
            media?: { mediaText?: string };
            cssRules?: ArrayLike<CSSRule>;
            styleSheet?: CSSStyleSheet | null;
        };
        const cond = rule.conditionText || rule.media?.mediaText || '';
        if (cond && DARK_MEDIA_REGEX.test(cond)) {
            return true;
        }
        if (rule.styleSheet && !visited.has(rule.styleSheet)) {
            visited.add(rule.styleSheet);
            const nested = safeGetRules(rule.styleSheet);
            if (nested && hasNativeDarkMediaRules(nested, visited)) return true;
        }
        if (rule.cssRules && hasNativeDarkMediaRules(rule.cssRules, visited)) {
            return true;
        }
    }
    return false;
}

function safeGetRules(sheet: CSSStyleSheet): ArrayLike<CSSRule> | null {
    try {
        return sheet.cssRules;
    } catch {
        return null;
    }
}

function isRuleTargetInsideDarkSurface(selectorText: string, section: HTMLElement | null): boolean {
    if (!section || typeof section.querySelector !== 'function' || typeof window === 'undefined' || typeof window.getComputedStyle !== 'function') {
        return false;
    }
    try {
        const sample = section.querySelector<HTMLElement>(selectorText);
        if (!sample) return false;
        let cur: HTMLElement | null = sample;
        while (cur && cur !== document.body) {
            const bg = parseCssColor(window.getComputedStyle(cur).backgroundColor);
            if (bg && bg.a >= 0.5) {
                return rgbToOklch(bg).l < 0.5;
            }
            cur = cur.parentElement;
        }
    } catch {
        return false;
    }
    return false;
}

interface RuleProcessState {
    neededLightDarkSurfaceCheck: boolean;
}

function processRuleList(
    rules: ArrayLike<CSSRule>,
    themeBg: RgbaColor,
    themeFg: RgbaColor,
    isDark: boolean,
    section: HTMLElement | null,
    out: string[],
    visited: Set<CSSStyleSheet>,
    state: RuleProcessState
): void {
    for (let i = 0; i < rules.length; i++) {
        const rule = rules[i] as CSSRule & {
            selectorText?: string;
            style?: CSSStyleDeclaration;
            conditionText?: string;
            media?: { mediaText?: string };
            cssRules?: ArrayLike<CSSRule>;
            styleSheet?: CSSStyleSheet | null;
        };

        if (rule.styleSheet && !visited.has(rule.styleSheet)) {
            visited.add(rule.styleSheet);
            const imported = safeGetRules(rule.styleSheet);
            if (imported) {
                processRuleList(imported, themeBg, themeFg, isDark, section, out, visited, state);
            }
            continue;
        }

        if (rule.cssRules && !rule.selectorText) {
            const mediaText = rule.media?.mediaText || rule.conditionText || '';
            if (mediaText && DARK_MEDIA_REGEX.test(mediaText)) continue;
            const nestedOut: string[] = [];
            processRuleList(rule.cssRules, themeBg, themeFg, isDark, section, nestedOut, visited, state);
            if (nestedOut.length > 0) {
                if (rule.media?.mediaText) {
                    out.push(`@media ${rule.media.mediaText} {\n${nestedOut.join('\n')}\n}`);
                } else if (rule.conditionText) {
                    out.push(`@supports ${rule.conditionText} {\n${nestedOut.join('\n')}\n}`);
                } else {
                    out.push(...nestedOut);
                }
            }
            continue;
        }

        if (!rule.selectorText || !rule.style) continue;

        const rawBg = rule.style.backgroundColor || '';
        const rawFg = rule.style.color || '';
        if (!rawBg && !rawFg) continue;

        const decls: string[] = [];
        let effectiveBg = themeBg;
        let hasDeclaredBg = false;

        if (rawBg) {
            const parsedBg = parseCssColor(rawBg);
            if (parsedBg) {
                hasDeclaredBg = parsedBg.a >= MIN_ALPHA;
                const bgResult = adaptBackgroundColor(parsedBg, themeBg, isDark);
                effectiveBg = bgResult.effectiveBg;
                if (bgResult.cssValue !== null) {
                    decls.push(`background-color: ${bgResult.cssValue} !important;`);
                }
            }
        }

        if (rawFg) {
            const parsedFg = parseCssColor(rawFg);
            if (parsedFg) {
                const adaptedFg = adaptForegroundColor(parsedFg, effectiveBg, themeFg);
                if (adaptedFg !== null) {
                    let skipForDarkCardInLightMode = false;
                    if (!isDark && !hasDeclaredBg) {
                        state.neededLightDarkSurfaceCheck = true;
                        skipForDarkCardInLightMode = isRuleTargetInsideDarkSurface(rule.selectorText, section);
                    }
                    if (!skipForDarkCardInLightMode) {
                        decls.push(`color: ${adaptedFg} !important;`);
                    }
                }
            }
        }

        if (decls.length > 0) {
            out.push(`${rule.selectorText} { ${decls.join(' ')} }`);
        }
    }
}

function restoreInlineElement(el: HTMLElement): void {
    if (el.hasAttribute(ORIG_COLOR_ATTR)) {
        const orig = el.getAttribute(ORIG_COLOR_ATTR) || '';
        const prio = el.getAttribute(ORIG_COLOR_PRIO_ATTR) || '';
        if (orig) el.style.setProperty('color', orig, prio);
        else el.style.removeProperty('color');
    }
    if (el.hasAttribute(ORIG_BG_ATTR)) {
        const orig = el.getAttribute(ORIG_BG_ATTR) || '';
        const prio = el.getAttribute(ORIG_BG_PRIO_ATTR) || '';
        if (orig) el.style.setProperty('background-color', orig, prio);
        else el.style.removeProperty('background-color');
    }
    el.removeAttribute(ADAPTED_INLINE_ATTR);
}

export function restoreInlineAdaptiveColors(section: HTMLElement | null): void {
    if (!section || noInlineColorSections.has(section) || typeof section.querySelectorAll !== 'function') return;
    const adapted = section.querySelectorAll<HTMLElement>(`[${ADAPTED_INLINE_ATTR}="1"]`);
    for (let i = 0; i < adapted.length; i++) {
        restoreInlineElement(adapted[i]);
    }
}

interface InlineColorWritePlan {
    readonly el: HTMLElement;
    readonly captureOrigColor: boolean;
    readonly origInlineColor: string;
    readonly origColorPrio: string;
    readonly captureOrigBg: boolean;
    readonly origBgRaw: string;
    readonly origBgPrio: string;
    readonly bgAction: 'none' | 'adapt' | 'restore';
    readonly adaptedBg: string | null;
    readonly fgAction: 'none' | 'adapt' | 'restore' | 'remove';
    readonly adaptedFg: string | null;
    readonly changed: boolean;
}

function adaptInlineElements(
    section: HTMLElement,
    themeBg: RgbaColor,
    themeFg: RgbaColor,
    isDark: boolean
): void {
    if (noInlineColorSections.has(section) || typeof section.querySelectorAll !== 'function') return;
    const candidates = section.querySelectorAll<HTMLElement>(
        `${INLINE_COLOR_SELECTOR}, [${ADAPTED_INLINE_ATTR}="1"]`
    );
    if (candidates.length === 0) return;

    const plans: InlineColorWritePlan[] = [];
    const ancestorBgCache = !isDark ? new Map<HTMLElement, RgbaColor | null>() : null;

    // Phase 1: Pure read pass (collects styles & computed ancestor backgrounds without interleaving DOM writes)
    for (let i = 0; i < candidates.length; i++) {
        const el = candidates[i];
        if (typeof el.closest === 'function' && el.closest('svg')) continue;
        if (!el.style || typeof el.style.setProperty !== 'function') continue;

        const hasOrigColorAttr = el.hasAttribute(ORIG_COLOR_ATTR);
        const origInlineColor = hasOrigColorAttr
            ? (el.getAttribute(ORIG_COLOR_ATTR) || '')
            : (el.style.getPropertyValue('color') || '');
        const origColorPrio = hasOrigColorAttr
            ? (el.getAttribute(ORIG_COLOR_PRIO_ATTR) || '')
            : (el.style.getPropertyPriority('color') || '');

        const hasOrigBgAttr = el.hasAttribute(ORIG_BG_ATTR);
        const origBgRaw = hasOrigBgAttr
            ? (el.getAttribute(ORIG_BG_ATTR) || '')
            : (el.style.getPropertyValue('background-color') || '');
        const origBgPrio = hasOrigBgAttr
            ? (el.getAttribute(ORIG_BG_PRIO_ATTR) || '')
            : (el.style.getPropertyPriority('background-color') || '');

        const effectiveColorRaw = origInlineColor || (el.tagName === 'FONT' ? (el.getAttribute('color') || '') : '');

        let changed = false;
        let effectiveBg = themeBg;
        let hasDeclaredBg = false;
        let bgAction: InlineColorWritePlan['bgAction'] = 'none';
        let adaptedBg: string | null = null;

        if (origBgRaw) {
            const parsedBg = parseCssColor(origBgRaw);
            if (parsedBg) {
                hasDeclaredBg = parsedBg.a >= MIN_ALPHA;
                const bgResult = adaptBackgroundColor(parsedBg, themeBg, isDark);
                effectiveBg = bgResult.effectiveBg;
                if (bgResult.cssValue !== null) {
                    bgAction = 'adapt';
                    adaptedBg = bgResult.cssValue;
                    changed = true;
                } else {
                    bgAction = 'restore';
                }
            }
        }

        let fgAction: InlineColorWritePlan['fgAction'] = 'none';
        let adaptedFg: string | null = null;

        if (effectiveColorRaw) {
            const parsedFg = parseCssColor(effectiveColorRaw);
            if (parsedFg) {
                let effectiveForFg = effectiveBg;
                if (!hasDeclaredBg && !isDark) {
                    const ancestorBg = findOpaqueAncestorBg(el, ancestorBgCache);
                    if (ancestorBg) effectiveForFg = ancestorBg;
                }
                const nextFg = adaptForegroundColor(parsedFg, effectiveForFg, themeFg);
                if (nextFg !== null) {
                    fgAction = 'adapt';
                    adaptedFg = nextFg;
                    changed = true;
                } else if (origInlineColor) {
                    fgAction = 'restore';
                } else {
                    fgAction = 'remove';
                }
            }
        }

        plans.push({
            el,
            captureOrigColor: !hasOrigColorAttr,
            origInlineColor,
            origColorPrio,
            captureOrigBg: !hasOrigBgAttr,
            origBgRaw,
            origBgPrio,
            bgAction,
            adaptedBg,
            fgAction,
            adaptedFg,
            changed,
        });
    }

    // Phase 2: Pure write pass
    for (let i = 0; i < plans.length; i++) {
        const plan = plans[i];
        const { el } = plan;
        if (plan.captureOrigColor) {
            el.setAttribute(ORIG_COLOR_ATTR, plan.origInlineColor);
            el.setAttribute(ORIG_COLOR_PRIO_ATTR, plan.origColorPrio);
        }
        if (plan.captureOrigBg) {
            el.setAttribute(ORIG_BG_ATTR, plan.origBgRaw);
            el.setAttribute(ORIG_BG_PRIO_ATTR, plan.origBgPrio);
        }
        if (plan.bgAction === 'adapt' && plan.adaptedBg !== null) {
            el.style.setProperty('background-color', plan.adaptedBg, 'important');
        } else if (plan.bgAction === 'restore') {
            el.style.setProperty('background-color', plan.origBgRaw, plan.origBgPrio);
        }
        if (plan.fgAction === 'adapt' && plan.adaptedFg !== null) {
            el.style.setProperty('color', plan.adaptedFg, 'important');
        } else if (plan.fgAction === 'restore') {
            el.style.setProperty('color', plan.origInlineColor, plan.origColorPrio);
        } else if (plan.fgAction === 'remove') {
            el.style.removeProperty('color');
        }
        if (plan.changed) {
            el.setAttribute(ADAPTED_INLINE_ATTR, '1');
        } else {
            el.removeAttribute(ADAPTED_INLINE_ATTR);
        }
    }
}

function findOpaqueAncestorBg(
    el: HTMLElement,
    cache: Map<HTMLElement, RgbaColor | null> | null
): RgbaColor | null {
    if (typeof window === 'undefined' || typeof window.getComputedStyle !== 'function') return null;
    const chain: HTMLElement[] = [];
    let cur = el.parentElement;
    let resolved: RgbaColor | null = null;
    while (cur && cur !== document.body) {
        if (cache && cache.has(cur)) {
            resolved = cache.get(cur) ?? null;
            break;
        }
        chain.push(cur);
        const bg = parseCssColor(window.getComputedStyle(cur).backgroundColor);
        if (bg && bg.a >= 0.5) {
            resolved = bg;
            break;
        }
        cur = cur.parentElement;
    }
    if (cache) {
        for (let i = 0; i < chain.length; i++) {
            cache.set(chain[i], resolved);
        }
    }
    return resolved;
}

let cachedSheetKey = '';
let cachedSheetsRef: CSSStyleSheet[] = [];
let cachedSheetCss = '';
let cachedSheetHasNativeDark = false;
let cachedSheetNeedsLightDarkSurfaceCheck = false;

function sameSheetRefs(a: readonly CSSStyleSheet[], b: readonly CSSStyleSheet[]): boolean {
    if (a.length !== b.length) return false;
    for (let i = 0; i < a.length; i++) {
        if (a[i] !== b[i]) return false;
    }
    return true;
}

function buildSheetCacheKey(
    palette: PaletteState,
    isDark: boolean,
    sheets: readonly CSSStyleSheet[]
): string | null {
    if (typeof document === 'undefined' || !document.head) return null;
    const parts: string[] = [palette.bgHex || '', palette.fgHex || '', isDark ? '1' : '0', String(sheets.length)];
    if (typeof document.head.querySelectorAll === 'function') {
        const links = document.head.querySelectorAll<HTMLLinkElement>('link[data-mr-chapter-css="true"]');
        for (let i = 0; i < links.length; i++) {
            parts.push(links[i].getAttribute('href') || '');
            parts.push(links[i].sheet ? '1' : '0');
        }
    }
    const chapterStyle = document.getElementById?.('mr-chapter-style') as HTMLStyleElement | null;
    parts.push(chapterStyle?.textContent || '');
    return parts.join('\u0001');
}

export function clearAdaptiveColors(section?: HTMLElement | null): void {
    cachedSheetKey = '';
    cachedSheetsRef = [];
    cachedSheetCss = '';
    cachedSheetHasNativeDark = false;
    cachedSheetNeedsLightDarkSurfaceCheck = false;
    setAdaptiveCss('');
    const targetSection = section !== undefined
        ? section
        : (typeof document !== 'undefined'
            ? document.querySelector?.<HTMLElement>('section.mr-chapter') ?? null
            : null);
    restoreInlineAdaptiveColors(targetSection);
}

/**
 * Recomputes contrast-preserving overrides for the active chapter's stylesheets and inline styles.
 * Short-circuits when `filter-colors` is active, the chapter is fixed-layout, or native dark CSS exists.
 */
export function refreshAdaptiveColors(
    palette: PaletteState = readerStore.getState().palette,
    sectionOverride?: HTMLElement | null
): void {
    if (typeof document === 'undefined' || !document.head) return;

    const section = sectionOverride !== undefined
        ? sectionOverride
        : (document.querySelector?.<HTMLElement>('section.mr-chapter') ?? null);

    if (document.body?.classList?.contains?.('filter-colors')) {
        clearAdaptiveColors(section);
        return;
    }

    if (section?.classList?.contains?.('mr-fixed-layout')) {
        clearAdaptiveColors(section);
        return;
    }

    const themeBg = parseCssColor(palette.bgHex);
    const themeFg = parseCssColor(palette.fgHex);
    if (!themeBg || !themeFg) {
        clearAdaptiveColors(section);
        return;
    }

    const isDark = Boolean(palette.isDark ?? (rgbToOklch(themeBg).l < DARK_THEME_MAX_L));
    if (section && noStylesheetColorSections.has(section)) {
        setAdaptiveCss('');
        adaptInlineElements(section, themeBg, themeFg, isDark);
        return;
    }
    const sheets = collectChapterSheets();
    const sheetKey = buildSheetCacheKey(palette, isDark, sheets);

    if (
        sheetKey !== null &&
        sheetKey === cachedSheetKey &&
        sameSheetRefs(sheets, cachedSheetsRef) &&
        !cachedSheetNeedsLightDarkSurfaceCheck
    ) {
        if (cachedSheetHasNativeDark) {
            setAdaptiveCss('');
            restoreInlineAdaptiveColors(section);
            return;
        }
        setAdaptiveCss(cachedSheetCss);
        if (section) {
            adaptInlineElements(section, themeBg, themeFg, isDark);
        }
        return;
    }

    if (isDark && sheets.length > 0) {
        const visitedDark = new Set<CSSStyleSheet>();
        for (let i = 0; i < sheets.length; i++) {
            visitedDark.add(sheets[i]);
            const rules = safeGetRules(sheets[i]);
            if (rules && hasNativeDarkMediaRules(rules, visitedDark)) {
                cachedSheetKey = sheetKey ?? '';
                cachedSheetsRef = sheets.slice();
                cachedSheetCss = '';
                cachedSheetHasNativeDark = true;
                cachedSheetNeedsLightDarkSurfaceCheck = false;
                setAdaptiveCss('');
                restoreInlineAdaptiveColors(section);
                return;
            }
        }
    }

    const overrides: string[] = [];
    const visited = new Set<CSSStyleSheet>();
    const ruleState: RuleProcessState = { neededLightDarkSurfaceCheck: false };
    for (let i = 0; i < sheets.length; i++) {
        visited.add(sheets[i]);
        const rules = safeGetRules(sheets[i]);
        if (rules) {
            processRuleList(rules, themeBg, themeFg, isDark, section, overrides, visited, ruleState);
        }
    }

    const cssText = overrides.join('\n');
    cachedSheetKey = sheetKey ?? '';
    cachedSheetsRef = sheets.slice();
    cachedSheetCss = cssText;
    cachedSheetHasNativeDark = false;
    cachedSheetNeedsLightDarkSurfaceCheck = ruleState.neededLightDarkSurfaceCheck;

    setAdaptiveCss(cssText);

    if (section) {
        adaptInlineElements(section, themeBg, themeFg, isDark);
    }
}
