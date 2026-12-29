import type { TapAction, TapConfig } from './types';
import { Bridge } from './bridge';
import {
    readerStore,
    getMetadata,
    getChapterTurnMode,
    getPageTurnAnimation,
    isPaged,
    isRtlProgression,
    isVerticalWriting,
    usesNativePageTurnAnimation
} from './store';
import {
    getViewportWidth,
    getViewportHeight,
    scheduleFrame,
    cancelFrame,
    scrollByInstant,
    type FrameHandle
} from './utils';
import { stageManager } from './stage';
import { isSelectionActive, clearSelection } from './selection';
import {
    DEFAULT_FOOTNOTE_SNAP_RADIUS_PX,
    findNearestFootnoteTriggerAtPoint,
    isFootnoteIconElement,
    isFootnoteTriggerElement,
    resolveFootnoteHit,
    setActiveFootnoteTrigger
} from './footnote';

declare global {
    interface Window {
        __MR_DRAG_SLOP_CSS_PX__?: number;
    }
}

export const DEFAULT_DRAG_SLOP_CSS_PX = 10;
const MIN_DRAG_SLOP_CSS_PX = 8;
const BOUNDARY_SCROLL_TOLERANCE_PX = 8;
const TOUCH_TAP_MAX_DURATION_MS = 350;
const MOUSE_CLICK_MAX_DURATION_MS = 500;
export const MOUSE_WHEEL_TURN_COOLDOWN_MS = 160;
const MOUSE_WHEEL_DELTA_THRESHOLD_PX = 20;
const WHEEL_LINE_HEIGHT_PX = 40;

export function getDragSlopCssPx(): number {
    if (typeof window !== 'undefined') {
        const raw = window.__MR_DRAG_SLOP_CSS_PX__;
        if (typeof raw === 'number' && Number.isFinite(raw) && raw > 0) {
            return Math.max(MIN_DRAG_SLOP_CSS_PX, raw);
        }
    }
    return DEFAULT_DRAG_SLOP_CSS_PX;
}

function isInteractiveElement(target: EventTarget | null): boolean {
    if (!target || !(target instanceof Element)) return false;
    return Boolean(
        target.closest('a, button, [role="button"], input, select, textarea') ||
        isFootnoteTriggerElement(target)
    );
}

export interface ImageTargetInfo {
    url: string;
    alt?: string;
    width?: number;
    height?: number;
    rect?: {
        left: number;
        top: number;
        right: number;
        bottom: number;
    };
}

function toNormalizedViewportRect(rect: DOMRect): ImageTargetInfo['rect'] {
    const vw = getViewportWidth();
    const vh = getViewportHeight();
    if (vw <= 1 || vh <= 1 || rect.width <= 0 || rect.height <= 0) return undefined;
    return {
        left: rect.left / vw,
        top: rect.top / vh,
        right: rect.right / vw,
        bottom: rect.bottom / vh,
    };
}

export function findImageTargetAtPoint(clientX: number, clientY: number): ImageTargetInfo | null {
    if (typeof document === 'undefined' || typeof document.elementFromPoint !== 'function') return null;
    const el = document.elementFromPoint(clientX, clientY);
    if (!el || !(el instanceof Element)) return null;

    const imgEl = el.closest('img');
    if (imgEl instanceof HTMLImageElement) {
        if (isFootnoteIconElement(imgEl)) return null;
        const src = imgEl.currentSrc || imgEl.src;
        if (!src) return null;
        const rect = imgEl.getBoundingClientRect();
        const displayW = rect.width;
        const displayH = rect.height;
        const naturalW = imgEl.naturalWidth || displayW;
        const naturalH = imgEl.naturalHeight || displayH;
        if (
            displayW < 16 || displayH < 16 ||
            (displayW < 48 && displayH < 48) ||
            (naturalW > 0 && naturalH > 0 && naturalW < 48 && naturalH < 48)
        ) {
            return null;
        }
        return {
            url: src,
            alt: imgEl.alt || undefined,
            width: naturalW || displayW,
            height: naturalH || displayH,
            rect: toNormalizedViewportRect(rect),
        };
    }

    const svgImg = el.closest('image');
    if (svgImg instanceof SVGImageElement) {
        const rawHref = svgImg.getAttribute('href') || svgImg.getAttribute('xlink:href');
        if (!rawHref) return null;
        const rect = svgImg.getBoundingClientRect();
        if (rect.width < 16 || rect.height < 16 || (rect.width < 48 && rect.height < 48)) {
            return null;
        }
        let resolvedUrl = rawHref;
        try {
            resolvedUrl = new URL(rawHref, document.baseURI).href;
        } catch {
            resolvedUrl = rawHref;
        }
        return {
            url: resolvedUrl,
            width: rect.width,
            height: rect.height,
            rect: toNormalizedViewportRect(rect),
        };
    }

    return null;
}

export function resolveTapAction(
    fractionX: number,
    fractionY: number,
    config: TapConfig,
    isRtl: boolean = false
): TapAction {
    if (!config.tapSidesToTurn) return 'toggle';

    const fx = Math.max(0, Math.min(1, fractionX));
    const fy = Math.max(0, Math.min(1, fractionY));
    const leftAction: TapAction = isRtl ? 'next' : 'prev';
    const rightAction: TapAction = isRtl ? 'prev' : 'next';

    let baseAction: TapAction = 'toggle';
    switch (config.tapZoneLayout) {
        case 'left_right':
            baseAction = fx < 0.30 ? leftAction : (fx > 0.70 ? rightAction : 'toggle');
            break;
        case 'up_down':
            baseAction = fy < 0.30 ? 'prev' : (fy > 0.70 ? 'next' : 'toggle');
            break;
        case 'edge_only':
            baseAction = fx < 0.15 ? leftAction : (fx > 0.85 ? rightAction : 'toggle');
            break;
        case 'right_handed_l':
            baseAction = (fx >= 2 / 3 || fy >= 2 / 3) ? 'next' : ((fx >= 1 / 3 && fy >= 1 / 3) ? 'toggle' : 'prev');
            break;
        case 'left_handed_l':
            baseAction = (fx < 1 / 3 || fy >= 2 / 3) ? 'next' : ((fx < 2 / 3 && fy >= 1 / 3) ? 'toggle' : 'prev');
            break;
        case 'custom': {
            const col = fx < (config.customTapGridX1 ?? 0.33) ? 0 : (fx < (config.customTapGridX2 ?? 0.67) ? 1 : 2);
            const row = fy < (config.customTapGridY1 ?? 0.33) ? 0 : (fy < (config.customTapGridY2 ?? 0.67) ? 1 : 2);
            baseAction = config.customTapGridActions?.[row * 3 + col] ?? 'toggle';
            break;
        }
        default:
            baseAction = 'toggle';
    }

    if (baseAction !== 'prev' && baseAction !== 'next') return baseAction;
    if (config.oneHandedMode) return 'next';
    if (config.swapTapZones) return baseAction === 'prev' ? 'next' : 'prev';
    return baseAction;
}

function dispatchDirectionalTurn(forward: boolean, fractionX: number, fractionY: number, instant: boolean): void {
    const routeToNative = !instant && (
        usesNativePageTurnAnimation() ||
        (isPaged() && getPageTurnAnimation() === 'slide' && stageManager.isAtPagedBoundary(forward))
    );
    if (routeToNative) {
        Bridge.onPageTurnRequest(forward, fractionX, fractionY);
        return;
    }
    if (forward) {
        stageManager.turnNextPage(0, 0, instant);
    } else {
        stageManager.turnPrevPage(0, 0, instant);
    }
}

function handleTap(fractionX: number, fractionY: number): void {
    const gestures = readerStore.getState().gestures;
    const action = resolveTapAction(fractionX, fractionY, gestures, isRtlProgression());
    if (action === 'none') return;
    if (action === 'toggle') {
        Bridge.onTapCenter();
        return;
    }
    const instant = Boolean(gestures.tapInstantTurn);
    if (action === 'prev' || action === 'next') {
        dispatchDirectionalTurn(action === 'next', fractionX, fractionY, instant);
    } else {
        Bridge.onTapAction(action);
    }
}

export type GestureMode = 'undecided' | 'drag';

export interface TouchState {
    identifier: number;
    startX: number;
    startY: number;
    startTime: number;
    startScrollX: number;
    gestureMode: GestureMode;
    consumed: boolean;
}

function createTouchState(touch: Touch): TouchState {
    return {
        identifier: touch.identifier,
        startX: touch.clientX,
        startY: touch.clientY,
        startTime: performance.now(),
        startScrollX: isPaged() ? stageManager.pagedLayout.getCurrentOffsetX() : 0,
        gestureMode: 'undecided',
        consumed: false,
    };
}

function findTouchById(list: TouchList, id: number): Touch | null {
    for (let i = 0; i < list.length; i++) {
        if (list[i].identifier === id) return list[i];
    }
    return null;
}

function isNativeOwnedBoundaryPull(state: TouchState, dx: number): boolean {
    if (dx === 0 || getChapterTurnMode() !== 'damped_pull') return false;
    const maxScroll = stageManager.pagedLayout.getMetrics().maxScroll;
    const currentChapterIdx = stageManager.getCurrentChapterIndex();
    const { totalChapters } = getMetadata();
    const isAtFirstPage = state.startScrollX <= BOUNDARY_SCROLL_TOLERANCE_PX;
    const isAtLastPage = state.startScrollX >= maxScroll - BOUNDARY_SCROLL_TOLERANCE_PX;
    const hasPrev = currentChapterIdx > 0;
    const hasNext = totalChapters === 0 || currentChapterIdx < totalChapters - 1;
    const pullingNext = isRtlProgression() ? dx > 0 : dx < 0;
    return pullingNext ? (isAtLastPage && hasNext) : (isAtFirstPage && hasPrev);
}

function handlePagedMove(state: TouchState, dx: number, absDx: number, absDy: number): void {
    if (isSelectionActive()) return;

    const dragSlop = getDragSlopCssPx();
    if (state.gestureMode === 'undecided') {
        if (absDx < dragSlop || absDx <= absDy) return;
        if (isNativeOwnedBoundaryPull(state, dx)) return;
        state.gestureMode = 'drag';
    } else if (isNativeOwnedBoundaryPull(state, dx)) {
        stageManager.cancelDrag();
        state.gestureMode = 'undecided';
        return;
    }

    stageManager.dragFollow(dx);
}

export const DOUBLE_TAP_TIMEOUT_MS = 280;
export const DOUBLE_TAP_DISTANCE_THRESHOLD_PX = 36;

let singleTapTimer: ReturnType<typeof setTimeout> | null = null;
let lastTapTimestamp = 0;
let lastTapX = 0;
let lastTapY = 0;
let lastFootnoteTapTimestamp = 0;
const FOOTNOTE_TAP_DEDUP_MS = 320;

function dispatchResolvedFootnote(target: EventTarget | null): boolean {
    const hit = resolveFootnoteHit(target, stageManager.getActiveSection());
    if (!hit) return false;
    lastFootnoteTapTimestamp = performance.now();
    resetDoubleTapState();
    setActiveFootnoteTrigger(hit.trigger);
    Bridge.onHaptic('turn');
    Bridge.onFootnoteTap(
        hit.payload.text,
        hit.payload.label,
        hit.payload.anchorId,
        hit.payload.rect,
        {
            footnoteKey: hit.payload.footnoteKey,
            userFootnoteUuid: hit.payload.userFootnoteUuid,
            isNative: hit.payload.isNative,
            isOverridden: hit.payload.isOverridden,
            quote: hit.payload.quote,
        }
    );
    return true;
}

export function clearPendingSingleTap(): void {
    if (singleTapTimer !== null) {
        clearTimeout(singleTapTimer);
        singleTapTimer = null;
    }
}

export function resetDoubleTapState(): void {
    clearPendingSingleTap();
    lastTapTimestamp = 0;
    lastTapX = 0;
    lastTapY = 0;
}

function hasNonCollapsedDomSelection(): boolean {
    if (typeof window === 'undefined' || typeof window.getSelection !== 'function') return false;
    const sel = window.getSelection();
    return Boolean(sel && !sel.isCollapsed && sel.toString().trim().length > 0);
}

function normalizeWheelDeltaPx(delta: number, deltaMode: number, pageExtentPx: number): number {
    if (!Number.isFinite(delta) || delta === 0) return 0;
    if (deltaMode === 1) return delta * WHEEL_LINE_HEIGHT_PX;
    if (deltaMode === 2) return delta * Math.max(1, pageExtentPx);
    return delta;
}

function tryDispatchTap(
    clientX: number,
    clientY: number,
    dx: number,
    dy: number,
    duration: number,
    maxDurationMs: number = TOUCH_TAP_MAX_DURATION_MS,
    eventTarget: EventTarget | null = null
): boolean {
    const tapSlop = Math.max(15, getDragSlopCssPx());
    if (duration >= maxDurationMs || Math.abs(dx) >= tapSlop || Math.abs(dy) >= tapSlop) {
        return false;
    }

    if (isSelectionActive()) {
        clearSelection();
        resetDoubleTapState();
        return true;
    }

    const hitTarget = document.elementFromPoint(clientX, clientY) ?? eventTarget;
    if (isInteractiveElement(hitTarget)) {
        resetDoubleTapState();
        return true;
    }

    const snappedFootnote = findNearestFootnoteTriggerAtPoint(
        clientX,
        clientY,
        stageManager.getActiveSection(),
        DEFAULT_FOOTNOTE_SNAP_RADIUS_PX
    );
    if (snappedFootnote && dispatchResolvedFootnote(snappedFootnote)) {
        return true;
    }

    const vw = getViewportWidth();
    const vh = getViewportHeight();
    const fractionX = vw > 0 ? clientX / vw : 0.5;
    const fractionY = vh > 0 ? clientY / vh : 0.5;

    const doubleTapAction = readerStore.getState().gestures.doubleTapAction;
    if (!doubleTapAction || doubleTapAction === 'none') {
        resetDoubleTapState();
        handleTap(fractionX, fractionY);
        return true;
    }

    const now = performance.now();
    if (
        now - lastTapTimestamp < DOUBLE_TAP_TIMEOUT_MS &&
        Math.hypot(clientX - lastTapX, clientY - lastTapY) < DOUBLE_TAP_DISTANCE_THRESHOLD_PX &&
        singleTapTimer !== null
    ) {
        resetDoubleTapState();
        clearSelection();
        Bridge.onDoubleTap();
        return true;
    }

    clearPendingSingleTap();
    lastTapTimestamp = now;
    lastTapX = clientX;
    lastTapY = clientY;
    singleTapTimer = setTimeout(() => {
        singleTapTimer = null;
        lastTapTimestamp = 0;
        handleTap(fractionX, fractionY);
    }, DOUBLE_TAP_TIMEOUT_MS);
    return true;
}

function handlePagedEnd(state: TouchState, clientX: number, clientY: number, dx: number, dy: number, duration: number): void {
    if (state.consumed) {
        if (state.gestureMode === 'drag') {
            stageManager.cancelDrag();
            state.gestureMode = 'undecided';
        }
        return;
    }
    if (state.gestureMode === 'drag') {
        stageManager.handleDragEnd(dx, duration);
        return;
    }
    tryDispatchTap(clientX, clientY, dx, dy, duration);
}

let activeGestureCleanup: (() => void) | null = null;

export function destroyGestures(): void {
    if (activeGestureCleanup) {
        const cleanup = activeGestureCleanup;
        activeGestureCleanup = null;
        cleanup();
    }
}

export function isGesturesMounted(): boolean {
    return activeGestureCleanup !== null;
}

export function initGestures(): () => void {
    destroyGestures();
    if (typeof document === 'undefined') return () => {};

    let touchState: TouchState | null = null;
    let mouseState: {
        pointerId: number;
        startX: number;
        startY: number;
        startTime: number;
        hadSelectionOnDown: boolean;
    } | null = null;
    let lastMousePointerUpTime = 0;
    let lastWheelTurnTime = 0;
    let lastWheelDirection: -1 | 0 | 1 = 0;
    let accumulatedWheelDelta = 0;
    let holdTimer: ReturnType<typeof setTimeout> | null = null;
    let imageLongPressTimer: ReturnType<typeof setTimeout> | null = null;
    let touchEndRafHandle: FrameHandle | null = null;
    let didHoldBrake = false;
    let isMultiTouchLocked = false;

    const clearTouchTimers = () => {
        if (holdTimer !== null) {
            clearTimeout(holdTimer);
            holdTimer = null;
        }
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
    };

    const resetMultiTouchDefense = () => {
        resetDoubleTapState();
        clearTouchTimers();
        cancelFrame(touchEndRafHandle);
        touchEndRafHandle = null;
        mouseState = null;
        lastMousePointerUpTime = 0;
        lastWheelTurnTime = 0;
        lastWheelDirection = 0;
        accumulatedWheelDelta = 0;
        if (touchState) {
            if (touchState.gestureMode === 'drag') {
                stageManager.cancelDrag();
            }
            touchState = null;
        }
    };

    const onContextMenu = (e: Event) => {
        e.preventDefault();
    };

    const onTouchStart = (e: TouchEvent) => {
        if (mouseState !== null) return;
        if (lastMousePointerUpTime > 0 && performance.now() - lastMousePointerUpTime < 50) return;
        didHoldBrake = false;
        clearTouchTimers();
        cancelFrame(touchEndRafHandle);
        touchEndRafHandle = null;

        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }
        if (isMultiTouchLocked) return;

        if (touchState === null && e.touches.length === 1) {
            const touch = e.touches[0];
            touchState = createTouchState(touch);
            const clientX = touch.clientX;
            const clientY = touch.clientY;

            if (!isPaged()) {
                holdTimer = setTimeout(() => {
                    didHoldBrake = true;
                    stageManager.stopScroll();
                }, 180);
            }

            imageLongPressTimer = setTimeout(() => {
                imageLongPressTimer = null;
                if (!touchState || touchState.consumed) return;
                const imgTarget = findImageTargetAtPoint(clientX, clientY);
                if (imgTarget) {
                    resetDoubleTapState();
                    touchState.consumed = true;
                    if (touchState.gestureMode === 'drag') {
                        stageManager.cancelDrag();
                        touchState.gestureMode = 'undecided';
                    }
                    Bridge.onHaptic('boundary');
                    Bridge.onImageLongPress(imgTarget.url, imgTarget.alt, imgTarget.width, imgTarget.height, imgTarget.rect);
                }
            }, 500);
        }
    };

    const handleMovedPastSlop = (absDx: number, absDy: number, paged: boolean) => {
        const slop = getDragSlopCssPx();
        if (absDx <= slop && absDy <= slop) return;
        resetDoubleTapState();
        if (imageLongPressTimer !== null) {
            clearTimeout(imageLongPressTimer);
            imageLongPressTimer = null;
        }
        if (!paged) {
            if (holdTimer !== null) {
                clearTimeout(holdTimer);
                holdTimer = null;
            }
            stageManager.stopScroll();
        }
    };

    // 滚动模式专用被动 touchmove：分页模式下直接跳过，避免与 onPagedTouchMove 同帧双触发
    const onTouchMovePassive = (e: TouchEvent) => {
        if (isPaged()) return;
        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }
        if (isMultiTouchLocked || !touchState || touchState.consumed) return;

        const targetTouch = findTouchById(e.touches, touchState.identifier);
        if (!targetTouch) return;

        const absDx = Math.abs(targetTouch.clientX - touchState.startX);
        const absDy = Math.abs(targetTouch.clientY - touchState.startY);
        handleMovedPastSlop(absDx, absDy, false);
    };

    // 分页模式专用非被动 touchmove：滚动模式下完全卸载，释放硬件滚动合成器
    const onPagedTouchMove = (e: TouchEvent) => {
        if (!isPaged()) return;
        if (e.touches.length > 1) {
            isMultiTouchLocked = true;
            resetMultiTouchDefense();
            return;
        }
        if (isMultiTouchLocked || !touchState || touchState.consumed) return;

        const targetTouch = findTouchById(e.touches, touchState.identifier);
        if (!targetTouch) return;

        const dx = targetTouch.clientX - touchState.startX;
        const absDx = Math.abs(dx);
        const absDy = Math.abs(targetTouch.clientY - touchState.startY);
        handleMovedPastSlop(absDx, absDy, true);

        handlePagedMove(touchState, dx, absDx, absDy);
        if (touchState.gestureMode === 'drag' && e.cancelable) {
            e.preventDefault();
        }
    };

    // 滚动/分页互斥挂载 touchmove：分页仅挂 non-passive，滚动仅挂 passive，避免双监听器调度
    let activeMoveMode: 'paged' | 'scroll' | null = null;
    const syncTouchMoveListener = (mode: 'paged' | 'scroll' | null) => {
        if (typeof document === 'undefined' || activeMoveMode === mode) return;
        if (activeMoveMode === 'paged') {
            document.removeEventListener?.('touchmove', onPagedTouchMove);
        } else if (activeMoveMode === 'scroll') {
            document.removeEventListener?.('touchmove', onTouchMovePassive);
        }
        if (mode === 'paged') {
            document.addEventListener?.('touchmove', onPagedTouchMove, { passive: false });
        } else if (mode === 'scroll') {
            document.addEventListener?.('touchmove', onTouchMovePassive, { passive: true });
        }
        activeMoveMode = mode;
    };

    const onTouchCancel = (e: TouchEvent) => {
        resetDoubleTapState();
        clearTouchTimers();
        didHoldBrake = false;
        if (e.touches.length === 0) isMultiTouchLocked = false;
        if (!touchState) return;
        try {
            if (touchState.gestureMode === 'drag') stageManager.cancelDrag();
        } finally {
            touchState = null;
        }
    };

    const onTouchEnd = (e: TouchEvent) => {
        clearTouchTimers();
        if (e.touches.length === 0) isMultiTouchLocked = false;
        if (!touchState) return;

        const paged = isPaged();
        try {
            const targetTouch = findTouchById(e.changedTouches, touchState.identifier);
            if (targetTouch) {
                const clientX = targetTouch.clientX;
                const clientY = targetTouch.clientY;
                const dx = clientX - touchState.startX;
                const dy = clientY - touchState.startY;
                const duration = Math.max(1, performance.now() - touchState.startTime);

                if (paged) {
                    handlePagedEnd(touchState, clientX, clientY, dx, dy, duration);
                } else if (didHoldBrake) {
                    didHoldBrake = false;
                } else if (!touchState.consumed) {
                    tryDispatchTap(clientX, clientY, dx, dy, duration);
                }
            } else if (e.touches.length === 0 && touchState.gestureMode === 'drag') {
                stageManager.cancelDrag();
            }
        } finally {
            touchState = null;
            didHoldBrake = false;
            if (!paged) {
                const epoch = stageManager.getStageEpoch();
                cancelFrame(touchEndRafHandle);
                touchEndRafHandle = scheduleFrame(() => {
                    touchEndRafHandle = null;
                    if (stageManager.getStageEpoch() === epoch && stageManager.isStageSettled()) {
                        stageManager.getVisibleBlockIndex();
                    }
                });
            }
        }
    };

    const onPointerDown = (e: PointerEvent) => {
        if (e.pointerType !== 'mouse' || e.button !== 0) return;
        if (e.ctrlKey || e.metaKey || e.altKey) return;
        const now = performance.now();
        if (touchState !== null && now - touchState.startTime < 50) {
            clearTouchTimers();
            touchState = null;
        }
        mouseState = {
            pointerId: e.pointerId,
            startX: e.clientX,
            startY: e.clientY,
            startTime: now,
            hadSelectionOnDown: isSelectionActive() || hasNonCollapsedDomSelection(),
        };
    };

    const onPointerUp = (e: PointerEvent) => {
        if (e.pointerType !== 'mouse' || !mouseState || e.pointerId !== mouseState.pointerId) return;
        const state = mouseState;
        mouseState = null;
        lastMousePointerUpTime = performance.now();
        if (e.button !== 0 || e.ctrlKey || e.metaKey || e.altKey) return;

        const dx = e.clientX - state.startX;
        const dy = e.clientY - state.startY;
        const duration = Math.max(1, performance.now() - state.startTime);
        const tapSlop = Math.max(15, getDragSlopCssPx());

        if (state.hadSelectionOnDown) {
            if (Math.abs(dx) < tapSlop && Math.abs(dy) < tapSlop) {
                clearSelection();
                resetDoubleTapState();
            }
            return;
        }

        if (isSelectionActive() || hasNonCollapsedDomSelection()) {
            return;
        }

        tryDispatchTap(
            e.clientX,
            e.clientY,
            dx,
            dy,
            duration,
            MOUSE_CLICK_MAX_DURATION_MS,
            e.target
        );
    };

    const onPointerCancel = (e: PointerEvent) => {
        if (e.pointerType === 'mouse' && mouseState?.pointerId === e.pointerId) {
            mouseState = null;
        }
    };

    const onWheel = (e: WheelEvent) => {
        if (e.ctrlKey || e.metaKey || isSelectionActive()) return;

        const deltaX = normalizeWheelDeltaPx(e.deltaX, e.deltaMode, getViewportWidth());
        const deltaY = normalizeWheelDeltaPx(e.deltaY, e.deltaMode, getViewportHeight());
        if (deltaX === 0 && deltaY === 0) return;

        const gestures = readerStore.getState().gestures;
        const reverseWheel = Boolean(gestures.reverseMouseWheel);

        if (isPaged()) {
            if (gestures.mouseWheelTurn === false) return;
            const useVertical = Math.abs(deltaY) >= Math.abs(deltaX);
            const rawPrimary = useVertical ? deltaY : deltaX;
            const baseForward = useVertical
                ? rawPrimary > 0
                : (isRtlProgression() ? rawPrimary < 0 : rawPrimary > 0);
            const forward = reverseWheel ? !baseForward : baseForward;
            const dirSign: -1 | 1 = forward ? 1 : -1;

            if (e.cancelable) e.preventDefault();

            const now = performance.now();
            if (lastWheelDirection !== 0 && lastWheelDirection !== dirSign) {
                accumulatedWheelDelta = 0;
                lastWheelTurnTime = 0;
            }
            if (lastWheelTurnTime > 0 && now - lastWheelTurnTime < MOUSE_WHEEL_TURN_COOLDOWN_MS) {
                return;
            }
            accumulatedWheelDelta += Math.abs(rawPrimary);
            if (accumulatedWheelDelta < MOUSE_WHEEL_DELTA_THRESHOLD_PX) {
                lastWheelDirection = dirSign;
                return;
            }
            accumulatedWheelDelta = 0;
            lastWheelDirection = dirSign;
            lastWheelTurnTime = now;
            resetDoubleTapState();
            dispatchDirectionalTurn(forward, 0.5, 0.5, Boolean(gestures.tapInstantTurn));
            return;
        }

        stageManager.stopScroll();

        if (isVerticalWriting() && Math.abs(deltaY) >= Math.abs(deltaX) && deltaY !== 0) {
            if (e.cancelable) e.preventDefault();
            const scrollLeftDelta = reverseWheel ? deltaY : -deltaY;
            scrollByInstant(scrollLeftDelta, 0);
        }
    };

    const onDocumentClick = (e: MouseEvent) => {
        const target = e.target;
        if (!target || !(target instanceof Element)) return;

        if (performance.now() - lastFootnoteTapTimestamp < FOOTNOTE_TAP_DEDUP_MS) {
            if (isFootnoteTriggerElement(target) || target.closest('a[href^="#"]')) {
                e.preventDefault();
                e.stopPropagation();
                return;
            }
        }

        if (dispatchResolvedFootnote(target)) {
            e.preventDefault();
            e.stopPropagation();
            return;
        }

        const anchorEl = target.closest('a[href]');
        if (!anchorEl) return;
        const rawHref = anchorEl.getAttribute('href')?.trim() || '';
        if (!rawHref.startsWith('#') || rawHref.length <= 1) return;
        const targetId = rawHref.slice(1);
        if (stageManager.scrollToAnchor(targetId)) {
            e.preventDefault();
            e.stopPropagation();
        }
    };

    if (typeof document.addEventListener === 'function') {
        document.addEventListener('click', onDocumentClick);
        document.addEventListener('contextmenu', onContextMenu);
        document.addEventListener('touchstart', onTouchStart, { passive: true });
        document.addEventListener('touchcancel', onTouchCancel, { passive: true });
        document.addEventListener('touchend', onTouchEnd, { passive: true });
        document.addEventListener('pointerdown', onPointerDown, { passive: true });
        document.addEventListener('pointerup', onPointerUp, { passive: true });
        document.addEventListener('pointercancel', onPointerCancel, { passive: true });
        document.addEventListener('wheel', onWheel, { passive: false });
    }

    syncTouchMoveListener(isPaged() ? 'paged' : 'scroll');
    const unsubscribeLayout = readerStore.subscribeKey('layout', (curr) => {
        syncTouchMoveListener(curr.mode === 'paged' ? 'paged' : 'scroll');
    });

    let isDisposed = false;
    const cleanup = () => {
        if (isDisposed) return;
        isDisposed = true;
        if (activeGestureCleanup === cleanup) activeGestureCleanup = null;
        unsubscribeLayout();
        if (typeof document !== 'undefined' && typeof document.removeEventListener === 'function') {
            document.removeEventListener('click', onDocumentClick);
            document.removeEventListener('contextmenu', onContextMenu);
            document.removeEventListener('touchstart', onTouchStart);
            syncTouchMoveListener(null);
            document.removeEventListener('touchcancel', onTouchCancel);
            document.removeEventListener('touchend', onTouchEnd);
            document.removeEventListener('pointerdown', onPointerDown);
            document.removeEventListener('pointerup', onPointerUp);
            document.removeEventListener('pointercancel', onPointerCancel);
            document.removeEventListener('wheel', onWheel);
        }
        resetMultiTouchDefense();
        didHoldBrake = false;
        isMultiTouchLocked = false;
    };

    activeGestureCleanup = cleanup;
    return cleanup;
}
