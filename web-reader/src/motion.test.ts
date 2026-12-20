import { describe, it, expect, beforeEach, afterEach } from 'bun:test';
import {
    animateChapterTransition,
    applyDragFollow,
    executePageTurnTransition,
    executeSpringBackTransition,
    resetAnimationLayers,
} from './motion';

interface MockWaapiHandle {
    animation: Animation;
    resolve: () => void;
    reject: (reason?: unknown) => void;
    cancelled: boolean;
}

interface MockElementWithWaapi {
    el: HTMLElement;
    animations: MockWaapiHandle[];
    animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }>;
    resolveAll: () => void;
}

function createMockElement(id = ''): MockElementWithWaapi {
    const active: MockWaapiHandle[] = [];
    const allHandles: MockWaapiHandle[] = [];
    const animateCalls: Array<{ keyframes: Keyframe[]; options: KeyframeAnimationOptions }> = [];

    const el = {
        id,
        style: { transform: '', opacity: '1', willChange: '' },
        getAnimations: () => active.map((h) => h.animation),
        animate: (keyframes: Keyframe[], options: KeyframeAnimationOptions) => {
            animateCalls.push({ keyframes, options });
            let resolveFn!: () => void;
            let rejectFn!: (reason?: unknown) => void;
            const finished = new Promise<void>((res, rej) => {
                resolveFn = res;
                rejectFn = rej;
            });

            const removeFromActive = () => {
                const idx = active.indexOf(handle);
                if (idx >= 0) {
                    active.splice(idx, 1);
                }
            };

            const anim = {
                finished,
                cancel: () => {
                    if (handle.cancelled) return;
                    handle.cancelled = true;
                    removeFromActive();
                    rejectFn(new DOMException('Animation cancelled', 'AbortError'));
                },
            } as unknown as Animation;

            const handle: MockWaapiHandle = {
                animation: anim,
                resolve: () => {
                    removeFromActive();
                    resolveFn();
                },
                reject: (err?: unknown) => {
                    removeFromActive();
                    rejectFn(err);
                },
                cancelled: false,
            };

            active.push(handle);
            allHandles.push(handle);
            return anim;
        },
    } as unknown as HTMLElement;

    return {
        el,
        animations: allHandles,
        animateCalls,
        resolveAll: () => {
            for (const h of [...active]) {
                h.resolve();
            }
        },
    };
}

async function flushMicrotasks(turns = 12): Promise<void> {
    for (let i = 0; i < turns; i++) {
        await Promise.resolve();
    }
}

describe('motion.ts WAAPI Generation Guard & Cancellation Specifications', () => {
    let origWindow: any;

    beforeEach(() => {
        origWindow = (globalThis as any).window;
        (globalThis as any).window = {
            innerWidth: 400,
            innerHeight: 800,
        };
    });

    afterEach(() => {
        (globalThis as any).window = origWindow;
    });

    it('should make stale executePageTurnTransition finally a strict no-op when superseded', async () => {
        const stageMock = createMockElement('stage');
        let generation = 1;
        let endedA = false;
        let endedB = false;

        const promiseA = executePageTurnTransition({
            stage: stageMock.el,
            dragDx: 0,
            fromOffsetX: 0,
            toOffsetX: 416,
            direction: 'next',
            animType: 'slide',
            step: 416,
            isCurrentGeneration: () => generation === 1,
            onEndAnimation: () => { endedA = true; },
        });

        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(stageMock.animations.length).toBe(1);

        generation = 2;
        const promiseB = executePageTurnTransition({
            stage: stageMock.el,
            dragDx: 0,
            fromOffsetX: 416,
            toOffsetX: 832,
            direction: 'next',
            animType: 'slide',
            step: 416,
            isCurrentGeneration: () => generation === 2,
            onEndAnimation: () => { endedB = true; },
        });

        expect(stageMock.animations[0].cancelled).toBe(true);
        expect(stageMock.el.style.transform).toBe('translate3d(-832px, 0, 0)');

        await promiseA;
        await flushMicrotasks();

        expect(stageMock.el.style.transform).toBe('translate3d(-832px, 0, 0)');
        expect(stageMock.animations[1].cancelled).toBe(false);
        expect(endedA).toBe(false);
        expect(endedB).toBe(false);

        stageMock.resolveAll();
        await promiseB;
        expect(endedB).toBe(true);
    });

    it('should commit synchronously without WAAPI animation when animType is native-owned (cover/fade/curl) or none', async () => {
        for (const animType of ['none', 'cover', 'fade', 'curl'] as const) {
            const stageMock = createMockElement('stage');
            let committedOffset = -1;
            let started = false;

            await executePageTurnTransition({
                stage: stageMock.el,
                dragDx: 0,
                fromOffsetX: 0,
                toOffsetX: 416,
                direction: 'next',
                animType,
                step: 416,
                onCommitTarget: (offset) => { committedOffset = offset; },
                onStartAnimation: () => { started = true; },
            });

            expect(stageMock.animateCalls.length).toBe(0);
            expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
            expect(committedOffset).toBe(416);
            expect(started).toBe(false);
        }
    });

    it('should make stale executeSpringBackTransition finally a strict no-op when superseded', async () => {
        const stageMock = createMockElement('stage');
        let generation = 1;
        let endedSpringBack = false;

        const springPromise = executeSpringBackTransition({
            stage: stageMock.el,
            baseTranslateX: 0,
            dragDx: -80,
            animType: 'slide',
            isCurrentGeneration: () => generation === 1,
            onEndAnimation: () => { endedSpringBack = true; },
        });

        expect(stageMock.animations.length).toBe(1);

        generation = 2;
        resetAnimationLayers(stageMock.el, -416);

        await springPromise;
        await flushMicrotasks();

        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(endedSpringBack).toBe(false);
    });

    it('should reset layers synchronously without WAAPI animation when executeSpringBackTransition uses animType none or native-owned', async () => {
        for (const animType of ['none', 'cover', 'fade', 'curl'] as const) {
            const stageMock = createMockElement(`stage-sb-${animType}`);
            let started = false;
            let ended = false;

            await executeSpringBackTransition({
                stage: stageMock.el,
                baseTranslateX: -416,
                dragDx: -60,
                animType,
                onStartAnimation: () => { started = true; },
                onEndAnimation: () => { ended = true; },
            });

            expect(stageMock.animateCalls.length).toBe(0);
            expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
            expect(started).toBe(false);
            expect(ended).toBe(false);
        }
    });

    it('should ignore applyDragFollow for none and native-owned page turn animations', () => {
        for (const animType of ['none', 'cover', 'fade', 'curl'] as const) {
            const stageMock = createMockElement(`stage-drag-${animType}`);
            stageMock.el.style.transform = 'translate3d(-416px, 0, 0)';

            applyDragFollow(stageMock.el, -416, -80, animType);

            expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
            expect(stageMock.el.style.willChange).toBe('');
        }
    });

    it('should cancel running WAAPI animations on stage in resetAnimationLayers', async () => {
        const stageMock = createMockElement('stage');
        const stageAnim = stageMock.el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 100 });

        resetAnimationLayers(stageMock.el, -416);

        expect(stageMock.animations[0].cancelled).toBe(true);
        expect(stageMock.el.style.transform).toBe('translate3d(-416px, 0, 0)');
        expect(stageMock.el.style.opacity).toBe('1');
        expect(stageMock.el.style.willChange).toBe('');
        await expect(stageAnim.finished).rejects.toThrow('Animation cancelled');
    });

    it('should promote willChange during drag/slide animation and clear it when settled', async () => {
        const stageMock = createMockElement('stage');

        applyDragFollow(stageMock.el, 0, -40, 'slide');
        expect(stageMock.el.style.willChange).toBe('transform');

        const turnPromise = executePageTurnTransition({
            stage: stageMock.el,
            dragDx: -40,
            fromOffsetX: 0,
            toOffsetX: 416,
            direction: 'next',
            animType: 'slide',
            step: 416,
        });
        expect(stageMock.el.style.willChange).toBe('transform');

        stageMock.resolveAll();
        await turnPromise;
        expect(stageMock.el.style.willChange).toBe('');

        for (const animType of ['none', 'cover', 'fade', 'curl'] as const) {
            const nativeStage = createMockElement(`stage-${animType}`);
            await executePageTurnTransition({
                stage: nativeStage.el,
                dragDx: 0,
                fromOffsetX: 0,
                toOffsetX: 416,
                direction: 'next',
                animType,
                step: 416,
            });
            expect(nativeStage.el.style.willChange).toBe('');
        }
    });

    it('animateChapterTransition composes onto baseTranslateX/Y so paged prev-chapter landing never flashes page 1', async () => {
        const prevPaged = createMockElement('prev-paged');
        const p1 = animateChapterTransition(prevPaged.el, 'prev', {
            axis: 'x',
            isRtl: false,
            baseTranslateX: -1248,
            baseTranslateY: 0,
        });
        expect(prevPaged.animateCalls.length).toBe(1);
        expect(prevPaged.animateCalls[0].keyframes).toEqual([
            { transform: 'translate3d(-1276px, 0, 0)', opacity: 0.75 },
            { transform: 'translate3d(-1248px, 0, 0)', opacity: 1.0 },
        ]);
        prevPaged.resolveAll();
        await p1;

        const verticalPrevPaged = createMockElement('vertical-prev-paged');
        const p2 = animateChapterTransition(verticalPrevPaged.el, 'prev', {
            axis: 'x',
            isRtl: true,
            baseTranslateX: 0,
            baseTranslateY: -1600,
        });
        expect(verticalPrevPaged.animateCalls[0].keyframes).toEqual([
            { transform: 'translate3d(28px, -1600px, 0)', opacity: 0.75 },
            { transform: 'translate3d(0px, -1600px, 0)', opacity: 1.0 },
        ]);
        verticalPrevPaged.resolveAll();
        await p2;

        const scrollNext = createMockElement('scroll-next');
        const p3 = animateChapterTransition(scrollNext.el, 'next', {
            axis: 'y',
            baseTranslateX: 0,
            baseTranslateY: 0,
        });
        expect(scrollNext.animateCalls[0].keyframes).toEqual([
            { transform: 'translate3d(0px, 28px, 0)', opacity: 0.75 },
            { transform: 'translate3d(0px, 0, 0)', opacity: 1.0 },
        ]);
        scrollNext.resolveAll();
        await p3;
    });

    it('animateChapterTransition skips WAAPI transform promotion for tall vertical scroll sections', async () => {
        const tallScroll = createMockElement('tall-scroll');
        Object.defineProperty(tallScroll.el, 'offsetHeight', { value: 24000, configurable: true });

        await animateChapterTransition(tallScroll.el, 'next', {
            axis: 'y',
            baseTranslateX: 0,
            baseTranslateY: 0,
        });

        expect(tallScroll.animateCalls.length).toBe(0);
        expect(tallScroll.el.style.willChange).toBe('');
    });
});
