import { afterEach, describe, expect, it } from 'bun:test';
import {
    BLOCK_SELECTOR,
    closestBlock,
    queryBlocks,
    resetCompatFeatureCachesForTest,
    scrollByInstant,
    scrollToInstant,
} from './utils';
import { applyPaletteToDom } from './theme';

describe('WebView compatibility guards', () => {
    afterEach(() => {
        resetCompatFeatureCachesForTest();
    });

    it('uses zero-selector fast paths for Rust pre-tagged sections (mr-b and children)', () => {
        const b1 = { tagName: 'P' };
        const b2 = { tagName: 'P' };
        const markedSection: any = {
            getAttribute: (k: string) => (k === 'data-mr-blocks' ? '1' : null),
            getElementsByClassName: (cls: string) => (cls === 'mr-b' ? [b1, b2] : []),
            querySelectorAll: () => {
                throw new Error('querySelectorAll must not be called on pre-tagged section');
            },
        };
        expect(queryBlocks(markedSection)).toEqual([b1, b2]);

        const flatSection: any = {
            getAttribute: (k: string) => (k === 'data-mr-blocks' ? 'children' : null),
            children: [b1, b2],
            querySelectorAll: () => {
                throw new Error('querySelectorAll must not be called on flat TXT section');
            },
        };
        expect(queryBlocks(flatSection)).toEqual([b1, b2]);

        const spanInsideMarked: any = {
            closest: (sel: string) => (sel === '.mr-b' ? b1 : null),
        };
        expect(closestBlock(spanInsideMarked)).toBe(b1);
    });

    it('falls back to legacy DOM block filtering when :has() throws SyntaxError', () => {
        const makeEl = (
            tagName: string,
            options: {
                classes?: string[];
                hasNestedBlock?: boolean;
                hasImageChild?: boolean;
                parent?: any;
            } = {},
        ) => {
            const classSet = new Set(options.classes ?? []);
            const el: any = {
                tagName,
                classList: { contains: (cls: string) => classSet.has(cls) },
                parentElement: options.parent ?? null,
                matches: () => true,
                querySelector: (sel: string) => {
                    if (sel === 'image') return options.hasImageChild ? {} : null;
                    return options.hasNestedBlock ? {} : null;
                },
                closest: (sel: string) => {
                    if (sel === BLOCK_SELECTOR) {
                        throw new SyntaxError('Unsupported :has() selector');
                    }
                    return null;
                },
            };
            return el;
        };

        const wrapperDiv = makeEl('DIV', { hasNestedBlock: true });
        const paragraph = makeEl('P', { parent: wrapperDiv });
        const leafDiv = makeEl('DIV', { hasNestedBlock: false });
        const explicitDiv = makeEl('DIV', { classes: ['image-wrapper'], hasNestedBlock: true });
        const plainSvg = makeEl('SVG', { hasImageChild: false });
        const imageSvg = makeEl('SVG', { hasImageChild: true });
        const inlineSpan = makeEl('SPAN', { parent: paragraph });
        inlineSpan.matches = () => false;

        const root: any = {
            querySelectorAll: (sel: string) => {
                if (sel === BLOCK_SELECTOR) {
                    throw new SyntaxError('Unsupported :has() selector');
                }
                return [wrapperDiv, paragraph, leafDiv, explicitDiv, plainSvg, imageSvg];
            },
        };

        expect(queryBlocks(root)).toEqual([paragraph, leafDiv, explicitDiv, imageSvg]);
        expect(closestBlock(inlineSpan)).toBe(paragraph);
    });

    it('falls back to numeric scrollTo/scrollBy when behavior: instant throws TypeError', () => {
        const origWindow = (globalThis as any).window;
        const calls: Array<{ fn: string; args: unknown[] }> = [];
        (globalThis as any).window = {
            scrollTo: (...args: unknown[]) => {
                if (typeof args[0] === 'object') {
                    throw new TypeError("The provided value 'instant' is not a valid ScrollBehavior");
                }
                calls.push({ fn: 'scrollTo', args });
            },
            scrollBy: (...args: unknown[]) => {
                if (typeof args[0] === 'object') {
                    throw new TypeError("The provided value 'instant' is not a valid ScrollBehavior");
                }
                calls.push({ fn: 'scrollBy', args });
            },
        };

        try {
            scrollToInstant(-320, 0);
            scrollByInstant(-40, 0);
            expect(calls).toEqual([
                { fn: 'scrollTo', args: [-320, 0] },
                { fn: 'scrollBy', args: [-40, 0] },
            ]);
        } finally {
            (globalThis as any).window = origWindow;
        }
    });

    it('publishes --reader-fg-rgb and --reader-accent-rgb triplets without color-mix()', () => {
        const origDoc = (globalThis as any).document;
        const props = new Map<string, string>();
        (globalThis as any).document = {
            documentElement: {
                style: {
                    setProperty: (key: string, value: string) => props.set(key, value),
                },
                setAttribute: () => {},
                classList: { toggle: () => {} },
            },
            body: {
                style: { setProperty: () => {} },
                classList: { toggle: () => {}, contains: () => false },
            },
            head: { appendChild: () => {} },
            getElementById: () => null,
            createElement: () => ({ id: '', textContent: '' }),
        };

        try {
            applyPaletteToDom({
                bgHex: '#FAF8F5',
                fgHex: '#1C1917',
                accentHex: '#2F6F9F',
                imgBrightness: 1.0,
                isDark: false,
            });
            expect(props.get('--reader-fg-rgb')).toBe('28, 25, 23');
            expect(props.get('--reader-accent-rgb')).toBe('47, 111, 159');
        } finally {
            (globalThis as any).document = origDoc;
        }
    });
});
