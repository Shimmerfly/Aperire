import { afterEach, beforeEach, describe, expect, it } from 'bun:test';
import {
    applyChapterFootnotesToSection,
    clearActiveFootnoteHighlight,
    decorateFootnotesInSection,
    findNearestFootnoteTriggerAtPoint,
    findUserFootnoteTriggerByUuid,
    getActiveFootnoteTrigger,
    isFootnoteIconElement,
    isFootnoteTriggerElement,
    resolveFootnoteAtElement,
    setActiveFootnoteTrigger
} from './footnote';

class FakeNode {
    nodeType: number;
    parentElement: FakeElement | null = null;
    childNodes: FakeNode[] = [];
    nodeValue: string | null = null;

    constructor(nodeType: number) {
        this.nodeType = nodeType;
    }

    get parentNode(): FakeElement | null {
        return this.parentElement;
    }

    get firstChild(): FakeNode | null {
        return this.childNodes[0] ?? null;
    }

    get nextSibling(): FakeNode | null {
        if (!this.parentElement) return null;
        const siblings = this.parentElement.childNodes;
        const idx = siblings.indexOf(this);
        return idx >= 0 && idx + 1 < siblings.length ? siblings[idx + 1] : null;
    }

    get nextElementSibling(): FakeElement | null {
        let cur = this.nextSibling;
        while (cur) {
            if (cur instanceof FakeElement) return cur;
            cur = cur.nextSibling;
        }
        return null;
    }

    get textContent(): string {
        if (this.nodeType === 3) return this.nodeValue ?? '';
        return this.childNodes.map((c) => c.textContent).join('');
    }

    set textContent(value: string) {
        if (this.nodeType === 3) {
            this.nodeValue = value;
        } else {
            this.childNodes = value ? [new FakeText(value)] : [];
            if (this.childNodes[0] && this instanceof FakeElement) {
                this.childNodes[0].parentElement = this;
            }
        }
    }
}

class FakeText extends FakeNode {
    constructor(text: string) {
        super(3);
        this.nodeValue = text;
    }

    splitText(offset: number): FakeText {
        const val = this.nodeValue ?? '';
        const clamped = Math.max(0, Math.min(offset, val.length));
        this.nodeValue = val.slice(0, clamped);
        const tail = new FakeText(val.slice(clamped));
        if (this.parentElement) {
            this.parentElement.insertBefore(tail, this.nextSibling);
        }
        return tail;
    }
}

class FakeElement extends FakeNode {
    tagName: string;
    private attrs = new Map<string, string>();
    ownerDocument: any = null;
    private rect: DOMRect = {
        left: 100,
        top: 200,
        right: 120,
        bottom: 220,
        width: 20,
        height: 20,
        x: 100,
        y: 200,
        toJSON: () => ({})
    } as DOMRect;

    constructor(tagName: string, attrs: Record<string, string> = {}, children: FakeNode[] = []) {
        super(1);
        this.tagName = tagName.toUpperCase();
        for (const [k, v] of Object.entries(attrs)) {
            this.attrs.set(k.toLowerCase(), v);
        }
        for (const child of children) {
            this.appendChild(child);
        }
    }

    get id(): string {
        return this.attrs.get('id') ?? '';
    }

    get className(): string {
        return this.attrs.get('class') ?? '';
    }

    set className(value: string) {
        this.attrs.set('class', value);
    }

    get classList() {
        const read = () => (this.attrs.get('class') ?? '').split(/\s+/).filter(Boolean);
        return {
            contains: (cls: string) => read().includes(cls),
            add: (...classes: string[]) => {
                const next = new Set(read());
                for (const c of classes) if (c) next.add(c);
                this.attrs.set('class', Array.from(next).join(' '));
            },
            remove: (...classes: string[]) => {
                const next = read().filter((c) => !classes.includes(c));
                this.attrs.set('class', next.join(' '));
            }
        };
    }

    setRect(rect: Partial<DOMRect>): void {
        this.rect = { ...this.rect, ...rect } as DOMRect;
    }

    appendChild<T extends FakeNode>(child: T): T {
        if (child.parentElement) {
            const oldIdx = child.parentElement.childNodes.indexOf(child);
            if (oldIdx >= 0) child.parentElement.childNodes.splice(oldIdx, 1);
        }
        child.parentElement = this;
        this.childNodes.push(child);
        return child;
    }

    insertBefore<T extends FakeNode>(newNode: T, refNode: FakeNode | null): T {
        if (newNode.parentElement) {
            const oldIdx = newNode.parentElement.childNodes.indexOf(newNode);
            if (oldIdx >= 0) newNode.parentElement.childNodes.splice(oldIdx, 1);
        }
        newNode.parentElement = this;
        if (!refNode) {
            this.childNodes.push(newNode);
            return newNode;
        }
        const idx = this.childNodes.indexOf(refNode);
        if (idx === -1) {
            this.childNodes.push(newNode);
        } else {
            this.childNodes.splice(idx, 0, newNode);
        }
        return newNode;
    }

    removeChild<T extends FakeNode>(child: T): T {
        const idx = this.childNodes.indexOf(child);
        if (idx >= 0) {
            this.childNodes.splice(idx, 1);
            child.parentElement = null;
        }
        return child;
    }

    normalize(): void {
        let i = 0;
        while (i < this.childNodes.length - 1) {
            const cur = this.childNodes[i];
            const next = this.childNodes[i + 1];
            if (cur.nodeType === 3 && next.nodeType === 3) {
                cur.nodeValue = (cur.nodeValue ?? '') + (next.nodeValue ?? '');
                this.childNodes.splice(i + 1, 1);
                next.parentElement = null;
            } else {
                i++;
            }
        }
    }

    getAttribute(name: string): string | null {
        return this.attrs.get(name.toLowerCase()) ?? null;
    }

    setAttribute(name: string, value: string): void {
        this.attrs.set(name.toLowerCase(), value);
    }

    removeAttribute(name: string): void {
        this.attrs.delete(name.toLowerCase());
    }

    hasAttribute(name: string): boolean {
        return this.attrs.has(name.toLowerCase());
    }

    getBoundingClientRect(): DOMRect {
        return this.rect;
    }

    contains(other: FakeNode | null): boolean {
        let cur: FakeNode | null = other;
        while (cur) {
            if (cur === this) return true;
            cur = cur.parentElement;
        }
        return false;
    }

    matches(selector: string): boolean {
        return selector.split(',').some((part) => {
            const s = part.trim();
            if (s === 'a[href]') return this.tagName === 'A' && this.hasAttribute('href');
            if (s === '[id]') return this.hasAttribute('id');
            if (s === 'a[name]') return this.tagName === 'A' && this.hasAttribute('name');
            if (s === '[data-mr-footnote]') return this.hasAttribute('data-mr-footnote');
            if (s === '[data-mr-footnote-key]') return this.hasAttribute('data-mr-footnote-key');
            if (s === '[data-mr-user-footnote-id]') return this.hasAttribute('data-mr-user-footnote-id');
            if (s === '[data-mr-user-footnote-node="1"]') return this.getAttribute('data-mr-user-footnote-node') === '1';
            if (s === '[data-footnote]') return this.hasAttribute('data-footnote');
            if (s === '[data-note]') return this.hasAttribute('data-note');
            if (s === '[zy-footnote]') return this.hasAttribute('zy-footnote');
            if (s === '[data-wr-footernote]') return this.hasAttribute('data-wr-footernote');
            if (s === 'img.qqreader-footnote') return this.tagName === 'IMG' && this.classList.contains('qqreader-footnote');
            if (s === 'img.wr-footnote') return this.tagName === 'IMG' && this.classList.contains('wr-footnote');
            if (s === 'img.zhangyue-footnote') return this.tagName === 'IMG' && this.classList.contains('zhangyue-footnote');
            if (s === 'img.epub-footnote') return this.tagName === 'IMG' && this.classList.contains('epub-footnote');
            if (s === 'a.duokan-footnote:not([href])') return this.tagName === 'A' && this.classList.contains('duokan-footnote') && !this.hasAttribute('href');
            if (s === '[class*="qqreader-footnote"]') return this.className.includes('qqreader-footnote');
            if (s === '[class*="wr-footnote"]') return this.className.includes('wr-footnote');
            if (s === '[class*="zhangyue-footnote"]') return this.className.includes('zhangyue-footnote');
            if (s === '[class*="epub-footnote"]') return this.className.includes('epub-footnote');
            if (s === '[class*="reader_footer_note"]') return this.className.includes('reader_footer_note');
            if (s === '[class*="js_readerFooterNote"]') return this.className.includes('js_readerFooterNote');
            if (s === 'img') return this.tagName === 'IMG';
            if (s === 'sup') return this.tagName === 'SUP';
            if (s === 'sub') return this.tagName === 'SUB';
            return this.tagName === s.toUpperCase();
        });
    }

    closest(selector: string): FakeElement | null {
        let cur: FakeElement | null = this;
        while (cur) {
            if (cur.matches(selector)) return cur;
            cur = cur.parentElement;
        }
        return null;
    }

    querySelectorAll(selector: string): FakeElement[] {
        const out: FakeElement[] = [];
        const visit = (el: FakeElement) => {
            for (const child of el.childNodes) {
                if (child instanceof FakeElement) {
                    if (child.matches(selector)) out.push(child);
                    visit(child);
                }
            }
        };
        visit(this);
        return out;
    }

    querySelector(selector: string): FakeElement | null {
        return this.querySelectorAll(selector)[0] ?? null;
    }
}

function el(tag: string, attrs: Record<string, string> = {}, children: Array<FakeNode | string> = []): FakeElement {
    return new FakeElement(
        tag,
        attrs,
        children.map((c) => (typeof c === 'string' ? new FakeText(c) : c))
    );
}

describe('WebReader Footnote Engine', () => {
    const origElement = (globalThis as any).Element;
    const origWindow = (globalThis as any).window;
    const origDocument = (globalThis as any).document;

    beforeEach(() => {
        clearActiveFootnoteHighlight();
        (globalThis as any).Element = FakeElement;
        (globalThis as any).window = { innerWidth: 400, innerHeight: 800 };
        (globalThis as any).document = {
            createElement: (tag: string) => new FakeElement(tag)
        };
    });

    afterEach(() => {
        clearActiveFootnoteHighlight();
        (globalThis as any).Element = origElement;
        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
    });

    it('extracts Duokan footnote wrapped inside duokan-footnote-link and strips zero-width chars', () => {
        const noteImg = el('img', { class: 'duokan-footnote', src: '../Images/note.gif' });
        const refLink = el('a', { class: 'duokan-footnote', href: '#note_1', id: 'noteref_1' }, [noteImg]);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, ['正文内容', refLink]),
            el('ol', { class: 'duokan-footnote-content' }, [
                el('li', { class: 'duokan-footnote-item', id: 'note_1' }, [
                    el('p', { class: 'footnote-text' }, [
                        el(
                            'a',
                            { class: 'duokan-footnote-link', href: '#noteref_1' },
                            ['本超短篇为《象之首》的限定特典。']
                        ),
                        '\u200B\u200B\u200B'
                    ])
                ])
            ])
        ]);

        expect(isFootnoteIconElement(noteImg as unknown as Element)).toBe(true);

        const resolved = resolveFootnoteAtElement(noteImg, section as unknown as HTMLElement);
        expect(resolved).not.toBeNull();
        expect(resolved?.text).toBe('本超短篇为《象之首》的限定特典。');
        expect(resolved?.label).toBeUndefined();
        expect(resolved?.anchorId).toBe('note_1');
        expect(resolved?.rect).toEqual({ left: 0.25, top: 0.25, right: 0.3, bottom: 0.275 });
    });

    it('extracts EPUB 3 epub:type="noteref" / aside footnote, strips ruby rt and short backlinks', () => {
        const ref = el('a', { 'epub:type': 'noteref', id: 'ref1', href: '#fn1' }, ['[1]']);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, ['句子', ref]),
            el('aside', { 'epub:type': 'footnote', id: 'fn1' }, [
                el('p', {}, [
                    '第一段',
                    el('ruby', {}, ['漢字', el('rt', {}, ['かんじ'])])
                ]),
                el('p', {}, [
                    '第二段',
                    el('a', { role: 'doc-backlink', href: '#ref1' }, ['↩'])
                ])
            ])
        ]);

        const resolved = resolveFootnoteAtElement(ref, section as unknown as HTMLElement);
        expect(resolved).not.toBeNull();
        expect(resolved?.label).toBe('[1]');
        expect(resolved?.anchorId).toBe('fn1');
        expect(resolved?.text).toBe('第一段漢字\n第二段');
    });

    it('extracts EPUB 2 sup noteref pointing to an empty anchor inside a paragraph', () => {
        const ref = el('a', { id: 'ref2', href: '#fn2' }, ['2']);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, ['正文', el('sup', {}, [ref])]),
            el('p', {}, [
                el('a', { id: 'fn2' }),
                '[2] 这是 EPUB2 常见的空锚点注释。',
                el('a', { href: '#ref2' }, ['↑'])
            ])
        ]);

        const resolved = resolveFootnoteAtElement(ref, section as unknown as HTMLElement);
        expect(resolved).not.toBeNull();
        expect(resolved?.label).toBe('2');
        expect(resolved?.anchorId).toBe('fn2');
        expect(resolved?.text).toBe('[2] 这是 EPUB2 常见的空锚点注释。');
    });

    it('extracts WeRead private qqreader-footnote alt text and guards empty inline triggers', () => {        const wxImg = el('img', {
            class: 'qqreader-footnote',
            src: '../Images/note.png',
            alt: '制：地名，又名虎牢关，\n在今河南荥阳。'
        });
        const emptyWxImg = el('img', {
            class: 'qqreader-footnote',
            src: '../Images/note.png',
            alt: '   '
        });
        const wrSpan = el('span', { class: 'wr-footnote', 'data-note': '自定义弹注文本' }, ['注']);

        expect(isFootnoteTriggerElement(wxImg)).toBe(true);
        expect(isFootnoteTriggerElement(emptyWxImg)).toBe(false);
        expect(isFootnoteTriggerElement(wrSpan)).toBe(true);

        const resolvedImg = resolveFootnoteAtElement(wxImg, null);
        expect(resolvedImg?.text).toBe('制：地名，又名虎牢关，\n在今河南荥阳。');
        expect(resolvedImg?.anchorId).toBeUndefined();

        const resolvedSpan = resolveFootnoteAtElement(wrSpan, null);
        expect(resolvedSpan?.text).toBe('自定义弹注文本');
        expect(resolvedSpan?.label).toBe('注');
    });

    it('extracts Zhangyue zy-footnote, WeRead data-wr-footernote and href-less Duokan inline notes', () => {
        const zyImg = el('img', {
            class: 'zhangyue-footnote',
            src: '../Images/note.png',
            'zy-footnote': '掌阅注释正文'
        });
        const epubImg = el('img', {
            class: 'epub-footnote',
            src: '../Images/note.png',
            'zy-footnote': '掌阅内联注释'
        });
        const wrSpan = el('span', {
            class: 'reader_footer_note js_readerFooterNote',
            'data-wr-footernote': '阅微注释正文'
        });
        const dkNoHref = el('a', { class: 'duokan-footnote' }, [
            el('img', { alt: '无链接多看注' })
        ]);

        expect(isFootnoteTriggerElement(zyImg)).toBe(true);
        expect(isFootnoteTriggerElement(epubImg)).toBe(true);
        expect(isFootnoteTriggerElement(wrSpan)).toBe(true);
        expect(isFootnoteTriggerElement(dkNoHref)).toBe(true);

        expect(resolveFootnoteAtElement(zyImg, null)?.text).toBe('掌阅注释正文');
        expect(resolveFootnoteAtElement(epubImg, null)?.text).toBe('掌阅内联注释');
        expect(resolveFootnoteAtElement(wrSpan, null)?.text).toBe('阅微注释正文');
        expect(resolveFootnoteAtElement(dkNoHref, null)?.text).toBe('无链接多看注');

        const section = el('section', { class: 'mr-chapter' }, [el('p', {}, [zyImg, epubImg, wrSpan, dkNoHref])]);
        decorateFootnotesInSection(section as unknown as HTMLElement);
        expect(zyImg.parentElement?.classList.contains('mr-footnote-wrap')).toBe(true);
        expect(zyImg.parentElement?.getAttribute('data-mr-footnote')).toBe('icon');
        expect(wrSpan.getAttribute('data-mr-footnote')).toBe('icon');
        expect(wrSpan.classList.contains('mr-footnote-fallback')).toBe(true);
        expect(dkNoHref.getAttribute('data-mr-footnote')).toBe('icon');
    });

    it('treats EPUB 3 biblioref/glossref notes as explicit popup triggers', () => {
        const biblioRef = el('a', { 'epub:type': 'biblioref', href: '#bib1' }, ['[1]']);
        const glossRef = el('a', { role: 'doc-glossref', href: '#gloss1' }, ['术语']);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, ['正文', biblioRef, glossRef]),
            el('aside', { 'epub:type': 'biblioentry', id: 'bib1' }, ['书目注释']),
            el('aside', { role: 'doc-glossdef', id: 'gloss1' }, ['术语释义'])
        ]);

        expect(resolveFootnoteAtElement(biblioRef, section as unknown as HTMLElement)?.text).toBe('书目注释');
        expect(resolveFootnoteAtElement(glossRef, section as unknown as HTMLElement)?.text).toBe('术语释义');
    });

    it('does not misclassify sequential numeric TOC links in the same container as popup footnotes', () => {
        const links = ['1', '2', '3'].map((n) => el('a', { href: `#p${n}` }, [n]));
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, links),
            ...['1', '2', '3'].map((n) => el('h2', { id: `p${n}` }, [`第${n}节`]))
        ]);

        for (const link of links) {
            expect(resolveFootnoteAtElement(link, section as unknown as HTMLElement)).toBeNull();
        }
    });

    it('ignores regular intra-chapter heading links so normal navigation still works', () => {
        const tocLink = el('a', { href: '#sec2' }, ['第二节']);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, [tocLink]),
            el('h2', { id: 'sec2' }, ['第二节 章节标题'])
        ]);

        expect(resolveFootnoteAtElement(tocLink, section as unknown as HTMLElement)).toBeNull();
    });

    it('preserves original icon images with subtle affordance wrapper and only falls back when src is missing', () => {
        const dkImg = el('img', { class: 'duokan-footnote', src: '../Images/note.gif' });
        const dkLink = el('a', { class: 'duokan-footnote', href: '#note_1', id: 'noteref_1' }, [dkImg]);
        const badgeLink = el('a', { 'epub:type': 'noteref', href: '#fn1' }, ['[1]']);
        const phraseLink = el('a', { 'epub:type': 'noteref', href: '#fn2' }, ['虎牢关']);
        const tocLink = el('a', { href: '#sec2' }, ['第二节']);
        const wxImg = el('img', { class: 'qqreader-footnote', src: '../Images/note.png', alt: '微信读书注释内容' });
        const brokenWxImg = el('img', { class: 'qqreader-footnote', src: '', alt: '无图兜底注释' });
        const p = el('p', {}, [dkLink, badgeLink, phraseLink, tocLink, wxImg, brokenWxImg]);
        const section = el('section', { class: 'mr-chapter' }, [
            p,
            el('h2', { id: 'sec2' }, ['第二节']),
            el('aside', { 'epub:type': 'footnote', id: 'note_1' }, ['多看注释']),
            el('aside', { 'epub:type': 'footnote', id: 'fn1' }, ['标号注释']),
            el('aside', { 'epub:type': 'footnote', id: 'fn2' }, ['词句注释'])
        ]);

        decorateFootnotesInSection(section as unknown as HTMLElement);
        decorateFootnotesInSection(section as unknown as HTMLElement); // idempotent

        expect(dkLink.getAttribute('data-mr-footnote')).toBe('icon');
        expect(dkLink.classList.contains('mr-footnote-fallback')).toBe(false);
        expect(badgeLink.getAttribute('data-mr-footnote')).toBe('badge');
        expect(phraseLink.getAttribute('data-mr-footnote')).toBe('phrase');
        expect(tocLink.hasAttribute('data-mr-footnote')).toBe(false);

        const wxWrap = wxImg.parentElement!;
        expect(wxWrap.classList.contains('mr-footnote-wrap')).toBe(true);
        expect(wxWrap.getAttribute('data-mr-footnote')).toBe('icon');
        expect(wxWrap.classList.contains('mr-footnote-fallback')).toBe(false);
        expect(resolveFootnoteAtElement(wxImg, section as unknown as HTMLElement)?.text).toBe('微信读书注释内容');
        expect(resolveFootnoteAtElement(wxWrap, section as unknown as HTMLElement)?.label).toBeUndefined();

        const brokenWrap = brokenWxImg.parentElement!;
        expect(brokenWrap.classList.contains('mr-footnote-wrap')).toBe(true);
        expect(brokenWrap.classList.contains('mr-footnote-fallback')).toBe(true);
        expect(resolveFootnoteAtElement(brokenWrap, section as unknown as HTMLElement)?.text).toBe('无图兜底注释');
    });

    it('snaps nearby taps within radius to the closest footnote trigger and tracks active highlight state', () => {
        const ref1 = el('a', { 'epub:type': 'noteref', href: '#fn1' }, ['[1]']);
        ref1.setRect({ left: 100, top: 200, right: 120, bottom: 218, width: 20, height: 18 });
        const ref2 = el('a', { 'epub:type': 'noteref', href: '#fn2' }, ['[2]']);
        ref2.setRect({ left: 260, top: 200, right: 280, bottom: 218, width: 20, height: 18 });
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, [ref1, ref2]),
            el('aside', { 'epub:type': 'footnote', id: 'fn1' }, ['注释一']),
            el('aside', { 'epub:type': 'footnote', id: 'fn2' }, ['注释二'])
        ]);

        decorateFootnotesInSection(section as unknown as HTMLElement);

        // 8px away from ref1 right edge -> snapped
        expect(findNearestFootnoteTriggerAtPoint(128, 209, section as unknown as HTMLElement, 12)).toBe(ref1 as unknown as Element);
        // 30px away -> not snapped
        expect(findNearestFootnoteTriggerAtPoint(150, 209, section as unknown as HTMLElement, 12)).toBeNull();

        setActiveFootnoteTrigger(ref1 as unknown as Element);
        expect(ref1.classList.contains('mr-footnote-active')).toBe(true);
        expect(getActiveFootnoteTrigger()).toBe(ref1 as unknown as Element);

        setActiveFootnoteTrigger(ref2 as unknown as Element);
        expect(ref1.classList.contains('mr-footnote-active')).toBe(false);
        expect(ref2.classList.contains('mr-footnote-active')).toBe(true);

        clearActiveFootnoteHighlight();
        expect(ref2.classList.contains('mr-footnote-active')).toBe(false);
        expect(getActiveFootnoteTrigger()).toBeNull();
    });

    it('applies custom user footnotes using phrase underline for short spans and trailing badge for long or cross-block spans', () => {
        const p1 = el('p', {}, ['古老的星象仪指向遥远的北方群星。']);
        const p2 = el('p', {}, ['第二段是一句超过十六个字的长句子用于验证自动退化为词尾微标的效果。']);
        const section = el('section', { class: 'mr-chapter' }, [p1, p2]);
        const fakeDoc = { createElement: (tag: string) => el(tag) };
        section.ownerDocument = fakeDoc;

        const shortQuote = '星象仪';
        const longQuote = '第二段是一句超过十六个字的长句子用于验证自动退化';

        applyChapterFootnotesToSection(section as unknown as HTMLElement, [
            {
                footnoteUuid: 'u-short',
                op: 'CUSTOM',
                startCharOffset: 3,
                endCharOffset: 6,
                quote: shortQuote,
                textPrefix: '古老的',
                textSuffix: '指向遥远的北方群星。',
                isCrossBlock: false,
                content: '古代观星仪器'
            },
            {
                footnoteUuid: 'u-long',
                op: 'CUSTOM',
                quote: longQuote,
                textPrefix: '',
                textSuffix: '为词尾微标的效果。',
                isCrossBlock: false,
                content: '长句注释内容'
            }
        ]);

        const shortNode = findUserFootnoteTriggerByUuid(section as unknown as HTMLElement, 'u-short');
        expect(shortNode).not.toBeNull();
        expect(shortNode!.getAttribute('data-mr-footnote')).toBe('phrase');
        expect(shortNode!.textContent).toBe(shortQuote);
        const shortResolved = resolveFootnoteAtElement(shortNode, section as unknown as HTMLElement);
        expect(shortResolved?.text).toBe('古代观星仪器');
        expect(shortResolved?.isNative).toBe(false);
        expect(shortResolved?.userFootnoteUuid).toBe('u-short');

        const longNode = findUserFootnoteTriggerByUuid(section as unknown as HTMLElement, 'u-long');
        expect(longNode).not.toBeNull();
        expect(longNode!.getAttribute('data-mr-footnote')).toBe('icon');
        expect(longNode!.classList.contains('mr-footnote-fallback')).toBe(true);
        const longResolved = resolveFootnoteAtElement(longNode, section as unknown as HTMLElement);
        expect(longResolved?.text).toBe('长句注释内容');
        expect(longResolved?.isNative).toBe(false);

        // 清空补丁后应完整还原 DOM
        applyChapterFootnotesToSection(section as unknown as HTMLElement, []);
        expect(findUserFootnoteTriggerByUuid(section as unknown as HTMLElement, 'u-short')).toBeNull();
        expect(p1.textContent).toBe('古老的星象仪指向遥远的北方群星。');
        expect(p2.textContent).toBe('第二段是一句超过十六个字的长句子用于验证自动退化为词尾微标的效果。');
    });

    it('supports overriding, hiding, and restoring native book footnotes seamlessly', () => {
        const ref1 = el('a', { 'epub:type': 'noteref', href: '#fn1' }, ['[1]']);
        const ref2 = el('a', { 'epub:type': 'noteref', href: '#fn2' }, ['专有名词解释']);
        const section = el('section', { class: 'mr-chapter' }, [
            el('p', {}, ['正文一', ref1, '，以及', ref2]),
            el('aside', { 'epub:type': 'footnote', id: 'fn1' }, ['原书注释一']),
            el('aside', { 'epub:type': 'footnote', id: 'fn2' }, ['原书注释二'])
        ]);

        decorateFootnotesInSection(section as unknown as HTMLElement);
        const key1 = ref1.getAttribute('data-mr-footnote-key')!;
        const key2 = ref2.getAttribute('data-mr-footnote-key')!;
        expect(key1).toBe('href:#fn1');
        expect(key2).toBe('href:#fn2');

        applyChapterFootnotesToSection(section as unknown as HTMLElement, [
            {
                footnoteUuid: 'ov-1',
                op: 'OVERRIDE',
                nativeKey: key1,
                nativeAnchorId: 'fn1',
                content: '用户修订后的注释一'
            },
            {
                footnoteUuid: 'del-2',
                op: 'DELETE',
                nativeKey: key2,
                nativeAnchorId: 'fn2'
            }
        ]);

        const hit1 = resolveFootnoteAtElement(ref1, section as unknown as HTMLElement);
        expect(hit1?.text).toBe('用户修订后的注释一');
        expect(hit1?.isNative).toBe(true);
        expect(hit1?.isOverridden).toBe(true);
        expect(hit1?.footnoteKey).toBe(key1);

        // phrase 型删除只移除弹注属性保留正文文字
        expect(ref2.hasAttribute('data-mr-footnote')).toBe(false);
        expect(ref2.classList.contains('mr-footnote-hidden')).toBe(false);
        expect(resolveFootnoteAtElement(ref2, section as unknown as HTMLElement)).toBeNull();

        // 撤销覆写后完整恢复原书注释与交互
        applyChapterFootnotesToSection(section as unknown as HTMLElement, []);
        const restored1 = resolveFootnoteAtElement(ref1, section as unknown as HTMLElement);
        expect(restored1?.text).toBe('原书注释一');
        expect(restored1?.isOverridden).toBe(false);
        expect(ref2.getAttribute('data-mr-footnote')).toBe('phrase');
        expect(resolveFootnoteAtElement(ref2, section as unknown as HTMLElement)?.text).toBe('原书注释二');
    });
});
