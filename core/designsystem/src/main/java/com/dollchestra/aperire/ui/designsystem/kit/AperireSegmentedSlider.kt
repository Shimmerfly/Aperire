@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口与常量

private const val SliderResetPressScaleDelta = 0.08f
private const val SliderValueEpsilon = 0.001f
private const val SliderDefaultAnchorFadeWindow = 0.06f
private const val SliderHomingStiffness = 520f
private const val SliderHomingThresholdFraction = 0.0005f
private const val SliderHomingMinThreshold = 0.0001f

private val SliderPillHeight = 24.dp
private val SliderPillOuterCorner = 12.dp
private val SliderPillInnerCorner = 4.dp
private val SliderPillSplitGap = 2.dp
private val SliderResetPillWidth = 34.dp
private val SliderResetIconSize = 15.dp
private val SliderHeaderTopPadding = 8.dp
private val SliderHeaderBottomPadding = 4.dp
private val SliderDefaultNotchWidth = 3.dp
private val SliderDefaultNotchHeight = 22.dp
private val SliderDefaultNotchGap = 1.5.dp

private val SliderResetPillShape = RoundedCornerShape(
    topStart = SliderPillOuterCorner,
    bottomStart = SliderPillOuterCorner,
    topEnd = SliderPillInnerCorner,
    bottomEnd = SliderPillInnerCorner
)

@Composable
fun SegmentedSliderItem(
    title: String,
    valueBadgeText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    step: Float? = null,
    steps: Int = 0,
    minLabel: String = "",
    maxLabel: String = "",
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val haptics = AperireHaptics.current
    val peekController = LocalSliderPeekController.current
    val peekProgress = LocalSliderPeekProgress.current
    val peekToken = remember { Any() }
    val sliderInteractionSource = remember { MutableInteractionSource() }

    BindSliderPeekInteractions(
        interactionSource = sliderInteractionSource,
        peekController = peekController,
        peekToken = peekToken,
        enabled = enabled,
    )

    val isPeekOwner by remember(peekController, peekToken) {
        derivedStateOf { peekController != null && peekController.activeSliderToken === peekToken }
    }
    val effectiveShape = if (isPeekOwner) StandaloneSegmentShape else shape

    // 使用连续轨道避免离散 steps 导致的归巢跳帧与大量 tick 重绘，步进吸附由 snapSliderValue 统一保证
    val clampedInitial = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val sliderState = rememberSliderState(value = clampedInitial, steps = 0, trackRange = valueRange)
    val tracker = remember { SliderHomingTracker(clampedInitial) }

    SyncSliderExternalValue(
        value = value,
        valueRange = valueRange,
        sliderState = sliderState,
        tracker = tracker,
        onValueChangeFinished = onValueChangeFinished,
    )

    val handleReset = rememberSliderResetHandler(
        defaultValue = defaultValue,
        valueRange = valueRange,
        step = step,
        steps = steps,
        sliderState = sliderState,
        tracker = tracker,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        onResetToDefault = onResetToDefault,
    )

    val clampedDefault = defaultValue.coerceIn(valueRange.start, valueRange.endInclusive)
    val showReset = enabled && abs(value - defaultValue) > SliderValueEpsilon
    val sliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    )
    val notchColor = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = modifier
            .sliderPeekEffect(
                peekController = peekController,
                peekProgress = peekProgress,
                isPeekOwner = isPeekOwner,
            )
            .fillMaxWidth()
            .clip(effectiveShape)
            .background(containerColor)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
            ) {
                SegmentedItemTitle(title, enabled)
                if (subtitle != null) {
                    SegmentedItemSubtitle(subtitle, enabled)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))

            SegmentedSliderValuePillCluster(
                value = value,
                valueBadgeText = valueBadgeText,
                showReset = showReset,
                enabled = enabled,
                onReset = handleReset
            )
        }

        Slider(
            state = sliderState,
            interactionSource = sliderInteractionSource,
            onValueChange = { raw ->
                tracker.cancelHoming()
                val snapped = snapSliderValue(raw, valueRange, step, steps)
                val crossedIntoDefault =
                    abs(tracker.lastSnapped - clampedDefault) > SliderValueEpsilon &&
                        abs(snapped - clampedDefault) <= SliderValueEpsilon
                tracker.lastSnapped = snapped
                sliderState.value = snapped
                if (crossedIntoDefault) {
                    haptics.threshold()
                }
                onValueChange(snapped)
            },
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            colors = sliderColors,
            track = { state ->
                SliderDefaultAnchorTrack(
                    sliderState = state,
                    valueRange = valueRange,
                    clampedDefault = clampedDefault,
                    enabled = enabled,
                    sliderColors = sliderColors,
                    containerColor = containerColor,
                    notchColor = notchColor,
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        if (minLabel.isNotEmpty() || maxLabel.isNotEmpty()) {
            SliderRangeLabels(minLabel = minLabel, maxLabel = maxLabel, enabled = enabled)
        }
    }
}

// endregion

// region 2. 交互协同、轨道与分裂数值胶囊

@Composable
private fun BindSliderPeekInteractions(
    interactionSource: MutableInteractionSource,
    peekController: SliderPeekController?,
    peekToken: Any,
    enabled: Boolean,
) {
    LaunchedEffect(interactionSource, peekController, enabled) {
        if (peekController == null) return@LaunchedEffect
        if (!enabled) {
            peekController.endPeek(peekToken)
            return@LaunchedEffect
        }
        val activePresses = mutableListOf<PressInteraction.Press>()
        val activeDrags = mutableListOf<DragInteraction.Start>()
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> activePresses.add(interaction)
                is PressInteraction.Release -> activePresses.remove(interaction.press)
                is PressInteraction.Cancel -> activePresses.remove(interaction.press)
                is DragInteraction.Start -> activeDrags.add(interaction)
                is DragInteraction.Stop -> activeDrags.remove(interaction.start)
                is DragInteraction.Cancel -> activeDrags.remove(interaction.start)
            }
            if (activePresses.isNotEmpty() || activeDrags.isNotEmpty()) {
                peekController.beginPeek(peekToken)
            } else {
                peekController.endPeek(peekToken)
            }
        }
    }
    DisposableEffect(peekController) {
        onDispose {
            peekController?.endPeek(peekToken)
        }
    }
}

@Composable
private fun SyncSliderExternalValue(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    sliderState: SliderState,
    tracker: SliderHomingTracker,
    onValueChangeFinished: (() -> Unit)?,
) {
    val latestOnFinished = rememberUpdatedState(onValueChangeFinished)
    DisposableEffect(tracker) {
        onDispose {
            val shouldFinish = tracker.pendingResetFinish
            tracker.cancelHoming()
            if (shouldFinish) {
                latestOnFinished.value?.invoke()
            }
        }
    }

    LaunchedEffect(value, valueRange) {
        val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
        tracker.lastSnapped = coerced
        val activeTarget = tracker.target
        if (activeTarget != null && abs(coerced - activeTarget) <= SliderValueEpsilon) {
            return@LaunchedEffect
        }
        tracker.cancelHoming()
        if (abs(sliderState.value - coerced) > SliderValueEpsilon) {
            sliderState.value = coerced
        }
    }
}

@Composable
private fun rememberSliderResetHandler(
    defaultValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float?,
    steps: Int,
    sliderState: SliderState,
    tracker: SliderHomingTracker,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    onResetToDefault: (() -> Unit)?,
): () -> Unit {
    val haptics = AperireHaptics.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished = rememberUpdatedState(onValueChangeFinished)
    val latestOnResetToDefault = rememberUpdatedState(onResetToDefault)

    return remember(defaultValue, valueRange, step, steps, sliderState) {
        {
            haptics.confirm()
            val snappedDefault = snapSliderValue(defaultValue, valueRange, step, steps)
            val visualStart = sliderState.value
            tracker.lastSnapped = snappedDefault
            tracker.job?.cancel()
            tracker.target = snappedDefault
            tracker.pendingResetFinish = true
            val span = valueRange.endInclusive - valueRange.start
            val threshold = (span * SliderHomingThresholdFraction).coerceAtLeast(SliderHomingMinThreshold)
            val homingSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = SliderHomingStiffness,
                visibilityThreshold = threshold
            )
            tracker.job = coroutineScope.launch {
                var completed = false
                try {
                    val animatable = Animatable(visualStart, visibilityThreshold = threshold)
                    animatable.animateTo(
                        targetValue = snappedDefault,
                        animationSpec = homingSpec
                    ) {
                        sliderState.value = this.value.coerceIn(valueRange.start, valueRange.endInclusive)
                    }
                    sliderState.value = snappedDefault
                    completed = true
                } finally {
                    tracker.target = null
                    tracker.job = null
                    if (completed && tracker.pendingResetFinish) {
                        tracker.pendingResetFinish = false
                        latestOnValueChangeFinished.value?.invoke()
                    }
                }
            }
            val customReset = latestOnResetToDefault.value
            if (customReset != null) {
                customReset()
            } else {
                latestOnValueChange.value(snappedDefault)
            }
        }
    }
}

private fun Modifier.sliderPeekEffect(
    peekController: SliderPeekController?,
    peekProgress: () -> Float,
    isPeekOwner: Boolean,
): Modifier = if (peekController == null) {
    this
} else {
    this.graphicsLayer {
        val p = peekProgress()
        alpha = if (isPeekOwner) {
            (1f - 0.08f * p).coerceIn(0f, 1f)
        } else {
            (1f - p).coerceIn(0f, 1f)
        }
    }
}

@Composable
private fun SliderDefaultAnchorTrack(
    sliderState: SliderState,
    valueRange: ClosedFloatingPointRange<Float>,
    clampedDefault: Float,
    enabled: Boolean,
    sliderColors: SliderColors,
    containerColor: Color,
    notchColor: Color,
) {
    val rangeSpan = valueRange.endInclusive - valueRange.start
    val defaultFraction = if (rangeSpan > 0f) {
        ((clampedDefault - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    } else {
        0f
    }

    SliderDefaults.Track(
        sliderState = sliderState,
        enabled = enabled,
        colors = sliderColors,
        modifier = Modifier.drawWithContent {
            drawContent()
            if (rangeSpan <= 0f) return@drawWithContent
            val currentFraction = ((sliderState.value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
            val distanceToDefault = abs(currentFraction - defaultFraction)
            val visibilityProgress = (distanceToDefault / SliderDefaultAnchorFadeWindow).coerceIn(0f, 1f)
            if (visibilityProgress <= 0f) return@drawWithContent

            val isRtl = layoutDirection == LayoutDirection.Rtl
            val inset = (size.height / 2f).coerceAtMost(size.width / 2f)
            val usableWidth = (size.width - inset * 2f).coerceAtLeast(0f)
            val anchorX = if (isRtl) {
                size.width - inset - usableWidth * defaultFraction
            } else {
                inset + usableWidth * defaultFraction
            }

            val widthScale = 0.6f + 0.4f * visibilityProgress
            val heightScale = 0.55f + 0.45f * visibilityProgress
            val notchWidthPx = SliderDefaultNotchWidth.toPx() * widthScale
            val notchHeightPx = SliderDefaultNotchHeight.toPx() * heightScale
            val gapPx = SliderDefaultNotchGap.toPx() * visibilityProgress
            val enabledFactor = if (enabled) 1f else SegmentedDisabledAlpha
            val centerY = size.height / 2f

            val cutoutWidth = notchWidthPx + gapPx * 2f
            val cutoutHeight = notchHeightPx + gapPx * 2f
            drawRoundRect(
                color = containerColor.copy(alpha = visibilityProgress),
                topLeft = Offset(anchorX - cutoutWidth / 2f, centerY - cutoutHeight / 2f),
                size = Size(cutoutWidth, cutoutHeight),
                cornerRadius = CornerRadius(cutoutWidth / 2f, cutoutWidth / 2f)
            )
            drawRoundRect(
                color = notchColor.copy(alpha = 0.92f * visibilityProgress * enabledFactor),
                topLeft = Offset(anchorX - notchWidthPx / 2f, centerY - notchHeightPx / 2f),
                size = Size(notchWidthPx, notchHeightPx),
                cornerRadius = CornerRadius(notchWidthPx / 2f, notchWidthPx / 2f)
            )
        }
    )
}

@Composable
private fun SliderRangeLabels(
    minLabel: String,
    maxLabel: String,
    enabled: Boolean,
) {
    val labelColor = subtitleColor(enabled)
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
    ) {
        Text(
            text = minLabel,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor
        )
        Text(
            text = maxLabel,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor
        )
    }
}

private fun snapSliderValue(
    raw: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float?,
    steps: Int,
): Float {
    val rangeSpan = valueRange.endInclusive - valueRange.start
    val effectiveStep = when {
        step != null && step > 0f -> step
        steps > 0 && rangeSpan > 0f -> rangeSpan / (steps + 1)
        else -> null
    }
    return if (effectiveStep != null && effectiveStep > 0f) {
        val count = ((raw - valueRange.start) / effectiveStep).roundToInt()
        (valueRange.start + count * effectiveStep).coerceIn(valueRange.start, valueRange.endInclusive)
    } else {
        raw.coerceIn(valueRange.start, valueRange.endInclusive)
    }
}

private class SliderHomingTracker(initialValue: Float) {
    var job: Job? = null
    var target: Float? = null
    var lastSnapped: Float = initialValue
    var pendingResetFinish: Boolean = false

    fun cancelHoming() {
        job?.cancel()
        job = null
        target = null
        pendingResetFinish = false
    }
}

/** 固定 24dp 视觉胶囊高度，并把 Header 上下 12dp 留白吸收进重置按钮点击热区以消除布局高度跳动。 */
@Composable
private fun SegmentedSliderValuePillCluster(
    value: Float,
    valueBadgeText: String,
    showReset: Boolean,
    enabled: Boolean,
    onReset: () -> Unit,
) {
    val valueStartCornerState = animateDpAsState(
        targetValue = if (showReset) SliderPillInnerCorner else SliderPillOuterCorner,
        animationSpec = MotionTokens.snappyToggle(),
        label = "slider_value_pill_corner"
    )
    val valuePillShape = remember(valueStartCornerState) {
        val dynamicStartCorner = object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density): Float =
                with(density) { valueStartCornerState.value.toPx() }
        }
        val fixedEndCorner = CornerSize(SliderPillOuterCorner)
        RoundedCornerShape(
            topStart = dynamicStartCorner,
            bottomStart = dynamicStartCorner,
            topEnd = fixedEndCorner,
            bottomEnd = fixedEndCorner,
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = showReset,
            enter = fadeIn(MotionTokens.SnappyPlacementFloat) + expandHorizontally(
                animationSpec = MotionTokens.SnappyNoBounceIntSize,
                expandFrom = Alignment.End
            ),
            exit = fadeOut(MotionTokens.SnappyPlacementFloat) + shrinkHorizontally(
                animationSpec = MotionTokens.SnappyNoBounceIntSize,
                shrinkTowards = Alignment.End
            )
        ) {
            SliderResetPillButton(showReset = showReset, onReset = onReset)
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
                .height(SliderPillHeight)
                .clip(valuePillShape)
                .background(
                    MaterialTheme.colorScheme.secondaryContainer.copy(
                        alpha = if (enabled) 1f else SegmentedDisabledAlpha
                    )
                )
                .padding(horizontal = 10.dp)
        ) {
            AperireTickerText(
                text = valueBadgeText,
                numericAnchor = value.toDouble(),
                motion = AperireTickerMotion.Snappy,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(
                    alpha = if (enabled) 1f else SegmentedDisabledAlpha
                ),
                horizontalArrangement = Arrangement.Center,
                label = "segmented_slider_value_ticker",
            )
        }
    }
}

@Composable
private fun SliderResetPillButton(
    showReset: Boolean,
    onReset: () -> Unit,
) {
    val iconRotationState = animateFloatAsState(
        targetValue = if (showReset) 0f else -180f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "slider_reset_icon_rotation"
    )
    val resetInteractionSource = remember { MutableInteractionSource() }
    val isResetPressed by resetInteractionSource.collectIsPressedAsState()
    val resetPressProgressState = animateFloatAsState(
        targetValue = if (isResetPressed) 1f else 0f,
        animationSpec = MotionTokens.SnappyPlacementFloat,
        label = "slider_reset_press_scale"
    )
    val resetContentDescription = stringResource(R.string.action_reset)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clickable(
                    interactionSource = resetInteractionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = resetContentDescription,
                    onClick = onReset
                )
                .padding(start = 6.dp, top = SliderHeaderTopPadding, bottom = SliderHeaderBottomPadding)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .graphicsLayer {
                        val scale = 1f - SliderResetPressScaleDelta * resetPressProgressState.value
                        scaleX = scale
                        scaleY = scale
                    }
                    .width(SliderResetPillWidth)
                    .height(SliderPillHeight)
                    .clip(SliderResetPillShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer)
                    .indication(
                        interactionSource = resetInteractionSource,
                        indication = ripple(color = MaterialTheme.colorScheme.onTertiaryContainer)
                    )
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = resetContentDescription,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .size(SliderResetIconSize)
                        .graphicsLayer { rotationZ = iconRotationState.value }
                )
            }
        }
        Spacer(modifier = Modifier.width(SliderPillSplitGap))
    }
}

// endregion
