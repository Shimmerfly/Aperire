import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import { readerStore } from './store';
import { applyLayoutClassesToDom } from './theme';
import { resolveTapAction } from './gestures';
import { PagedLayout, findPagedVisibleBlock } from './stage/paged-layout';
import { ScrollLayout, findTopVisibleBlock } from './stage/scroll-layout';
import type { TapConfig } from './types';

function createClassList() {
    const set = new Set<string>();
    return {
        add: (...cls: string[]) => cls.forEach((c) => set.add(c)),
        remove: (...cls: string[]) => cls.forEach((c) => set.delete(c)),
        toggle: (cls: string, force?: boolean) => {
            if (force === undefined) {
                if (set.has(cls)) {
                    set.delete(cls);
                    return false;
                }
                set.add(cls);
                return true;
            }
            if (force) {
                set.add(cls);
                return true;
            }
            set.delete(cls);
            return false;
        },
        contains: (cls: string) => set.has(cls),
        [Symbol.iterator]: () => set.values(),
    };
}

describe('Vertical-RL & RTL Layout Engine Specifications', () => {
    const origWindow = (globalThis as any).window;
    const origDocument = (globalThis as any).document;

    let htmlEl: any;
    let bodyEl: any;
    let scrollToCalls: Array<any>;
    let mockScrollX: number;
    let mockScrollY: number;

    beforeEach(() => {
        scrollToCalls = [];
        mockScrollX = 0;
        mockScrollY = 0;

        htmlEl = {
            classList: createClassList(),
            style: { touchAction: '', setProperty: () => {} },
            scrollWidth: 360,
            scrollHeight: 800,
            get scrollLeft() { return mockScrollX; },
            get scrollTop() { return mockScrollY; },
            getBoundingClientRect: () => ({ left: 0, top: 0, right: 360, bottom: 800, width: 360, height: 800 }),
        };
        bodyEl = {
            classList: createClassList(),
            style: { touchAction: '', setProperty: () => {} },
            querySelectorAll: () => [],
            appendChild: () => {},
        };

        (globalThis as any).document = {
            documentElement: htmlEl,
            body: bodyEl,
            head: { querySelectorAll: () => [], appendChild: () => {} },
            getElementById: () => null,
            querySelector: () => null,
            createElement: () => ({ id: '', style: {}, classList: createClassList(), getAnimations: () => [] }),
        };

        (globalThis as any).window = {
            innerWidth: 360,
            innerHeight: 800,
            visualViewport: { width: 360, height: 800 },
            get scrollX() { return mockScrollX; },
            get scrollY() { return mockScrollY; },
            scrollTo: (arg1: any, arg2?: any) => {
                scrollToCalls.push(arg2 !== undefined ? { left: arg1, top: arg2 } : arg1);
                if (typeof arg1 === 'object' && arg1 !== null) {
                    if (typeof arg1.left === 'number') mockScrollX = arg1.left;
                    if (typeof arg1.top === 'number') mockScrollY = arg1.top;
                } else {
                    if (typeof arg1 === 'number') mockScrollX = arg1;
                    if (typeof arg2 === 'number') mockScrollY = arg2;
                }
            },
        };

        readerStore.update('layout', {
            mode: 'paged',
            writingMode: 'horizontal-tb',
            progression: 'ltr',
            animation: 'none',
            scrollStepFraction: 0.9,
        });
    });

    afterEach(() => {
        readerStore.update('layout', {
            mode: 'paged',
            writingMode: 'horizontal-tb',
            progression: 'ltr',
            animation: 'slide',
            scrollStepFraction: 0.9,
        });
        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
    });

    it('applyLayoutClassesToDom toggles orthogonal mode, writingMode, progression, columnMode, and touchAction', () => {
        applyLayoutClassesToDom({ mode: 'scroll', writingMode: 'horizontal-tb', progression: 'ltr', columnMode: 'auto' }, 360);
        expect(htmlEl.classList.contains('scroll-mode')).toBe(true);
        expect(htmlEl.classList.contains('paged-mode')).toBe(false);
        expect(htmlEl.classList.contains('paged-double-column')).toBe(false);
        expect(htmlEl.classList.contains('writing-horizontal')).toBe(true);
        expect(htmlEl.classList.contains('progression-ltr')).toBe(true);
        expect(htmlEl.style.touchAction).toBe('pan-y');

        applyLayoutClassesToDom({ mode: 'scroll', writingMode: 'vertical-rl', progression: 'rtl', columnMode: 'double' }, 900);
        expect(htmlEl.classList.contains('scroll-mode')).toBe(true);
        expect(htmlEl.classList.contains('paged-double-column')).toBe(false);
        expect(htmlEl.classList.contains('writing-vertical-rl')).toBe(true);
        expect(htmlEl.classList.contains('writing-horizontal')).toBe(false);
        expect(htmlEl.classList.contains('progression-rtl')).toBe(true);
        expect(htmlEl.style.touchAction).toBe('pan-x');

        applyLayoutClassesToDom({ mode: 'paged', writingMode: 'vertical-rl', progression: 'rtl', columnMode: 'double' }, 900);
        expect(htmlEl.classList.contains('paged-mode')).toBe(true);
        expect(htmlEl.classList.contains('paged-double-column')).toBe(false);
        expect(htmlEl.classList.contains('scroll-mode')).toBe(false);
        expect(htmlEl.classList.contains('writing-vertical-rl')).toBe(true);
        expect(htmlEl.style.touchAction).toBe('');

        applyLayoutClassesToDom({ mode: 'paged', writingMode: 'horizontal-tb', progression: 'ltr', columnMode: 'auto' }, 800);
        expect(htmlEl.classList.contains('paged-double-column')).toBe(true);

        applyLayoutClassesToDom({ mode: 'paged', writingMode: 'horizontal-tb', progression: 'ltr', columnMode: 'single' }, 800);
        expect(htmlEl.classList.contains('paged-double-column')).toBe(false);
    });

    it('resolveTapAction mirrors left_right and edge_only zones in RTL progression', () => {
        const baseConfig: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right',
        };

        // LTR: left = prev, right = next
        expect(resolveTapAction(0.1, 0.5, baseConfig, false)).toBe('prev');
        expect(resolveTapAction(0.9, 0.5, baseConfig, false)).toBe('next');

        // RTL: left = next, right = prev
        expect(resolveTapAction(0.1, 0.5, baseConfig, true)).toBe('next');
        expect(resolveTapAction(0.9, 0.5, baseConfig, true)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, baseConfig, true)).toBe('toggle');

        // RTL + swapTapZones flips back
        expect(resolveTapAction(0.1, 0.5, { ...baseConfig, swapTapZones: true }, true)).toBe('prev');
        expect(resolveTapAction(0.9, 0.5, { ...baseConfig, swapTapZones: true }, true)).toBe('next');

        // Edge-only RTL
        const edgeConfig: TapConfig = { ...baseConfig, tapZoneLayout: 'edge_only' };
        expect(resolveTapAction(0.05, 0.5, edgeConfig, true)).toBe('next');
        expect(resolveTapAction(0.95, 0.5, edgeConfig, true)).toBe('prev');

        // Up/Down remains vertical regardless of RTL
        const upDownConfig: TapConfig = { ...baseConfig, tapZoneLayout: 'up_down' };
        expect(resolveTapAction(0.5, 0.1, upDownConfig, true)).toBe('prev');
        expect(resolveTapAction(0.5, 0.9, upDownConfig, true)).toBe('next');
    });

    it('PagedLayout in vertical-rl measures vertical multi-column pages and translates along Y axis', () => {
        readerStore.update('layout', {
            mode: 'paged',
            writingMode: 'vertical-rl',
            progression: 'rtl',
            animation: 'none',
            scrollStepFraction: 0.9,
        });

        const block0 = { getBoundingClientRect: () => ({ left: 200, right: 340, top: 10, bottom: 200 }) } as any;
        const block1 = { getBoundingClientRect: () => ({ left: 200, right: 340, top: 840, bottom: 1100 }) } as any;

        const section = {
            style: { transform: '', opacity: '1' },
            scrollWidth: 360,
            scrollHeight: 2432, // 3 pages: 800*3 + 16*2 = 2432
            getAttribute: (name: string) => name === 'data-chapter-index' ? '2' : null,
            querySelectorAll: () => [block0, block1],
            getAnimations: () => [],
            classList: createClassList(),
        } as any;

        const paged = new PagedLayout();
        const progressEvents: any[] = [];
        paged.setCallbacks({
            onProgress: (info) => progressEvents.push(info),
            onBoundary: () => {},
        });

        paged.mount({ chapterIndex: 2, section, newBodyClasses: [] });
        const metrics = paged.measureMetrics(section);

        expect(metrics.step).toBe(816); // vh(800) + gap(16)
        expect(metrics.totalPages).toBe(3);
        expect(metrics.maxScroll).toBe(1632);

        paged.turnNextPage({ currentChapterIndex: 2, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(paged.getCurrentOffsetX()).toBe(816);
        expect(section.style.transform).toBe('translate3d(0px, -816px, 0)');
        expect(progressEvents.at(-1)?.currentPage).toBe(2);
        expect(progressEvents.at(-1)?.totalPages).toBe(3);

        // Visible block in vertical-rl paged uses rect.bottom > 20
        const visibleAfterTurn = findPagedVisibleBlock(
            [
                { getBoundingClientRect: () => ({ left: 0, right: 300, top: -800, bottom: -10 }) } as any,
                { getBoundingClientRect: () => ({ left: 0, right: 300, top: 24, bottom: 300 }) } as any,
            ],
            800,
            true
        );
        expect(visibleAfterTurn?.index).toBe(1);
    });

    it('ScrollLayout in vertical-rl scrolls negatively along X axis and locates blocks from right edge', () => {
        readerStore.update('layout', {
            mode: 'scroll',
            writingMode: 'vertical-rl',
            progression: 'rtl',
            animation: 'none',
            scrollStepFraction: 0.9,
        });

        // 3 screens wide: 1080px, viewport 360px -> maxScroll = 720
        const block0 = { getBoundingClientRect: () => ({ left: 200, right: 350, top: 0, bottom: 780 }) } as any;
        const block1 = { getBoundingClientRect: () => ({ left: -240, right: -100, top: 0, bottom: 780 }) } as any;

        const section = {
            style: { transform: '', opacity: '1' },
            scrollWidth: 1080,
            offsetWidth: 1080,
            offsetHeight: 800,
            getAttribute: (name: string) => name === 'data-chapter-index' ? '1' : null,
            querySelectorAll: () => [block0, block1],
            classList: createClassList(),
        } as any;
        htmlEl.scrollWidth = 1080;

        const scroll = new ScrollLayout();
        const boundaries: string[] = [];
        scroll.setCallbacks({
            onProgress: () => {},
            onBoundary: (dir) => boundaries.push(dir),
        });

        scroll.mount({ chapterIndex: 1, section, newBodyClasses: [] });
        const metrics = scroll.measureMetrics(section);
        expect(metrics.step).toBe(360);
        expect(metrics.maxScroll).toBe(720);
        expect(metrics.totalPages).toBe(3);

        // Block 1 has rect.right = -100 at scrollX = 0 -> logical start = 0 + (360 - (-100)) = 460 -> scrollTo({ left: -460, top: 0 })
        scroll.scrollToBlock(1);
        expect(mockScrollX).toBe(-460);
        expect(scrollToCalls.at(-1)).toEqual({ left: -460, top: 0, behavior: 'instant' });

        // At scrollX = -720 (maxScroll), turnNextPage triggers next boundary
        mockScrollX = -720;
        scroll.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(boundaries).toEqual(['next']);

        // Visible block in vertical-rl scroll finds first block with rect.left < vw - 120 (240)
        const visible = findTopVisibleBlock(
            [
                { getBoundingClientRect: () => ({ left: 300, right: 420, top: 0, bottom: 800 }) } as any,
                { getBoundingClientRect: () => ({ left: 100, right: 230, top: 0, bottom: 800 }) } as any,
            ],
            true,
            360
        );
        expect(visible?.index).toBe(1);
    });

    it('horizontal RTL sets html[dir="rtl"], translates positively, and resolves right-edge blocks', () => {
        const attrs = new Map<string, string>();
        htmlEl.setAttribute = (name: string, val: string) => { attrs.set(name, val); };
        htmlEl.removeAttribute = (name: string) => { attrs.delete(name); };

        readerStore.update('layout', {
            mode: 'paged',
            writingMode: 'horizontal-tb',
            progression: 'rtl',
            animation: 'none',
            scrollStepFraction: 0.9,
        });
        applyLayoutClassesToDom(readerStore.getState().layout);
        expect(attrs.get('dir')).toBe('rtl');
        expect(htmlEl.classList.contains('writing-horizontal')).toBe(true);
        expect(htmlEl.classList.contains('progression-rtl')).toBe(true);

        // 3 pages wide: 360 * 3 + 16 * 2 = 1112, step = 376
        const section = {
            style: { transform: '', opacity: '1' },
            scrollWidth: 1112,
            scrollHeight: 800,
            getAttribute: (name: string) => name === 'data-chapter-index' ? '0' : null,
            querySelectorAll: () => [],
            classList: createClassList(),
        } as any;
        htmlEl.scrollWidth = 1112;

        const paged = new PagedLayout();
        paged.mount({ chapterIndex: 0, section, newBodyClasses: [] });
        const metrics = paged.measureMetrics(section);
        expect(metrics.step).toBe(376);
        expect(metrics.totalPages).toBe(3);

        paged.turnNextPage({ currentChapterIndex: 0, totalChapters: 2, scrollStepFraction: 0.9 });
        expect(paged.getCurrentOffsetX()).toBe(376);
        expect(section.style.transform).toBe('translate3d(376px, 0, 0)');

        const visibleRtl = findPagedVisibleBlock(
            [
                { getBoundingClientRect: () => ({ left: 380, right: 720, top: 0, bottom: 100 }) } as any,
                { getBoundingClientRect: () => ({ left: 40, right: 340, top: 0, bottom: 100 }) } as any,
            ],
            360,
            false,
            true
        );
        expect(visibleRtl?.index).toBe(1);

        // Switching back to LTR removes html[dir]
        readerStore.update('layout', { writingMode: 'horizontal-tb', progression: 'ltr' });
        applyLayoutClassesToDom(readerStore.getState().layout);
        expect(attrs.has('dir')).toBe(false);
    });
});
