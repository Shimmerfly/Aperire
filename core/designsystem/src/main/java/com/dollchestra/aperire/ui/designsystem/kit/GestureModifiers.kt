package com.dollchestra.aperire.ui.designsystem.kit

import android.view.SoundEffectConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val SCROLL_GUARD_PREWARM_WINDOW_MS = 32L
private const val CARD_PRESS_GUARD_MS = 32L
private const val CARD_LONG_PRESS_HOLD_MS = 228L

// 下压蓄力曲线与 CARD_LONG_PRESS_HOLD_MS 严格等长，后段保持下沉速度直至触底瞬间触发选中并弹起。
private val CardLongPressHoldSpec = tween<Float>(
    durationMillis = CARD_LONG_PRESS_HOLD_MS.toInt(),
    easing = CubicBezierEasing(0.28f, 0f, 0.75f, 1f),
)
private val CardQuickPressInSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 900f,
)
private val CardPressReleaseSpec = spring<Float>(
    dampingRatio = 0.62f,
    stiffness = 950f,
)

private enum class ScrollGuardOutcome {
    Lifted,
    Scrolled,
}

private enum class CardGestureOutcome {
    Lifted,
    Cancelled,
}

/**
 * 书架等可滚动容器内卡片的统一单段按压 + 快响应长按手势：
 * - 32ms 滚动守卫过滤滑动，静止按下即刻进入按压态并驱动水波纹；
 * - 持续按住 [CARD_LONG_PRESS_HOLD_MS]（228ms，总计 260ms）触底瞬间释放按压弹起确认并触发 [onLongClick]，
 *   随后消费至抬手以防误触点击。
 */
fun Modifier.selectableCardGesture(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    pressedScale: Float = 1f,
    useLongPressCharge: Boolean = false,
): Modifier = this
    .semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(action = {
            onClick()
            true
        })
        if (onLongClick != null) {
            onLongClick(action = {
                onLongClick()
                true
            })
        }
    }
    .then(
        SelectableCardGestureElement(
            interactionSource = interactionSource,
            onClick = onClick,
            onLongClick = onLongClick,
            pressedScale = pressedScale,
            useLongPressCharge = useLongPressCharge,
        )
    )

private class SelectableCardGestureElement(
    private val interactionSource: MutableInteractionSource,
    private val onClick: () -> Unit,
    private val onLongClick: (() -> Unit)?,
    private val pressedScale: Float,
    private val useLongPressCharge: Boolean,
) : ModifierNodeElement<SelectableCardGestureNode>() {

    override fun create(): SelectableCardGestureNode = SelectableCardGestureNode(
        interactionSource = interactionSource,
        onClick = onClick,
        onLongClick = onLongClick,
        pressedScale = pressedScale,
        useLongPressCharge = useLongPressCharge,
    )

    override fun update(node: SelectableCardGestureNode) {
        node.updateState(
            interactionSource = interactionSource,
            onClick = onClick,
            onLongClick = onLongClick,
            pressedScale = pressedScale,
            useLongPressCharge = useLongPressCharge,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "selectableCardGesture"
        properties["hasLongClick"] = onLongClick != null
        properties["pressedScale"] = pressedScale
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SelectableCardGestureElement) return false
        return interactionSource === other.interactionSource &&
            onClick === other.onClick &&
            onLongClick === other.onLongClick &&
            pressedScale == other.pressedScale &&
            useLongPressCharge == other.useLongPressCharge
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(interactionSource)
        result = 31 * result + System.identityHashCode(onClick)
        result = 31 * result + System.identityHashCode(onLongClick)
        result = 31 * result + pressedScale.hashCode()
        result = 31 * result + useLongPressCharge.hashCode()
        return result
    }
}

private class SelectableCardGestureNode(
    private var interactionSource: MutableInteractionSource,
    private var onClick: () -> Unit,
    private var onLongClick: (() -> Unit)?,
    private var pressedScale: Float,
    private var useLongPressCharge: Boolean,
) : DelegatingNode(), CompositionLocalConsumerModifierNode, LayoutModifierNode {

    private var activePress: PressInteraction.Press? = null
    private var scaleAnimatable: Animatable<Float, AnimationVector1D>? = null
    private var isScaleLayerActive = false
    private var scaleJob: Job? = null

    fun updateState(
        interactionSource: MutableInteractionSource,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)?,
        pressedScale: Float,
        useLongPressCharge: Boolean,
    ) {
        if (this.interactionSource !== interactionSource) {
            releaseActivePress(cancelled = true)
        }
        this.interactionSource = interactionSource
        this.onClick = onClick
        this.onLongClick = onLongClick
        this.pressedScale = pressedScale
        this.useLongPressCharge = useLongPressCharge
    }

    override fun onDetach() {
        releaseActivePress(cancelled = true, animate = false)
        scaleJob?.cancel()
        scaleJob = null
        isScaleLayerActive = false
        super.onDetach()
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val anim = scaleAnimatable
            if (!isScaleLayerActive || anim == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val scale = anim.value
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }

    private fun animatePressScale(pressed: Boolean) {
        if (!isAttached) return
        if (pressed && pressedScale == 1f && !isScaleLayerActive) return
        if (!pressed && !isScaleLayerActive) return
        val anim = scaleAnimatable ?: Animatable(1f).also { scaleAnimatable = it }
        if (!isScaleLayerActive) {
            isScaleLayerActive = true
            invalidatePlacement()
        }
        val target = if (pressed) pressedScale else 1f
        val spec = when {
            !pressed -> CardPressReleaseSpec
            useLongPressCharge -> CardLongPressHoldSpec
            else -> CardQuickPressInSpec
        }
        scaleJob?.cancel()
        scaleJob = coroutineScope.launch {
            anim.animateTo(targetValue = target, animationSpec = spec)
            if (activePress == null && isScaleLayerActive) {
                isScaleLayerActive = false
                invalidatePlacement()
            }
        }
    }

    private fun startPress(down: PointerInputChange) {
        val press = PressInteraction.Press(down.position)
        activePress = press
        interactionSource.tryEmit(press)
        animatePressScale(pressed = true)
    }

    private fun releaseActivePress(cancelled: Boolean, animate: Boolean = true) {
        val press = activePress ?: return
        activePress = null
        interactionSource.tryEmit(
            if (cancelled) PressInteraction.Cancel(press) else PressInteraction.Release(press)
        )
        if (animate) {
            animatePressScale(pressed = false)
        }
    }

    private fun dispatchClick() {
        currentValueOf(LocalView).playSoundEffect(SoundEffectConstants.CLICK)
        onClick()
    }

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
                    val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                    // 消费初始按下隔离父子卡片（如分组卡与内嵌画廊封面）；滚动容器以 requireUnconsumed=false 仍可接管拖拽。
                    down.consume()
                    val downPos = down.position

                    try {
                        val guardOutcome = withTimeoutOrNull(CARD_PRESS_GUARD_MS) {
                            awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                        }
                        when (guardOutcome) {
                            CardGestureOutcome.Lifted -> {
                                val quickPress = PressInteraction.Press(downPos)
                                interactionSource.tryEmit(quickPress)
                                interactionSource.tryEmit(PressInteraction.Release(quickPress))
                                dispatchClick()
                                return@awaitEachGesture
                            }
                            CardGestureOutcome.Cancelled -> return@awaitEachGesture
                            null -> {
                                val stillPressed = currentEvent.changes.any { it.id == down.id && it.pressed }
                                if (!stillPressed) return@awaitEachGesture
                            }
                        }

                        startPress(down)

                        if (onLongClick == null) {
                            val outcome = awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                            releaseActivePress(cancelled = outcome != CardGestureOutcome.Lifted)
                            if (outcome == CardGestureOutcome.Lifted) {
                                dispatchClick()
                            }
                            return@awaitEachGesture
                        }

                        val holdOutcome = withTimeoutOrNull(CARD_LONG_PRESS_HOLD_MS) {
                            awaitCardPointerTermination(down.id, downPos, touchSlopSq, consumeUp = true)
                        }
                        when (holdOutcome) {
                            CardGestureOutcome.Lifted -> {
                                releaseActivePress(cancelled = false)
                                dispatchClick()
                            }
                            CardGestureOutcome.Cancelled -> {
                                releaseActivePress(cancelled = true)
                            }
                            null -> {
                                val stillActive = currentEvent.changes.any {
                                    it.id == down.id && it.pressed
                                }
                                val latestLongClick = onLongClick
                                if (stillActive && latestLongClick != null) {
                                    releaseActivePress(cancelled = false)
                                    latestLongClick()
                                    consumeUntilAllPointersUp()
                                } else {
                                    releaseActivePress(cancelled = true)
                                }
                            }
                        }
                    } finally {
                        releaseActivePress(cancelled = true)
                    }
                }
            }
        )
    }
}

private suspend fun AwaitPointerEventScope.awaitCardPointerTermination(
    pointerId: PointerId,
    downPos: Offset,
    touchSlopSq: Float,
    consumeUp: Boolean,
): CardGestureOutcome {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Main)
        val pointer = event.changes.firstOrNull { it.id == pointerId }
            ?: return CardGestureOutcome.Cancelled
        if (pointer.isConsumed) {
            return CardGestureOutcome.Cancelled
        }
        if (!pointer.pressed) {
            if (consumeUp) pointer.consume()
            return CardGestureOutcome.Lifted
        }
        if (event.changes.count { it.pressed } > 1) {
            return CardGestureOutcome.Cancelled
        }
        if ((pointer.position - downPos).getDistanceSquared() > touchSlopSq) {
            return CardGestureOutcome.Cancelled
        }
    }
}

private suspend fun AwaitPointerEventScope.consumeUntilAllPointersUp() {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Main)
        var anyPressed = false
        for (change in event.changes) {
            change.consume()
            if (change.pressed) anyPressed = true
        }
        if (!anyPressed) return
    }
}

/**
 * 监听非消费式的初始按下（ACTION_DOWN）事件，在手指抬起触发点击前执行投机预热，
 * 不消耗任何触摸事件，完全保留水波纹与列表滚动手势。
 * [guardScroll] 为 true 时适用于可滚动列表项：在窗口内若检测到手指移动超过系统 touchSlop 则判定为滑动并跳过预热，
 * 若提前抬手点击或静止超过窗口阈值则立即触发。
 */
fun Modifier.onPressDownPrewarm(
    onPressDown: (() -> Unit)?,
    guardScroll: Boolean = false,
): Modifier = if (onPressDown == null) {
    this
} else {
    this then PressDownPrewarmElement(
        onPressDown = onPressDown,
        guardScroll = guardScroll,
    )
}

private class PressDownPrewarmElement(
    private val onPressDown: () -> Unit,
    private val guardScroll: Boolean,
) : ModifierNodeElement<PressDownPrewarmNode>() {

    override fun create(): PressDownPrewarmNode = PressDownPrewarmNode(
        onPressDown = onPressDown,
        guardScroll = guardScroll,
    )

    override fun update(node: PressDownPrewarmNode) {
        node.onPressDown = onPressDown
        node.guardScroll = guardScroll
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "onPressDownPrewarm"
        properties["guardScroll"] = guardScroll
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PressDownPrewarmElement) return false
        return onPressDown === other.onPressDown && guardScroll == other.guardScroll
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(onPressDown)
        result = 31 * result + guardScroll.hashCode()
        return result
    }
}

private class PressDownPrewarmNode(
    var onPressDown: () -> Unit,
    var guardScroll: Boolean,
) : DelegatingNode() {

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.isConsumed) return@awaitEachGesture
                    if (!guardScroll) {
                        onPressDown()
                        return@awaitEachGesture
                    }

                    val outcome = withTimeoutOrNull(SCROLL_GUARD_PREWARM_WINDOW_MS) {
                        awaitScrollGuardOutcome(down, touchSlopSq)
                    }
                    val shouldTrigger = when (outcome) {
                        ScrollGuardOutcome.Lifted -> true
                        ScrollGuardOutcome.Scrolled -> false
                        null -> currentEvent.changes.any { it.id == down.id && it.pressed }
                    }
                    if (shouldTrigger) {
                        onPressDown()
                    }
                }
            }
        )
    }
}

private suspend fun AwaitPointerEventScope.awaitScrollGuardOutcome(
    down: PointerInputChange,
    touchSlopSq: Float,
): ScrollGuardOutcome {
    val downPos = down.position
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
        val pointer = event.changes.firstOrNull { it.id == down.id }
        if (pointer == null || !pointer.pressed) {
            return ScrollGuardOutcome.Lifted
        }
        val movedBeyondSlop = (pointer.position - downPos).getDistanceSquared() > touchSlopSq
        if (pointer.isConsumed || movedBeyondSlop || event.changes.count { it.pressed } > 1) {
            return ScrollGuardOutcome.Scrolled
        }
    }
}

/**
 * 抽屉内嵌列表的嵌套滚动隔离连接，防止内层滚动穿透触发外层 BottomSheet 折叠。
 */
@Composable
fun rememberIsolatedNestedScrollConnection(
    overscrollEffect: OverscrollEffect? = null,
    isolateNestedScroll: Boolean = true,
): NestedScrollConnection {
    val currentOverscrollEffect by rememberUpdatedState(overscrollEffect)
    val currentIsolateNestedScroll by rememberUpdatedState(isolateNestedScroll)

    return remember {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val effect = currentOverscrollEffect
                if (available.y != 0f && currentIsolateNestedScroll && effect?.isInProgress == true) {
                    val verticalAvailable = Offset(x = 0f, y = available.y)
                    return effect.applyToScroll(verticalAvailable, source) { Offset.Zero }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y != 0f && currentIsolateNestedScroll) {
                    val verticalAvailable = Offset(x = 0f, y = available.y)
                    currentOverscrollEffect?.applyToScroll(verticalAvailable, source) { Offset.Zero }
                    return verticalAvailable
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                val effect = currentOverscrollEffect
                if (currentIsolateNestedScroll && (available.y != 0f || effect?.isInProgress == true)) {
                    val verticalAvailable = Velocity(x = 0f, y = available.y)
                    effect?.applyToFling(verticalAvailable) { Velocity.Zero }
                    return verticalAvailable
                }
                return Velocity.Zero
            }
        }
    }
}
