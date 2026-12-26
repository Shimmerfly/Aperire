import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import { PagedLayout, computePagedPagination } from './paged-layout';
import type { StageEntry } from './types';
import { DEFAULT_READER_STATE, readerStore } from '../store';

describe('PagedLayout Pagination Math Specifications', () => {
    describe('computePagedPagination', () => {
        it('should correctly clamp and calculate pages for horizontal layout', () => {
            const p1 = computePagedPagination(0, 1200, 400);
            expect(p1.totalPages).toBe(3);
            expect(p1.currentPage).toBe(1);
            expect(p1.percent).toBe(0);

            const p2 = computePagedPagination(400, 1200, 400);
            expect(p2.currentPage).toBe(2);
            expect(p2.percent).toBe(0.5);

            const p3 = computePagedPagination(800, 1200, 400);
            expect(p3.currentPage).toBe(3);
            expect(p3.percent).toBe(1.0);
        });
    });
});

describe('PagedLayout Isolation & Zero-Scroll Transform Engine', () => {
    let pagedLayout: PagedLayout;
    let headElements: { getAttribute: (attr: string) => string | null; remove: () => void }[] = [];
    let origDocument: any;
    let origWindow: any;

    beforeEach(() => {
        origDocument = (globalThis as any).document;
        origWindow = (globalThis as any).window;
        pagedLayout = new PagedLayout();
        headElements = [];
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });

        (globalThis as any).document = {
            head: {
                querySelectorAll: (selector: string) => {
                    if (selector.includes('data-chapter-index')) {
                        return headElements;
                    }
                    return [];
                },
                appendChild: (el: any) => {
                    headElements.push(el);
                },
                contains: (_el: any) => false
            },
            getElementById: (id: string) => ({
                id,
                style: {},
                innerHTML: '',
                appendChild: () => {},
                querySelectorAll: () => [],
                getAnimations: () => []
            }),
            createElement: (_tag: string) => ({
                id: '',
                style: {},
                appendChild: () => {},
                querySelectorAll: () => [],
                getAnimations: () => []
            }),
            querySelector: () => null,
            documentElement: {
                scrollWidth: 1200
            },
            body: {
                style: {},
                scrollWidth: 1200,
                className: '',
                classList: {
                    value: '',
                    contains: () => false,
                    remove: () => {},
                    add: () => {},
                    [Symbol.iterator]: function* () {}
                },
                appendChild: () => {}
            }
        };

        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
            scrollTo: () => {}
        };
    });

    afterEach(() => {
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        (globalThis as any).document = origDocument;
        (globalThis as any).window = origWindow;
    });

    it('should reset transform and animation layers upon mount', () => {
        const dummySection = {
            scrollWidth: 1200,
            querySelector: () => null,
            querySelectorAll: () => [],
            appendChild: () => {},
            setAttribute: () => {},
            getAttribute: () => '2',
            getAnimations: () => [],
            style: { transform: 'translate3d(-416px, 0, 0)', opacity: '0.5' }
        } as unknown as HTMLElement;

        const entryChapter2: StageEntry = {
            chapterIndex: 2,
            section: dummySection,
            newBodyClasses: [],
            url: 'https://test/ch2.xhtml'
        };

        pagedLayout.mount(entryChapter2);

        expect(dummySection.style.transform).toBe('translate3d(0px, 0, 0)');
        expect(dummySection.style.opacity).toBe('1');
    });

    it('should implement getVisibleBlockIndex returning 0 when no visible blocks found', () => {
        const dummySection = {
            querySelectorAll: () => []
        } as unknown as HTMLElement;

        expect(pagedLayout.getVisibleBlockIndex(dummySection)).toBe(0);
    });

    it('should advance currentOffsetX and persist negative stage transform after turnNextPage without snapping back', async () => {
        let animationResolver: (() => void) | null = null;
        const dummySection = {
            scrollWidth: 1200,
            querySelector: () => null,
            querySelectorAll: () => [],
            getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
            getAnimations: () => [],
            animate: () => ({
                finished: new Promise<void>((resolve) => {
                    animationResolver = resolve;
                }),
                cancel: () => {}
            }),
            style: { transform: '', opacity: '1' }
        } as unknown as HTMLElement;

        pagedLayout.mount({
            chapterIndex: 1,
            section: dummySection,
            newBodyClasses: []
        });

        let reportedPage = 1;
        pagedLayout.setCallbacks({
            onProgress: (info) => {
                reportedPage = info.currentPage;
            },
            onBoundary: () => {}
        });

        pagedLayout.turnNextPage({
            currentChapterIndex: 1,
            totalChapters: 5,
            scrollStepFraction: 0.9,
            fromX: -120
        });

        // 翻页步长 = 视口宽 400 + 列间隙 16 = 416
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(dummySection.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(reportedPage).toBe(2);

        animationResolver!();
        await Promise.resolve();
        await Promise.resolve();

        // 动画完成后舞台 transform 必须锁定在 -416px，绝不可被清空回跳到 0px
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(dummySection.style.transform).toBe('translate3d(-416px, 0, 0)');
    });

    it('should compute accurate block page index when stage already has a negative transform offset', () => {
        // 每页内容宽 400、列间隙 16，故单页步长 416；第 3 页的绝对左边界为 832
        const blocks = [
            { getBoundingClientRect: () => ({ left: -416, right: 0 }) },
            { getBoundingClientRect: () => ({ left: 0, right: 400 }) },
            // 该 rect 对应舞台已平移 -416px 时的测量结果：832 - 416 = 416
            { getBoundingClientRect: () => ({ left: 416, right: 832 }) }
        ];
        const dummySection = {
            scrollWidth: 1200,
            querySelectorAll: () => blocks,
            getAttribute: (attr: string) => attr === 'data-chapter-index' ? '1' : null,
            getAnimations: () => [],
            style: { transform: '', opacity: '1' }
        } as unknown as HTMLElement;

        pagedLayout.mount({
            chapterIndex: 1,
            section: dummySection,
            newBodyClasses: []
        });

        // 未平移时 blockIndex = 1 的 rect.left 为 0，绝对坐标 0，归属第 1 页
        pagedLayout.scrollToBlock(1);
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);

        // 模拟已翻到第 2 页 (offset = 416)
        (pagedLayout as any).applyStageOffset(416);
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);

        // 跳转 blockIndex = 2：rect.left = 416 -> 绝对坐标 416 + 416 = 832
        // targetPage = floor((832 + 2) / 416) = 2 -> targetX = 832
        pagedLayout.scrollToBlock(2);
        expect(pagedLayout.getCurrentOffsetX()).toBe(832);
        expect(dummySection.style.transform).toBe('translate3d(-832px, 0, 0)');
    });
});

interface WaapiAnimHandle {
    animation: Animation;
    resolve: () => void;
    cancelled: boolean;
}

interface WaapiMockSection {
    section: HTMLElement;
    activeAnimations: WaapiAnimHandle[];
    allAnimations: WaapiAnimHandle[];
    animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }>;
    resolveAll: () => void;
}

function createWaapiSection(chapterIndex = 1, scrollWidth = 1232): WaapiMockSection {
    const activeAnimations: WaapiAnimHandle[] = [];
    const allAnimations: WaapiAnimHandle[] = [];
    const animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }> = [];

    const section = {
        scrollWidth,
        querySelector: () => null,
        querySelectorAll: () => [],
        getAttribute: (attr: string) => attr === 'data-chapter-index' ? String(chapterIndex) : null,
        getAnimations: () => activeAnimations.map((h) => h.animation),
        animate: (keyframes: Keyframe[], options: KeyframeAnimationOptions) => {
            animateCalls.push({ keyframes, options });
            let resolveFn!: () => void;
            let rejectFn!: (reason?: unknown) => void;
            const finished = new Promise<void>((res, rej) => {
                resolveFn = res;
                rejectFn = rej;
            });

            const removeFromActive = () => {
                const idx = activeAnimations.indexOf(handle);
                if (idx >= 0) {
                    activeAnimations.splice(idx, 1);
                }
            };

            const animation = {
                finished,
                cancel: () => {
                    if (handle.cancelled) return;
                    handle.cancelled = true;
                    removeFromActive();
                    rejectFn(new DOMException('Animation cancelled', 'AbortError'));
                },
            } as unknown as Animation;

            const handle: WaapiAnimHandle = {
                animation,
                resolve: () => {
                    removeFromActive();
                    resolveFn();
                },
                cancelled: false,
            };

            activeAnimations.push(handle);
            allAnimations.push(handle);
            return animation;
        },
        style: { transform: '', opacity: '1' },
    } as unknown as HTMLElement;

    return {
        section,
        activeAnimations,
        allAnimations,
        animateCalls,
        resolveAll: () => {
            for (const handle of [...activeAnimations]) {
                handle.resolve();
            }
        },
    };
}

function createLayerEl(id: string): { el: HTMLElement; activeAnimations: WaapiAnimHandle[]; allAnimations: WaapiAnimHandle[]; resolveAll: () => void } {
    const activeAnimations: WaapiAnimHandle[] = [];
    const allAnimations: WaapiAnimHandle[] = [];
    const el = {
        id,
        style: { transform: '', opacity: '0' },
        getAnimations: () => activeAnimations.map((h) => h.animation),
        animate: () => {
            let resolveFn!: () => void;
            let rejectFn!: (reason?: unknown) => void;
            const finished = new Promise<void>((res, rej) => {
                resolveFn = res;
                rejectFn = rej;
            });
            const removeFromActive = () => {
                const idx = activeAnimations.indexOf(handle);
                if (idx >= 0) activeAnimations.splice(idx, 1);
            };
            const animation = {
                finished,
                cancel: () => {
                    if (handle.cancelled) return;
                    handle.cancelled = true;
                    removeFromActive();
                    rejectFn(new DOMException('Animation cancelled', 'AbortError'));
                },
            } as unknown as Animation;
            const handle: WaapiAnimHandle = {
                animation,
                resolve: () => {
                    removeFromActive();
                    resolveFn();
                },
                cancelled: false,
            };
            activeAnimations.push(handle);
            allAnimations.push(handle);
            return animation;
        },
    } as unknown as HTMLElement;

    return {
        el,
        activeAnimations,
        allAnimations,
        resolveAll: () => {
            for (const handle of [...activeAnimations]) {
                handle.resolve();
            }
        },
    };
}

async function flushMicrotasks(turns = 12): Promise<void> {
    for (let i = 0; i < turns; i++) {
        await Promise.resolve();
    }
}

describe('PagedLayout Animation Generation Guard & Interruption Invariants', () => {
    let pagedLayout: PagedLayout;
    let shadowLayer: ReturnType<typeof createLayerEl>;
    let scrimLayer: ReturnType<typeof createLayerEl>;
    let origDocument: any;
    let origWindow: any;

    beforeEach(() => {
        origDocument = (globalThis as any).document;
        origWindow = (globalThis as any).window;
        pagedLayout = new PagedLayout();
        shadowLayer = createLayerEl('mr-cover-shadow');
        scrimLayer = createLayerEl('mr-page-scrim');
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout, mode: 'paged', animation: 'slide' });

        (globalThis as any).document = {
            head: {
                querySelectorAll: () => [],
            },
            getElementById: (id: string) => {
                if (id === 'mr-cover-shadow') return shadowLayer.el;
                if (id === 'mr-page-scrim') return scrimLayer.el;
                return null;
            },
            createElement: (tag: string) => createLayerEl(tag).el,
            querySelector: () => null,
            documentElement: { scrollWidth: 1232 },
            body: {
                style: {},
                scrollWidth: 1232,
                className: '',
                classList: {
                    value: '',
                    contains: () => false,
                    remove: () => {},
                    add: () => {},
                    [Symbol.iterator]: function* () {},
                },
                appendChild: () => {},
            },
        };

        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
            scrollTo: () => {},
        };
    });

    afterEach(() => {
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        (globalThis as any).document = origDocument;
        (globalThis as any).window = origWindow;
    });

    it('should not let cancelled first turnNextPage snap transform back or clear isAnimating during rapid second turnNextPage', async () => {
        const mock = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });
        pagedLayout.setCallbacks({ onProgress: () => {}, onBoundary: () => {} });

        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(mock.section.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(true);
        const genA = pagedLayout.getAnimationGeneration();

        // 在动画 A 尚未结束时立即触发第二次翻页 B
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getCurrentOffsetX()).toBe(832);
        expect(mock.section.style.transform).toBe('translate3d(-832px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(true);
        expect(pagedLayout.getAnimationGeneration()).toBeGreaterThan(genA);
        expect(mock.allAnimations[0].cancelled).toBe(true);
        expect(mock.allAnimations[1].cancelled).toBe(false);

        // 冲刷微任务队列，使被取消动画 A 的 AbortError .finally() 执行
        await flushMicrotasks();

        // A 的过期 .finally() 必须是严格空操作：不可把 transform 回滚到 -416px，也不可提前清空 isAnimating
        expect(pagedLayout.getCurrentOffsetX()).toBe(832);
        expect(mock.section.style.transform).toBe('translate3d(-832px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(true);
        expect(mock.allAnimations[1].cancelled).toBe(false);

        // 动画 B 正常结束后才退出 animating 状态
        mock.resolveAll();
        await flushMicrotasks();
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock.section.style.transform).toBe('translate3d(-832px, 0, 0)');
    });

    it('should settle immediately without Web WAAPI layers for native-owned animation modes (cover/fade/curl)', async () => {
        for (const anim of ['cover', 'fade', 'curl'] as const) {
            readerStore.update('layout', { animation: anim });
            const mock = createWaapiSection(1, 1232);
            const reportedPages: number[] = [];
            pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });
            pagedLayout.setCallbacks({
                onProgress: (info) => { reportedPages.push(info.currentPage); },
                onBoundary: () => {},
            });

            pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
            expect(pagedLayout.getCurrentOffsetX()).toBe(416);
            expect(mock.section.style.transform).toBe('translate3d(-416px, 0, 0)');
            expect(pagedLayout.getIsAnimating()).toBe(false);
            expect(mock.animateCalls.length).toBe(0);
            expect(reportedPages).toEqual([2]);
        }
    });

    it('should invalidate active turnNextPage when interrupted by dragFollow, cancelDrag, seekInChapter, restoreProgress, scrollToEnd, or mount', async () => {
        // 1. dragFollow 打断 turnNextPage
        const mock1 = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: mock1.section, newBodyClasses: [] });
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getIsAnimating()).toBe(true);

        pagedLayout.dragFollow(-30);
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock1.allAnimations[0].cancelled).toBe(true);
        expect(mock1.section.style.transform).toBe('translate3d(-446px, 0, 0)');
        await flushMicrotasks();
        expect(mock1.section.style.transform).toBe('translate3d(-446px, 0, 0)');

        // 2. cancelDrag 打断 springBack
        pagedLayout.springBack(-30);
        expect(pagedLayout.getIsAnimating()).toBe(true);
        pagedLayout.cancelDrag();
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock1.allAnimations[1].cancelled).toBe(true);
        await flushMicrotasks();
        expect(mock1.section.style.transform).toBe('translate3d(-416px, 0, 0)');

        // 3. applyStageOffset (seekInChapter) 打断 turnPrevPage
        pagedLayout.turnPrevPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);
        expect(pagedLayout.getIsAnimating()).toBe(true);
        pagedLayout.seekInChapter(1, 3, true);
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');
        await flushMicrotasks();
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');

        // 4. restoreProgress 打断 turnPrevPage
        pagedLayout.turnPrevPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getIsAnimating()).toBe(true);
        pagedLayout.restoreProgress(0.95, undefined, 1);
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');
        await flushMicrotasks();
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');

        // 5. scrollToEnd 打断 turnNextPage
        pagedLayout.seekInChapter(0, 1, false);
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getIsAnimating()).toBe(true);
        pagedLayout.scrollToEnd();
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');
        await flushMicrotasks();
        expect(mock1.section.style.transform).toBe('translate3d(-832px, 0, 0)');

        // 6. mount 新章节 section 打断旧 section 动画
        pagedLayout.seekInChapter(0, 1, false);
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getIsAnimating()).toBe(true);
        const prevAnimCount = mock1.allAnimations.length;
        const mock2 = createWaapiSection(2, 1232);
        pagedLayout.mount({ chapterIndex: 2, section: mock2.section, newBodyClasses: [] });
        expect(mock1.allAnimations[prevAnimCount - 1].cancelled).toBe(true);
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(mock2.section.style.transform).toBe('translate3d(0px, 0, 0)');
        await flushMicrotasks();
        expect(mock2.section.style.transform).toBe('translate3d(0px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(false);
    });

    it('should not let cancelled springBack finally revert a superseding turnNextPage', async () => {
        const mock = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });
        pagedLayout.setCallbacks({ onProgress: () => {}, onBoundary: () => {} });

        pagedLayout.springBack(-80);
        expect(pagedLayout.getIsAnimating()).toBe(true);

        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(mock.allAnimations[0].cancelled).toBe(true);
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(mock.section.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(true);

        await flushMicrotasks();
        expect(mock.section.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(pagedLayout.getIsAnimating()).toBe(true);

        mock.resolveAll();
        await flushMicrotasks();
        expect(pagedLayout.getIsAnimating()).toBe(false);
    });

    it('should maintain AnimationPhase and setIsAnimating generation invariants across none and manual overrides', async () => {
        const mock = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });

        // animType = 'none' 不应卡在 animating 状态
        readerStore.update('layout', { animation: 'none' });
        const genBeforeNone = pagedLayout.getAnimationGeneration();
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getAnimationPhase().kind).toBe('idle');
        expect(pagedLayout.getIsAnimating()).toBe(false);
        expect(pagedLayout.getAnimationGeneration()).toBeGreaterThan(genBeforeNone);
        expect(mock.animateCalls.length).toBe(0);

        // 外部 setIsAnimating 覆写必须作废先前的 .finally()
        readerStore.update('layout', { animation: 'slide' });
        pagedLayout.turnNextPage({ currentChapterIndex: 1, totalChapters: 5, scrollStepFraction: 0.9 });
        expect(pagedLayout.getIsAnimating()).toBe(true);

        pagedLayout.setIsAnimating(false);
        expect(pagedLayout.getIsAnimating()).toBe(false);
        pagedLayout.setIsAnimating(true);
        expect(pagedLayout.getIsAnimating()).toBe(true);

        mock.resolveAll();
        await flushMicrotasks();
        // 先前那次 turnNextPage 的过期 .finally() 不得清掉后续 setIsAnimating(true)
        expect(pagedLayout.getIsAnimating()).toBe(true);
    });

    it('should trigger onBoundary(prev) at page 1 of chapter 1 even when minChapterIndex is 1, and block it at chapter 0', async () => {
        const boundaries: Array<'prev' | 'next'> = [];
        const mockCh1 = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: mockCh1.section, newBodyClasses: [] });
        pagedLayout.setCallbacks({
            onProgress: () => {},
            onBoundary: (dir) => { boundaries.push(dir); },
        });

        pagedLayout.turnPrevPage({
            currentChapterIndex: 1,
            totalChapters: 5,
            minChapterIndex: 1,
            scrollStepFraction: 0.9,
        });
        expect(boundaries).toEqual(['prev']);

        // 第 0 章处于第 1 页向前回翻不可触发 onBoundary('prev')，带拖拽偏移时仅执行回弹
        const mockCh0 = createWaapiSection(0, 1232);
        pagedLayout.mount({ chapterIndex: 0, section: mockCh0.section, newBodyClasses: [] });
        pagedLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 5,
            minChapterIndex: 0,
            scrollStepFraction: 0.9,
        });
        expect(boundaries).toEqual(['prev']);

        pagedLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 5,
            minChapterIndex: 0,
            scrollStepFraction: 0.9,
            fromX: 80,
        });
        expect(boundaries).toEqual(['prev']);
        expect(pagedLayout.getIsAnimating()).toBe(true);

        mockCh0.resolveAll();
        await flushMicrotasks();
        expect(pagedLayout.getIsAnimating()).toBe(false);
    });

    it('should switch gap to 32px in horizontal double-column mode and fall back to 16px on narrow auto or vertical writing', () => {
        const mock = createWaapiSection(1, 2000);
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });

        // Narrow viewport (400px) with auto stays single column (gap = 16 -> step = 416)
        readerStore.update('layout', { columnMode: 'auto', writingMode: 'horizontal-tb' });
        expect(pagedLayout.measureMetrics(mock.section).step).toBe(416);

        // Explicit double column on 400px uses double-column gap (32 -> step = 432)
        readerStore.update('layout', { columnMode: 'double', writingMode: 'horizontal-tb' });
        expect(pagedLayout.measureMetrics(mock.section).step).toBe(432);

        // Wide viewport (800px) with auto enables double column (gap = 32 -> step = 832)
        (globalThis as any).window.innerWidth = 800;
        readerStore.update('layout', { columnMode: 'auto', writingMode: 'horizontal-tb' });
        expect(pagedLayout.measureMetrics(mock.section).step).toBe(832);

        // Explicit single column on wide viewport uses single-column gap (16 -> step = 816)
        readerStore.update('layout', { columnMode: 'single', writingMode: 'horizontal-tb' });
        expect(pagedLayout.measureMetrics(mock.section).step).toBe(816);

        // Vertical writing ignores double column and stays single column (vh = 800, gap = 16 -> step = 816)
        readerStore.update('layout', { columnMode: 'double', writingMode: 'vertical-rl' });
        expect(pagedLayout.measureMetrics(mock.section).step).toBe(816);
    });

    it('should include visible text snippet on checkScrollState even without a prior page turn', () => {
        const mock = createWaapiSection(1, 1232);
        const p1 = { textContent: '   ', querySelector: () => null } as any;
        const p2 = {
            textContent: '  少年站在山崖边缘，凝望着远方的大地。  ',
            querySelector: () => null
        } as any;
        (mock.section as any).querySelectorAll = () => [p1, p2];

        const snippets: Array<string | undefined> = [];
        pagedLayout.setCallbacks({
            onProgress: (info) => snippets.push(info.snippet),
            onBoundary: () => {}
        });
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });
        pagedLayout.checkScrollState(1);

        expect(snippets).toEqual(['少年站在山崖边缘，凝望着远方的大地。']);
    });

    it('advances by one column stride in double-column mode when columnTurnStep is column and avoids trailing blank columns', () => {
        (globalThis as any).window.innerWidth = 800;
        // 800px viewport with 32px gap -> columnWidth = 384, columnStride = 416.
        // 3 columns total width = 3 * 384 + 2 * 32 = 1216.
        const threeColMock = createWaapiSection(1, 1216);
        pagedLayout.mount({ chapterIndex: 1, section: threeColMock.section, newBodyClasses: [] });

        readerStore.update('layout', {
            columnMode: 'double',
            columnTurnStep: 'column',
            writingMode: 'horizontal-tb'
        });
        const metrics3 = pagedLayout.measureMetrics(threeColMock.section);
        expect(metrics3.step).toBe(416);
        expect(metrics3.totalPages).toBe(2);
        expect(metrics3.maxScroll).toBe(416);

        // Turn next advances by 416 (one column) instead of 832 (full spread)
        pagedLayout.turnNextPage({
            currentChapterIndex: 1,
            minChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
            instant: true
        });
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);

        // 2 columns fit in one viewport (scrollWidth = 800) -> single stop, no blank trailing column
        const twoColMock = createWaapiSection(1, 800);
        pagedLayout.mount({ chapterIndex: 1, section: twoColMock.section, newBodyClasses: [] });
        const metrics2 = pagedLayout.measureMetrics(twoColMock.section);
        expect(metrics2.step).toBe(416);
        expect(metrics2.totalPages).toBe(1);
        expect(metrics2.maxScroll).toBe(0);

        // Switching back to spread restores full-spread step (832)
        readerStore.update('layout', { columnTurnStep: 'spread' });
        const spreadMetrics = pagedLayout.measureMetrics(threeColMock.section);
        expect(spreadMetrics.step).toBe(832);
        expect(spreadMetrics.totalPages).toBe(2);
    });

    it('seeks silently during preview and emits progress only when report is true', () => {
        const sectionMock = createWaapiSection(1, 1232);
        pagedLayout.mount({ chapterIndex: 1, section: sectionMock.section, newBodyClasses: [] });
        const reportedPages: number[] = [];
        pagedLayout.setCallbacks({
            onProgress: (info) => reportedPages.push(info.currentPage),
            onBoundary: () => {},
        });

        pagedLayout.seekInChapter(1, 3, false);
        expect(pagedLayout.getCurrentOffsetX()).toBe(832);
        expect(reportedPages).toEqual([]);

        pagedLayout.seekInChapter(0, 1, false);
        expect(pagedLayout.getCurrentOffsetX()).toBe(0);
        expect(reportedPages).toEqual([]);

        pagedLayout.seekInChapter(0.5, 2, true);
        expect(pagedLayout.getCurrentOffsetX()).toBe(416);
        expect(reportedPages).toEqual([2]);
    });

    it('avoids forced layout getBoundingClientRect queries synchronously on turnNextPage commit frame', () => {
        let rectCalls = 0;
        const blocks = Array.from({ length: 16 }, (_, i) => ({
            textContent: `段落 ${i}`,
            querySelector: () => null,
            getBoundingClientRect: () => {
                rectCalls += 1;
                return { left: i * 100, right: i * 100 + 80, top: 0, bottom: 20 };
            },
        }));
        const mock = createWaapiSection(1, 1232);
        (mock.section as any).querySelectorAll = () => blocks;

        const reportedPages: number[] = [];
        pagedLayout.setCallbacks({
            onProgress: (info) => reportedPages.push(info.currentPage),
            onBoundary: () => {},
        });
        pagedLayout.mount({ chapterIndex: 1, section: mock.section, newBodyClasses: [] });
        rectCalls = 0;

        pagedLayout.turnNextPage({
            currentChapterIndex: 1,
            totalChapters: 5,
            scrollStepFraction: 0.9,
            instant: true,
        });

        expect(reportedPages).toEqual([2]);
        expect(rectCalls).toBe(0);
    });
});
