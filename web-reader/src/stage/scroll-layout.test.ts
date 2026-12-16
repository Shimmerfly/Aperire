import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import {
    ScrollLayout,
    computeScrollPagination,
    mergeLineIntervals,
    alignOffsetWithLineIntervals,
} from './scroll-layout';
import { StageManager } from './index';
import { readerStore, setMetadata, DEFAULT_READER_STATE } from '../store';
import { SpringPhysicsTokens } from '../motion';

interface MockHarnessOptions {
    maxPhysicalScrollY?: number;
}

class MockScrollHarness {
    scrollY = 0;
    scrollX = 0;
    scrollHeight = 3000;
    innerHeight = 1000;
    innerWidth = 800;
    nextRafId = 1;
    rafQueue = new Map<number, FrameRequestCallback>();
    cancelledRafIds: number[] = [];
    now = 1000;
    maxPhysicalScrollY?: number;

    private cleanupFns: Array<() => void> = [];

    install(options?: MockHarnessOptions): void {
        this.maxPhysicalScrollY = options?.maxPhysicalScrollY;
        const origWindow = (globalThis as any).window;
        const origDocument = (globalThis as any).document;
        const origRaf = (globalThis as any).requestAnimationFrame;
        const origCancelRaf = (globalThis as any).cancelAnimationFrame;
        const origPerf = (globalThis as any).performance;

        (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback): number => {
            const id = this.nextRafId++;
            this.rafQueue.set(id, cb);
            return id;
        };

        (globalThis as any).cancelAnimationFrame = (id: number): void => {
            if (this.rafQueue.delete(id)) {
                this.cancelledRafIds.push(id);
            }
        };

        const harness = this;
        const docEl = {
            get scrollTop() { return harness.scrollY; },
            get scrollHeight() { return harness.scrollHeight; },
        };

        (globalThis as any).document = {
            head: {
                querySelectorAll: () => [],
            },
            body: {
                style: {},
                classList: {
                    contains: () => false,
                    add: () => {},
                    remove: () => {},
                    [Symbol.iterator]: function* () {},
                },
                querySelectorAll: () => [],
            },
            documentElement: docEl,
            querySelector: () => null,
            querySelectorAll: () => [],
            createElement: (tag: string) => ({
                tagName: tag.toUpperCase(),
                id: '',
                className: '',
                style: {},
                children: [],
                classList: {
                    add: () => {},
                    remove: () => {},
                    contains: () => false,
                },
                getAttribute: () => null,
                setAttribute: () => {},
                appendChild: (child: any) => child,
                remove: () => {},
                querySelectorAll: () => [],
                querySelector: () => null,
            }),
        };

        (globalThis as any).window = {
            get scrollY() { return harness.scrollY; },
            get scrollX() { return harness.scrollX; },
            get innerWidth() { return harness.innerWidth; },
            get innerHeight() { return harness.innerHeight; },
            scrollTo: (optsOrX: any, y?: number) => {
                let targetY = 0;
                if (typeof optsOrX === 'object' && optsOrX !== null) {
                    if (typeof optsOrX.top === 'number') targetY = optsOrX.top;
                    if (typeof optsOrX.left === 'number') harness.scrollX = optsOrX.left;
                } else {
                    harness.scrollX = Number(optsOrX) || 0;
                    targetY = Number(y) || 0;
                }
                if (typeof harness.maxPhysicalScrollY === 'number') {
                    harness.scrollY = Math.min(harness.maxPhysicalScrollY, targetY);
                } else {
                    harness.scrollY = targetY;
                }
            },
            addEventListener: () => {},
            removeEventListener: () => {},
            getSelection: () => ({
                isCollapsed: true,
                rangeCount: 0,
                toString: () => '',
                removeAllRanges: () => {},
            }),
            location: { href: 'https://book.epub.local/init.xhtml' },
            history: { replaceState: () => {} },
            ReaderBridge: { onNativeEvent: () => {} },
        };

        (globalThis as any).performance = {
            now: () => this.now,
        };

        this.cleanupFns.push(() => {
            (globalThis as any).window = origWindow;
            (globalThis as any).document = origDocument;
            (globalThis as any).requestAnimationFrame = origRaf;
            (globalThis as any).cancelAnimationFrame = origCancelRaf;
            (globalThis as any).performance = origPerf;
        });
    }

    advanceFrame(dtMs = 16): boolean {
        this.now += dtMs;
        const entries = Array.from(this.rafQueue.entries());
        if (entries.length === 0) return false;
        const [id, cb] = entries[0];
        this.rafQueue.delete(id);
        cb(this.now);
        return true;
    }

    advanceAllFrames(maxSteps = 60, dtMs = 16): number {
        let count = 0;
        while (count < maxSteps && this.rafQueue.size > 0) {
            this.advanceFrame(dtMs);
            count++;
        }
        return count;
    }

    restore(): void {
        while (this.cleanupFns.length > 0) {
            this.cleanupFns.pop()!();
        }
    }
}

describe('ScrollLayout Pagination Math Specifications', () => {
    describe('computeScrollPagination', () => {
        it('should switch page at 50% midpoint and reach last page at scroll bottom', () => {
            const h = 1000;
            const totalH = 3000;

            const start = computeScrollPagination(0, totalH, h);
            expect(start.totalPages).toBe(3);
            expect(start.currentPage).toBe(1);
            expect(start.percent).toBe(0);

            const beforeMid = computeScrollPagination(499, totalH, h);
            expect(beforeMid.currentPage).toBe(1);

            const afterMid = computeScrollPagination(501, totalH, h);
            expect(afterMid.currentPage).toBe(2);

            const bottom = computeScrollPagination(2000, totalH, h);
            expect(bottom.currentPage).toBe(3);
            expect(bottom.percent).toBe(1.0);
        });

        it('should maintain monotonic page increments when stepping by effectiveStep', () => {
            const h = 1000;
            const totalH = 4000;
            const effectiveStep = 950;

            let y = 0;
            const pages: number[] = [];
            while (y <= totalH - h) {
                const res = computeScrollPagination(y, totalH, h);
                pages.push(res.currentPage);
                y += effectiveStep;
            }

            for (let i = 1; i < pages.length; i++) {
                expect(pages[i]).toBeGreaterThanOrEqual(pages[i - 1]);
                expect(pages[i] - pages[i - 1]).toBeLessThanOrEqual(1);
            }
        });
    });

    describe('ScrollLayout Methods', () => {
        let scrollLayout: ScrollLayout;

        beforeEach(() => {
            scrollLayout = new ScrollLayout();
        });

        it('should implement getVisibleBlockIndex returning 0 when no blocks', () => {
            const dummySection = {
                querySelectorAll: () => []
            } as unknown as HTMLElement;

            expect(scrollLayout.getVisibleBlockIndex(dummySection)).toBe(0);
        });
    });
});

describe('ScrollLayout Spring Dynamics and Convergence Specifications', () => {
    let harness: MockScrollHarness;
    let scrollLayout: ScrollLayout;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();
        scrollLayout = new ScrollLayout();
    });

    afterEach(() => {
        scrollLayout.destroy();
        harness.restore();
    });

    it('should immediately settle without scheduling rAF when already within RestDistanceThreshold of target', () => {
        harness.scrollY = 500;
        scrollLayout.measureMetrics();

        // 目标为 500.4，距当前 scrollY 仅 0.4px (< 1.0px)
        (scrollLayout as any).triggerSmoothScroll(500.4);

        // 已经触发，检查微位移是否立即对齐并取消 rAF
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should converge and cancel rAF when approaching target with micro-displacement', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        // 触发翻页移动一段距离
        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBe(1);

        // 推进若干帧，模拟弹簧数值积分平稳收敛
        const framesRan = harness.advanceAllFrames(60);
        expect(framesRan).toBeGreaterThan(0);
        expect(framesRan).toBeLessThan(60);

        // 最终必须平稳收敛至静止状态，取消 rAF 帧循环
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.scrollY).toBeGreaterThan(0);
    });

    it('should immediately stop at top boundary and trigger onBoundary prev', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        let boundaryFired: string | null = null;
        scrollLayout.setCallbacks({
            onProgress: () => {},
            onBoundary: (dir) => { boundaryFired = dir; },
        });

        scrollLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(boundaryFired).toBe('prev');
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should deterministically stop at bottom boundary even with physical clamping mismatch', () => {
        // maxScroll 为 2000，但物理容器在 1998 发生截断（模拟亚像素或 DOM 高度舍入偏差）
        harness.restore();
        harness = new MockScrollHarness();
        harness.install({ maxPhysicalScrollY: 1998 });
        scrollLayout = new ScrollLayout();
        harness.scrollY = 1900;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);

        // 推进帧循环：由于在 1998 停滞，位移残差连续判定应在数帧内触发强制停机
        const framesRan = harness.advanceAllFrames(50);
        expect(framesRan).toBeLessThan(50);
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('should immediately halt smooth scroll and cancel pending rAF on explicit stopScroll()', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBe(1);

        scrollLayout.stopScroll();

        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
        expect(harness.cancelledRafIds.length).toBeGreaterThan(0);

        // 推进时间，不应再有任何 rAF 回调执行
        const ranAfterStop = harness.advanceAllFrames(10);
        expect(ranAfterStop).toBe(0);
    });

    it('should thoroughly clean up animation state and cached blocks on destroy()', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });

        expect(scrollLayout.isScrolling()).toBe(true);

        scrollLayout.destroy();

        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);

        // destroy 之后调用 getVisibleBlockIndex 应对空段落优雅返回 0
        expect(scrollLayout.getVisibleBlockIndex()).toBe(0);
    });

    it('should advance by configured scrollStepFraction (half screen vs full screen)', () => {
        harness.scrollY = 0;
        scrollLayout.measureMetrics(); // viewportHeight = 1000, maxScroll = 2000

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.5,
            instant: true,
        });
        expect(harness.scrollY).toBe(500);

        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 1.0,
            instant: true,
        });
        expect(harness.scrollY).toBe(1500);

        scrollLayout.turnPrevPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.75,
            instant: true,
        });
        expect(harness.scrollY).toBe(750);
    });
});

describe('StageManager.destroy() Layout Engine Cleanup Integration Specifications', () => {
    let harness: MockScrollHarness;
    let manager: StageManager;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();

        readerStore.update('layout', { mode: 'scroll', animation: 'none', scrollStepFraction: 0.9 });
        setMetadata({
            totalChapters: 3,
            minChapterIndex: 0,
            chapterUrls: [
                'https://book.epub.local/ch0.xhtml',
                'https://book.epub.local/ch1.xhtml',
                'https://book.epub.local/ch2.xhtml',
            ],
        });

        manager = new StageManager();
    });

    afterEach(() => {
        manager.destroy();
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        setMetadata({ ...DEFAULT_READER_STATE.metadata });
        harness.restore();
    });

    it('should deterministically cancel scrollLayout animation frames when StageManager.destroy() is called', () => {
        harness.scrollY = 0;
        manager.scrollLayout.measureMetrics();

        // 模拟滚动模式下的主动按屏翻页
        manager.turnNextPage();

        expect(manager.scrollLayout.isScrolling()).toBe(true);
        expect(harness.rafQueue.size).toBeGreaterThan(0);

        // 触发 StageManager 全局销毁
        manager.destroy();

        // 验证 scrollLayout 彻底停止，rAF 队列被完全清空
        expect(manager.scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);

        // 推进时间验证无任何孤儿帧回调被调度
        const ranAfterDestroy = harness.advanceAllFrames(10);
        expect(ranAfterDestroy).toBe(0);
    });
});

describe('Line-Aligned Scroll Stepping & Overlap Guide Line', () => {
    let harness: MockScrollHarness;
    let scrollLayout: ScrollLayout;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();
        readerStore.update('layout', { mode: 'scroll', animation: 'none', scrollStepFraction: 0.9, scrollGuideLine: false });
        scrollLayout = new ScrollLayout();
    });

    afterEach(() => {
        scrollLayout.destroy();
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        harness.restore();
    });

    it('merges overlapping inline rects into unified visual line intervals', () => {
        const merged = mergeLineIntervals([
            { start: 130, end: 150 },
            { start: 100, end: 120 },
            { start: 102, end: 122 },
            { start: 131, end: 149 },
        ]);
        expect(merged).toEqual([
            { start: 100, end: 122 },
            { start: 130, end: 150 },
        ]);
    });

    it('aligns forward and backward targets to inter-line boundaries without skipping lines', () => {
        const lines = [
            { start: 860, end: 882 },
            { start: 890, end: 912 },
            { start: 920, end: 942 },
        ];

        // Next: rawTarget 900 slices line [890, 912] -> snaps up into gap [882, 890] at 886
        expect(alignOffsetWithLineIntervals(900, 'next', 0, 900, 1000, lines)).toBe(886);
        // Next: rawTarget 886 is already in whitespace -> unchanged
        expect(alignOffsetWithLineIntervals(886, 'next', 0, 886, 1000, lines)).toBe(886);
        // Prev: rawTarget 900 slices line [890, 912] -> snaps down into gap [912, 920] at 916
        expect(alignOffsetWithLineIntervals(900, 'prev', 1800, 900, 1000, lines)).toBe(916);
    });

    it('ignores oversized non-text intervals so tall media cannot hijack scroll step', () => {
        const tallMedia = [{ start: 600, end: 1200 }];
        expect(alignOffsetWithLineIntervals(900, 'next', 0, 900, 1000, tallMedia)).toBe(900);
    });

    it('aligns live DOM turnNextPage and persists/clears document-bound mr-read-zone when enabled', () => {
        const registry = new Map<string, any>();
        const origCSS = (globalThis as any).CSS;
        const origHighlight = (globalThis as any).Highlight;
        class MockHighlight {
            priority = 0;
            ranges: any[];
            constructor(...ranges: any[]) {
                this.ranges = ranges;
            }
        }
        (globalThis as any).CSS = { highlights: registry };
        (globalThis as any).Highlight = MockHighlight;

        try {
            const doc = (globalThis as any).document;
            const textNode: any = { nodeType: 3, nodeValue: 'AAAAAAAAAA' + 'BBBBBBBBBB' + 'CCCCCCCCCC' + 'DDDDDDDDDD', childNodes: [], parentNode: null };
            const paragraph: any = {
                nodeType: 1,
                tagName: 'P',
                childNodes: [textNode],
                parentNode: null,
                contains: () => false,
                getBoundingClientRect: () => ({
                    top: 850 - harness.scrollY,
                    bottom: 1050 - harness.scrollY,
                    left: 0,
                    right: 800,
                    width: 800,
                    height: 200,
                }),
            };
            textNode.parentNode = paragraph;
            const mockSection: any = {
                nodeType: 1,
                tagName: 'SECTION',
                offsetHeight: 3000,
                style: {},
                childNodes: [paragraph],
                querySelectorAll: () => [paragraph],
                getAttribute: () => '0',
            };
            paragraph.parentNode = mockSection;

            const lineRects = () => [
                { top: 860 - harness.scrollY, bottom: 882 - harness.scrollY, left: 0, right: 800, width: 800, height: 22 },
                { top: 890 - harness.scrollY, bottom: 912 - harness.scrollY, left: 0, right: 800, width: 800, height: 22 },
                { top: 960 - harness.scrollY, bottom: 982 - harness.scrollY, left: 0, right: 800, width: 800, height: 22 },
                { top: 990 - harness.scrollY, bottom: 1012 - harness.scrollY, left: 0, right: 800, width: 800, height: 22 },
            ];

            doc.createRange = () => {
                let s = 0;
                let e = textNode.nodeValue.length;
                return {
                    startContainer: textNode,
                    endContainer: textNode,
                    get startOffset() { return s; },
                    get endOffset() { return e; },
                    selectNodeContents: (n: any) => {
                        s = 0;
                        e = n.nodeValue?.length ?? 0;
                    },
                    setStart: (_n: any, offset: number) => { s = offset; },
                    setEnd: (_n: any, offset: number) => { e = offset; },
                    getClientRects: () => {
                        const rects = lineRects();
                        const startLine = Math.min(3, Math.floor(s / 10));
                        const endLine = Math.min(3, Math.floor(Math.max(s, e - 1) / 10));
                        return rects.slice(startLine, endLine + 1);
                    },
                };
            };

            scrollLayout.mount({ chapterIndex: 0, section: mockSection, newBodyClasses: [] });
            scrollLayout.measureMetrics(mockSection);

            // With scrollGuideLine disabled: aligns to 886, leaves mr-read-zone unset
            scrollLayout.turnNextPage({
                currentChapterIndex: 0,
                totalChapters: 3,
                scrollStepFraction: 0.9,
                scrollGuideLine: false,
                instant: true,
            });
            expect(harness.scrollY).toBe(886);
            expect(registry.has('mr-read-zone')).toBe(false);

            // Reset to top and turn with scrollGuideLine enabled (instant): persists read-zone layer
            harness.scrollY = 0;
            scrollLayout.turnNextPage({
                currentChapterIndex: 0,
                totalChapters: 3,
                scrollStepFraction: 0.9,
                scrollGuideLine: true,
                instant: true,
            });
            expect(harness.scrollY).toBe(886);
            const readLayer = registry.get('mr-read-zone');
            expect(readLayer).toBeDefined();
            expect(readLayer.priority).toBe(-1);
            expect(readLayer.ranges.length).toBe(1);
            // Lines 0..2 (0..30) were fully visible; line 3 [990, 1012] was clipped and remains unread
            expect(readLayer.ranges[0].startOffset).toBe(0);
            expect(readLayer.ranges[0].endOffset).toBe(30);

            // External manual scroll drift clears the read-zone layer automatically
            harness.scrollY = 910;
            scrollLayout.checkScrollState(0);
            expect(registry.has('mr-read-zone')).toBe(false);

            // Smooth turn applies and keeps mr-read-zone until stopScroll clears it
            harness.scrollY = 0;
            scrollLayout.turnNextPage({
                currentChapterIndex: 0,
                totalChapters: 3,
                scrollStepFraction: 0.9,
                scrollGuideLine: true,
                instant: false,
            });
            expect(registry.has('mr-read-zone')).toBe(true);
            scrollLayout.stopScroll();
            expect(registry.has('mr-read-zone')).toBe(false);
        } finally {
            (globalThis as any).CSS = origCSS;
            (globalThis as any).Highlight = origHighlight;
        }
    });
});

describe('ScrollLayout Live Extent SSOT & Large Chapter Accuracy', () => {
    let harness: MockScrollHarness;
    let scrollLayout: ScrollLayout;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();
        readerStore.update('layout', { mode: 'scroll', animation: 'none', scrollStepFraction: 0.9, scrollGuideLine: false });
        scrollLayout = new ScrollLayout();
    });

    afterEach(() => {
        scrollLayout.destroy();
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        harness.restore();
    });

    it('never tags large chapters with mr-large-chapter and computes exact initial pagination', () => {
        const addedClasses: string[] = [];
        const blocks = Array.from({ length: 450 }, () => ({
            tagName: 'P',
            textContent: '短段落',
            getBoundingClientRect: () => ({ top: 0, bottom: 24, left: 0, right: 800, width: 800, height: 24 }),
        }));
        const mockSection = {
            tagName: 'SECTION',
            offsetHeight: 90000,
            style: {},
            classList: {
                add: (cls: string) => addedClasses.push(cls),
                remove: () => {},
                contains: (cls: string) => addedClasses.includes(cls),
            },
            querySelectorAll: () => blocks,
            getAttribute: () => '0',
        } as unknown as HTMLElement;

        harness.scrollHeight = 90000;
        scrollLayout.mount({ chapterIndex: 0, section: mockSection, newBodyClasses: [] });
        const metrics = scrollLayout.measureMetrics(mockSection);

        expect(addedClasses).not.toContain('mr-large-chapter');
        expect(metrics.totalPages).toBe(90);
        expect(metrics.maxScroll).toBe(89000);
    });

    it('re-syncs live document extent when height changes asynchronously so bottom always reaches last page and boundary', () => {
        let sectionHeight = 120000;
        const mockSection = {
            tagName: 'SECTION',
            get offsetHeight() { return sectionHeight; },
            style: {},
            querySelectorAll: () => [],
            getAttribute: () => '0',
        } as unknown as HTMLElement;

        harness.scrollHeight = 120000;
        scrollLayout.mount({ chapterIndex: 0, section: mockSection, newBodyClasses: [] });
        scrollLayout.measureMetrics(mockSection);
        expect(scrollLayout.getMetrics().totalPages).toBe(120);

        const reported: Array<{ percent: number; currentPage: number; totalPages: number }> = [];
        let boundaryDir: string | null = null;
        scrollLayout.setCallbacks({
            onProgress: (info) => reported.push({
                percent: info.percent,
                currentPage: info.currentPage,
                totalPages: info.totalPages,
            }),
            onBoundary: (dir) => { boundaryDir = dir; },
        });

        // Simulate real rendered height settling smaller (e.g. font swap / late CSS) without explicit markDirty()
        sectionHeight = 90000;
        harness.scrollHeight = 90000;
        harness.scrollY = 89000;

        scrollLayout.checkScrollState(0);
        expect(reported[reported.length - 1]).toEqual({
            percent: 1,
            currentPage: 90,
            totalPages: 90,
        });

        // Turning next at real bottom must cross chapter immediately instead of stalling against stale 120-page maxScroll
        scrollLayout.turnNextPage({
            currentChapterIndex: 0,
            totalChapters: 3,
            scrollStepFraction: 0.9,
        });
        expect(boundaryDir).toBe('next');

        // Further height change (e.g. late image load expanding content) also updates scrollToEnd target
        sectionHeight = 95000;
        harness.scrollHeight = 95000;
        scrollLayout.scrollToEnd();
        expect(harness.scrollY).toBe(94000);
    });
});

describe('ScrollLayout Continuous Auto-Scroll Specifications', () => {
    let harness: MockScrollHarness;
    let scrollLayout: ScrollLayout;

    beforeEach(() => {
        harness = new MockScrollHarness();
        harness.install();
        scrollLayout = new ScrollLayout();
    });

    afterEach(() => {
        scrollLayout.destroy();
        harness.restore();
    });

    it('advances smoothly with sub-pixel precision, updates speed live, and fires onBoundary at chapter end', () => {
        harness.scrollHeight = 1200; // viewport 1000 -> maxScroll 200
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        let boundaryDir: string | null = null;
        scrollLayout.setCallbacks({
            onProgress: () => {},
            onBoundary: (dir) => { boundaryDir = dir; },
        });

        scrollLayout.setAutoScroll(true, 100);
        expect(scrollLayout.isAutoScrolling()).toBe(true);
        expect(scrollLayout.isScrolling()).toBe(true);

        // Advance a few frames at 100 px/s (16ms/frame ≈ 1.6 px/frame)
        for (let i = 0; i < 10; i++) {
            harness.advanceFrame(16);
        }
        const midOffset = harness.scrollY;
        expect(midOffset).toBeGreaterThan(10);
        expect(midOffset).toBeLessThan(200);
        expect(boundaryDir).toBeNull();

        // Update speed live without dropping rAF loop
        scrollLayout.setAutoScroll(true, 400);
        expect(scrollLayout.isAutoScrolling()).toBe(true);

        // Advance until reaching bottom boundary
        const framesRan = harness.advanceAllFrames(80, 16);
        expect(framesRan).toBeLessThan(80);
        expect(harness.scrollY).toBe(200);
        expect(boundaryDir).toBe('next');
        expect(scrollLayout.isAutoScrolling()).toBe(false);
    });

    it('stops immediately on setAutoScroll(false) or manual stopScroll()', () => {
        harness.scrollHeight = 3000;
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        scrollLayout.setAutoScroll(true, 60);
        expect(scrollLayout.isAutoScrolling()).toBe(true);
        harness.advanceFrame(16);
        const offsetAfterOneFrame = harness.scrollY;
        expect(offsetAfterOneFrame).toBeGreaterThan(0);

        scrollLayout.setAutoScroll(false, 0);
        expect(scrollLayout.isAutoScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);
    });

    it('snaps immediately on ensureRectVisible when instant is true or target is far away', () => {
        harness.scrollHeight = 50000;
        harness.scrollY = 0;
        scrollLayout.measureMetrics();

        // Instant search locate jumps immediately without scheduling smooth scroll rAF
        scrollLayout.ensureRectVisible(
            { top: 24000, bottom: 24024, left: 0, right: 800, width: 800, height: 24 } as DOMRect,
            320,
            5,
            true
        );
        expect(harness.scrollY).toBe(23700);
        expect(scrollLayout.isScrolling()).toBe(false);
        expect(harness.rafQueue.size).toBe(0);

        // Non-instant call (e.g. TTS) > 1.5 viewports away also snaps immediately instead of slow crawling
        harness.scrollY = 0;
        scrollLayout.ensureRectVisible(
            { top: 8000, bottom: 8024, left: 0, right: 800, width: 800, height: 24 } as DOMRect,
            100,
            5,
            false
        );
        expect(harness.scrollY).toBe(7700);
        expect(scrollLayout.isScrolling()).toBe(false);
    });
});
