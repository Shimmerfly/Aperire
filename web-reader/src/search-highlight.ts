import { BLOCK_SELECTOR, getElementFirstRect } from './utils';

export interface SearchHighlightTarget {
    query: string;
    activeChapterIndex: number;
    activeBlockIndex: number;
    activeOccurrenceInBlock: number;
    activeOccurrenceInChapter: number;
    matchCase?: boolean;
    wholeWord?: boolean;
    locateActive?: boolean;
}

export interface SearchMatchAnchor {
    blockIndex: number;
    getClientRect: () => DOMRect | null;
}

export interface SearchHighlightResult {
    totalMatches: number;
    activeAnchor: SearchMatchAnchor | null;
}

interface TextSegment {
    node: Text | null;
    text: string;
}

export interface BlockTextModel {
    normalized: string;
    locateRange: (start: number, end: number) => Range | null;
}

interface SearchTextProjection {
    folded: string;
    mapStart: (foldedIndex: number) => number;
    mapEndExclusive: (foldedEndExclusive: number) => number;
}

interface FoundMatch {
    blockIndex: number;
    occurrenceInBlock: number;
    occurrenceInChapter: number;
    range: Range;
}

interface SectionHighlightCache {
    section: HTMLElement;
    chapterIndex: number;
    query: string;
    matchCase: boolean;
    wholeWord: boolean;
    matches: FoundMatch[];
}

const HIGHLIGHT_HIT_NAME = 'mr-search-hit';
const HIGHLIGHT_ACTIVE_NAME = 'mr-search-active';
const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'RT', 'RP']);
const WHITESPACE_NEEDS_NORM_REGEX = /^\s|\s$|[\r\n\t\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000]|\s{2,}/;
const SEARCH_SPECIAL_CHAR_REGEX = /[\u00AD\u0301\u0401\u0451\u0130\p{M}]/u;
const COMBINING_MARK_REGEX = /\p{M}/u;
let cachedSectionHighlights: SectionHighlightCache | null = null;

export function supportsCustomHighlightApi(): boolean {
    return (
        typeof Highlight !== 'undefined' &&
        typeof CSS !== 'undefined' &&
        'highlights' in CSS &&
        CSS.highlights != null
    );
}

function clearHighlightRegistry(): void {
    if (!supportsCustomHighlightApi()) return;
    CSS.highlights.delete(HIGHLIGHT_HIT_NAME);
    CSS.highlights.delete(HIGHLIGHT_ACTIVE_NAME);
}

export function clearSearchHighlights(): void {
    cachedSectionHighlights = null;
    clearHighlightRegistry();
}

function collectBlockSegments(
    node: Node,
    rootBlock: HTMLElement,
    blockSet: Set<HTMLElement>,
    segments: TextSegment[]
): void {
    const childNodes = node.childNodes;
    for (let i = 0; i < childNodes.length; i++) {
        const child = childNodes[i];
        if (child.nodeType === 3) {
            const text = child.nodeValue;
            if (text && text.length > 0) {
                segments.push({ node: child as Text, text });
            }
            continue;
        }
        if (child.nodeType === 1) {
            const el = child as HTMLElement;
            if (SKIP_TAGS.has(el.tagName)) continue;
            if (el !== rootBlock && blockSet.has(el)) continue;
            if (el.tagName === 'BR') {
                segments.push({ node: null, text: ' ' });
                continue;
            }
            collectBlockSegments(el, rootBlock, blockSet, segments);
        }
    }
}

function isCjkOrIdeographCode(code: number): boolean {
    return (
        (code >= 0x3040 && code <= 0x30FF) ||
        (code >= 0x3400 && code <= 0x4DBF) ||
        (code >= 0x4E00 && code <= 0x9FFF) ||
        (code >= 0xAC00 && code <= 0xD7AF) ||
        (code >= 0xF900 && code <= 0xFAFF) ||
        (code >= 0xFF66 && code <= 0xFF9F)
    );
}

function isWordChar(ch: string): boolean {
    if (ch === '_') return true;
    const code = ch.charCodeAt(0);
    if (code >= 48 && code <= 57) return true;
    if ((code >= 65 && code <= 90) || (code >= 97 && code <= 122)) return true;
    if (isCjkOrIdeographCode(code)) return false;
    return /[\p{L}\p{N}\p{M}]/u.test(ch);
}

function hasWholeWordBoundaries(text: string, start: number, end: number): boolean {
    if (start < 0 || end <= start || end > text.length) return false;
    if (isWordChar(text[start]) && start > 0 && isWordChar(text[start - 1])) return false;
    if (isWordChar(text[end - 1]) && end < text.length && isWordChar(text[end])) return false;
    return true;
}

function normalizeClusterForSearch(cluster: string, matchCase: boolean): string {
    const nfc = cluster.length === 1 ? cluster : cluster.normalize('NFC');
    let cleaned = '';
    for (let i = 0; i < nfc.length; i++) {
        const ch = nfc[i];
        if (ch === '\u00AD' || ch === '\u0301') continue;
        if (ch === 'ё') {
            cleaned += 'е';
        } else if (ch === 'Ё') {
            cleaned += 'Е';
        } else {
            cleaned += ch;
        }
    }
    if (!cleaned) return '';
    return matchCase ? cleaned : cleaned.toLowerCase();
}

export function projectTextForSearch(normalized: string, matchCase: boolean): SearchTextProjection {
    if (!normalized) {
        return { folded: '', mapStart: (i) => i, mapEndExclusive: (e) => e };
    }
    if (!SEARCH_SPECIAL_CHAR_REGEX.test(normalized)) {
        const folded = matchCase ? normalized : normalized.toLowerCase();
        if (folded.length === normalized.length) {
            return { folded, mapStart: (i) => i, mapEndExclusive: (e) => e };
        }
    }

    const foldedChars: string[] = [];
    const origStart: number[] = [];
    const origEnd: number[] = [];
    const len = normalized.length;
    let i = 0;

    while (i < len) {
        const clusterStart = i;
        const cp = normalized.codePointAt(i)!;
        let clusterEnd = i + (cp > 0xFFFF ? 2 : 1);
        while (clusterEnd < len) {
            const nextCp = normalized.codePointAt(clusterEnd)!;
            const nextStep = nextCp > 0xFFFF ? 2 : 1;
            const nextChar = normalized.slice(clusterEnd, clusterEnd + nextStep);
            if (!COMBINING_MARK_REGEX.test(nextChar)) break;
            clusterEnd += nextStep;
        }
        i = clusterEnd;

        const out = normalizeClusterForSearch(normalized.slice(clusterStart, clusterEnd), matchCase);
        for (let k = 0; k < out.length; k++) {
            foldedChars.push(out[k]);
            origStart.push(clusterStart);
            origEnd.push(clusterEnd);
        }
    }

    return {
        folded: foldedChars.join(''),
        mapStart: (foldedIndex: number) => origStart[foldedIndex] ?? 0,
        mapEndExclusive: (foldedEndExclusive: number) => origEnd[foldedEndExclusive - 1] ?? normalized.length
    };
}

function normalizeSearchQuery(query: string, matchCase: boolean): string {
    const collapsed = query.trim().replace(/\s+/g, ' ');
    if (!collapsed) return '';
    return projectTextForSearch(collapsed, matchCase).folded;
}

export function buildBlockTextModel(
    block: HTMLElement,
    blockSet: Set<HTMLElement>
): BlockTextModel | null {
    if (typeof document === 'undefined' || typeof document.createRange !== 'function') {
        return null;
    }

    const segments: TextSegment[] = [];
    collectBlockSegments(block, block, blockSet, segments);
    if (segments.length === 0) return null;

    let rawTotal = '';
    let hasSyntheticBr = false;
    for (let i = 0; i < segments.length; i++) {
        if (segments[i].node === null) hasSyntheticBr = true;
        rawTotal += segments[i].text;
    }
    if (!rawTotal) return null;

    if (!hasSyntheticBr && !WHITESPACE_NEEDS_NORM_REGEX.test(rawTotal)) {
        const offsets = new Array<number>(segments.length);
        let acc = 0;
        for (let i = 0; i < segments.length; i++) {
            offsets[i] = acc;
            acc += segments[i].text.length;
        }
        const findPos = (offset: number, isEnd: boolean): { node: Text; offset: number } | null => {
            for (let i = 0; i < segments.length; i++) {
                const segNode = segments[i].node;
                if (!segNode) continue;
                const start = offsets[i];
                const len = segments[i].text.length;
                if ((isEnd ? offset <= start + len : offset < start + len) || i === segments.length - 1) {
                    return { node: segNode, offset: Math.max(0, Math.min(len, offset - start)) };
                }
            }
            return null;
        };
        return {
            normalized: rawTotal,
            locateRange: (start: number, end: number): Range | null => {
                const s = findPos(start, false);
                const e = findPos(end, true);
                if (!s || !e) return null;
                const range = document.createRange();
                range.setStart(s.node, s.offset);
                range.setEnd(e.node, e.offset);
                return range;
            }
        };
    }

    const chars: string[] = [];
    const startSeg: number[] = [];
    const startOff: number[] = [];
    const endSeg: number[] = [];
    const endOff: number[] = [];

    let hasContent = false;
    let pendingSpace = false;
    let pendingSeg = -1;
    let pendingOff = 0;
    let lastRealSeg = -1;
    let lastRealOff = 0;

    for (let sIdx = 0; sIdx < segments.length; sIdx++) {
        const seg = segments[sIdx];
        if (seg.node === null) {
            if (hasContent && !pendingSpace) {
                pendingSpace = true;
                pendingSeg = lastRealSeg;
                pendingOff = lastRealOff;
            }
            continue;
        }
        const text = seg.text;
        for (let oIdx = 0; oIdx < text.length; oIdx++) {
            const ch = text[oIdx];
            if (/\s/.test(ch)) {
                if (hasContent && !pendingSpace) {
                    pendingSpace = true;
                    pendingSeg = sIdx;
                    pendingOff = oIdx;
                }
                continue;
            }
            if (pendingSpace) {
                chars.push(' ');
                startSeg.push(pendingSeg >= 0 ? pendingSeg : sIdx);
                startOff.push(pendingSeg >= 0 ? pendingOff : oIdx);
                endSeg.push(sIdx);
                endOff.push(oIdx);
                pendingSpace = false;
            }
            hasContent = true;
            lastRealSeg = sIdx;
            lastRealOff = oIdx + 1;
            chars.push(ch);
            startSeg.push(sIdx);
            startOff.push(oIdx);
            endSeg.push(sIdx);
            endOff.push(oIdx + 1);
        }
    }

    if (chars.length === 0) return null;

    return {
        normalized: chars.join(''),
        locateRange: (start: number, end: number): Range | null => {
            if (start < 0 || end <= start || end > chars.length) return null;
            const sSeg = segments[startSeg[start]];
            const eSeg = segments[endSeg[end - 1]];
            if (!sSeg?.node || !eSeg?.node) return null;
            const range = document.createRange();
            range.setStart(sSeg.node, startOff[start]);
            range.setEnd(eSeg.node, endOff[end - 1]);
            return range;
        }
    };
}

function selectActiveMatch(
    matches: FoundMatch[],
    chapterIndex: number,
    target: SearchHighlightTarget
): FoundMatch | null {
    if (matches.length === 0 || target.activeChapterIndex !== chapterIndex) {
        return null;
    }

    const byBlockAndOcc = matches.find(
        (m) => m.blockIndex === target.activeBlockIndex && m.occurrenceInBlock === target.activeOccurrenceInBlock
    );
    if (byBlockAndOcc) return byBlockAndOcc;

    if (target.activeOccurrenceInChapter >= 0) {
        const byChapterOcc = matches.find((m) => m.occurrenceInChapter === target.activeOccurrenceInChapter);
        if (byChapterOcc) return byChapterOcc;
    }

    return matches.find((m) => m.blockIndex === target.activeBlockIndex) ?? null;
}

export function applySearchHighlightsToSection(
    section: HTMLElement | null | undefined,
    chapterIndex: number,
    target: SearchHighlightTarget | null | undefined,
    cachedBlocks?: readonly HTMLElement[]
): SearchHighlightResult {
    clearHighlightRegistry();

    if (!section || !target || !supportsCustomHighlightApi()) {
        cachedSectionHighlights = null;
        return { totalMatches: 0, activeAnchor: null };
    }
    const query = target.query.trim();
    if (!query) {
        cachedSectionHighlights = null;
        return { totalMatches: 0, activeAnchor: null };
    }

    const matchCase = target.matchCase === true;
    const wholeWord = target.wholeWord === true;
    const canReuseCache = cachedSectionHighlights != null &&
        cachedSectionHighlights.section === section &&
        cachedSectionHighlights.chapterIndex === chapterIndex &&
        cachedSectionHighlights.query === query &&
        cachedSectionHighlights.matchCase === matchCase &&
        cachedSectionHighlights.wholeWord === wholeWord &&
        (cachedSectionHighlights.matches.length === 0 ||
            cachedSectionHighlights.matches[0].range.startContainer?.isConnected !== false);

    let matches: FoundMatch[];
    if (canReuseCache && cachedSectionHighlights) {
        matches = cachedSectionHighlights.matches;
    } else {
        const blocks = cachedBlocks && cachedBlocks.length > 0
            ? cachedBlocks
            : (typeof section.querySelectorAll === 'function'
                ? Array.from(section.querySelectorAll<HTMLElement>(BLOCK_SELECTOR))
                : []);
        if (blocks.length === 0) {
            cachedSectionHighlights = { section, chapterIndex, query, matchCase, wholeWord, matches: [] };
            return { totalMatches: 0, activeAnchor: null };
        }

        const blockSet = new Set(blocks);
        const needle = normalizeSearchQuery(query, matchCase);
        if (!needle) {
            cachedSectionHighlights = { section, chapterIndex, query, matchCase, wholeWord, matches: [] };
            return { totalMatches: 0, activeAnchor: null };
        }
        matches = [];
        let occurrenceInChapter = 0;

        for (let blockIndex = 0; blockIndex < blocks.length; blockIndex++) {
            const model = buildBlockTextModel(blocks[blockIndex], blockSet);
            if (!model) continue;

            const projected = projectTextForSearch(model.normalized, matchCase);
            const haystack = projected.folded;
            if (haystack.length < needle.length) continue;
            let searchFrom = 0;
            let occurrenceInBlock = 0;

            while (searchFrom <= haystack.length - needle.length) {
                const found = haystack.indexOf(needle, searchFrom);
                if (found < 0) break;
                if (wholeWord && !hasWholeWordBoundaries(haystack, found, found + needle.length)) {
                    searchFrom = found + 1;
                    continue;
                }
                const range = model.locateRange(
                    projected.mapStart(found),
                    projected.mapEndExclusive(found + needle.length)
                );
                if (range) {
                    matches.push({
                        blockIndex,
                        occurrenceInBlock: occurrenceInBlock++,
                        occurrenceInChapter: occurrenceInChapter++,
                        range
                    });
                }
                searchFrom = found + needle.length;
            }
        }
        cachedSectionHighlights = { section, chapterIndex, query, matchCase, wholeWord, matches };
    }

    if (matches.length === 0) return { totalMatches: 0, activeAnchor: null };

    const activeMatch = selectActiveMatch(matches, chapterIndex, target);
    const otherRanges = matches.filter((m) => m !== activeMatch).map((m) => m.range);
    if (otherRanges.length > 0) {
        CSS.highlights.set(HIGHLIGHT_HIT_NAME, new Highlight(...otherRanges));
    }
    if (activeMatch) {
        CSS.highlights.set(HIGHLIGHT_ACTIVE_NAME, new Highlight(activeMatch.range));
    }

    return {
        totalMatches: matches.length,
        activeAnchor: activeMatch
            ? { blockIndex: activeMatch.blockIndex, getClientRect: () => getElementFirstRect(activeMatch.range) }
            : null
    };
}
