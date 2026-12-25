import { isNativePageTurnAnimation, type PageTurnAnimationType } from './types';
import { getViewportWidth } from './utils';

export interface TransitionOptions {
    duration?: number;
    easing?: string;
    mode?: 'subtle-slide' | 'fade' | 'none';
    axis?: 'x' | 'y';
    isRtl?: boolean;
    baseTranslateX?: number;
    baseTranslateY?: number;
}

export const MotionTokens = {
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    StandardDecelerate: 'cubic-bezier(0.0, 0.0, 0.2, 1.0)',
    DefaultDuration: 220,
};

export const PageMotionTokens = {
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    SpringBack: 'cubic-bezier(0.2, 0.8, 0.2, 1.0)',
    DefaultPageDuration: 200,
    MinDuration: 120,
    MaxDuration: 320,
};

/**
 * 垂直阅读模式 RAF 临界阻尼弹簧数值积分物理常数。
 * 对齐 Compose Spring.StiffnessMediumLow (k ≈ 180) 与 DampingRatioNoBouncy (ζ = 1.0, c = 2*sqrt(k) ≈ 26.83)。
 */
export const SpringPhysicsTokens = {
    Stiffness: 180,
    Damping: 26.83,
    MaxVelocity: 3600,
    RestVelocityThreshold: 25,
    RestDistanceThreshold: 1.0,
};

export function computeTransitionDuration(remainingPx: number, absVelocity: number): number {
    if (absVelocity < 0.05) return PageMotionTokens.DefaultPageDuration;
    return Math.round(
        Math.min(PageMotionTokens.MaxDuration, Math.max(PageMotionTokens.MinDuration, remainingPx / absVelocity))
    );
}

const stageMotionGenerations = new WeakMap<HTMLElement, number>();
const activeStageAnimations = new WeakMap<HTMLElement, Animation>();

function getStageGeneration(stage?: HTMLElement | null): number {
    return stage ? (stageMotionGenerations.get(stage) ?? 0) : 0;
}

function bumpStageGeneration(stage?: HTMLElement | null): number {
    if (!stage) return 0;
    const next = getStageGeneration(stage) + 1;
    stageMotionGenerations.set(stage, next);
    return next;
}

export function cancelActiveAnimations(el?: HTMLElement | null): void {
    if (!el) return;
    const tracked = activeStageAnimations.get(el);
    if (tracked) {
        activeStageAnimations.delete(el);
        tracked.cancel();
        return;
    }
    if (typeof el.getAnimations !== 'function') return;
    const anims = el.getAnimations();
    for (let i = 0; i < anims.length; i++) {
        anims[i].cancel();
    }
}

function formatTranslate3d(x: number, y: number = 0): string {
    return `translate3d(${x === 0 ? '0px' : `${x}px`}, ${y === 0 ? '0' : `${y}px`}, 0)`;
}

function setStageWillChange(stage: HTMLElement | null | undefined, value: string): void {
    if (stage?.style) {
        stage.style.willChange = value;
    }
}

function handleAnimationFinished(anim: Animation): Promise<boolean> {
    return anim.finished.then(() => true).catch((err: unknown) => {
        if ((err instanceof DOMException || err instanceof Error) && err.name === 'AbortError') {
            return false;
        }
        throw err;
    });
}

export function resetAnimationLayers(
    stage?: HTMLElement | null,
    baseTranslateX?: number,
    baseTranslateY: number = 0
): void {
    if (!stage) return;
    bumpStageGeneration(stage);
    cancelActiveAnimations(stage);
    if (stage.style) {
        if (typeof baseTranslateX === 'number') {
            stage.style.transform = formatTranslate3d(baseTranslateX, baseTranslateY);
        }
        stage.style.opacity = '1';
        stage.style.willChange = '';
    }
}

export function applyDragFollow(
    stage: HTMLElement,
    baseTranslateX: number,
    dx: number,
    animType: PageTurnAnimationType,
    baseTranslateY: number = 0
): void {
    if (animType === 'none' || isNativePageTurnAnimation(animType)) return;
    bumpStageGeneration(stage);
    cancelActiveAnimations(stage);
    setStageWillChange(stage, 'transform');
    stage.style.transform = formatTranslate3d(baseTranslateX + dx, baseTranslateY);
}

const DEFAULT_CHAPTER_TRANSITION: Readonly<Required<TransitionOptions>> = {
    duration: MotionTokens.DefaultDuration,
    easing: MotionTokens.EmphasizedDecelerate,
    mode: 'subtle-slide',
    axis: 'y',
    isRtl: false,
    baseTranslateX: 0,
    baseTranslateY: 0,
};

const MAX_VERTICAL_TRANSFORM_TRANSITION_HEIGHT_PX = 4096;
const MAX_HORIZONTAL_OPACITY_TRANSITION_WIDTH_PX = 8192;

export function animateChapterTransition(
    enteringSection: HTMLElement,
    direction: 'next' | 'prev' | 'jump',
    options?: TransitionOptions
): Promise<void> {
    const opts = { ...DEFAULT_CHAPTER_TRANSITION, ...options };
    if (
        opts.mode === 'none' ||
        !opts.duration ||
        opts.duration <= 0 ||
        direction === 'jump' ||
        typeof enteringSection.animate !== 'function' ||
        (opts.axis === 'y' && (enteringSection.offsetHeight || 0) > MAX_VERTICAL_TRANSFORM_TRANSITION_HEIGHT_PX)
    ) {
        return Promise.resolve();
    }

    const baseTx = opts.baseTranslateX;
    const baseTy = opts.baseTranslateY;
    const skipOpacityBlend = opts.axis === 'x' && (enteringSection.scrollWidth || 0) > MAX_HORIZONTAL_OPACITY_TRANSITION_WIDTH_PX;
    let keyframes: Keyframe[];
    if (opts.mode === 'fade') {
        if (skipOpacityBlend) return Promise.resolve();
        keyframes = [{ opacity: 0.6 }, { opacity: 1.0 }];
    } else if (opts.axis === 'x') {
        const sign = opts.isRtl ? -1 : 1;
        const deltaX = (direction === 'next' ? 28 : -28) * sign;
        keyframes = skipOpacityBlend
            ? [
                { transform: formatTranslate3d(baseTx + deltaX, baseTy) },
                { transform: formatTranslate3d(baseTx, baseTy) }
            ]
            : [
                { transform: formatTranslate3d(baseTx + deltaX, baseTy), opacity: 0.75 },
                { transform: formatTranslate3d(baseTx, baseTy), opacity: 1.0 }
            ];
    } else {
        const deltaY = direction === 'next' ? 28 : -28;
        keyframes = [
            { transform: formatTranslate3d(baseTx, baseTy + deltaY), opacity: 0.75 },
            { transform: formatTranslate3d(baseTx, baseTy), opacity: 1.0 }
        ];
    }

    setStageWillChange(enteringSection, opts.mode === 'fade' ? 'opacity' : (skipOpacityBlend ? 'transform' : 'transform, opacity'));
    const animation = enteringSection.animate(keyframes, {
        duration: opts.duration,
        easing: opts.easing ?? MotionTokens.EmphasizedDecelerate,
        fill: 'none',
    });
    activeStageAnimations.set(enteringSection, animation);
    return handleAnimationFinished(animation).finally(() => {
        if (activeStageAnimations.get(enteringSection) === animation) {
            activeStageAnimations.delete(enteringSection);
        }
        setStageWillChange(enteringSection, '');
    }).then(() => {});
}

function animateStageTranslate(
    stage: HTMLElement,
    fromTranslateX: number,
    toTranslateX: number,
    duration: number,
    easing: string,
    translateY: number = 0
): Promise<void> {
    stage.style.transform = formatTranslate3d(toTranslateX, translateY);
    if (typeof stage.animate !== 'function') return Promise.resolve();
    const anim = stage.animate(
        [
            { transform: formatTranslate3d(fromTranslateX, translateY) },
            { transform: formatTranslate3d(toTranslateX, translateY) }
        ],
        { duration, easing, fill: 'none' }
    );
    activeStageAnimations.set(stage, anim);
    return handleAnimationFinished(anim).finally(() => {
        if (activeStageAnimations.get(stage) === anim) {
            activeStageAnimations.delete(stage);
        }
    }).then(() => {});
}

export interface PageTurnOptions {
    stage: HTMLElement;
    dragDx: number;
    fromOffsetX: number;
    toOffsetX: number;
    direction: 'next' | 'prev';
    animType: PageTurnAnimationType;
    step: number;
    axis?: 'x' | 'y';
    isRtl?: boolean;
    duration?: number;
    onCommitTarget?: (targetOffsetX: number) => void;
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
    isCurrentGeneration?: () => boolean;
}

export function executePageTurnTransition(options: PageTurnOptions): Promise<void> {
    const {
        stage,
        dragDx,
        fromOffsetX,
        toOffsetX,
        direction,
        animType,
        axis = 'x',
        isRtl = false,
        duration = PageMotionTokens.DefaultPageDuration,
        onCommitTarget,
        onStartAnimation,
        onEndAnimation,
        isCurrentGeneration
    } = options;

    if (isCurrentGeneration && !isCurrentGeneration()) return Promise.resolve();

    const isVerticalAxis = axis === 'y';
    const xSign = isRtl ? 1 : -1;
    const toTranslateX = isVerticalAxis ? 0 : xSign * toOffsetX;
    const toTranslateY = isVerticalAxis ? -toOffsetX : 0;

    // cover/fade/curl 由 NativePageTurnController 负责，Web 侧回退时零延迟直达终态
    if (animType === 'none' || isNativePageTurnAnimation(animType)) {
        resetAnimationLayers(stage, toTranslateX, toTranslateY);
        onCommitTarget?.(toOffsetX);
        return Promise.resolve();
    }

    let fromTranslateX: number;
    if (isVerticalAxis) {
        const vw = getViewportWidth();
        const movingRightward = isRtl ? direction === 'next' : direction === 'prev';
        const remainingEnter = Math.max(0, vw - Math.min(vw, Math.abs(dragDx)));
        fromTranslateX = movingRightward ? -remainingEnter : remainingEnter;
    } else {
        fromTranslateX = xSign * fromOffsetX + dragDx;
    }

    const motionGen = bumpStageGeneration(stage);
    const isCurrent = () =>
        getStageGeneration(stage) === motionGen &&
        (isCurrentGeneration ? isCurrentGeneration() : true);

    cancelActiveAnimations(stage);
    onStartAnimation?.();
    if (!isCurrent()) return Promise.resolve();

    onCommitTarget?.(toOffsetX);
    if (!isCurrent()) return Promise.resolve();

    setStageWillChange(stage, 'transform');
    return animateStageTranslate(
        stage,
        fromTranslateX,
        toTranslateX,
        duration,
        PageMotionTokens.EmphasizedDecelerate,
        toTranslateY
    ).finally(() => {
        if (!isCurrent()) return;
        resetAnimationLayers(stage, toTranslateX, toTranslateY);
        onEndAnimation?.();
    });
}

export interface SpringBackOptions {
    stage: HTMLElement;
    baseTranslateX: number;
    baseTranslateY?: number;
    dragDx: number;
    animType: PageTurnAnimationType;
    onStartAnimation?: () => void;
    onEndAnimation?: () => void;
    isCurrentGeneration?: () => boolean;
}

export function executeSpringBackTransition(options: SpringBackOptions): Promise<void> {
    const {
        stage,
        baseTranslateX,
        baseTranslateY = 0,
        dragDx,
        animType,
        onStartAnimation,
        onEndAnimation,
        isCurrentGeneration
    } = options;

    if (isCurrentGeneration && !isCurrentGeneration()) return Promise.resolve();

    if (animType === 'none' || isNativePageTurnAnimation(animType)) {
        resetAnimationLayers(stage, baseTranslateX, baseTranslateY);
        return Promise.resolve();
    }

    const motionGen = bumpStageGeneration(stage);
    const isCurrent = () =>
        getStageGeneration(stage) === motionGen &&
        (isCurrentGeneration ? isCurrentGeneration() : true);

    cancelActiveAnimations(stage);
    onStartAnimation?.();
    if (!isCurrent()) return Promise.resolve();

    setStageWillChange(stage, 'transform');
    return animateStageTranslate(
        stage,
        baseTranslateX + dragDx,
        baseTranslateX,
        160,
        PageMotionTokens.SpringBack,
        baseTranslateY
    ).finally(() => {
        if (!isCurrent()) return;
        resetAnimationLayers(stage, baseTranslateX, baseTranslateY);
        onEndAnimation?.();
    });
}
