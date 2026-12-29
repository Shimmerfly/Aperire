import { describe, it, expect, beforeEach } from 'bun:test';
import { ChapterCache, decodeChapterBundleWire } from './cache';
import { DEFAULT_MEMORY_BUDGET, DEFAULT_READER_STATE, setMetadata } from '../store';
import type { ChapterBundlePayload, ReaderMemoryBudget } from '../types';

function makeBudget(overrides: Partial<ReaderMemoryBudget> = {}): ReaderMemoryBudget {
    return { ...DEFAULT_MEMORY_BUDGET, ...overrides };
}

function makeBundle(chapterIndex: number, text = 'Hello'): ChapterBundlePayload {
    return {
        chapterIndex,
        externalCssUrls: [],
        inlineCss: '',
        bodyClasses: [],
        sectionHtml: `<section id="chapter-${chapterIndex}" class="mr-chapter" data-chapter-index="${chapterIndex}"><p>${text}</p></section>`
    };
}

describe('ChapterCache Architecture', () => {
    let cache: ChapterCache;

    beforeEach(() => {
        setMetadata({ ...DEFAULT_READER_STATE.metadata });
        cache = new ChapterCache();
    });

    it('should store and retrieve ChapterBundlePayload', () => {
        const bundle = makeBundle(1);
        cache.set(1, bundle);

        expect(cache.has(1)).toBe(true);
        expect(cache.get(1)).toEqual(bundle);
        expect(cache.has(2)).toBe(false);
    });

    it('should retain bundles across chapter switches', () => {
        const bundle = makeBundle(5, 'Content');
        cache.set(5, bundle);

        expect(cache.has(5)).toBe(true);
        expect(cache.get(5)).toEqual(bundle);
    });

    it('should reflect loading state via isLoading', () => {
        expect(cache.isLoading(1)).toBe(false);
    });

    it('should clear bundleCache when clear() is invoked', () => {
        cache.set(1, makeBundle(1));
        cache.clear();

        expect(cache.has(1)).toBe(false);
        expect(cache.get(1)).toBeUndefined();
    });

    it('should scale cached chapter retention according to memoryBudget', () => {
        setMetadata({ memoryBudget: makeBudget({ maxCachedChapters: 3, maxCacheBytes: 512 * 1024 }) });
        for (let i = 0; i < 15; i++) {
            cache.set(i, makeBundle(i));
        }
        let conservativeRetained = 0;
        for (let i = 0; i < 15; i++) {
            if (cache.has(i)) conservativeRetained++;
        }
        expect(conservativeRetained).toBe(3);

        cache.clear();
        setMetadata({ memoryBudget: makeBudget({ maxCachedChapters: 6 }) });
        for (let i = 0; i < 15; i++) {
            cache.set(i, makeBundle(i));
        }
        let customRetained = 0;
        for (let i = 0; i < 15; i++) {
            if (cache.has(i)) customRetained++;
        }
        expect(customRetained).toBe(6);

        cache.clear();
        setMetadata({ memoryBudget: makeBudget({ maxCachedChapters: 20, maxCacheBytes: 4 * 1024 * 1024 }) });
        for (let i = 0; i < 15; i++) {
            cache.set(i, makeBundle(i));
        }
        let performanceRetained = 0;
        for (let i = 0; i < 15; i++) {
            if (cache.has(i)) performanceRetained++;
        }
        expect(performanceRetained).toBe(15);
    });

    it('should respect preloadScope off, next_only, disabled prepared DOM, and disabled image prewarm', async () => {
        const fetchedUrls: string[] = [];
        const decodedImages: string[] = [];
        const originalFetch = globalThis.fetch;
        const originalImage = globalThis.Image;
        globalThis.fetch = (async (input: RequestInfo | URL) => {
            const url = String(input);
            fetchedUrls.push(url);
            const idx = Number(url.split('/').pop());
            const bundle = makeBundle(idx);
            bundle.sectionHtml = `<section id="chapter-${idx}" class="mr-chapter"><img src="https://reader.aperire.local/img/${idx}.jpg" /></section>`;
            return {
                ok: true,
                status: 200,
                json: async () => bundle,
                text: async () => JSON.stringify(bundle),
            } as Response;
        }) as unknown as typeof fetch;
        (globalThis as unknown as { Image: unknown }).Image = class {
            set src(value: string) {
                decodedImages.push(value);
            }
            decode() {
                return Promise.resolve();
            }
        };

        try {
            const urls = Array.from({ length: 10 }, (_, i) => `https://reader.aperire.local/ch/${i}`);
            setMetadata({
                bookUuid: 'local-book',
                totalChapters: 10,
                minChapterIndex: 0,
                chapterUrls: urls,
                memoryBudget: makeBudget({ preloadScope: 'off', maxPreparedSections: 0, prewarmImages: false }),
                conservativePreload: false,
            });
            cache.scheduleWindowPreload(3);
            await new Promise((resolve) => setTimeout(resolve, 30));
            expect(fetchedUrls).toEqual([]);

            setMetadata({
                memoryBudget: makeBudget({ preloadScope: 'next_only', maxPreparedSections: 0, prewarmImages: false }),
            });
            cache.scheduleWindowPreload(3);
            await new Promise((resolve) => setTimeout(resolve, 40));

            expect(fetchedUrls).toEqual(['https://reader.aperire.local/ch/4']);
            expect(decodedImages).toEqual([]);

            const smallSection = {
                style: { transform: '', opacity: '', willChange: 'transform' },
                childElementCount: 4,
            } as unknown as HTMLElement;
            cache.retainPreparedSection(3, smallSection);
            expect(cache.takePreparedSection(3)).toBeNull();
        } finally {
            globalThis.fetch = originalFetch;
            (globalThis as unknown as { Image: unknown }).Image = originalImage;
            cache.clear();
        }
    });

    it('should trim non-anchor chapters and prepared sections on trimToAnchor', () => {
        setMetadata({ memoryBudget: DEFAULT_MEMORY_BUDGET });
        cache.set(1, makeBundle(1));
        cache.set(2, makeBundle(2));
        cache.set(3, makeBundle(3));
        const section = {
            style: { transform: '', opacity: '', willChange: '' },
            childElementCount: 4,
        } as unknown as HTMLElement;
        cache.retainPreparedSection(2, section);

        cache.trimToAnchor(2);

        expect(cache.has(1)).toBe(false);
        expect(cache.has(2)).toBe(true);
        expect(cache.has(3)).toBe(false);
        expect(cache.takePreparedSection(2)).toBeNull();
    });

    it('should cap preload to [centerIndex + 1] when conservativePreload is enabled', async () => {
        const fetchedUrls: string[] = [];
        const originalFetch = globalThis.fetch;
        globalThis.fetch = (async (input: RequestInfo | URL) => {
            const url = String(input);
            fetchedUrls.push(url);
            const idx = Number(url.split('/').pop());
            return {
                ok: true,
                status: 200,
                json: async () => makeBundle(idx),
                text: async () => JSON.stringify(makeBundle(idx)),
            } as Response;
        }) as unknown as typeof fetch;

        try {
            setMetadata({
                bookUuid: 'online-book',
                totalChapters: 10,
                minChapterIndex: 0,
                chapterUrls: Array.from({ length: 10 }, (_, i) => `https://reader.aperire.local/ch/${i}`),
                memoryBudget: makeBudget({ preloadScope: 'expanded' }),
                conservativePreload: true,
            });
            cache.scheduleWindowPreload(3);
            await new Promise((resolve) => setTimeout(resolve, 40));

            expect(fetchedUrls).toEqual(['https://reader.aperire.local/ch/4']);
        } finally {
            globalThis.fetch = originalFetch;
            cache.clear();
        }
    });

    it('should evict farthest chapters when byte budget is exceeded even below chapter count limit', () => {
        setMetadata({ memoryBudget: DEFAULT_MEMORY_BUDGET });
        const largeText = '字'.repeat(400_000); // ~800 KB UTF-16 per bundle
        cache.set(0, makeBundle(0, largeText));
        cache.set(1, makeBundle(1, largeText));
        cache.set(2, makeBundle(2, largeText)); // exceeds 2 MB budget -> should evict farthest non-anchor

        expect(cache.has(0)).toBe(true); // anchor index 0 protected
        expect(cache.has(2)).toBe(true); // newly inserted protected
        expect(cache.has(1)).toBe(false);
    });

    it('should skip retaining detached DOM for oversized chapters and clear willChange', () => {
        const hugeBundle = makeBundle(3, '文'.repeat(140_000));
        cache.set(3, hugeBundle);
        const hugeSection = {
            style: { transform: 'translate3d(-100px, 0, 0)', opacity: '0.5', willChange: 'transform' },
            childElementCount: 10,
        } as unknown as HTMLElement;

        cache.retainPreparedSection(3, hugeSection);
        expect(hugeSection.style.willChange).toBe('');
        expect(cache.takePreparedSection(3)).toBeNull();

        const manyChildrenSection = {
            style: { transform: '', opacity: '1', willChange: 'transform' },
            childElementCount: 650,
        } as unknown as HTMLElement;
        cache.retainPreparedSection(4, manyChildrenSection);
        expect(manyChildrenSection.style.willChange).toBe('');
        expect(cache.takePreparedSection(4)).toBeNull();
    });

    it('should decode APRB binary wire frames without JSON-escaping sectionHtml', async () => {
        const encoder = new TextEncoder();
        const meta = {
            chapterIndex: 7,
            externalCssUrls: ['/books/u/main.css'],
            inlineCss: 'p{margin:0}',
            bodyClasses: ['body-cls'],
            isFixedLayout: false,
            viewportWidth: 0,
            viewportHeight: 0,
            preAnnotated: true,
            hasInlineColors: false,
            hasFootnoteCandidates: false,
        };
        const html = '<section class="mr-chapter" id="chapter-7"><p>"引号"与\n换行</p></section>';
        const metaBytes = encoder.encode(JSON.stringify(meta));
        const htmlBytes = encoder.encode(html);
        const frame = new Uint8Array(8 + metaBytes.length + htmlBytes.length);
        frame.set([0x41, 0x50, 0x52, 0x42], 0);
        new DataView(frame.buffer).setUint32(4, metaBytes.length, true);
        frame.set(metaBytes, 8);
        frame.set(htmlBytes, 8 + metaBytes.length);

        const decoded = decodeChapterBundleWire(frame.buffer);
        expect(decoded).not.toBeNull();
        expect(decoded?.chapterIndex).toBe(7);
        expect(decoded?.sectionHtml).toBe(html);
        expect(decoded?.preAnnotated).toBe(true);
        expect(decoded?.hasInlineColors).toBe(false);
        expect(decoded?.hasFootnoteCandidates).toBe(false);

        const originalFetch = globalThis.fetch;
        globalThis.fetch = (async () => ({
            ok: true,
            status: 200,
            headers: { get: (k: string) => (k.toLowerCase() === 'content-type' ? 'application/x-aperire-bundle' : null) },
            arrayBuffer: async () => frame.buffer,
        })) as unknown as typeof fetch;

        try {
            setMetadata({
                bookUuid: 'wire-book',
                totalChapters: 10,
                minChapterIndex: 0,
                chapterUrls: Array.from({ length: 10 }, (_, i) => `https://reader.aperire.local/ch/${i}`),
            });
            const loaded = await cache.loadChapter(7);
            expect(loaded?.sectionHtml).toBe(html);
            expect(loaded?.preAnnotated).toBe(true);
        } finally {
            globalThis.fetch = originalFetch;
            cache.clear();
        }
    });
});
