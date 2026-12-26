import { describe, it, expect, beforeEach, afterEach, spyOn } from 'bun:test';
import { handleReaderCommand, bootstrap } from './index';
import { stageManager } from './stage';
import {
    _resetInboundBridgeForTesting,
    handleReaderCommand as dispatchInboundBridge,
    setupInboundBridge
} from './bridge';
import { DEFAULT_READER_STATE, readerStore, setMetadata } from './store';
import type { ReaderInboundCommand } from './bridge';
import type { ChapterBundlePayload } from './types';

interface Deferred<T = void> {
    promise: Promise<T>;
    resolve: (value: T | PromiseLike<T>) => void;
    reject: (reason?: unknown) => void;
}

function createDeferred<T = void>(): Deferred<T> {
    let resolve!: (value: T | PromiseLike<T>) => void;
    let reject!: (reason?: unknown) => void;
    const promise = new Promise<T>((res, rej) => {
        resolve = res;
        reject = rej;
    });
    return { promise, resolve, reject };
}

interface MockStyle {
    transform: string;
    opacity: string;
    touchAction: string;
    setProperty: (name: string, value: string, priority?: string) => void;
    getPropertyValue: (name: string) => string;
    removeProperty: (name: string) => void;
    [key: string]: any;
}

interface MockElement {
    tagName: string;
    id: string;
    className: string;
    attributes: Record<string, string>;
    style: MockStyle;
    children: MockElement[];
    parentNode: MockElement | null;
    scrollWidth: number;
    scrollHeight: number;
    offsetHeight: number;
    textContent: string;
    _innerHTML: string;
    classList: {
        add: (...tokens: string[]) => void;
        remove: (...tokens: string[]) => void;
        contains: (token: string) => boolean;
        toggle: (token: string, force?: boolean) => boolean;
        [Symbol.iterator]: () => IterableIterator<string>;
    };
    getAttribute: (name: string) => string | null;
    setAttribute: (name: string, val: string) => void;
    removeAttribute: (name: string) => void;
    appendChild: (child: MockElement) => MockElement;
    remove: () => void;
    replaceWith: (replacement: MockElement) => void;
    querySelector: (selector: string) => MockElement | null;
    querySelectorAll: (selector: string) => MockElement[];
    getAnimations: () => never[];
    getBoundingClientRect: () => { left: number; right: number; top: number; bottom: number; width: number; height: number };
    addEventListener: (type: string, cb: () => void) => void;
    removeEventListener: (type: string, cb: () => void) => void;
    firstElementChild: MockElement | null;
    innerHTML: string;
}

function parseTranslateX(transform: string | undefined): number {
    if (!transform) return 0;
    const match = /translate3d\(\s*(-?\d+(?:\.\d+)?)px/.exec(transform);
    return match ? Number(match[1]) : 0;
}

class TestIndexHarness {
    readonly outboundEvents: Array<{ type: string; data: any }> = [];
    readonly historyCalls: string[] = [];
    readonly cancelledRafIds: number[] = [];
    readonly sections: MockElement[] = [];
    readonly headElements: MockElement[] = [];
    readonly rafQueue = new Map<number, FrameRequestCallback>();
    readonly windowListeners = new Map<string, Set<() => void>>();
    readonly documentListeners = new Map<string, Set<() => void>>();

    fontsEnabled = true;
    fontsReadyDeferred: Deferred<void> = createDeferred<void>();
    currentHref = 'https://book.epub.local/init.xhtml';
    scrollX = 0;
    scrollY = 0;
    private nextRafId = 1;
    private bodyEl!: MockElement;
    private headEl!: MockElement;
    private docEl!: MockElement;

    install(): void {
        const self = this;

        const createStyle = (): MockStyle => {
            const props = new Map<string, string>();
            const style: MockStyle = {
                transform: '',
                opacity: '1',
                touchAction: '',
                setProperty: (name: string, value: string) => {
                    props.set(name, value);
                    (style as any)[name] = value;
                },
                getPropertyValue: (name: string) => {
                    return props.get(name) ?? (typeof (style as any)[name] === 'string' ? (style as any)[name] : '');
                },
                removeProperty: (name: string) => {
                    props.delete(name);
                    delete (style as any)[name];
                }
            };
            return style;
        };

        const createClassList = (el: MockElement) => {
            const getSet = () => new Set(el.className.split(/\s+/).filter(Boolean));
            const save = (set: Set<string>) => {
                el.className = Array.from(set).join(' ');
            };
            return {
                add: (...tokens: string[]) => {
                    const set = getSet();
                    tokens.forEach((t) => t && set.add(t));
                    save(set);
                },
                remove: (...tokens: string[]) => {
                    const set = getSet();
                    tokens.forEach((t) => set.delete(t));
                    save(set);
                },
                contains: (token: string) => getSet().has(token),
                toggle: (token: string, force?: boolean) => {
                    const set = getSet();
                    const next = force !== undefined ? force : !set.has(token);
                    if (next) set.add(token);
                    else set.delete(token);
                    save(set);
                    return next;
                },
                [Symbol.iterator]: function* () {
                    yield* getSet();
                }
            };
        };

        const matchesSelector = (el: MockElement, selector: string): boolean => {
            if (selector === 'section.mr-chapter') {
                return el.tagName === 'SECTION' && el.classList.contains('mr-chapter');
            }
            const chMatch = /^section\.mr-chapter\[data-chapter-index="(\d+)"\]$/.exec(selector);
            if (chMatch) {
                return el.tagName === 'SECTION'
                    && el.classList.contains('mr-chapter')
                    && el.getAttribute('data-chapter-index') === chMatch[1];
            }
            if (selector === 'img') return el.tagName === 'IMG';
            if (selector === 'image') return el.tagName === 'IMAGE';
            if (selector.includes('p, h1')) return el.tagName === 'P';
            if (selector === 'style[data-chapter-index], link[data-chapter-index]') {
                return (el.tagName === 'STYLE' || el.tagName === 'LINK') && el.getAttribute('data-chapter-index') !== null;
            }
            if (selector.includes('data-chapter-index')) {
                return el.getAttribute('data-chapter-index') !== null;
            }
            if (selector.includes('link[rel="stylesheet"]')) {
                const isStylesheet = el.tagName === 'LINK' && el.getAttribute('rel') === 'stylesheet';
                if (!isStylesheet) return false;
                if (selector.includes(':not([href*="__aperire"])')) {
                    return !(el.getAttribute('href') || '').includes('__aperire');
                }
                return true;
            }
            if (selector.includes('style:not')) {
                return el.tagName === 'STYLE' && !['mr-initial-theme', 'mr-chapter-style', 'mr-adaptive-colors', 'mr-custom-fonts', 'mr-custom-css'].includes(el.id);
            }
            return false;
        };

        const makeElement = (tagName: string): MockElement => {
            const listeners = new Map<string, Set<() => void>>();
            const el: MockElement = {
                tagName: tagName.toUpperCase(),
                id: '',
                className: '',
                attributes: {},
                style: createStyle(),
                children: [],
                parentNode: null,
                scrollWidth: 1232,
                scrollHeight: 2400,
                offsetHeight: 2400,
                textContent: '',
                _innerHTML: '',
                classList: null as any,
                getAttribute(name: string) {
                    if (name === 'id') return el.id || null;
                    if (name === 'class') return el.className || null;
                    return el.attributes[name] ?? null;
                },
                setAttribute(name: string, val: string) {
                    if (name === 'id') el.id = val;
                    else if (name === 'class') el.className = val;
                    else el.attributes[name] = val;
                },
                removeAttribute(name: string) {
                    if (name === 'id') el.id = '';
                    else if (name === 'class') el.className = '';
                    else delete el.attributes[name];
                },
                appendChild(child: MockElement) {
                    child.parentNode = el;
                    el.children.push(child);
                    if (el === self.bodyEl && child.tagName === 'SECTION' && child.classList.contains('mr-chapter')) {
                        self.sections.push(child);
                    }
                    if (el === self.headEl) {
                        self.headElements.push(child);
                    }
                    return child;
                },
                remove() {
                    if (el.parentNode) {
                        el.parentNode.children = el.parentNode.children.filter((c) => c !== el);
                        el.parentNode = null;
                    }
                    const secIdx = self.sections.indexOf(el);
                    if (secIdx >= 0) self.sections.splice(secIdx, 1);
                    const headIdx = self.headElements.indexOf(el);
                    if (headIdx >= 0) self.headElements.splice(headIdx, 1);
                },
                replaceWith(replacement: MockElement) {
                    replacement.parentNode = el.parentNode;
                    if (el.parentNode) {
                        const idx = el.parentNode.children.indexOf(el);
                        if (idx >= 0) el.parentNode.children[idx] = replacement;
                    }
                    const secIdx = self.sections.indexOf(el);
                    if (secIdx >= 0) {
                        self.sections[secIdx] = replacement;
                    } else if (replacement.tagName === 'SECTION' && replacement.classList.contains('mr-chapter')) {
                        self.sections.push(replacement);
                    }
                    el.parentNode = null;
                },
                querySelector(selector: string) {
                    return el.querySelectorAll(selector)[0] ?? null;
                },
                querySelectorAll(selector: string) {
                    const out: MockElement[] = [];
                    const walk = (node: MockElement) => {
                        for (const child of node.children) {
                            if (matchesSelector(child, selector)) {
                                out.push(child);
                            }
                            walk(child);
                        }
                    };
                    walk(el);
                    return out;
                },
                getAnimations: () => [],
                getBoundingClientRect: () => ({ left: 0, right: 400, top: 0, bottom: 800, width: 400, height: 800 }),
                addEventListener(type: string, cb: () => void) {
                    let set = listeners.get(type);
                    if (!set) {
                        set = new Set();
                        listeners.set(type, set);
                    }
                    set.add(cb);
                },
                removeEventListener(type: string, cb: () => void) {
                    listeners.get(type)?.delete(cb);
                },
                get firstElementChild() {
                    return el.children[0] ?? null;
                },
                get innerHTML() {
                    return el._innerHTML;
                },
                set innerHTML(html: string) {
                    el._innerHTML = html;
                    el.children = [];
                    const secMatch = /<section\b([^>]*)>([\s\S]*?)<\/section>/i.exec(html);
                    if (!secMatch) return;
                    const sec = makeElement('section');
                    const attrs = secMatch[1];
                    const idMatch = /\bid=["']([^"']*)["']/.exec(attrs);
                    const classMatch = /\bclass=["']([^"']*)["']/.exec(attrs);
                    const idxMatch = /\bdata-chapter-index=["']([^"']*)["']/.exec(attrs);
                    if (idMatch) sec.id = idMatch[1];
                    if (classMatch) sec.className = classMatch[1];
                    if (idxMatch) sec.setAttribute('data-chapter-index', idxMatch[1]);

                    const inner = secMatch[2];
                    const pRegex = /<p\b[^>]*>([\s\S]*?)<\/p>/gi;
                    let pMatch: RegExpExecArray | null;
                    let pIndex = 0;
                    while ((pMatch = pRegex.exec(inner)) !== null) {
                        const p = makeElement('p');
                        const baseLeft = pIndex * 220;
                        const baseTop = pIndex * 80;
                        p.textContent = pMatch[1];
                        p.getBoundingClientRect = () => {
                            const tx = parseTranslateX(sec.style.transform);
                            return {
                                left: baseLeft + tx,
                                right: baseLeft + 200 + tx,
                                top: baseTop - self.scrollY,
                                bottom: baseTop + 80 - self.scrollY,
                                width: 200,
                                height: 80
                            };
                        };
                        pIndex++;
                        sec.appendChild(p);
                    }
                    el.appendChild(sec);
                }
            };
            el.classList = createClassList(el);
            return el;
        };

        this.headEl = makeElement('head');
        this.bodyEl = makeElement('body');
        this.docEl = makeElement('html');
        this.docEl.appendChild(this.headEl);
        this.docEl.appendChild(this.bodyEl);

        (globalThis as any).Element = class Element {};
        (globalThis as any).HTMLImageElement = class HTMLImageElement extends (globalThis as any).Element {};
        (globalThis as any).SVGImageElement = class SVGImageElement extends (globalThis as any).Element {};

        (globalThis as any).document = {
            head: this.headEl,
            body: this.bodyEl,
            documentElement: this.docEl,
            readyState: 'complete',
            createElement: (tag: string) => makeElement(tag),
            getElementById: (id: string) => {
                const search = (node: MockElement): MockElement | null => {
                    if (node.id === id) return node;
                    for (const child of node.children) {
                        const found = search(child);
                        if (found) return found;
                    }
                    return null;
                };
                return search(this.docEl);
            },
            querySelector: (selector: string) => this.docEl.querySelector(selector),
            querySelectorAll: (selector: string) => this.docEl.querySelectorAll(selector),
            addEventListener: (type: string, cb: () => void) => {
                let set = self.documentListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.documentListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: () => void) => {
                self.documentListeners.get(type)?.delete(cb);
            },
            get fonts() {
                if (!self.fontsEnabled) return undefined;
                return {
                    get ready() {
                        return self.fontsReadyDeferred.promise;
                    }
                };
            }
        };

        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
            visualViewport: { width: 400, height: 800 },
            get scrollX() { return self.scrollX; },
            get scrollY() { return self.scrollY; },
            location: {
                get href() { return self.currentHref; }
            },
            history: {
                replaceState: (_state: any, _title: string, url?: string | URL | null) => {
                    const nextUrl = String(url ?? '');
                    self.historyCalls.push(nextUrl);
                    self.currentHref = nextUrl;
                }
            },
            scrollTo: (optsOrX: any, y?: number) => {
                if (typeof optsOrX === 'object' && optsOrX !== null) {
                    if (typeof optsOrX.left === 'number') self.scrollX = optsOrX.left;
                    if (typeof optsOrX.top === 'number') self.scrollY = optsOrX.top;
                } else {
                    self.scrollX = Number(optsOrX) || 0;
                    self.scrollY = Number(y) || 0;
                }
            },
            getSelection: () => ({
                isCollapsed: true,
                removeAllRanges: () => {}
            }),
            addEventListener: (type: string, cb: () => void) => {
                let set = self.windowListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.windowListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: () => void) => {
                self.windowListeners.get(type)?.delete(cb);
            },
            ReaderBridge: {
                onNativeEvent: (type: string, payloadJson: string) => {
                    const data = payloadJson ? JSON.parse(payloadJson) : {};
                    self.outboundEvents.push({ type, data });
                }
            }
        };

        (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback): number => {
            const id = self.nextRafId++;
            self.rafQueue.set(id, cb);
            return id;
        };

        (globalThis as any).cancelAnimationFrame = (id: number): void => {
            if (self.rafQueue.delete(id)) {
                self.cancelledRafIds.push(id);
            }
        };
    }

    mountInitialSection(chapterIndex: number, blocks = 6, scrollWidth = 1232): MockElement {
        const paragraphs = Array.from({ length: blocks }, (_, idx) => `<p>Block ${idx}</p>`).join('');
        const container = (globalThis as any).document.createElement('div') as MockElement;
        container.innerHTML = `<section id="chapter-${chapterIndex}" class="mr-chapter" data-chapter-index="${chapterIndex}">${paragraphs}</section>`;
        const sec = container.firstElementChild!;
        sec.scrollWidth = scrollWidth;
        this.bodyEl.appendChild(sec);
        return sec;
    }

    dispatchWindowEvent(type: string): void {
        const set = this.windowListeners.get(type);
        if (!set) return;
        for (const cb of Array.from(set)) {
            cb();
        }
    }

    dispatchDocumentEvent(type: string): void {
        const set = this.documentListeners.get(type);
        if (!set) return;
        for (const cb of Array.from(set)) {
            cb();
        }
    }

    async flushMicrotasks(turns = 20): Promise<void> {
        for (let i = 0; i < turns; i++) {
            await Promise.resolve();
        }
    }

    async flushNextRaf(): Promise<boolean> {
        await this.flushMicrotasks();
        const first = this.rafQueue.entries().next();
        if (first.done) return false;
        const [id, cb] = first.value;
        this.rafQueue.delete(id);
        cb(16);
        await this.flushMicrotasks();
        return true;
    }

    async flushAllRafs(maxSteps = 20): Promise<number> {
        let count = 0;
        while (count < maxSteps) {
            const ran = await this.flushNextRaf();
            if (!ran) break;
            count++;
        }
        return count;
    }
}

function buildChapterBundle(chapterIndex: number, blocks = 6, inlineCss = ''): ChapterBundlePayload {
    const paragraphs = Array.from({ length: blocks }, (_, idx) => `<p>Chapter ${chapterIndex} block ${idx}</p>`).join('');
    return {
        chapterIndex,
        externalCssUrls: [],
        inlineCss,
        bodyClasses: [],
        sectionHtml: `<section id="chapter-${chapterIndex}" class="mr-chapter" data-chapter-index="${chapterIndex}">${paragraphs}</section>`
    };
}

function buildTypographyCmd(overrides?: Partial<Extract<ReaderInboundCommand, { type: 'APPLY_TYPOGRAPHY' }>>): Extract<ReaderInboundCommand, { type: 'APPLY_TYPOGRAPHY' }> {
    return {
        type: 'APPLY_TYPOGRAPHY',
        fontSizePx: 20,
        lineHeight: 1.8,
        paraSpacingPx: 14,
        ...overrides,
    };
}

describe('index.ts handleReaderCommand, Reanchor Dual-Generation Guard & bootstrap', () => {
    let harness: TestIndexHarness;
    let spies: Array<{ mockRestore: () => void }> = [];

    let origWindow: any;
    let origDocument: any;
    let origRaf: any;
    let origCancelRaf: any;
    let origFetch: any;
    let origElement: any;
    let origHtmlImg: any;
    let origSvgImg: any;

    beforeEach(() => {
        origWindow = (globalThis as any).window;
        origDocument = (globalThis as any).document;
        origRaf = (globalThis as any).requestAnimationFrame;
        origCancelRaf = (globalThis as any).cancelAnimationFrame;
        origFetch = (globalThis as any).fetch;
        origElement = (globalThis as any).Element;
        origHtmlImg = (globalThis as any).HTMLImageElement;
        origSvgImg = (globalThis as any).SVGImageElement;

        spies = [];
        stageManager.cancelPendingReanchor();
        _resetInboundBridgeForTesting();
        stageManager.destroy();

        harness = new TestIndexHarness();
        harness.install();

        (globalThis as any).fetch = () => Promise.resolve({
            ok: false,
            status: 404,
            json: async () => ({}),
            text: async () => ''
        });

        readerStore.update('palette', { ...DEFAULT_READER_STATE.palette });
        readerStore.update('typography', { ...DEFAULT_READER_STATE.typography });
        readerStore.update('layout', { mode: 'paged', animation: 'none', scrollStepFraction: 0.9 });
        readerStore.update('gestures', { ...DEFAULT_READER_STATE.gestures });
        setMetadata({
            bookUuid: 'book-test',
            totalChapters: 5,
            minChapterIndex: 0,
            chapterUrls: [
                'https://reader.aperire.local/books/book-test/ch0.xhtml?__chapter=0',
                'https://reader.aperire.local/books/book-test/ch1.xhtml?__chapter=1',
                'https://reader.aperire.local/books/book-test/ch2.xhtml?__chapter=2',
                'https://reader.aperire.local/books/book-test/ch3.xhtml?__chapter=3',
                'https://reader.aperire.local/books/book-test/ch4.xhtml?__chapter=4',
            ]
        });
    });

    afterEach(() => {
        stageManager.cancelPendingReanchor();
        spies.forEach((s) => s.mockRestore());
        spies = [];
        stageManager.destroy();
        _resetInboundBridgeForTesting();

        readerStore.update('palette', { ...DEFAULT_READER_STATE.palette });
        readerStore.update('typography', { ...DEFAULT_READER_STATE.typography });
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        readerStore.update('gestures', { ...DEFAULT_READER_STATE.gestures });
        setMetadata({ ...DEFAULT_READER_STATE.metadata });

        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
        (globalThis as any).requestAnimationFrame = origRaf;
        (globalThis as any).cancelAnimationFrame = origCancelRaf;
        (globalThis as any).fetch = origFetch;
        (globalThis as any).Element = origElement;
        (globalThis as any).HTMLImageElement = origHtmlImg;
        (globalThis as any).SVGImageElement = origSvgImg;
    });

    async function settleChapterZeroAtOffset(offsetX = 416): Promise<void> {
        stageManager.cache.set(0, buildChapterBundle(0));
        const navPromise = stageManager.navigate({
            requestId: 1,
            chapterIndex: 0,
            url: 'https://reader.aperire.local/books/book-test/ch0.xhtml?__chapter=0'
        });
        await harness.flushAllRafs();
        await navPromise;
        if (offsetX > 0) {
            const { step } = stageManager.pagedLayout.getMetrics();
            const targetPage = Math.max(1, Math.round(offsetX / Math.max(1, step)) + 1);
            stageManager.pagedLayout.seekInChapter(0, targetPage, true);
        }
        expect(stageManager.isStageSettled()).toBe(true);
        expect(stageManager.getCurrentChapterIndex()).toBe(0);
    }

    it('should reanchor via scrollToBlock(anchorBlockIndex) under steady same-chapter and same-epoch for APPLY_TYPOGRAPHY and APPLY_CUSTOM_CSS', async () => {
        await settleChapterZeroAtOffset(416);
        const expectedAnchor = stageManager.getVisibleBlockIndex();
        expect(expectedAnchor).toBe(2);

        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        handleReaderCommand(buildTypographyCmd({ fontSizePx: 22 }));
        expect((globalThis as any).document.documentElement.style.getPropertyValue('--reader-font-size')).toBe('22px');
        expect(scrollSpy).not.toHaveBeenCalled();

        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(expectedAnchor);

        scrollSpy.mockClear();
        const pagedDirtySpy = spyOn(stageManager.pagedLayout, 'markDirty');
        const scrollDirtySpy = spyOn(stageManager.scrollLayout, 'markDirty');
        spies.push(pagedDirtySpy, scrollDirtySpy);

        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { letter-spacing: 1px; }' });
        expect((globalThis as any).document.getElementById('mr-custom-css')?.textContent).toBe('p { letter-spacing: 1px; }');
        expect(pagedDirtySpy).toHaveBeenCalledTimes(1);
        expect(scrollDirtySpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).not.toHaveBeenCalled();

        await harness.flushAllRafs();
        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(expectedAnchor);
    });

    it('should still reanchor on next frame when document.fonts.ready rejects or document.fonts is missing', async () => {
        await settleChapterZeroAtOffset(416);
        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        handleReaderCommand(buildTypographyCmd({ fontSizePx: 21 }));
        harness.fontsReadyDeferred.reject(new Error('Font load failure'));
        await harness.flushAllRafs();

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(2);

        scrollSpy.mockClear();
        harness.fontsEnabled = false;
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 23 }));
        expect(scrollSpy).not.toHaveBeenCalled();
        await harness.flushAllRafs();

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(2);
    });

    it('should abort APPLY_TYPOGRAPHY reanchor when chapter switches while awaiting document.fonts.ready', async () => {
        await settleChapterZeroAtOffset(416);
        stageManager.cache.set(1, buildChapterBundle(1));
        const epochBeforeNav = stageManager.getStageEpoch();

        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        handleReaderCommand(buildTypographyCmd({ fontSizePx: 24 }));

        const navPromise = stageManager.navigate({
            requestId: 10,
            chapterIndex: 1,
            url: 'https://reader.aperire.local/books/book-test/ch1.xhtml?__chapter=1',
            initialProgress: 0.5
        });
        await harness.flushAllRafs();
        await navPromise;

        const ch1OffsetAfterNav = stageManager.pagedLayout.getCurrentOffsetX();
        expect(stageManager.getCurrentChapterIndex()).toBe(1);
        expect(stageManager.getStageEpoch()).toBeGreaterThan(epochBeforeNav);
        expect(ch1OffsetAfterNav).toBeGreaterThan(0);

        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();

        expect(scrollSpy).not.toHaveBeenCalled();
        expect(stageManager.getCurrentChapterIndex()).toBe(1);
        expect(stageManager.pagedLayout.getCurrentOffsetX()).toBe(ch1OffsetAfterNav);
    });

    it('should abort APPLY_TYPOGRAPHY reanchor when same-chapter restoreProgress increments stageEpoch while awaiting document.fonts.ready', async () => {
        await settleChapterZeroAtOffset(0);
        const epochBeforeRestore = stageManager.getStageEpoch();

        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        // Capture anchor block 0 on chapter 0, then trigger same-chapter seek while fonts.ready is pending
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 24 }));

        const restorePromise = stageManager.restoreProgress(0.8, 4, 20, 0);
        await harness.flushAllRafs();
        await restorePromise;

        const restoredOffset = stageManager.pagedLayout.getCurrentOffsetX();
        expect(stageManager.getCurrentChapterIndex()).toBe(0);
        expect(stageManager.getStageEpoch()).toBeGreaterThan(epochBeforeRestore);
        expect(restoredOffset).toBeGreaterThan(0);

        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();

        expect(scrollSpy).not.toHaveBeenCalled();
        expect(stageManager.pagedLayout.getCurrentOffsetX()).toBe(restoredOffset);
    });

    it('should abort APPLY_TYPOGRAPHY reanchor when stage is still transitioning when document.fonts.ready resolves', async () => {
        await settleChapterZeroAtOffset(416);

        let resolveFetch!: (val: { ok: boolean; status: number; json: () => Promise<ChapterBundlePayload> }) => void;
        (globalThis as any).fetch = () => new Promise((res) => {
            resolveFetch = res;
        });

        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        handleReaderCommand(buildTypographyCmd({ fontSizePx: 25 }));

        const navPromise = stageManager.navigate({
            requestId: 11,
            chapterIndex: 2,
            url: 'https://reader.aperire.local/books/book-test/ch2.xhtml?__chapter=2'
        });
        expect(stageManager.isStageSettled()).toBe(false);

        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        resolveFetch({
            ok: true,
            status: 200,
            json: async () => buildChapterBundle(2)
        });
        await harness.flushAllRafs();
        await navPromise;

        expect(stageManager.getCurrentChapterIndex()).toBe(2);
        expect(scrollSpy).not.toHaveBeenCalled();
    });

    it('should abort APPLY_CUSTOM_CSS reanchor when chapter switch or same-chapter stageEpoch increment happens during rAF wait', async () => {
        await settleChapterZeroAtOffset(416);
        stageManager.cache.set(1, buildChapterBundle(1));

        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { color: navy; }' });
        expect(harness.rafQueue.size).toBeGreaterThan(0);

        const restorePromise = stageManager.restoreProgress(0.9, 4, 30, 0);
        await harness.flushAllRafs();
        await restorePromise;

        expect(scrollSpy).not.toHaveBeenCalled();
        expect(stageManager.pagedLayout.getCurrentOffsetX()).toBeGreaterThan(416);

        scrollSpy.mockClear();
        harness.cancelledRafIds.length = 0;

        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { color: teal; }' });
        const pendingRafs = Array.from(harness.rafQueue.keys());
        expect(pendingRafs.length).toBeGreaterThan(0);

        handleReaderCommand({
            type: 'NAVIGATE',
            requestId: 31,
            chapterIndex: 1,
            url: 'https://reader.aperire.local/books/book-test/ch1.xhtml?__chapter=1'
        });
        await harness.flushAllRafs();

        expect(harness.cancelledRafIds.some((id) => pendingRafs.includes(id))).toBe(true);
        expect(stageManager.getCurrentChapterIndex()).toBe(1);
        expect(scrollSpy).not.toHaveBeenCalled();
    });

    it('should invalidate earlier APPLY_TYPOGRAPHY and APPLY_CUSTOM_CSS callbacks via reanchorToken when issued consecutively', async () => {
        await settleChapterZeroAtOffset(0);

        let currentAnchor = 1;
        const getVisibleSpy = spyOn(stageManager, 'getVisibleBlockIndex').mockImplementation(() => currentAnchor);
        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(getVisibleSpy, scrollSpy);

        // 1. Rapid consecutive APPLY_TYPOGRAPHY where the first fonts.ready resolves BEFORE the second
        const firstFonts = createDeferred<void>();
        const secondFonts = createDeferred<void>();

        harness.fontsReadyDeferred = firstFonts;
        currentAnchor = 1;
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 19 }));

        harness.fontsReadyDeferred = secondFonts;
        currentAnchor = 4;
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 24 }));

        firstFonts.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        secondFonts.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(4);

        // 2. Rapid consecutive APPLY_CUSTOM_CSS cancels first pending rAF and runs only the last anchor
        scrollSpy.mockClear();
        harness.cancelledRafIds.length = 0;

        currentAnchor = 1;
        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { line-height: 1.5; }' });
        const firstCssRafIds = Array.from(harness.rafQueue.keys());
        currentAnchor = 5;
        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { line-height: 2.0; }' });

        expect(harness.cancelledRafIds.some((id) => firstCssRafIds.includes(id))).toBe(true);
        await harness.flushAllRafs();

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(5);

        // 3. APPLY_CUSTOM_CSS arriving while APPLY_TYPOGRAPHY awaits fonts.ready invalidates stale typography callback
        scrollSpy.mockClear();
        const thirdFonts = createDeferred<void>();
        harness.fontsReadyDeferred = thirdFonts;

        currentAnchor = 2;
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 26 }));
        currentAnchor = 3;
        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { margin: 0; }' });
        await harness.flushAllRafs();

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(3);

        thirdFonts.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).toHaveBeenCalledTimes(1);
    });

    it('should cancel pending reanchor when user scrolls, turns page, or switches page mode during async wait', async () => {
        await settleChapterZeroAtOffset(416);
        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(scrollSpy);

        // 1. wheel interaction while awaiting fonts.ready
        harness.fontsReadyDeferred = createDeferred<void>();
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 21 }));
        harness.dispatchWindowEvent('wheel');
        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        // 2. touchmove interaction on document while awaiting rAF
        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { opacity: 0.9; }' });
        harness.dispatchDocumentEvent('touchmove');
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        // 3. keydown interaction while awaiting fonts.ready
        harness.fontsReadyDeferred = createDeferred<void>();
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 22 }));
        harness.dispatchWindowEvent('keydown');
        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        // 4. TURN_PAGE command cancels pending reanchor
        harness.fontsReadyDeferred = createDeferred<void>();
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 23 }));
        handleReaderCommand({ type: 'TURN_PAGE', forward: true });
        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();

        // 5. Mode-changing SET_PAGE_MODE cancels pending reanchor
        harness.fontsReadyDeferred = createDeferred<void>();
        handleReaderCommand(buildTypographyCmd({ fontSizePx: 24 }));
        handleReaderCommand({ type: 'SET_PAGE_MODE', mode: 'scroll', animation: 'none' });
        harness.fontsReadyDeferred.resolve();
        await harness.flushAllRafs();
        expect(scrollSpy).not.toHaveBeenCalled();
    });

    it('should work cleanly in Node/Bun environments without requestAnimationFrame or cancelAnimationFrame', async () => {
        await settleChapterZeroAtOffset(0);
        delete (globalThis as any).requestAnimationFrame;
        delete (globalThis as any).cancelAnimationFrame;

        let currentAnchor = 1;
        const getVisibleSpy = spyOn(stageManager, 'getVisibleBlockIndex').mockImplementation(() => currentAnchor);
        const scrollSpy = spyOn(stageManager, 'scrollToBlock');
        spies.push(getVisibleSpy, scrollSpy);

        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { color: #111; }' });
        currentAnchor = 4;
        handleReaderCommand({ type: 'APPLY_CUSTOM_CSS', cssText: 'p { color: #222; }' });

        await new Promise((resolve) => setTimeout(resolve, 25));

        expect(scrollSpy).toHaveBeenCalledTimes(1);
        expect(scrollSpy).toHaveBeenCalledWith(4);
    });

    it('should bootstrap empty App Shell, emit INIT_READY, switch books via CONFIGURE_BOOK, and clean up via RESET_STAGE', async () => {
        const doc = (globalThis as any).document;
        setupInboundBridge(handleReaderCommand);
        bootstrap();
        expect(harness.outboundEvents).toContainEqual({ type: 'INIT_READY', data: {} });
        expect(stageManager.isStageSettled()).toBe(false);

        dispatchInboundBridge(JSON.stringify({
            type: 'CONFIGURE_BOOK',
            bookUuid: 'book-a',
            totalChapters: 2,
            minChapterIndex: 0,
            chapterUrls: ['https://reader.aperire.local/books/book-a/ch0.xhtml?__chapter=0', null],
            language: 'ru'
        }));
        expect(doc.documentElement.getAttribute('lang')).toBe('ru');
        stageManager.cache.set(0, buildChapterBundle(0, 6, '.book-a { color: red; }'));
        dispatchInboundBridge(JSON.stringify({
            type: 'NAVIGATE',
            requestId: 10,
            chapterIndex: 0
        }));
        await harness.flushAllRafs();

        expect(stageManager.isStageSettled()).toBe(true);
        expect(stageManager.getCurrentChapterIndex()).toBe(0);
        expect(doc.getElementById('mr-chapter-style')?.textContent).toBe('.book-a { color: red; }');
        expect(harness.outboundEvents).toContainEqual({
            type: 'NAV_ACK',
            data: { requestId: 10, chapterIndex: 0, success: true }
        });

        // Switching to book-b without language clears stale html[lang] and resets stage & cache cleanly
        dispatchInboundBridge(JSON.stringify({
            type: 'CONFIGURE_BOOK',
            bookUuid: 'book-b',
            totalChapters: 1,
            minChapterIndex: 0,
            chapterUrls: ['https://reader.aperire.local/books/book-b/ch0.xhtml?__chapter=0']
        }));
        expect(doc.documentElement.getAttribute('lang')).toBeNull();
        expect(stageManager.isStageSettled()).toBe(false);
        expect(stageManager.cache.has(0)).toBe(false);
        expect(doc.getElementById('mr-chapter-style')?.textContent).toBe('');
        expect(harness.sections.length).toBe(0);

        // Re-navigate with explicit language and verify RESET_STAGE clears html[lang]
        dispatchInboundBridge(JSON.stringify({
            type: 'CONFIGURE_BOOK',
            bookUuid: 'book-b',
            totalChapters: 1,
            minChapterIndex: 0,
            chapterUrls: ['https://reader.aperire.local/books/book-b/ch0.xhtml?__chapter=0'],
            language: 'uk'
        }));
        expect(doc.documentElement.getAttribute('lang')).toBe('uk');
        stageManager.cache.set(0, buildChapterBundle(0, 4, '.book-b { color: blue; }'));
        dispatchInboundBridge(JSON.stringify({ type: 'NAVIGATE', requestId: 11, chapterIndex: 0 }));
        await harness.flushAllRafs();
        expect(stageManager.isStageSettled()).toBe(true);

        dispatchInboundBridge(JSON.stringify({ type: 'RESET_STAGE' }));
        expect(doc.documentElement.getAttribute('lang')).toBeNull();
        expect(stageManager.isStageSettled()).toBe(false);
        expect(stageManager.cache.has(0)).toBe(false);
        expect(harness.sections.length).toBe(0);
    });

    it('should map left align to logical start and purge stale book bodyClasses and search highlights on RESET_STAGE', async () => {
        setupInboundBridge(handleReaderCommand);
        bootstrap();
        const doc = (globalThis as any).document;

        handleReaderCommand({
            type: 'APPLY_TYPOGRAPHY',
            fontSizePx: 18,
            lineHeight: 1.6,
            paraSpacingPx: 12,
            textAlign: 'left',
            styleClasses: ['override-layout'],
        });
        expect(doc.documentElement.style.getPropertyValue('--reader-text-align')).toBe('start');

        dispatchInboundBridge(JSON.stringify({
            type: 'CONFIGURE_BOOK',
            bookUuid: 'book-cleanup-a',
            totalChapters: 1,
            minChapterIndex: 0,
            chapterUrls: ['https://reader.aperire.local/books/book-cleanup-a/ch0.xhtml?__chapter=0']
        }));
        stageManager.cache.set(0, {
            ...buildChapterBundle(0, 2),
            bodyClasses: ['publisher-custom-body', 'calibre-a']
        });
        dispatchInboundBridge(JSON.stringify({ type: 'NAVIGATE', requestId: 20, chapterIndex: 0 }));
        await harness.flushAllRafs();
        expect(doc.body.classList.contains('publisher-custom-body')).toBe(true);
        expect(doc.body.classList.contains('override-layout')).toBe(true);

        dispatchInboundBridge(JSON.stringify({
            type: 'SET_SEARCH_HIGHLIGHTS',
            query: 'Paragraph',
            activeChapterIndex: 0,
            activeBlockIndex: 0,
            activeOccurrenceInBlock: 0,
            activeOccurrenceInChapter: 0
        }));

        dispatchInboundBridge(JSON.stringify({ type: 'RESET_STAGE' }));
        expect(doc.body.classList.contains('publisher-custom-body')).toBe(false);
        expect(doc.body.classList.contains('calibre-a')).toBe(false);
        expect(doc.body.classList.contains('override-layout')).toBe(true);
        expect((stageManager as any).searchHighlightTarget).toBeNull();
    });

    it('should handle palette, gestures, NAVIGATE errors, and throw on unsupported command types', async () => {
        spies.push(spyOn(console, 'error').mockImplementation(() => {}));

        handleReaderCommand({
            type: 'APPLY_PALETTE',
            bgHex: '#121212',
            fgHex: '#eeeeee',
            imgBrightness: 0.8,
            isDark: true
        });
        expect(readerStore.getState().palette.bgHex).toBe('#121212');
        expect((globalThis as any).document.documentElement.classList.contains('dark-mode')).toBe(true);

        handleReaderCommand({
            type: 'UPDATE_GESTURES',
            tapConfig: {
                ...DEFAULT_READER_STATE.gestures,
                oneHandedMode: true
            }
        });
        expect(readerStore.getState().gestures.oneHandedMode).toBe(true);

        (globalThis as any).fetch = () => Promise.reject(new Error('Simulated network failure'));
        handleReaderCommand({
            type: 'NAVIGATE',
            requestId: 55,
            chapterIndex: 3,
            url: 'https://book.epub.local/ch3.xhtml'
        });
        await harness.flushMicrotasks();

        expect(harness.outboundEvents).toContainEqual({
            type: 'ERROR',
            data: expect.objectContaining({ message: 'Simulated network failure' })
        });
        expect(harness.outboundEvents).toContainEqual({
            type: 'NAV_ACK',
            data: { requestId: 55, chapterIndex: 3, success: false, error: 'Simulated network failure' }
        });

        expect(() => handleReaderCommand({ type: 'UNKNOWN_CMD' } as unknown as ReaderInboundCommand)).toThrow(
            'Unsupported ReaderInboundCommand type: UNKNOWN_CMD'
        );
    });

    it('should keep shell root and body background transparent while updating CSS palette tokens on APPLY_PALETTE', () => {
        bootstrap();

        const rootStyle = (globalThis as any).document.documentElement.style;
        const bodyStyle = (globalThis as any).document.body.style;
        expect(rootStyle.getPropertyValue('--reader-bg')).toBe('');
        expect(bodyStyle.getPropertyValue('background-color')).toBe('');

        handleReaderCommand({
            type: 'APPLY_PALETTE',
            bgHex: '#000000',
            fgHex: '#ADADAD',
            imgBrightness: 0.82,
            isDark: true
        });
        expect(rootStyle.getPropertyValue('--reader-bg')).toBe('#000000');
        expect(rootStyle.getPropertyValue('--reader-fg')).toBe('#ADADAD');
        expect(bodyStyle.getPropertyValue('background-color')).toBe('');
        expect(bodyStyle.getPropertyValue('color')).toBe('#ADADAD');
        expect(rootStyle.getPropertyValue('color-scheme')).toBe('dark');
        expect((globalThis as any).document.documentElement.classList.contains('dark-mode')).toBe(true);
    });
});
