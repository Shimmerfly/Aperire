// 补齐 Bun 无头单测环境下对 DOM 全局对象的轻量 Mock
if (typeof (globalThis as any).Element === 'undefined') {
    (globalThis as any).Element = class Element {};
}
if (typeof (globalThis as any).HTMLImageElement === 'undefined') {
    (globalThis as any).HTMLImageElement = class HTMLImageElement extends (globalThis as any).Element {};
}
if (typeof (globalThis as any).SVGImageElement === 'undefined') {
    (globalThis as any).SVGImageElement = class SVGImageElement extends (globalThis as any).Element {};
}
if (typeof (globalThis as any).window === 'undefined') {
    (globalThis as any).window = {
        innerWidth: 360,
        innerHeight: 800,
        addEventListener: () => {},
        removeEventListener: () => {}
    };
}
if (typeof (globalThis as any).document === 'undefined') {
    (globalThis as any).document = {
        addEventListener: () => {},
        removeEventListener: () => {},
        elementFromPoint: () => null
    };
}

import { describe, it, expect, beforeEach, afterEach, spyOn } from 'bun:test';
import {
    resolveTapAction,
    findImageTargetAtPoint,
    DOUBLE_TAP_TIMEOUT_MS,
    DOUBLE_TAP_DISTANCE_THRESHOLD_PX,
    DEFAULT_DRAG_SLOP_CSS_PX,
    MOUSE_WHEEL_TURN_COOLDOWN_MS,
    getDragSlopCssPx,
    initGestures,
    destroyGestures,
    isGesturesMounted,
    resetDoubleTapState
} from './gestures';
import { Bridge } from './bridge';
import { DEFAULT_READER_STATE, readerStore, setMetadata } from './store';
import { stageManager } from './stage';
import type { TapConfig } from './types';

describe('WebReader Gestures resolveTapAction Golden Pair Tests', () => {
    it('should match Native LeftRight layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.85, 0.5, config)).toBe('next');
    });

    it('should match Native UpDown layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'up_down'
        };

        expect(resolveTapAction(0.5, 0.1, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.5, 0.85, config)).toBe('next');
    });

    it('should match Native EdgeOnly layout specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'edge_only'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.2, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('next');
    });

    it('should match Native OneHandedMode specification (forces nextPage for turning zones)', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: true,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native SwapTapZones specification', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: true,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('next');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native DisabledTapSides specification (always toggle)', () => {
        const config: TapConfig = {
            tapSidesToTurn: false,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right'
        };

        expect(resolveTapAction(0.1, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.9, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
    });

    it('should match Native Custom Grid specification and coordinate clamping', () => {
        const config: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'custom',
            customTapGridX1: 0.33,
            customTapGridX2: 0.67,
            customTapGridY1: 0.33,
            customTapGridY2: 0.67,
            customTapGridActions: [
                'prev', 'prev', 'next',
                'prev', 'toggle', 'next',
                'prev', 'next', 'next'
            ]
        };

        expect(resolveTapAction(0.1, 0.1, config)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, config)).toBe('toggle');
        expect(resolveTapAction(0.8, 0.8, config)).toBe('next');
        expect(resolveTapAction(-0.5, -0.5, config)).toBe('prev');
        expect(resolveTapAction(1.5, 1.5, config)).toBe('next');
    });

    it('should match Native L-shape presets and extended custom actions', () => {
        const rightL: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'right_handed_l'
        };
        expect(resolveTapAction(0.15, 0.15, rightL)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, rightL)).toBe('toggle');
        expect(resolveTapAction(0.85, 0.15, rightL)).toBe('next');
        expect(resolveTapAction(0.15, 0.85, rightL)).toBe('next');

        const leftL: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_handed_l'
        };
        expect(resolveTapAction(0.15, 0.15, leftL)).toBe('next');
        expect(resolveTapAction(0.85, 0.15, leftL)).toBe('prev');
        expect(resolveTapAction(0.5, 0.5, leftL)).toBe('toggle');
        expect(resolveTapAction(0.85, 0.85, leftL)).toBe('next');

        const extendedCustom: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: true,
            oneHandedMode: true,
            tapZoneLayout: 'custom',
            customTapGridX1: 0.33,
            customTapGridX2: 0.67,
            customTapGridY1: 0.33,
            customTapGridY2: 0.67,
            customTapGridActions: [
                'none', 'toggle_bookmark', 'toggle_theme',
                'prev', 'toggle', 'next',
                'toggle_tts', 'toggle_auto_turn', 'next'
            ]
        };
        expect(resolveTapAction(0.1, 0.1, extendedCustom)).toBe('none');
        expect(resolveTapAction(0.5, 0.1, extendedCustom)).toBe('toggle_bookmark');
        expect(resolveTapAction(0.9, 0.1, extendedCustom)).toBe('toggle_theme');
        expect(resolveTapAction(0.1, 0.9, extendedCustom)).toBe('toggle_tts');
        expect(resolveTapAction(0.5, 0.9, extendedCustom)).toBe('toggle_auto_turn');
        expect(resolveTapAction(0.1, 0.5, extendedCustom)).toBe('next');
    });

    it('should detect image target and filter small icons', () => {
        const dummyImg = Object.assign(new (globalThis as any).HTMLImageElement(), {
            currentSrc: 'https://book.epub.local/images/cover.jpg',
            src: 'https://book.epub.local/images/cover.jpg',
            alt: 'Cover Image',
            naturalWidth: 800,
            naturalHeight: 1200,
            getBoundingClientRect: () => ({ width: 400, height: 600 }),
            closest: (sel: string) => sel === 'img' ? dummyImg : null
        });

        const origElementFromPoint = (globalThis as any).document.elementFromPoint;
        (globalThis as any).document.elementFromPoint = (x: number, y: number) => {
            if (x === 100 && y === 100) return dummyImg;
            return null;
        };

        const target = findImageTargetAtPoint(100, 100);
        expect(target).not.toBeNull();
        expect(target?.url).toBe('https://book.epub.local/images/cover.jpg');
        expect(target?.alt).toBe('Cover Image');
        expect(target?.width).toBe(800);
        expect(target?.height).toBe(1200);

        expect(findImageTargetAtPoint(0, 0)).toBeNull();

        const smallIcon = Object.assign(new (globalThis as any).HTMLImageElement(), {
            currentSrc: 'https://book.epub.local/images/icon.png',
            src: 'https://book.epub.local/images/icon.png',
            alt: '',
            naturalWidth: 16,
            naturalHeight: 16,
            getBoundingClientRect: () => ({ width: 16, height: 16 }),
            closest: (sel: string) => sel === 'img' ? smallIcon : null
        });
        (globalThis as any).document.elementFromPoint = () => smallIcon;
        expect(findImageTargetAtPoint(50, 50)).toBeNull();

        (globalThis as any).document.elementFromPoint = origElementFromPoint;
    });

    it('should support doubleTapAction in TapConfig model', () => {
        const configNone: TapConfig = {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapZoneLayout: 'left_right',
            doubleTapAction: 'none'
        };
        expect(configNone.doubleTapAction).toBe('none');

        const configBookmark: TapConfig = {
            ...configNone,
            doubleTapAction: 'toggle_bookmark'
        };
        expect(configBookmark.doubleTapAction).toBe('toggle_bookmark');

        const configTheme: TapConfig = {
            ...configNone,
            doubleTapAction: 'toggle_theme'
        };
        expect(configTheme.doubleTapAction).toBe('toggle_theme');
    });

    it('should define robust double tap disambiguation threshold constants', () => {
        expect(DOUBLE_TAP_TIMEOUT_MS).toBe(280);
        expect(DOUBLE_TAP_DISTANCE_THRESHOLD_PX).toBe(36);
        expect(() => resetDoubleTapState()).not.toThrow();
    });
});

interface TouchPointInput {
    identifier: number;
    clientX: number;
    clientY: number;
}

class GestureTouchHarness {
    readonly docListeners = new Map<string, Set<(e: any) => void>>();
    readonly winListeners = new Map<string, Set<(e: any) => void>>();
    readonly outboundEvents: Array<{ type: string; data: any }> = [];
    readonly rafCallbacks: Array<FrameRequestCallback> = [];
    readonly scrollByCalls: Array<{ left?: number; top?: number; behavior?: string }> = [];
    currentScrollY = 0;
    selectionText = '';
    selectionCollapsed = true;

    install(): void {
        const self = this;
        const docEl = {
            scrollTop: 0,
            getBoundingClientRect: () => ({ left: 0, top: 0, right: 360, bottom: 800, width: 360, height: 800 })
        };

        (globalThis as any).window = {
            innerWidth: 360,
            innerHeight: 800,
            visualViewport: { width: 360, height: 800 },
            scrollX: 0,
            get scrollY() {
                return self.currentScrollY;
            },
            scrollBy: (opts: { left?: number; top?: number; behavior?: string }) => {
                self.scrollByCalls.push(opts);
            },
            getSelection: () => ({
                get isCollapsed() {
                    return self.selectionCollapsed;
                },
                toString: () => self.selectionText,
                removeAllRanges: () => {
                    self.selectionCollapsed = true;
                    self.selectionText = '';
                }
            }),
            addEventListener: (type: string, cb: (e: any) => void) => {
                let set = self.winListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.winListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: (e: any) => void) => {
                self.winListeners.get(type)?.delete(cb);
            },
            ReaderBridge: {
                onNativeEvent: (type: string, payloadJson: string) => {
                    self.outboundEvents.push({
                        type,
                        data: payloadJson ? JSON.parse(payloadJson) : {}
                    });
                }
            }
        };

        (globalThis as any).document = {
            documentElement: docEl,
            body: { scrollTop: 0 },
            elementFromPoint: () => null,
            addEventListener: (type: string, cb: (e: any) => void) => {
                let set = self.docListeners.get(type);
                if (!set) {
                    set = new Set();
                    self.docListeners.set(type, set);
                }
                set.add(cb);
            },
            removeEventListener: (type: string, cb: (e: any) => void) => {
                self.docListeners.get(type)?.delete(cb);
            }
        };

        (globalThis as any).requestAnimationFrame = (cb: FrameRequestCallback): number => {
            self.rafCallbacks.push(cb);
            return self.rafCallbacks.length;
        };

        (globalThis as any).cancelAnimationFrame = (id: number): void => {
            const index = id - 1;
            if (index >= 0 && index < self.rafCallbacks.length) {
                self.rafCallbacks[index] = () => {};
            }
        };
    }

    dispatchTouch(
        type: 'touchstart' | 'touchmove' | 'touchend' | 'touchcancel',
        touches: TouchPointInput[],
        changedTouches: TouchPointInput[] = touches,
        cancelable = true
    ): { defaultPrevented: boolean } {
        let defaultPrevented = false;
        const event = {
            type,
            touches,
            changedTouches,
            cancelable,
            preventDefault: () => {
                defaultPrevented = true;
            }
        };
        const listeners = Array.from(this.docListeners.get(type) ?? []);
        for (const cb of listeners) {
            cb(event);
        }
        return { defaultPrevented };
    }

    dispatchPointer(
        type: 'pointerdown' | 'pointerup' | 'pointercancel',
        input: {
            pointerType?: string;
            pointerId?: number;
            button?: number;
            clientX: number;
            clientY: number;
            ctrlKey?: boolean;
            metaKey?: boolean;
            altKey?: boolean;
            target?: any;
        }
    ): void {
        const event = {
            type,
            pointerType: input.pointerType ?? 'mouse',
            pointerId: input.pointerId ?? 1,
            button: input.button ?? 0,
            clientX: input.clientX,
            clientY: input.clientY,
            ctrlKey: input.ctrlKey ?? false,
            metaKey: input.metaKey ?? false,
            altKey: input.altKey ?? false,
            target: input.target ?? null
        };
        const listeners = Array.from(this.docListeners.get(type) ?? []);
        for (const cb of listeners) {
            cb(event);
        }
    }

    dispatchWheel(input: {
        deltaX?: number;
        deltaY?: number;
        deltaMode?: number;
        ctrlKey?: boolean;
        metaKey?: boolean;
        cancelable?: boolean;
    }): { defaultPrevented: boolean } {
        let defaultPrevented = false;
        const event = {
            type: 'wheel',
            deltaX: input.deltaX ?? 0,
            deltaY: input.deltaY ?? 0,
            deltaMode: input.deltaMode ?? 0,
            ctrlKey: input.ctrlKey ?? false,
            metaKey: input.metaKey ?? false,
            cancelable: input.cancelable ?? true,
            preventDefault: () => {
                defaultPrevented = true;
            }
        };
        const listeners = Array.from(this.docListeners.get('wheel') ?? []);
        for (const cb of listeners) {
            cb(event);
        }
        return { defaultPrevented };
    }
}

describe('WebReader Gestures Paged Touch & Slop Synchronization Tests', () => {
    let origWindow: any;
    let origDocument: any;
    let origRaf: any;
    let origCancelRaf: any;

    let harness: GestureTouchHarness;
    let disposeGestures: (() => void) | null = null;
    let spies: Array<{ mockRestore: () => void }> = [];

    let mockOffsetX = 0;
    let mockMaxScroll = 720;
    let mockChapterIndex = 1;

    beforeEach(() => {
        origWindow = (globalThis as any).window;
        origDocument = (globalThis as any).document;
        origRaf = (globalThis as any).requestAnimationFrame;
        origCancelRaf = (globalThis as any).cancelAnimationFrame;

        mockOffsetX = 0;
        mockMaxScroll = 720;
        mockChapterIndex = 1;
        spies = [];
        resetDoubleTapState();

        harness = new GestureTouchHarness();
        harness.install();

        readerStore.update('layout', { mode: 'paged', animation: 'none', scrollStepFraction: 0.9 });
        readerStore.update('gestures', {
            ...DEFAULT_READER_STATE.gestures,
            tapSidesToTurn: true,
            doubleTapAction: 'none'
        });
        setMetadata({
            totalChapters: 5,
            minChapterIndex: 0,
            chapterUrlPrefix: 'https://reader.aperire.local/books/test/__chapter/'
        });

        spies.push(
            spyOn(stageManager.pagedLayout, 'getCurrentOffsetX').mockImplementation(() => mockOffsetX),
            spyOn(stageManager.pagedLayout, 'getMetrics').mockImplementation(() => ({
                viewportWidth: 360,
                viewportHeight: 800,
                totalExtent: 360 + mockMaxScroll,
                maxScroll: mockMaxScroll,
                totalPages: Math.max(1, Math.round((360 + mockMaxScroll) / 360)),
                step: 360
            })),
            spyOn(stageManager, 'getCurrentChapterIndex').mockImplementation(() => mockChapterIndex),
            spyOn(stageManager, 'dragFollow').mockImplementation(() => {}),
            spyOn(stageManager, 'cancelDrag').mockImplementation(() => {}),
            spyOn(stageManager, 'handleDragEnd').mockImplementation(() => {}),
            spyOn(stageManager, 'turnNextPage').mockImplementation(() => {}),
            spyOn(stageManager, 'turnPrevPage').mockImplementation(() => {}),
            spyOn(stageManager, 'isStageSettled').mockImplementation(() => false),
            spyOn(Bridge, 'onTapCenter').mockImplementation(() => {})
        );

        disposeGestures = initGestures();
    });

    afterEach(() => {
        disposeGestures?.();
        disposeGestures = null;
        resetDoubleTapState();
        spies.forEach((s) => s.mockRestore());
        spies = [];

        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        readerStore.update('gestures', { ...DEFAULT_READER_STATE.gestures });
        setMetadata({ ...DEFAULT_READER_STATE.metadata });

        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
        (globalThis as any).requestAnimationFrame = origRaf;
        (globalThis as any).cancelAnimationFrame = origCancelRaf;
    });

    it('getDragSlopCssPx resolves fallback, minimum clamp, and synchronized window slop', () => {
        expect((globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__).toBeUndefined();
        expect(getDragSlopCssPx()).toBe(DEFAULT_DRAG_SLOP_CSS_PX);

        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = Number.NaN;
        expect(getDragSlopCssPx()).toBe(DEFAULT_DRAG_SLOP_CSS_PX);

        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = -4;
        expect(getDragSlopCssPx()).toBe(DEFAULT_DRAG_SLOP_CSS_PX);

        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 4.5;
        expect(getDragSlopCssPx()).toBe(8);

        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 15.25;
        expect(getDragSlopCssPx()).toBe(15.25);
    });

    it('honors dynamically updated window.__MR_DRAG_SLOP_CSS_PX__ during touch sequences', () => {
        mockOffsetX = 360;
        mockMaxScroll = 720;
        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 18;

        const dragSpy = stageManager.dragFollow as unknown as ReturnType<typeof spyOn>;

        harness.dispatchTouch('touchstart', [{ identifier: 1, clientX: 200, clientY: 300 }]);
        const subSlopMove = harness.dispatchTouch('touchmove', [{ identifier: 1, clientX: 215, clientY: 300 }]);
        expect(dragSpy).not.toHaveBeenCalled();
        expect(subSlopMove.defaultPrevented).toBe(false);

        const activeMove = harness.dispatchTouch('touchmove', [{ identifier: 1, clientX: 219, clientY: 300 }]);
        expect(dragSpy).toHaveBeenCalledWith(19);
        expect(activeMove.defaultPrevented).toBe(true);
        harness.dispatchTouch('touchend', [], [{ identifier: 1, clientX: 219, clientY: 300 }]);

        dragSpy.mockClear();
        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 8;

        harness.dispatchTouch('touchstart', [{ identifier: 2, clientX: 200, clientY: 300 }]);
        const loweredSlopMove = harness.dispatchTouch('touchmove', [{ identifier: 2, clientX: 209, clientY: 300 }]);
        expect(dragSpy).toHaveBeenCalledWith(9);
        expect(loweredSlopMove.defaultPrevented).toBe(true);
        harness.dispatchTouch('touchend', [], [{ identifier: 2, clientX: 209, clientY: 300 }]);
    });

    it('does not dragFollow or double-fire chapter turns when pulling outward at left or right boundary', () => {
        const dragSpy = stageManager.dragFollow as unknown as ReturnType<typeof spyOn>;
        const endSpy = stageManager.handleDragEnd as unknown as ReturnType<typeof spyOn>;
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;
        const tapSpy = Bridge.onTapCenter as unknown as ReturnType<typeof spyOn>;

        // 左边界向右外拉（包含 minChapterIndex=1 封面场景，由 Native 阻尼拉动接管）
        setMetadata({ totalChapters: 5, minChapterIndex: 1, chapterUrlPrefix: 'https://reader.aperire.local/books/test/__chapter/' });
        mockChapterIndex = 1;
        mockOffsetX = 0;
        mockMaxScroll = 720;

        harness.dispatchTouch('touchstart', [{ identifier: 1, clientX: 180, clientY: 300 }]);
        const moveLeftBoundary = harness.dispatchTouch('touchmove', [{ identifier: 1, clientX: 245, clientY: 300 }]);
        expect(dragSpy).not.toHaveBeenCalled();
        expect(moveLeftBoundary.defaultPrevented).toBe(false);
        harness.dispatchTouch('touchend', [], [{ identifier: 1, clientX: 245, clientY: 300 }]);

        expect(prevSpy).not.toHaveBeenCalled();
        expect(nextSpy).not.toHaveBeenCalled();
        expect(endSpy).not.toHaveBeenCalled();
        expect(tapSpy).not.toHaveBeenCalled();

        // 右边界向左外拉
        mockOffsetX = 720;
        mockMaxScroll = 720;

        harness.dispatchTouch('touchstart', [{ identifier: 2, clientX: 220, clientY: 300 }]);
        const moveRightBoundary = harness.dispatchTouch('touchmove', [{ identifier: 2, clientX: 130, clientY: 300 }]);
        expect(dragSpy).not.toHaveBeenCalled();
        expect(moveRightBoundary.defaultPrevented).toBe(false);
        harness.dispatchTouch('touchend', [], [{ identifier: 2, clientX: 130, clientY: 300 }]);

        expect(prevSpy).not.toHaveBeenCalled();
        expect(nextSpy).not.toHaveBeenCalled();
        expect(endSpy).not.toHaveBeenCalled();
        expect(tapSpy).not.toHaveBeenCalled();
    });

    it('cancels inward drag cleanly if reversed outward past boundary in damped_pull mode, and stays idle on single-page chapters', () => {
        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 10;
        mockChapterIndex = 1;
        mockOffsetX = 0;
        mockMaxScroll = 720;

        const dragSpy = stageManager.dragFollow as unknown as ReturnType<typeof spyOn>;
        const cancelSpy = stageManager.cancelDrag as unknown as ReturnType<typeof spyOn>;
        const endSpy = stageManager.handleDragEnd as unknown as ReturnType<typeof spyOn>;

        harness.dispatchTouch('touchstart', [{ identifier: 4, clientX: 200, clientY: 300 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 4, clientX: 180, clientY: 300 }]);
        expect(dragSpy).toHaveBeenCalledWith(-20);

        const reversedOutward = harness.dispatchTouch('touchmove', [{ identifier: 4, clientX: 215, clientY: 300 }]);
        expect(cancelSpy).toHaveBeenCalledTimes(1);
        expect(dragSpy).toHaveBeenCalledTimes(1);
        expect(reversedOutward.defaultPrevented).toBe(false);

        harness.dispatchTouch('touchend', [], [{ identifier: 4, clientX: 215, clientY: 300 }]);
        expect(endSpy).not.toHaveBeenCalled();

        // 单页章节同时处于左右边界且前后皆有相邻章节时，双向拉动均不进入 Web 拖拽
        dragSpy.mockClear();
        cancelSpy.mockClear();
        mockChapterIndex = 2;
        mockOffsetX = 0;
        mockMaxScroll = 0;

        harness.dispatchTouch('touchstart', [{ identifier: 5, clientX: 200, clientY: 300 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 5, clientX: 220, clientY: 300 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 5, clientX: 150, clientY: 300 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 5, clientX: 150, clientY: 300 }]);

        expect(dragSpy).not.toHaveBeenCalled();
        expect(endSpy).not.toHaveBeenCalled();
    });

    it('delegates sub-threshold tap at boundary to tryDispatchTap without triggering drag or boundary turns', () => {
        (globalThis as any).window.__MR_DRAG_SLOP_CSS_PX__ = 10;
        mockChapterIndex = 1;
        mockOffsetX = 0;
        mockMaxScroll = 720;

        const dragSpy = stageManager.dragFollow as unknown as ReturnType<typeof spyOn>;
        const cancelSpy = stageManager.cancelDrag as unknown as ReturnType<typeof spyOn>;
        const endSpy = stageManager.handleDragEnd as unknown as ReturnType<typeof spyOn>;
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;
        const tapSpy = Bridge.onTapCenter as unknown as ReturnType<typeof spyOn>;

        harness.dispatchTouch('touchstart', [{ identifier: 6, clientX: 180, clientY: 400 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 6, clientX: 185, clientY: 402 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 6, clientX: 185, clientY: 402 }]);

        expect(tapSpy).toHaveBeenCalledTimes(1);
        expect(dragSpy).not.toHaveBeenCalled();
        expect(cancelSpy).not.toHaveBeenCalled();
        expect(endSpy).not.toHaveBeenCalled();
        expect(nextSpy).not.toHaveBeenCalled();
        expect(prevSpy).not.toHaveBeenCalled();
    });

    it('routes both mid-chapter and chapter-boundary taps to PAGE_TURN_REQUEST under native animation, and routes only boundaries under slide', () => {
        readerStore.update('layout', { mode: 'paged', animation: 'cover', progression: 'ltr' });
        const pageTurnReqSpy = spyOn(Bridge, 'onPageTurnRequest').mockImplementation(() => {});
        spies.push(pageTurnReqSpy);
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;

        // Cover mode at page 1 (offset 0): both boundary prev and mid-chapter next route to Native PAGE_TURN_REQUEST
        mockOffsetX = 0;
        mockMaxScroll = 720;

        harness.dispatchTouch('touchstart', [{ identifier: 7, clientX: 40, clientY: 400 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 7, clientX: 40, clientY: 400 }]);
        expect(pageTurnReqSpy).toHaveBeenCalledTimes(1);
        expect(prevSpy).not.toHaveBeenCalled();

        harness.dispatchTouch('touchstart', [{ identifier: 8, clientX: 320, clientY: 400 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 8, clientX: 320, clientY: 400 }]);
        expect(pageTurnReqSpy).toHaveBeenCalledTimes(2);
        expect(nextSpy).not.toHaveBeenCalled();

        // Slide mode at page 1 (offset 0): both boundary prev and mid-chapter next route to Native PAGE_TURN_REQUEST
        readerStore.update('layout', { mode: 'paged', animation: 'slide', progression: 'ltr' });
        pageTurnReqSpy.mockClear();

        harness.dispatchTouch('touchstart', [{ identifier: 9, clientX: 40, clientY: 400 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 9, clientX: 40, clientY: 400 }]);
        expect(pageTurnReqSpy).toHaveBeenCalledTimes(1);
        expect(prevSpy).not.toHaveBeenCalled();

        harness.dispatchTouch('touchstart', [{ identifier: 10, clientX: 320, clientY: 400 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 10, clientX: 320, clientY: 400 }]);
        expect(pageTurnReqSpy).toHaveBeenCalledTimes(2);
        expect(nextSpy).not.toHaveBeenCalled();

        // None mode: mid-chapter next stays local Web turn
        readerStore.update('layout', { mode: 'paged', animation: 'none', progression: 'ltr' });
        pageTurnReqSpy.mockClear();
        harness.dispatchTouch('touchstart', [{ identifier: 11, clientX: 320, clientY: 400 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 11, clientX: 320, clientY: 400 }]);
        expect(pageTurnReqSpy).not.toHaveBeenCalled();
        expect(nextSpy).toHaveBeenCalledTimes(1);
    });
});

describe('WebReader Gestures Idempotency & Teardown Lifecycle Tests', () => {
    let origWindow: any;
    let origDocument: any;
    let origRaf: any;
    let origCancelRaf: any;

    let harness: GestureTouchHarness;
    let disposeGestures: (() => void) | null = null;
    let spies: Array<{ mockRestore: () => void }> = [];

    beforeEach(() => {
        origWindow = (globalThis as any).window;
        origDocument = (globalThis as any).document;
        origRaf = (globalThis as any).requestAnimationFrame;
        origCancelRaf = (globalThis as any).cancelAnimationFrame;

        spies = [];
        resetDoubleTapState();

        harness = new GestureTouchHarness();
        harness.install();

        readerStore.update('layout', { mode: 'paged', animation: 'none', scrollStepFraction: 0.9 });
        readerStore.update('gestures', {
            ...DEFAULT_READER_STATE.gestures,
            tapSidesToTurn: true,
            doubleTapAction: 'none'
        });

        spies.push(
            spyOn(stageManager.pagedLayout, 'getCurrentOffsetX').mockImplementation(() => 360),
            spyOn(stageManager.pagedLayout, 'getMetrics').mockImplementation(() => ({
                viewportWidth: 360,
                viewportHeight: 800,
                totalExtent: 1080,
                maxScroll: 720,
                totalPages: 3,
                step: 360
            })),
            spyOn(stageManager, 'getCurrentChapterIndex').mockImplementation(() => 1),
            spyOn(stageManager, 'dragFollow').mockImplementation(() => {}),
            spyOn(stageManager, 'cancelDrag').mockImplementation(() => {}),
            spyOn(stageManager, 'handleDragEnd').mockImplementation(() => {}),
            spyOn(stageManager, 'turnNextPage').mockImplementation(() => {}),
            spyOn(stageManager, 'turnPrevPage').mockImplementation(() => {}),
            spyOn(stageManager, 'isStageSettled').mockImplementation(() => false),
            spyOn(Bridge, 'onTapCenter').mockImplementation(() => {})
        );
    });

    afterEach(() => {
        destroyGestures();
        disposeGestures?.();
        disposeGestures = null;
        resetDoubleTapState();
        readerStore.update('layout', { ...DEFAULT_READER_STATE.layout });
        readerStore.update('gestures', { ...DEFAULT_READER_STATE.gestures });
        spies.forEach((s) => s.mockRestore());
        spies = [];

        (globalThis as any).window = origWindow;
        (globalThis as any).document = origDocument;
        (globalThis as any).requestAnimationFrame = origRaf;
        (globalThis as any).cancelAnimationFrame = origCancelRaf;
    });

    it('enforces idempotency when initGestures() is invoked repeatedly without leaking listeners', () => {
        expect(isGesturesMounted()).toBe(false);

        const disposeFirst = initGestures();
        expect(isGesturesMounted()).toBe(true);

        expect(harness.docListeners.get('touchstart')?.size).toBe(1);
        expect(harness.docListeners.get('touchcancel')?.size).toBe(1);
        expect(harness.docListeners.get('touchend')?.size).toBe(1);
        expect(harness.docListeners.get('contextmenu')?.size ?? 0).toBe(0);
        expect(harness.docListeners.get('touchmove')?.size).toBe(1);

        // Re-enter initGestures
        const disposeSecond = initGestures();
        expect(isGesturesMounted()).toBe(true);

        // Crucial invariant: Previous listeners were torn down and replaced, not accumulated
        expect(harness.docListeners.get('touchstart')?.size).toBe(1);
        expect(harness.docListeners.get('touchcancel')?.size).toBe(1);
        expect(harness.docListeners.get('touchend')?.size).toBe(1);
        expect(harness.docListeners.get('contextmenu')?.size ?? 0).toBe(0);
        expect(harness.docListeners.get('touchmove')?.size).toBe(1);

        // Calling previous cleanup must NOT unmount the currently active instance
        disposeFirst();
        expect(isGesturesMounted()).toBe(true);
        expect(harness.docListeners.get('touchstart')?.size).toBe(1);

        // Calling current cleanup tears down all listeners
        disposeSecond();
        expect(isGesturesMounted()).toBe(false);
        expect(harness.docListeners.get('touchstart')?.size).toBe(0);
        expect(harness.docListeners.get('touchcancel')?.size).toBe(0);
        expect(harness.docListeners.get('touchend')?.size).toBe(0);
        expect(harness.docListeners.get('touchmove')?.size).toBe(0);
        expect(harness.docListeners.get('pointerdown')?.size).toBe(0);
        expect(harness.docListeners.get('pointerup')?.size).toBe(0);
        expect(harness.docListeners.get('pointercancel')?.size).toBe(0);
        expect(harness.docListeners.get('wheel')?.size).toBe(0);
    });

    it('cancels active drag gesture when destroyed or re-initialized mid-drag', () => {
        const cancelSpy = stageManager.cancelDrag as unknown as ReturnType<typeof spyOn>;
        initGestures();

        harness.dispatchTouch('touchstart', [{ identifier: 10, clientX: 200, clientY: 300 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 10, clientX: 150, clientY: 300 }]);

        destroyGestures();
        expect(cancelSpy).toHaveBeenCalledTimes(1);
        expect(isGesturesMounted()).toBe(false);

        expect(() => destroyGestures()).not.toThrow();
    });

    it('ensures returned cleanup function is strictly idempotent on repeated calls', () => {
        const dispose = initGestures();
        expect(isGesturesMounted()).toBe(true);

        dispose();
        expect(isGesturesMounted()).toBe(false);

        expect(() => dispose()).not.toThrow();
        expect(() => dispose()).not.toThrow();
        expect(isGesturesMounted()).toBe(false);
    });

    it('forwards tapInstantTurn flag on tap turns and dispatches TAP_ACTION for extended custom actions', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;
        const actionSpy = spyOn(Bridge, 'onTapAction').mockImplementation(() => {});
        spies.push(actionSpy);

        readerStore.update('gestures', {
            tapSidesToTurn: true,
            swapTapZones: false,
            oneHandedMode: false,
            tapInstantTurn: true,
            tapZoneLayout: 'custom',
            customTapGridX1: 0.33,
            customTapGridX2: 0.67,
            customTapGridY1: 0.33,
            customTapGridY2: 0.67,
            customTapGridActions: [
                'none', 'toggle_bookmark', 'next',
                'prev', 'toggle', 'next',
                'toggle_tts', 'next', 'next'
            ]
        });

        initGestures();

        // 右上角 (320/360, 100/640) -> next with instant=true
        harness.dispatchTouch('touchstart', [{ identifier: 31, clientX: 320, clientY: 100 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 31, clientX: 320, clientY: 100 }]);
        expect(nextSpy).toHaveBeenCalledWith(0, 0, true);

        // 左上角 -> none (既不翻页也不发事件)
        harness.dispatchTouch('touchstart', [{ identifier: 32, clientX: 40, clientY: 100 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 32, clientX: 40, clientY: 100 }]);
        expect(prevSpy).not.toHaveBeenCalled();
        expect(actionSpy).not.toHaveBeenCalled();

        // 左下角 -> toggle_tts
        harness.dispatchTouch('touchstart', [{ identifier: 33, clientX: 40, clientY: 560 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 33, clientX: 40, clientY: 560 }]);
        expect(actionSpy).toHaveBeenCalledWith('toggle_tts');
    });

    it('routes inter-chapter edge drags through normal drag in seamless mode', () => {
        const dragFollowSpy = stageManager.dragFollow as unknown as ReturnType<typeof spyOn>;
        const handleDragEndSpy = stageManager.handleDragEnd as unknown as ReturnType<typeof spyOn>;
        const cancelDragSpy = stageManager.cancelDrag as unknown as ReturnType<typeof spyOn>;

        readerStore.update('layout', {
            mode: 'paged',
            progression: 'ltr',
            chapterTurnMode: 'seamless'
        });
        readerStore.update('metadata', {
            totalChapters: 3,
        });

        (stageManager.getCurrentChapterIndex as unknown as ReturnType<typeof spyOn>).mockReturnValue(1);
        (stageManager.pagedLayout.getCurrentOffsetX as unknown as ReturnType<typeof spyOn>).mockReturnValue(752);
        (stageManager.pagedLayout.getMetrics as unknown as ReturnType<typeof spyOn>).mockReturnValue({
            viewportWidth: 360,
            viewportHeight: 640,
            totalExtent: 1128,
            maxScroll: 752,
            totalPages: 3,
            step: 376
        });

        initGestures();

        harness.dispatchTouch('touchstart', [{ identifier: 41, clientX: 300, clientY: 300 }]);
        harness.dispatchTouch('touchmove', [{ identifier: 41, clientX: 200, clientY: 300 }]);
        harness.dispatchTouch('touchend', [], [{ identifier: 41, clientX: 200, clientY: 300 }]);

        expect(dragFollowSpy).toHaveBeenCalledWith(-100);
        expect(handleDragEndSpy).toHaveBeenCalledTimes(1);
        expect(cancelDragSpy).not.toHaveBeenCalled();
    });

    it('handles mouse primary clicks through tap zones without double-firing touch or secondary buttons', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;
        const tapCenterSpy = Bridge.onTapCenter as unknown as ReturnType<typeof spyOn>;

        initGestures();

        // Primary mouse click on right zone -> next page
        harness.dispatchPointer('pointerdown', { clientX: 320, clientY: 400 });
        harness.dispatchPointer('pointerup', { clientX: 320, clientY: 400 });
        expect(nextSpy).toHaveBeenCalledTimes(1);

        // Primary mouse click on left zone -> prev page
        harness.dispatchPointer('pointerdown', { clientX: 40, clientY: 400 });
        harness.dispatchPointer('pointerup', { clientX: 40, clientY: 400 });
        expect(prevSpy).toHaveBeenCalledTimes(1);

        // Primary mouse click on center zone -> toggle controls
        harness.dispatchPointer('pointerdown', { clientX: 180, clientY: 400 });
        harness.dispatchPointer('pointerup', { clientX: 180, clientY: 400 });
        expect(tapCenterSpy).toHaveBeenCalledTimes(1);

        // Secondary mouse button and touch pointerType must be ignored
        harness.dispatchPointer('pointerdown', { button: 2, clientX: 320, clientY: 400 });
        harness.dispatchPointer('pointerup', { button: 2, clientX: 320, clientY: 400 });
        harness.dispatchPointer('pointerdown', { pointerType: 'touch', clientX: 320, clientY: 400 });
        harness.dispatchPointer('pointerup', { pointerType: 'touch', clientX: 320, clientY: 400 });
        expect(nextSpy).toHaveBeenCalledTimes(1);
    });

    it('suppresses mouse click page turn on drag selection and clears existing selection without turning', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        initGestures();

        // Dragging mouse to select text does not turn page
        harness.dispatchPointer('pointerdown', { clientX: 280, clientY: 400 });
        harness.selectionCollapsed = false;
        harness.selectionText = 'selected text';
        harness.dispatchPointer('pointerup', { clientX: 330, clientY: 400 });
        expect(nextSpy).not.toHaveBeenCalled();

        // Clicking elsewhere while selection existed on pointerdown dismisses selection without turning page
        harness.dispatchPointer('pointerdown', { clientX: 320, clientY: 200 });
        // Simulate browser collapsing selection between pointerdown and pointerup
        harness.selectionCollapsed = true;
        harness.selectionText = '';
        harness.dispatchPointer('pointerup', { clientX: 320, clientY: 200 });
        expect(nextSpy).not.toHaveBeenCalled();

        // Subsequent clean click turns page normally
        harness.dispatchPointer('pointerdown', { clientX: 320, clientY: 200 });
        harness.dispatchPointer('pointerup', { clientX: 320, clientY: 200 });
        expect(nextSpy).toHaveBeenCalledTimes(1);
    });

    it('turns pages via mouse wheel in paged mode with cooldown and immediate direction reversal', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;

        let fakeNow = 1000;
        const nowSpy = spyOn(performance, 'now').mockImplementation(() => fakeNow);
        spies.push(nowSpy);

        initGestures();

        // Scroll down turns next immediately and prevents default
        const first = harness.dispatchWheel({ deltaY: 120 });
        expect(first.defaultPrevented).toBe(true);
        expect(nextSpy).toHaveBeenCalledTimes(1);

        // Rapid same-direction tick inside cooldown is throttled
        fakeNow += MOUSE_WHEEL_TURN_COOLDOWN_MS - 40;
        harness.dispatchWheel({ deltaY: 120 });
        expect(nextSpy).toHaveBeenCalledTimes(1);

        // Reversing direction triggers immediately without waiting for cooldown
        fakeNow += 10;
        harness.dispatchWheel({ deltaY: -120 });
        expect(prevSpy).toHaveBeenCalledTimes(1);

        // After cooldown elapses, same direction turns again
        fakeNow += MOUSE_WHEEL_TURN_COOLDOWN_MS + 10;
        harness.dispatchWheel({ deltaY: -120 });
        expect(prevSpy).toHaveBeenCalledTimes(2);
    });

    it('maps vertical mouse wheel to horizontal RTL scroll in vertical-rl scroll mode', () => {
        const stopScrollSpy = spyOn(stageManager, 'stopScroll').mockImplementation(() => {});
        spies.push(stopScrollSpy);
        readerStore.update('layout', {
            mode: 'scroll',
            writingMode: 'vertical-rl',
            progression: 'rtl'
        });

        initGestures();

        const res = harness.dispatchWheel({ deltaY: 100 });
        expect(res.defaultPrevented).toBe(true);
        expect(stopScrollSpy).toHaveBeenCalledTimes(1);
        expect(harness.scrollByCalls).toEqual([{ left: -100, top: 0, behavior: 'instant' }]);
    });

    it('respects mouseWheelTurn disabled and reverseMouseWheel in paged and vertical-rl scroll modes', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const prevSpy = stageManager.turnPrevPage as unknown as ReturnType<typeof spyOn>;
        const stopScrollSpy = spyOn(stageManager, 'stopScroll').mockImplementation(() => {});
        spies.push(stopScrollSpy);

        let fakeNow = 2000;
        const nowSpy = spyOn(performance, 'now').mockImplementation(() => fakeNow);
        spies.push(nowSpy);

        initGestures();

        // Disabled mouse wheel does not turn pages in paged mode
        readerStore.update('gestures', {
            ...DEFAULT_READER_STATE.gestures,
            mouseWheelTurn: false,
            reverseMouseWheel: false,
        });
        const ignored = harness.dispatchWheel({ deltaY: 120 });
        expect(ignored.defaultPrevented).toBe(false);
        expect(nextSpy).not.toHaveBeenCalled();

        // Reversed mouse wheel flips down -> prev and up -> next
        readerStore.update('gestures', {
            ...DEFAULT_READER_STATE.gestures,
            mouseWheelTurn: true,
            reverseMouseWheel: true,
        });
        harness.dispatchWheel({ deltaY: 120 });
        expect(prevSpy).toHaveBeenCalledTimes(1);
        fakeNow += MOUSE_WHEEL_TURN_COOLDOWN_MS + 10;
        harness.dispatchWheel({ deltaY: -120 });
        expect(nextSpy).toHaveBeenCalledTimes(1);

        // Reversed mouse wheel in vertical-rl scroll flips horizontal delta
        readerStore.update('layout', {
            mode: 'scroll',
            writingMode: 'vertical-rl',
            progression: 'rtl'
        });
        harness.dispatchWheel({ deltaY: 100 });
        expect(harness.scrollByCalls).toEqual([{ left: 100, top: 0, behavior: 'instant' }]);
    });

    it('deduplicates synthetic touch events paired with mouse pointer clicks on Android WebView', () => {
        const nextSpy = stageManager.turnNextPage as unknown as ReturnType<typeof spyOn>;
        const centerSpy = Bridge.onTapCenter as unknown as ReturnType<typeof spyOn>;

        let fakeNow = 3000;
        const nowSpy = spyOn(performance, 'now').mockImplementation(() => fakeNow);
        spies.push(nowSpy);

        initGestures();

        // Android WebView order: pointerdown(mouse) -> touchstart -> pointerup(mouse) -> touchend
        harness.dispatchPointer('pointerdown', { pointerType: 'mouse', button: 0, clientX: 300, clientY: 400 });
        harness.dispatchTouch('touchstart', [{ identifier: 1, clientX: 300, clientY: 400 }]);
        fakeNow += 20;
        harness.dispatchPointer('pointerup', { pointerType: 'mouse', button: 0, clientX: 300, clientY: 400 });
        harness.dispatchTouch('touchend', [], [{ identifier: 1, clientX: 300, clientY: 400 }]);
        expect(nextSpy).toHaveBeenCalledTimes(1);

        // Reverse order: touchstart -> pointerdown(mouse) -> touchend -> pointerup(mouse)
        fakeNow += 200;
        harness.dispatchTouch('touchstart', [{ identifier: 2, clientX: 180, clientY: 400 }]);
        harness.dispatchPointer('pointerdown', { pointerType: 'mouse', button: 0, clientX: 180, clientY: 400 });
        fakeNow += 20;
        harness.dispatchTouch('touchend', [], [{ identifier: 2, clientX: 180, clientY: 400 }]);
        harness.dispatchPointer('pointerup', { pointerType: 'mouse', button: 0, clientX: 180, clientY: 400 });
        expect(centerSpy).toHaveBeenCalledTimes(1);
    });
});
