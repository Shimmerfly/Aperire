package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.LocalWindowScrubState
import com.dollchestra.aperire.domain.reader.MagneticDetentResult
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerMotion
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.isPureDark
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// region 1. 进度条面板入口与配置契约

internal const val PROGRESS_CONVERGENCE_TOLERANCE = 0.025f
internal const val HANDLE_GRAB_TOLERANCE = 0.065f
private const val EDGE_PUSH_HAPTIC_MIN_INTERVAL_NS = 45_000_000L
private const val NANOS_PER_SECOND = 1_000_000_000f
internal val PENDING_SEEK_WATCHDOG = 1200.milliseconds
private const val INFO_ISLAND_LIGHT_IDLE_MIX = 0.18f
private const val INFO_ISLAND_LIGHT_DRAG_MIX = 0.06f
private const val INFO_ISLAND_DARK_IDLE_MIX = 0.08f
private const val INFO_ISLAND_PURE_DARK_IDLE_MIX = 0.10f
private const val INFO_ISLAND_DARK_DRAG_TINT_MIX = 0.10f
private const val INFO_ISLAND_BORDER_ALPHA = 0.10f
private const val INFO_ISLAND_IDLE_TEXT_ALPHA = 0.90f
private const val INFO_ISLAND_CENTER_HIGHLIGHT_ALPHA = 0.15f
private const val INFO_ISLAND_ADJACENT_BG_ALPHA = 0.07f
private val DEWDROP_BASE_RADIUS = 1.65.dp
private val DEWDROP_PULL_OUTER_RADIUS = 24.dp
private val DEWDROP_ABSORB_PEAK_RADIUS = 7.dp
private val DEWDROP_VANISH_INNER_RADIUS = 2.dp
private val DEWDROP_MAX_PULL_SHIFT = 2.2.dp
private val DEWDROP_EXTRA_ABSORB_SHIFT = 2.4.dp
private val SLIDER_THUMB_TRACK_GAP = 4.dp
private val THUMB_LAYOUT_WIDTH = 3.dp
private val THUMB_LAYOUT_HEIGHT = 40.dp
private val THUMB_REST_WIDTH = 3.dp
private val THUMB_DRAG_WIDTH = 2.5.dp
private val THUMB_REST_HEIGHT = 34.dp
private val THUMB_ABSORB_EXTRA_WIDTH = 1.3.dp
private val THUMB_ABSORB_EXTRA_HEIGHT = 3.dp
private const val CIRCLE_BEZIER_KAPPA = 0.5522848f

private class LocalSettleTracker(
    var isSettling: Boolean = false,
    var lastThumbFraction: Float = 0f,
    var trackWidthPx: Float = 0f
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderProgressPanel(
    isVisible: Boolean,
    currentChapterTitle: String,
    currentProgressPercent: Float,
    chapters: List<Chapter>,
    chapterBreakpoints: FloatArray,
    visibleDividers: List<Float>,
    canPrevChapter: Boolean,
    canNextChapter: Boolean,
    onProgressChange: (Float) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
    currentChapterIndex: Int = -1
) {
    val haptics = AperireHaptics.current
    val currentExternalSnapshot = ExternalSeekSnapshot(
        chapterTitle = currentChapterTitle,
        progressPercent = currentProgressPercent,
        chapterIndex = currentChapterIndex
    )
    val seekController = remember { SliderSeekController(currentExternalSnapshot) }
    val latestIsVisible by rememberUpdatedState(isVisible)

    LaunchedEffect(isVisible) {
        seekController.onVisibilityChanged(isVisible)
    }

    DisposableEffect(seekController) {
        onDispose {
            seekController.resetToIdle()
        }
    }

    val pendingGeneration = (seekController.state as? SliderSeekState.PendingSeek)?.generation
    LaunchedEffect(pendingGeneration, currentExternalSnapshot) {
        seekController.syncExternal(currentExternalSnapshot)
    }

    LaunchedEffect(pendingGeneration) {
        if (pendingGeneration != null) {
            delay(PENDING_SEEK_WATCHDOG)
            seekController.onWatchdogTimeout(pendingGeneration)
        }
    }

    val seekState = seekController.state
    val draggingState = seekState as? SliderSeekState.Dragging
    val isDragging = draggingState != null
    val activeDetent = draggingState?.activeDetent
    val localWindow = draggingState?.localWindow
    val isLocalDragging = localWindow != null
    val isFastScrubbing = draggingState?.isFastScrubbing == true
    val isDenseBook = ReaderSeekMath.isDenseChapterBook(chapters.size)
    val displayProgress = seekState.displayProgress(currentProgressPercent)
    val latestChapterBreakpoints by rememberUpdatedState(chapterBreakpoints)
    val latestChapterCount by rememberUpdatedState(chapters.size)

    LaunchedEffect(isLocalDragging) {
        if (!isLocalDragging) return@LaunchedEffect
        var lastFrameNs = 0L
        var holdDurationSeconds = 0f
        var lastDirection = 0
        var lastHapticNs = 0L

        while (isActive) {
            withFrameNanos { frameNs ->
                val currentLocal = (seekController.state as? SliderSeekState.Dragging)?.localWindow
                if (currentLocal == null) {
                    lastFrameNs = frameNs
                    holdDurationSeconds = 0f
                    lastDirection = 0
                    return@withFrameNanos
                }
                val count = latestChapterCount
                val direction = ReaderSeekMath.computeEdgePushDirection(
                    thumbFraction = currentLocal.thumbFraction,
                    chapterPos = currentLocal.chapterPos,
                    chapterCount = count
                )
                if (direction == 0) {
                    lastFrameNs = frameNs
                    holdDurationSeconds = 0f
                    lastDirection = 0
                    return@withFrameNanos
                }
                val dt = if (lastFrameNs == 0L) {
                    0f
                } else {
                    ((frameNs - lastFrameNs).coerceAtLeast(0L) / NANOS_PER_SECOND).coerceAtMost(0.1f)
                }
                lastFrameNs = frameNs
                if (direction != lastDirection) {
                    holdDurationSeconds = 0f
                    lastDirection = direction
                } else {
                    holdDurationSeconds += dt
                }
                val shouldHaptic = seekController.onEdgePushStep(
                    deltaSeconds = dt,
                    holdDurationSeconds = holdDurationSeconds,
                    breakpoints = latestChapterBreakpoints,
                    chapterCount = count,
                    isPanelVisible = latestIsVisible
                )
                if (shouldHaptic && frameNs - lastHapticNs >= EDGE_PUSH_HAPTIC_MIN_INTERVAL_NS) {
                    lastHapticNs = frameNs
                    haptics.subtleTick()
                }
            }
        }
    }

    val activeChapterIndex = remember(
        seekState,
        currentChapterIndex,
        displayProgress,
        isDragging,
        activeDetent,
        localWindow,
        chapters,
        chapterBreakpoints
    ) {
        if (seekState is SliderSeekState.Idle && currentChapterIndex in chapters.indices) {
            currentChapterIndex
        } else if (localWindow != null && chapters.isNotEmpty()) {
            (draggingState.lastSnappedIndex ?: localWindow.focusedChapterIndex)
                .coerceIn(0, chapters.lastIndex)
        } else {
            val snappedIdx = if (isDragging && activeDetent?.isDetented == true) {
                activeDetent.nearestChapterIndex
            } else {
                null
            }
            if (snappedIdx != null && snappedIdx in chapters.indices) {
                snappedIdx
            } else if (chapters.isNotEmpty() && chapterBreakpoints.isNotEmpty()) {
                ReaderSeekMath.findChapterIndex(displayProgress, chapterBreakpoints, chapters.size)
            } else {
                currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            }
        }
    }

    val prevChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex - 1)
    }
    val nextChapter = remember(activeChapterIndex, chapters) {
        chapters.getOrNull(activeChapterIndex + 1)
    }

    val activeDividerPercents = remember(
        displayProgress,
        visibleDividers,
        chapterBreakpoints,
        chapters.size,
        isDragging,
        localWindow
    ) {
        if (localWindow != null) {
            ReaderSeekMath.buildLocalWindowDividers(
                windowStartChapter = localWindow.windowStartChapter,
                chapterCount = chapters.size
            )
        } else if (ReaderSeekMath.isDenseChapterBook(chapters.size)) {
            emptyList()
        } else {
            ReaderSeekMath.resolveActiveDividers(
                currentProgress = displayProgress,
                staticDividers = visibleDividers,
                breakpoints = chapterBreakpoints,
                chapterCount = chapters.size,
                isDragging = isDragging
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = AperireShadowLevel.Floating.bleedTop)
    ) {
        ProgressInfoIsland(
            isDragging = isDragging,
            isFastScrubbing = isFastScrubbing,
            isDenseBook = isDenseBook,
            activeChapterIndex = activeChapterIndex,
            currentChapterTitle = currentChapterTitle,
            displayProgress = displayProgress,
            chapters = chapters,
            hasPrevChapter = prevChapter != null,
            hasNextChapter = nextChapter != null,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .padding(bottom = 10.dp)
        ) {
            ChapterStepButton(
                icon = AperireIcons.SkipPrevious,
                contentDescription = stringResource(R.string.reader_prev_chapter),
                enabled = canPrevChapter,
                onClick = {
                    haptics.click()
                    seekController.onChapterStep()
                    onPrevChapter()
                }
            )

            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .weight(1f)
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                val colorScheme = MaterialTheme.colorScheme
                val inactiveTrackColor = when {
                    colorScheme.isPureDark -> lerp(colorScheme.surface, colorScheme.surfaceContainerLow, 0.35f)
                    colorScheme.isDark -> lerp(colorScheme.surfaceContainerLow, colorScheme.surface, 0.55f)
                    else -> lerp(colorScheme.surfaceContainerHighest, colorScheme.onSurfaceVariant, 0.16f)
                }
                val sliderColors = SliderDefaults.colors(
                    thumbColor = colorScheme.primary,
                    activeTrackColor = colorScheme.primary,
                    inactiveTrackColor = inactiveTrackColor
                )
                val tracker = remember { LocalSettleTracker(lastThumbFraction = currentProgressPercent.coerceIn(0f, 1f)) }
                val dewdropPath = remember { Path() }
                val thumbDragIntensityState = animateFloatAsState(
                    targetValue = if (isDragging) 1f else 0f,
                    animationSpec = MotionTokens.smoothPlacement(),
                    label = "slider_thumb_drag_intensity"
                )
                val clampedDisplayProgress = displayProgress.coerceIn(0f, 1f)
                val targetThumbPosition = seekState.thumbPosition(currentProgressPercent).coerceIn(0f, 1f)
                val progressSliderState = rememberSliderState(
                    value = targetThumbPosition,
                    trackRange = 0f..1f
                )
                val settleAnimatable = remember { Animatable(targetThumbPosition) }

                LaunchedEffect(isDragging, isLocalDragging, clampedDisplayProgress, targetThumbPosition) {
                    if (isDragging) {
                        if (isLocalDragging) {
                            tracker.isSettling = true
                            tracker.lastThumbFraction = targetThumbPosition
                        }
                        if (progressSliderState.value != targetThumbPosition) {
                            progressSliderState.value = targetThumbPosition
                        }
                        settleAnimatable.snapTo(targetThumbPosition)
                    } else if (tracker.isSettling) {
                        val startFraction = if (settleAnimatable.isRunning) {
                            settleAnimatable.value
                        } else {
                            tracker.lastThumbFraction
                        }.coerceIn(0f, 1f)
                        settleAnimatable.snapTo(startFraction)
                        if (abs(startFraction - clampedDisplayProgress) > ReaderSeekMath.EPSILON) {
                            settleAnimatable.animateTo(
                                targetValue = clampedDisplayProgress,
                                animationSpec = MotionTokens.smoothPlacement()
                            ) {
                                progressSliderState.value = value
                            }
                        } else {
                            progressSliderState.value = clampedDisplayProgress
                        }
                        tracker.isSettling = false
                    } else {
                        if (progressSliderState.value != clampedDisplayProgress) {
                            progressSliderState.value = clampedDisplayProgress
                        }
                        settleAnimatable.snapTo(clampedDisplayProgress)
                    }
                }

                Slider(
                    state = progressSliderState,
                    colors = sliderColors,
                    onValueChange = { newVal ->
                        val shouldHaptic = seekController.onDragValueChange(
                            rawProgress = newVal,
                            breakpoints = chapterBreakpoints,
                            chapterCount = chapters.size,
                            isPanelVisible = latestIsVisible
                        )
                        val updatedThumb = seekController.state
                            .thumbPosition(currentProgressPercent)
                            .coerceIn(0f, 1f)
                        progressSliderState.value = updatedThumb
                        if ((seekController.state as? SliderSeekState.Dragging)?.localWindow != null) {
                            tracker.isSettling = true
                            tracker.lastThumbFraction = updatedThumb
                        }
                        if (shouldHaptic) {
                            haptics.tick()
                        }
                    },
                    onValueChangeFinished = {
                        val finalProgress = seekController.onDragFinished(isPanelVisible = latestIsVisible)
                        if (finalProgress != null) {
                            onProgressChange(finalProgress)
                        }
                    },
                    thumb = { sliderState ->
                        val thumbBaseColor = colorScheme.primary
                        val thumbHighlightColor = colorScheme.onPrimary
                        val currentDetentIntensity = if (activeDetent?.isDetented == true) {
                            activeDetent.detentIntensity
                        } else {
                            0f
                        }
                        Box(
                            modifier = Modifier
                                .size(width = THUMB_LAYOUT_WIDTH, height = THUMB_LAYOUT_HEIGHT)
                                .drawBehind {
                                    val dragIntensity = thumbDragIntensityState.value
                                    val rawAbsorb = if (isLocalDragging) {
                                        ReaderSeekMath.calculateThumbAbsorption(
                                            dividerPercents = activeDividerPercents,
                                            thumbPercent = sliderState.value,
                                            trackWidthPx = tracker.trackWidthPx,
                                            absorbPeakPx = DEWDROP_ABSORB_PEAK_RADIUS.toPx(),
                                            vanishInnerPx = DEWDROP_VANISH_INNER_RADIUS.toPx()
                                        )
                                    } else {
                                        currentDetentIntensity
                                    }
                                    val absorb = rawAbsorb * dragIntensity
                                    val baseWidthPx = THUMB_REST_WIDTH.toPx() +
                                        (THUMB_DRAG_WIDTH.toPx() - THUMB_REST_WIDTH.toPx()) * dragIntensity
                                    val widthPx = baseWidthPx + THUMB_ABSORB_EXTRA_WIDTH.toPx() * absorb
                                    val heightPx = THUMB_REST_HEIGHT.toPx() + THUMB_ABSORB_EXTRA_HEIGHT.toPx() * absorb
                                    val drawColor = lerp(thumbBaseColor, thumbHighlightColor, 0.20f * absorb)
                                    drawRoundRect(
                                        color = drawColor,
                                        topLeft = Offset((size.width - widthPx) / 2f, (size.height - heightPx) / 2f),
                                        size = Size(widthPx, heightPx),
                                        cornerRadius = CornerRadius(widthPx / 2f)
                                    )
                                }
                        )
                    },
                    track = { sliderState ->
                        val activeNodeColor = colorScheme.onPrimary
                        val inactiveNodeBaseColor = colorScheme.onSurfaceVariant
                        val inactiveNodePullColor = colorScheme.primary

                        SliderDefaults.Track(
                            sliderState = sliderState,
                            colors = sliderColors,
                            thumbTrackGapSize = SLIDER_THUMB_TRACK_GAP,
                            modifier = Modifier
                                .onSizeChanged { tracker.trackWidthPx = it.width.toFloat() }
                                .drawWithContent {
                                    drawContent()
                                    if (activeDividerPercents.isNotEmpty() && size.width > 0f) {
                                        val isRtl = layoutDirection == LayoutDirection.Rtl
                                        val trackWidth = size.width
                                        val centerY = size.height / 2f
                                        val thumbPercent = sliderState.value
                                        val thumbX = trackWidth * if (isRtl) 1f - thumbPercent else thumbPercent
                                        val baseRadiusPx = DEWDROP_BASE_RADIUS.toPx()
                                        val pullOuterPx = DEWDROP_PULL_OUTER_RADIUS.toPx()
                                        val absorbPeakPx = DEWDROP_ABSORB_PEAK_RADIUS.toPx()
                                        val vanishInnerPx = DEWDROP_VANISH_INNER_RADIUS.toPx()
                                        val maxPullShiftPx = DEWDROP_MAX_PULL_SHIFT.toPx()
                                        val extraAbsorbShiftPx = DEWDROP_EXTRA_ABSORB_SHIFT.toPx()

                                        for (dividerPercent in activeDividerPercents) {
                                            val dividerX = trackWidth * if (isRtl) 1f - dividerPercent else dividerPercent
                                            val metrics = ReaderSeekMath.calculateDewdropMetrics(
                                                dividerX = dividerX,
                                                thumbX = thumbX,
                                                pullOuterPx = pullOuterPx,
                                                absorbPeakPx = absorbPeakPx,
                                                vanishInnerPx = vanishInnerPx
                                            )
                                            if (metrics.visibility <= 0.005f || metrics.alpha <= 0.005f) continue

                                            val shiftPx = metrics.pullDirection * (
                                                maxPullShiftPx * metrics.pullProgress +
                                                    extraAbsorbShiftPx * metrics.absorbProgress
                                                )
                                            val radiusScale = 0.42f + 0.58f * metrics.visibility
                                            val color = if (dividerPercent <= thumbPercent) {
                                                activeNodeColor.copy(alpha = metrics.alpha * 0.92f)
                                            } else {
                                                lerp(inactiveNodeBaseColor, inactiveNodePullColor, metrics.pullProgress)
                                                    .copy(alpha = metrics.alpha)
                                            }
                                            drawDewdrop(
                                                path = dewdropPath,
                                                centerX = dividerX + shiftPx,
                                                centerY = centerY,
                                                radius = baseRadiusPx * radiusScale,
                                                direction = metrics.pullDirection,
                                                pull = metrics.pullProgress,
                                                color = color
                                            )
                                        }
                                    }
                                }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                )
            }

            ChapterStepButton(
                icon = AperireIcons.SkipNext,
                contentDescription = stringResource(R.string.reader_next_chapter),
                enabled = canNextChapter,
                onClick = {
                    haptics.click()
                    seekController.onChapterStep()
                    onNextChapter()
                }
            )
        }
    }
}

@Composable
private fun ProgressInfoIsland(
    isDragging: Boolean,
    isFastScrubbing: Boolean,
    isDenseBook: Boolean,
    activeChapterIndex: Int,
    currentChapterTitle: String,
    displayProgress: Float,
    chapters: List<Chapter>,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val idleBgColor = if (isDark) {
        val liftMix = if (colorScheme.isPureDark) INFO_ISLAND_PURE_DARK_IDLE_MIX else INFO_ISLAND_DARK_IDLE_MIX
        lerp(colorScheme.surfaceContainerHighest, colorScheme.inverseSurface, liftMix)
    } else {
        lerp(colorScheme.inverseSurface, colorScheme.surfaceContainerHighest, INFO_ISLAND_LIGHT_IDLE_MIX)
    }
    val dragBgColor = if (isDark) {
        lerp(idleBgColor, colorScheme.primary, INFO_ISLAND_DARK_DRAG_TINT_MIX)
    } else {
        lerp(colorScheme.inverseSurface, colorScheme.surfaceContainerHighest, INFO_ISLAND_LIGHT_DRAG_MIX)
    }
    val baseTextColor = if (isDark) colorScheme.onSurface else colorScheme.inverseOnSurface
    val infoIslandTextColor = if (isDragging) baseTextColor else baseTextColor.copy(alpha = INFO_ISLAND_IDLE_TEXT_ALPHA)
    val infoIslandPercentColor = if (isDark) colorScheme.primary else colorScheme.inversePrimary
    val infoIslandScaleState = animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1.0f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "info_island_scale"
    )
    val infoIslandDragProgressState = animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "info_island_drag_progress"
    )
    val formattedPercent = remember(displayProgress, isDenseBook) {
        val percentValue = (displayProgress * 100f).coerceIn(0f, 100f)
        if (isDenseBook) {
            String.format(Locale.US, "%.1f%%", percentValue)
        } else {
            "${percentValue.roundToInt()}%"
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val scale = infoIslandScaleState.value
                    scaleX = scale
                    scaleY = scale
                }
                .aperireDropShadow(
                    shape = PillShape,
                    level = AperireShadowLevel.Panel
                )
                .clip(PillShape)
                .drawBehind {
                    drawRect(color = lerp(idleBgColor, dragBgColor, infoIslandDragProgressState.value))
                }
                .border(
                    width = 0.5.dp,
                    color = baseTextColor.copy(alpha = INFO_ISLAND_BORDER_ALPHA),
                    shape = PillShape
                )
        ) {
            // 静止、拖动与退场保持恒定垂直/水平内边距，杜绝退场期间高度闪变与首帧重测抖动。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                AdjacentChapterPill(
                    visible = isDragging && hasPrevChapter,
                    isFastScrubbing = isFastScrubbing,
                    targetChapterIndex = activeChapterIndex - 1,
                    chapters = chapters,
                    textColor = baseTextColor,
                    isLeading = true,
                    label = "prev_chapter_title_anim",
                    modifier = Modifier.weight(1f, fill = false)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .clip(PillShape)
                        .drawBehind {
                            val alpha = infoIslandDragProgressState.value * INFO_ISLAND_CENTER_HIGHLIGHT_ALPHA
                            if (alpha > 0f) {
                                drawRect(color = baseTextColor.copy(alpha = alpha))
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    AnimatedContent(
                        targetState = activeChapterIndex,
                        transitionSpec = { chapterTitleTransitionSpec(isFastScrubbing) },
                        label = "center_chapter_title_anim",
                        modifier = Modifier.weight(1f, fill = false)
                    ) { curIdx ->
                        val curCh = chapters.getOrNull(curIdx)
                        val title = curCh?.title ?: currentChapterTitle
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = infoIslandTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AperireTickerText(
                        text = formattedPercent,
                        numericAnchor = displayProgress.toDouble(),
                        tabularFigures = true,
                        motion = AperireTickerMotion.Snappy,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = infoIslandPercentColor,
                        label = "progress_island_percent_ticker",
                    )
                }

                AdjacentChapterPill(
                    visible = isDragging && hasNextChapter,
                    isFastScrubbing = isFastScrubbing,
                    targetChapterIndex = activeChapterIndex + 1,
                    chapters = chapters,
                    textColor = baseTextColor,
                    isLeading = false,
                    label = "next_chapter_title_anim",
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun AdjacentChapterPill(
    visible: Boolean,
    isFastScrubbing: Boolean,
    targetChapterIndex: Int,
    chapters: List<Chapter>,
    textColor: Color,
    isLeading: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    val edgeAlign = if (isLeading) Alignment.End else Alignment.Start
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionTokens.smoothPlacement()) + expandHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            expandFrom = edgeAlign
        ),
        exit = fadeOut(MotionTokens.smoothPlacement()) + shrinkHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            shrinkTowards = edgeAlign
        ),
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = targetChapterIndex,
            transitionSpec = { chapterTitleTransitionSpec(isFastScrubbing) },
            label = label
        ) { chapterIdx ->
            val chapter = chapters.getOrNull(chapterIdx)
            if (chapter != null) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (isLeading) TextAlign.End else TextAlign.Start,
                    modifier = Modifier
                        .padding(
                            start = if (isLeading) 0.dp else 4.dp,
                            end = if (isLeading) 4.dp else 0.dp
                        )
                        .clip(PillShape)
                        .background(textColor.copy(alpha = INFO_ISLAND_ADJACENT_BG_ALPHA))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ChapterStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
        },
        modifier = modifier
            .size(40.dp)
            .then(
                if (enabled) {
                    Modifier.aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Panel)
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun DrawScope.drawDewdrop(
    path: Path,
    centerX: Float,
    centerY: Float,
    radius: Float,
    direction: Float,
    pull: Float,
    color: Color
) {
    if (radius <= 0.1f) return
    if (pull <= 0.01f) {
        drawCircle(color = color, radius = radius, center = Offset(centerX, centerY))
        return
    }
    val ry = radius * (1f + 0.16f * pull)
    val backX = centerX - direction * radius
    val tipX = centerX + direction * radius * (1f + 1.15f * pull)
    val topY = centerY - ry
    val bottomY = centerY + ry
    val k = CIRCLE_BEZIER_KAPPA
    val frontCtrlX = centerX + direction * radius * (k + 0.45f * pull)
    val tipCtrlX = tipX - direction * radius * (0.20f * pull)
    val tipCtrlYDelta = ry * k * (1f - 0.72f * pull)

    path.reset()
    path.moveTo(backX, centerY)
    path.cubicTo(
        backX, centerY - ry * k,
        centerX - direction * radius * k, topY,
        centerX, topY
    )
    path.cubicTo(
        frontCtrlX, topY,
        tipCtrlX, centerY - tipCtrlYDelta,
        tipX, centerY
    )
    path.cubicTo(
        tipCtrlX, centerY + tipCtrlYDelta,
        frontCtrlX, bottomY,
        centerX, bottomY
    )
    path.cubicTo(
        centerX - direction * radius * k, bottomY,
        backX, centerY + ry * k,
        backX, centerY
    )
    path.close()
    drawPath(path = path, color = color)
}

private fun AnimatedContentTransitionScope<Int>.chapterTitleTransitionSpec(
    isFastScrubbing: Boolean
): ContentTransform {
    if (isFastScrubbing) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    return tapeTransitionSpec()
}

private fun AnimatedContentTransitionScope<Int>.tapeTransitionSpec(): ContentTransform {
    val direction = if (targetState > initialState) 1 else -1
    return (slideInHorizontally(
        animationSpec = MotionTokens.smoothPlacement(),
        initialOffsetX = { (it * 0.45f * direction).toInt() }
    ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()))
        .togetherWith(
            slideOutHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                targetOffsetX = { -(it * 0.45f * direction).toInt() }
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
        )
}

// endregion

// region 2. 状态机与纯归约算子

internal data class ExternalSeekSnapshot(
    val chapterTitle: String,
    val progressPercent: Float,
    val chapterIndex: Int = -1
)

internal data class SliderDragStepResult(
    val nextState: SliderSeekState.Dragging,
    val shouldTriggerSnapHaptic: Boolean
)

internal data class SliderFinishResult(
    val nextState: SliderSeekState,
    val committedProgress: Float?
)

internal sealed interface SliderSeekState {
    data object Idle : SliderSeekState

    data class Dragging(
        val progress: Float,
        val activeDetent: MagneticDetentResult?,
        val lastSnappedIndex: Int?,
        val thumbFraction: Float = progress,
        val localWindow: LocalWindowScrubState? = null,
        val isFastScrubbing: Boolean = false
    ) : SliderSeekState

    data class PendingSeek(
        val targetProgress: Float,
        val generation: Long,
        val targetChapterIndex: Int? = null
    ) : SliderSeekState

    fun displayProgress(currentProgressPercent: Float): Float = when (this) {
        Idle -> currentProgressPercent
        is Dragging -> progress
        is PendingSeek -> targetProgress
    }

    fun thumbPosition(currentProgressPercent: Float): Float = when (this) {
        Idle -> currentProgressPercent
        is Dragging -> thumbFraction
        is PendingSeek -> targetProgress
    }
}

internal fun reduceSliderDrag(
    currentState: SliderSeekState,
    rawProgress: Float,
    breakpoints: FloatArray,
    chapterCount: Int,
    baselineExternal: ExternalSeekSnapshot? = null
): SliderDragStepResult {
    val clamped = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
    if (ReaderSeekMath.isDenseChapterBook(chapterCount)) {
        val existingDragging = currentState as? SliderSeekState.Dragging
        val existingWindow = existingDragging?.localWindow
        val nextWindow = if (existingWindow != null) {
            ReaderSeekMath.updateLocalWindowThumb(
                current = existingWindow,
                newThumbFraction = clamped,
                chapterCount = chapterCount
            )
        } else {
            val pendingState = currentState as? SliderSeekState.PendingSeek
            val referenceProgress = (pendingState?.targetProgress ?: baselineExternal?.progressPercent)
                ?.coerceIn(0f, 1f)
                ?: clamped
            val referenceChapter = pendingState?.targetChapterIndex ?: baselineExternal?.chapterIndex ?: -1
            val isHandleGrab = referenceChapter in 0 until chapterCount &&
                abs(clamped - referenceProgress) <= HANDLE_GRAB_TOLERANCE
            val anchorChapter = if (isHandleGrab) {
                referenceChapter
            } else {
                ReaderSeekMath.findChapterIndex(clamped, breakpoints, chapterCount)
            }
            ReaderSeekMath.initLocalWindowScrub(
                anchorThumbFraction = clamped,
                anchorChapterIndex = anchorChapter,
                chapterCount = chapterCount
            )
        }
        val (resolvedIdx, resolvedProgress) = ReaderSeekMath.resolveChapterStartProgress(
            chapterIndex = nextWindow.focusedChapterIndex,
            breakpoints = breakpoints,
            chapterCount = chapterCount
        )
        val previousIndex = existingDragging?.lastSnappedIndex
        val shouldHaptic = existingWindow != null && previousIndex != null && resolvedIdx != previousIndex
        val keepFastScrub = existingDragging?.isFastScrubbing == true &&
            ReaderSeekMath.computeEdgePushDirection(
                thumbFraction = nextWindow.thumbFraction,
                chapterPos = nextWindow.chapterPos,
                chapterCount = chapterCount
            ) != 0
        return SliderDragStepResult(
            nextState = SliderSeekState.Dragging(
                progress = resolvedProgress,
                activeDetent = null,
                lastSnappedIndex = resolvedIdx,
                thumbFraction = nextWindow.thumbFraction,
                localWindow = nextWindow,
                isFastScrubbing = keepFastScrub
            ),
            shouldTriggerSnapHaptic = shouldHaptic
        )
    }

    val detent = ReaderSeekMath.calculateMagneticDetent(
        rawProgress = clamped,
        breakpoints = breakpoints,
        chapterCount = chapterCount
    )
    val previousSnappedIndex = (currentState as? SliderSeekState.Dragging)?.lastSnappedIndex
    val shouldTriggerSnapHaptic = detent.isDetented &&
        detent.nearestChapterIndex != null &&
        detent.nearestChapterIndex != previousSnappedIndex
    val nextSnappedIndex = when {
        detent.isDetented && detent.nearestChapterIndex != null -> detent.nearestChapterIndex
        !detent.isDetented -> null
        else -> previousSnappedIndex
    }
    return SliderDragStepResult(
        nextState = SliderSeekState.Dragging(
            progress = detent.magneticProgress,
            activeDetent = detent,
            lastSnappedIndex = nextSnappedIndex
        ),
        shouldTriggerSnapHaptic = shouldTriggerSnapHaptic
    )
}

internal fun reduceLocalWindowEdgePush(
    currentState: SliderSeekState,
    deltaSeconds: Float,
    holdDurationSeconds: Float,
    breakpoints: FloatArray,
    chapterCount: Int
): SliderDragStepResult? {
    val dragging = currentState as? SliderSeekState.Dragging ?: return null
    val currentWindow = dragging.localWindow ?: return null
    val (nextWindow, speed) = ReaderSeekMath.advanceLocalWindowEdgePush(
        current = currentWindow,
        deltaSeconds = deltaSeconds,
        holdDurationSeconds = holdDurationSeconds,
        chapterCount = chapterCount
    )
    if (nextWindow == currentWindow) return null
    val (resolvedIdx, resolvedProgress) = ReaderSeekMath.resolveChapterStartProgress(
        chapterIndex = nextWindow.focusedChapterIndex,
        breakpoints = breakpoints,
        chapterCount = chapterCount
    )
    val shouldHaptic = dragging.lastSnappedIndex != null && resolvedIdx != dragging.lastSnappedIndex
    return SliderDragStepResult(
        nextState = dragging.copy(
            progress = resolvedProgress,
            lastSnappedIndex = resolvedIdx,
            thumbFraction = nextWindow.thumbFraction,
            localWindow = nextWindow,
            isFastScrubbing = speed >= ReaderSeekMath.FAST_SCRUB_SPEED_THRESHOLD
        ),
        shouldTriggerSnapHaptic = shouldHaptic
    )
}

internal fun finishSliderDrag(
    currentState: SliderSeekState,
    nextGeneration: Long,
    baselineExternal: ExternalSeekSnapshot? = null
): SliderFinishResult {
    if (currentState !is SliderSeekState.Dragging) {
        return SliderFinishResult(nextState = currentState, committedProgress = null)
    }
    if (currentState.localWindow != null) {
        val targetChapterIndex = currentState.lastSnappedIndex ?: currentState.localWindow.focusedChapterIndex
        if (baselineExternal != null &&
            baselineExternal.chapterIndex >= 0 &&
            targetChapterIndex == baselineExternal.chapterIndex
        ) {
            return SliderFinishResult(nextState = SliderSeekState.Idle, committedProgress = null)
        }
        return SliderFinishResult(
            nextState = SliderSeekState.PendingSeek(
                targetProgress = currentState.progress,
                generation = nextGeneration,
                targetChapterIndex = targetChapterIndex
            ),
            committedProgress = currentState.progress
        )
    }
    val finalProgress = currentState.activeDetent
        ?.takeIf { it.isDetented && it.nearestBreakpoint != null }
        ?.nearestBreakpoint
        ?: currentState.progress
    return SliderFinishResult(
        nextState = SliderSeekState.PendingSeek(
            targetProgress = finalProgress,
            generation = nextGeneration,
            targetChapterIndex = currentState.activeDetent?.takeIf { it.isDetented }?.nearestChapterIndex
        ),
        committedProgress = finalProgress
    )
}

internal fun resolveSeekConvergence(
    state: SliderSeekState,
    previousExternal: ExternalSeekSnapshot,
    currentExternal: ExternalSeekSnapshot
): SliderSeekState {
    if (state !is SliderSeekState.PendingSeek) return state

    val hasTargetChapter = state.targetChapterIndex != null && currentExternal.chapterIndex >= 0
    if (hasTargetChapter) {
        val reachedTargetChapter = currentExternal.chapterIndex == state.targetChapterIndex
        val externalChapterShifted = previousExternal.chapterIndex >= 0 &&
            currentExternal.chapterIndex != previousExternal.chapterIndex
        return if (reachedTargetChapter || externalChapterShifted) {
            SliderSeekState.Idle
        } else {
            state
        }
    }

    val isConverged = abs(currentExternal.progressPercent - state.targetProgress) <= PROGRESS_CONVERGENCE_TOLERANCE
    if (isConverged) return SliderSeekState.Idle

    val hasExternalChapterChanged = currentExternal.chapterTitle != previousExternal.chapterTitle ||
        (
            currentExternal.chapterIndex >= 0 &&
                previousExternal.chapterIndex >= 0 &&
                currentExternal.chapterIndex != previousExternal.chapterIndex
            )
    val hasExternalProgressChanged = abs(currentExternal.progressPercent - previousExternal.progressPercent) > PROGRESS_CONVERGENCE_TOLERANCE
    return if (hasExternalChapterChanged || hasExternalProgressChanged) {
        SliderSeekState.Idle
    } else {
        state
    }
}

internal fun expirePendingSeek(
    state: SliderSeekState,
    expiredGeneration: Long
): SliderSeekState = if (state is SliderSeekState.PendingSeek && state.generation == expiredGeneration) {
    SliderSeekState.Idle
} else {
    state
}

@Stable
internal class SliderSeekController(
    initialExternal: ExternalSeekSnapshot
) {
    var state by mutableStateOf<SliderSeekState>(SliderSeekState.Idle)
        private set

    private var generation: Long = 0L
    // PendingSeek 期间保持发车前基线冻结，避免多帧微小步进漂移逃逸外部变更判定。
    private var baselineExternal: ExternalSeekSnapshot = initialExternal

    fun onDragValueChange(
        rawProgress: Float,
        breakpoints: FloatArray,
        chapterCount: Int,
        isPanelVisible: Boolean
    ): Boolean {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return false
        }
        val step = reduceSliderDrag(
            currentState = state,
            rawProgress = rawProgress,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            baselineExternal = baselineExternal
        )
        state = step.nextState
        return step.shouldTriggerSnapHaptic
    }

    fun onEdgePushStep(
        deltaSeconds: Float,
        holdDurationSeconds: Float,
        breakpoints: FloatArray,
        chapterCount: Int,
        isPanelVisible: Boolean
    ): Boolean {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return false
        }
        val step = reduceLocalWindowEdgePush(
            currentState = state,
            deltaSeconds = deltaSeconds,
            holdDurationSeconds = holdDurationSeconds,
            breakpoints = breakpoints,
            chapterCount = chapterCount
        ) ?: return false
        state = step.nextState
        return step.shouldTriggerSnapHaptic
    }

    fun onDragFinished(isPanelVisible: Boolean): Float? {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
            return null
        }
        val result = finishSliderDrag(
            currentState = state,
            nextGeneration = generation + 1L,
            baselineExternal = baselineExternal
        )
        if (result.committedProgress != null) {
            generation += 1L
        }
        state = result.nextState
        return result.committedProgress
    }

    fun syncExternal(currentExternal: ExternalSeekSnapshot) {
        val resolved = resolveSeekConvergence(
            state = state,
            previousExternal = baselineExternal,
            currentExternal = currentExternal
        )
        if (resolved !is SliderSeekState.PendingSeek) {
            baselineExternal = currentExternal
        }
        if (resolved != state) {
            state = resolved
        }
    }

    fun onVisibilityChanged(isPanelVisible: Boolean) {
        if (!isPanelVisible) {
            state = SliderSeekState.Idle
        }
    }

    fun resetToIdle() {
        state = SliderSeekState.Idle
    }

    fun onChapterStep() {
        resetToIdle()
    }

    fun onWatchdogTimeout(expiredGeneration: Long) {
        state = expirePendingSeek(state, expiredGeneration)
    }
}

// endregion
