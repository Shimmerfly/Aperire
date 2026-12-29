import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import {
    ADAPTIVE_COLOR_STYLE_ID,
    adaptBackgroundColor,
    adaptForegroundColor,
    contrastRatio,
    markSectionNoInlineColors,
    markSectionNoStylesheetColors,
    parseCssColor,
    refreshAdaptiveColors,
    rgbToOklch,
} from './adaptive-color';
import type { PaletteState } from './types';

const DARK_WHEAT_BG = parseCssColor('#181512')!;
const DARK_WHEAT_FG = parseCssColor('#C8BEB0')!;
const LIGHT_PAPER_BG = parseCssColor('#F5EEDC')!;
const LIGHT_PAPER_FG = parseCssColor('#382B1E')!;

function angularDiff(a: number, b: number): number {
    const diff = Math.abs(a - b) % 360;
    return diff > 180 ? 360 - diff : diff;
}

describe('adaptive-color math & parsing', () => {
    it('parses hex, rgb/rgba, hsl/hsla, named colors, and skips keywords/vars', () => {
        expect(parseCssColor('#000')).toEqual({ r: 0, g: 0, b: 0, a: 1 });
        expect(parseCssColor('#181512')).toEqual({ r: 0x18, g: 0x15, b: 0x12, a: 1 });
        expect(parseCssColor('rgb(34, 34, 34)')).toEqual({ r: 34, g: 34, b: 34, a: 1 });
        expect(parseCssColor('rgb(255 0 128 / 50%)')).toEqual({ r: 255, g: 0, b: 128, a: 0.5 });
        expect(parseCssColor('rgba(10, 20, 30, 0.25)')).toEqual({ r: 10, g: 20, b: 30, a: 0.25 });
        expect(parseCssColor('black')).toEqual({ r: 0, g: 0, b: 0, a: 1 });
        expect(parseCssColor('darkred !important')).toEqual({ r: 139, g: 0, b: 0, a: 1 });

        const hslRed = parseCssColor('hsl(0, 100%, 50%)')!;
        expect(Math.round(hslRed.r)).toBe(255);
        expect(Math.round(hslRed.g)).toBe(0);
        expect(Math.round(hslRed.b)).toBe(0);

        expect(parseCssColor('inherit')).toBeNull();
        expect(parseCssColor('currentColor')).toBeNull();
        expect(parseCssColor('var(--reader-fg)')).toBeNull();
    });

    it('computes accurate WCAG contrast ratios', () => {
        const black = parseCssColor('#000000')!;
        const white = parseCssColor('#ffffff')!;
        expect(contrastRatio(black, white)).toBeCloseTo(21, 1);
        expect(contrastRatio(DARK_WHEAT_FG, DARK_WHEAT_BG)).toBeGreaterThan(9.5);
        expect(contrastRatio(black, DARK_WHEAT_BG)).toBeLessThan(1.3);
    });
});

describe('adaptive-color foreground policy', () => {
    it('leaves already readable colors untouched in both light and dark themes', () => {
        expect(adaptForegroundColor(parseCssColor('#000000')!, LIGHT_PAPER_BG, LIGHT_PAPER_FG)).toBeNull();
        expect(adaptForegroundColor(parseCssColor('#1A4B84')!, LIGHT_PAPER_BG, LIGHT_PAPER_FG)).toBeNull();
        expect(adaptForegroundColor(parseCssColor('#8AB4F8')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBeNull();
        expect(adaptForegroundColor(parseCssColor('#FFD54F')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBeNull();
        expect(adaptForegroundColor(parseCssColor('#FFFFFF')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBeNull();
    });

    it('maps hardcoded dark achromatic ink to var(--reader-fg) on dark backgrounds', () => {
        expect(adaptForegroundColor(parseCssColor('#000000')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBe('var(--reader-fg)');
        expect(adaptForegroundColor(parseCssColor('#222222')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBe('var(--reader-fg)');
        expect(adaptForegroundColor(parseCssColor('#333333')!, DARK_WHEAT_BG, DARK_WHEAT_FG)).toBe('var(--reader-fg)');
    });

    it('lifts mid-gray secondary text to readable contrast without flattening to pure white', () => {
        const adapted = adaptForegroundColor(parseCssColor('#666666')!, DARK_WHEAT_BG, DARK_WHEAT_FG);
        expect(adapted).not.toBeNull();
        expect(adapted).not.toBe('var(--reader-fg)');
        const parsed = parseCssColor(adapted)!;
        expect(contrastRatio(parsed, DARK_WHEAT_BG)).toBeGreaterThanOrEqual(4.5);
        expect(rgbToOklch(parsed).l).toBeLessThan(0.85);
    });

    it('preserves hue while lifting dark chromatic accent colors on dark backgrounds', () => {
        const cases = ['#8B0000', '#1A4B84', '#1B5E20', '#4A148C'];
        for (const hex of cases) {
            const orig = parseCssColor(hex)!;
            const origLch = rgbToOklch(orig);
            const adapted = adaptForegroundColor(orig, DARK_WHEAT_BG, DARK_WHEAT_FG);
            expect(adapted).not.toBeNull();
            expect(adapted).not.toBe('var(--reader-fg)');
            const parsed = parseCssColor(adapted)!;
            const adaptedLch = rgbToOklch(parsed);

            expect(contrastRatio(parsed, DARK_WHEAT_BG)).toBeGreaterThanOrEqual(4.5);
            expect(adaptedLch.c).toBeGreaterThan(0.04);
            expect(angularDiff(origLch.h, adaptedLch.h)).toBeLessThan(8);
        }
    });

    it('protects unreadable pale text on light backgrounds while preserving hue', () => {
        expect(adaptForegroundColor(parseCssColor('#F5F5F5')!, LIGHT_PAPER_BG, LIGHT_PAPER_FG)).toBe('var(--reader-fg)');

        const paleYellow = parseCssColor('#FFF066')!;
        const adapted = adaptForegroundColor(paleYellow, LIGHT_PAPER_BG, LIGHT_PAPER_FG);
        expect(adapted).not.toBeNull();
        const parsed = parseCssColor(adapted)!;
        expect(contrastRatio(parsed, LIGHT_PAPER_BG)).toBeGreaterThanOrEqual(4.5);
        expect(angularDiff(rgbToOklch(paleYellow).h, rgbToOklch(parsed).h)).toBeLessThan(10);
    });
});

describe('adaptive-color background policy', () => {
    it('strips paper-white achromatic backgrounds in dark mode', () => {
        const whiteRes = adaptBackgroundColor(parseCssColor('#FFFFFF')!, DARK_WHEAT_BG, true);
        expect(whiteRes.cssValue).toBe('transparent');
        expect(whiteRes.effectiveBg).toEqual(DARK_WHEAT_BG);

        const offWhiteRes = adaptBackgroundColor(parseCssColor('#F5F5F5')!, DARK_WHEAT_BG, true);
        expect(offWhiteRes.cssValue).toBe('transparent');
        expect(offWhiteRes.effectiveBg).toEqual(DARK_WHEAT_BG);
    });

    it('darkens bright tinted callout backgrounds in dark mode while keeping hue', () => {
        const pastelBlue = parseCssColor('#E8F4FD')!;
        const res = adaptBackgroundColor(pastelBlue, DARK_WHEAT_BG, true);
        expect(res.cssValue).not.toBeNull();
        expect(res.cssValue).not.toBe('transparent');
        const parsed = parseCssColor(res.cssValue)!;
        const lch = rgbToOklch(parsed);
        expect(lch.l).toBeLessThan(0.4);
        expect(lch.l).toBeGreaterThan(0.18);
        expect(angularDiff(rgbToOklch(pastelBlue).h, lch.h)).toBeLessThan(12);
    });

    it('preserves dark cards in light mode so paired light text stays untouched', () => {
        const darkCard = parseCssColor('#222222')!;
        const bgRes = adaptBackgroundColor(darkCard, LIGHT_PAPER_BG, false);
        expect(bgRes.cssValue).toBeNull();
        expect(adaptForegroundColor(parseCssColor('#EEEEEE')!, bgRes.effectiveBg, LIGHT_PAPER_FG)).toBeNull();
    });
});

describe('refreshAdaptiveColors DOM & CSSOM integration', () => {
    const originalDocument = (globalThis as any).document;
    const originalWindow = (globalThis as any).window;

    function createMockStyleDecl(initial: Record<string, { value: string; prio?: string }> = {}) {
        const map = new Map<string, { value: string; prio: string }>();
        for (const [k, v] of Object.entries(initial)) {
            map.set(k, { value: v.value, prio: v.prio ?? '' });
        }
        return {
            get color() { return map.get('color')?.value ?? ''; },
            get backgroundColor() { return map.get('background-color')?.value ?? ''; },
            getPropertyValue(prop: string) { return map.get(prop)?.value ?? ''; },
            getPropertyPriority(prop: string) { return map.get(prop)?.prio ?? ''; },
            setProperty(prop: string, value: string, prio = '') { map.set(prop, { value, prio }); },
            removeProperty(prop: string) { map.delete(prop); },
        };
    }

    function setupDom(options: {
        chapterRules?: any[];
        externalRules?: any[];
        bodyClasses?: string[];
        sectionClasses?: string[];
        inlineElements?: Array<{
            tagName: string;
            color?: string;
            backgroundColor?: string;
            fontAttrColor?: string;
            inSvg?: boolean;
        }>;
    }) {
        const bodyClassSet = new Set(options.bodyClasses ?? []);
        const sectionClassSet = new Set(['mr-chapter', ...(options.sectionClasses ?? [])]);
        const headChildren: any[] = [];

        const makeEl = (tag: string, id = '') => {
            const attrs: Record<string, string> = {};
            const el: any = {
                tagName: tag.toUpperCase(),
                id,
                textContent: '',
                parentNode: null,
                sheet: null,
                getAttribute: (k: string) => (k === 'id' ? el.id || null : attrs[k] ?? null),
                setAttribute: (k: string, v: string) => {
                    if (k === 'id') el.id = v;
                    else attrs[k] = v;
                },
                hasAttribute: (k: string) => (k === 'id' ? Boolean(el.id) : Object.prototype.hasOwnProperty.call(attrs, k)),
                removeAttribute: (k: string) => { delete attrs[k]; },
            };
            return el;
        };

        const chapterStyle = makeEl('style', 'mr-chapter-style');
        if (options.chapterRules) {
            chapterStyle.sheet = { cssRules: options.chapterRules };
        }
        const customCss = makeEl('style', 'mr-custom-css');
        const linkEls: any[] = [];
        if (options.externalRules) {
            const link = makeEl('link');
            link.setAttribute('data-mr-chapter-css', 'true');
            link.sheet = { cssRules: options.externalRules };
            linkEls.push(link);
            headChildren.push(link);
        }
        headChildren.push(chapterStyle, customCss);
        for (const child of headChildren) child.parentNode = null;

        const head: any = {
            children: headChildren,
            appendChild(child: any) {
                child.parentNode = head;
                headChildren.push(child);
                return child;
            },
            insertBefore(child: any, ref: any) {
                child.parentNode = head;
                const idx = headChildren.indexOf(ref);
                if (idx >= 0) headChildren.splice(idx, 0, child);
                else headChildren.push(child);
                return child;
            },
            querySelectorAll(sel: string) {
                if (sel === 'link[data-mr-chapter-css="true"]') return linkEls;
                return [];
            },
        };
        for (const child of headChildren) child.parentNode = head;

        const inlineEls = (options.inlineElements ?? []).map((spec) => {
            const attrs: Record<string, string> = {};
            if (spec.fontAttrColor) attrs.color = spec.fontAttrColor;
            const initial: Record<string, { value: string }> = {};
            if (spec.color) initial.color = { value: spec.color };
            if (spec.backgroundColor) initial['background-color'] = { value: spec.backgroundColor };
            return {
                tagName: spec.tagName.toUpperCase(),
                style: createMockStyleDecl(initial),
                parentElement: null,
                closest: (sel: string) => (sel === 'svg' && spec.inSvg ? {} : null),
                getAttribute: (k: string) => attrs[k] ?? null,
                setAttribute: (k: string, v: string) => { attrs[k] = v; },
                hasAttribute: (k: string) => Object.prototype.hasOwnProperty.call(attrs, k),
                removeAttribute: (k: string) => { delete attrs[k]; },
            };
        });

        const section: any = {
            tagName: 'SECTION',
            classList: { contains: (c: string) => sectionClassSet.has(c) },
            querySelector: () => null,
            querySelectorAll: () => inlineEls,
        };

        const doc: any = {
            head,
            body: {
                classList: {
                    contains: (c: string) => bodyClassSet.has(c),
                    add: (c: string) => bodyClassSet.add(c),
                    remove: (c: string) => bodyClassSet.delete(c),
                },
            },
            createElement: (tag: string) => makeEl(tag),
            getElementById: (id: string) => headChildren.find((c) => c.id === id) ?? null,
            querySelector: (sel: string) => (sel === 'section.mr-chapter' ? section : null),
        };

        (globalThis as any).document = doc;
        (globalThis as any).window = {};
        return { doc, headChildren, section, inlineEls, bodyClassSet };
    }

    beforeEach(() => {
        (globalThis as any).document = undefined;
        (globalThis as any).window = undefined;
    });

    afterEach(() => {
        (globalThis as any).document = originalDocument;
        (globalThis as any).window = originalWindow;
    });

    const darkPalette: PaletteState = {
        bgHex: '#181512',
        fgHex: '#C8BEB0',
        imgBrightness: 0.82,
        isDark: true,
        darkImageMode: 'dimmed',
    };

    const lightPalette: PaletteState = {
        bgHex: '#F5EEDC',
        fgHex: '#382B1E',
        imgBrightness: 1,
        isDark: false,
        darkImageMode: 'dimmed',
    };

    it('generates adaptive overrides before mr-custom-css for hardcoded black text and tinted accents', () => {
        const { doc, headChildren } = setupDom({
            externalRules: [
                { selectorText: '.calibre p', style: { color: 'rgb(0, 0, 0)', backgroundColor: 'rgb(255, 255, 255)' } },
                { selectorText: '.accent-title', style: { color: '#1A4B84', backgroundColor: '' } },
                { selectorText: '.bright-ok', style: { color: '#8AB4F8', backgroundColor: '' } },
            ],
        });

        refreshAdaptiveColors(darkPalette);

        const adaptiveEl = doc.getElementById(ADAPTIVE_COLOR_STYLE_ID);
        expect(adaptiveEl).not.toBeNull();
        expect(headChildren.indexOf(adaptiveEl)).toBeLessThan(headChildren.indexOf(doc.getElementById('mr-custom-css')));

        const css = adaptiveEl.textContent as string;
        expect(css).toContain('.calibre p { background-color: transparent !important; color: var(--reader-fg) !important; }');
        expect(css).toContain('.accent-title { color: #');
        expect(css).not.toContain('.bright-ok');
    });

    it('respects books with native @media (prefers-color-scheme: dark) rules', () => {
        const { doc } = setupDom({
            chapterRules: [
                { selectorText: 'p', style: { color: '#000000', backgroundColor: '' } },
                {
                    media: { mediaText: '(prefers-color-scheme: dark)' },
                    cssRules: [{ selectorText: 'p', style: { color: '#dddddd', backgroundColor: '' } }],
                },
            ],
        });

        refreshAdaptiveColors(darkPalette);
        const adaptiveEl = doc.getElementById(ADAPTIVE_COLOR_STYLE_ID);
        expect(adaptiveEl?.textContent ?? '').toBe('');
    });

    it('short-circuits and restores inline colors when filter-colors is enabled or fixed-layout chapter is active', () => {
        const { doc, inlineEls, bodyClassSet } = setupDom({
            chapterRules: [{ selectorText: 'p', style: { color: '#000000', backgroundColor: '' } }],
            inlineElements: [{ tagName: 'P', color: '#111111', backgroundColor: '#ffffff' }],
        });

        refreshAdaptiveColors(darkPalette);
        expect(doc.getElementById(ADAPTIVE_COLOR_STYLE_ID)?.textContent).toContain('var(--reader-fg)');
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('var(--reader-fg)');
        expect(inlineEls[0].style.getPropertyValue('background-color')).toBe('transparent');

        bodyClassSet.add('filter-colors');
        refreshAdaptiveColors(darkPalette);
        expect(doc.getElementById(ADAPTIVE_COLOR_STYLE_ID)?.textContent).toBe('');
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('#111111');
        expect(inlineEls[0].style.getPropertyValue('background-color')).toBe('#ffffff');
    });

    it('adapts inline styles and <font color> losslessly and restores on switching back to light mode while skipping svg', () => {
        const { inlineEls } = setupDom({
            inlineElements: [
                { tagName: 'P', color: '#000000', backgroundColor: '#ffffff' },
                { tagName: 'FONT', fontAttrColor: '#111111' },
                { tagName: 'SPAN', color: '#000000', inSvg: true },
            ],
        });

        refreshAdaptiveColors(darkPalette);
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('var(--reader-fg)');
        expect(inlineEls[0].style.getPropertyValue('background-color')).toBe('transparent');
        expect(inlineEls[1].style.getPropertyValue('color')).toBe('var(--reader-fg)');
        expect(inlineEls[2].style.getPropertyValue('color')).toBe('#000000');

        refreshAdaptiveColors(lightPalette);
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('#000000');
        expect(inlineEls[0].style.getPropertyValue('background-color')).toBe('#ffffff');
        expect(inlineEls[1].style.getPropertyValue('color')).toBe('');
    });

    it('skips fixed-layout chapters completely', () => {
        const { doc, inlineEls } = setupDom({
            sectionClasses: ['mr-fixed-layout'],
            chapterRules: [{ selectorText: 'p', style: { color: '#000000', backgroundColor: '' } }],
            inlineElements: [{ tagName: 'P', color: '#000000' }],
        });

        refreshAdaptiveColors(darkPalette);
        expect(doc.getElementById(ADAPTIVE_COLOR_STYLE_ID)?.textContent ?? '').toBe('');
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('#000000');
    });

    it('reuses stylesheet cache in light mode for normal dark-text rules and skips marked no-inline-color sections', () => {
        const { section } = setupDom({
            externalRules: [
                { selectorText: 'p', style: { color: '#111111', backgroundColor: '' } },
            ],
            inlineElements: [{ tagName: 'P', color: '#ffffff' }],
        });

        let querySelectorCalls = 0;
        let querySelectorAllCalls = 0;
        section.querySelector = () => {
            querySelectorCalls++;
            return null;
        };
        const origQsa = section.querySelectorAll;
        section.querySelectorAll = (sel: string) => {
            querySelectorAllCalls++;
            return origQsa(sel);
        };

        markSectionNoInlineColors(section as unknown as HTMLElement);
        refreshAdaptiveColors(lightPalette, section as unknown as HTMLElement);
        refreshAdaptiveColors(lightPalette, section as unknown as HTMLElement);

        expect(querySelectorCalls).toBe(0);
        expect(querySelectorAllCalls).toBe(0);
    });

    it('short-circuits stylesheet scanning when section is marked no-stylesheet-colors', () => {
        const { doc, section, inlineEls } = setupDom({
            chapterRules: [{ selectorText: 'p', style: { color: '#000000', backgroundColor: '' } }],
            inlineElements: [{ tagName: 'P', color: '#111111' }],
        });

        markSectionNoStylesheetColors(section as unknown as HTMLElement);
        refreshAdaptiveColors(darkPalette, section as unknown as HTMLElement);
        expect(doc.getElementById(ADAPTIVE_COLOR_STYLE_ID)?.textContent ?? '').toBe('');
        expect(inlineEls[0].style.getPropertyValue('color')).toBe('var(--reader-fg)');
    });
});
