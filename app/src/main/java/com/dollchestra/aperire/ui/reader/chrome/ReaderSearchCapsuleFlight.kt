package com.dollchestra.aperire.ui.reader.chrome

import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerMotion
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private object SearchFlightTokens {
    val FlightSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 520f,
        visibilityThreshold = 0.001f,
    )
    const val CONTROLS_REVEAL_START = 0.18f
    const val CONTROLS_REVEAL_END = 0.85f
    const val CONTROLS_REVEAL_INITIAL_SCALE = 0.90f
    const val CLEAR_EXIT_END = 0.22f
    const val MAX_TARGET_WAIT_FRAMES = 4
}

internal fun computeBoundsOnScreen(view: View, coordinates: LayoutCoordinates): Rect? {
    if (!coordinates.isAttached) return null
    val windowBounds = coordinates.boundsInWindow()
    if (windowBounds.isEmpty) return null
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    return windowBounds.translate(loc[0].toFloat(), loc[1].toFloat())
}

internal fun computeOriginOnScreen(view: View, coordinates: LayoutCoordinates): Offset? {
    if (!coordinates.isAttached) return null
    val windowBounds = coordinates.boundsInWindow()
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    return Offset(loc[0] + windowBounds.left, loc[1] + windowBounds.top)
}

/**
 * 搜索栏胶囊到底部搜索 Dock 的连续飞行形变控制器。
 *
 * 仅驱动单一响应式标量 [progress]（`0f` 位于抽屉顶部搜索栏，`1f` 落位底部搜索 Dock），
 * 起点/终点屏幕坐标通过非状态缓存承接，避免布局测量触发多余重组。
 */
@Stable
internal class ReaderSearchCapsuleFlightState(
    private val scope: CoroutineScope,
) {
    var isFlying: Boolean by mutableStateOf(false)
        private set

    var progress: Float by mutableFloatStateOf(0f)
        private set

    var activeSourceRect: Rect? by mutableStateOf(null)
        private set

    var activeTargetRect: Rect? by mutableStateOf(null)
        private set

    var snapshotSearchState: BookSearchState by mutableStateOf(BookSearchState())
        private set

    var rootOriginOnScreen: Offset = Offset.Zero
    private var latestSearchBarRectOnScreen: Rect? = null
    private var latestDockCapsuleRectOnScreen: Rect? = null
    private var flightJob: Job? = null

    fun updateSearchBarRect(rect: Rect) {
        latestSearchBarRectOnScreen = rect
    }

    fun updateDockCapsuleRect(rect: Rect) {
        latestDockCapsuleRectOnScreen = rect
        if (isFlying) {
            activeTargetRect = rect
        }
    }

    fun launchSheetToDock(searchState: BookSearchState): Boolean {
        val source = latestSearchBarRectOnScreen ?: return false
        flightJob?.cancel()
        snapshotSearchState = searchState
        activeSourceRect = source
        activeTargetRect = latestDockCapsuleRectOnScreen
        progress = 0f
        isFlying = true
        flightJob = scope.launch {
            var waited = 0
            while (activeTargetRect == null && waited < SearchFlightTokens.MAX_TARGET_WAIT_FRAMES) {
                withFrameNanos { }
                activeTargetRect = latestDockCapsuleRectOnScreen
                waited++
            }
            if (activeTargetRect == null) {
                reset()
                return@launch
            }
            try {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = SearchFlightTokens.FlightSpring,
                ) { value, _ ->
                    progress = value
                }
            } finally {
                reset()
            }
        }
        return true
    }

    fun cancel() {
        flightJob?.cancel()
        flightJob = null
        reset()
    }

    private fun reset() {
        isFlying = false
        progress = 0f
        activeSourceRect = null
        activeTargetRect = null
    }
}

@Composable
internal fun rememberReaderSearchCapsuleFlightState(): ReaderSearchCapsuleFlightState {
    val scope = rememberCoroutineScope()
    return remember(scope) { ReaderSearchCapsuleFlightState(scope) }
}

@Composable
internal fun ReaderSearchCapsuleFlightOverlay(
    flightState: ReaderSearchCapsuleFlightState,
    liveSearchState: BookSearchState,
    modifier: Modifier = Modifier,
) {
    if (!flightState.isFlying) return
    val sourceOnScreen = flightState.activeSourceRect ?: return
    val targetOnScreen = flightState.activeTargetRect ?: sourceOnScreen
    val origin = flightState.rootOriginOnScreen
    val source = sourceOnScreen.translate(-origin.x, -origin.y)
    val target = targetOnScreen.translate(-origin.x, -origin.y)

    val effectiveState = if (liveSearchState.query.isNotBlank()) liveSearchState else flightState.snapshotSearchState
    val total = effectiveState.totalMatchCount
    val activePos = if (total > 0 && effectiveState.activeGlobalIndex in 0 until total) {
        effectiveState.activeGlobalIndex + 1
    } else {
        0
    }
    val canStep = total > 1

    val sourceContainerColor = defaultSegmentedContainerColor()
    val targetContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val sourceIconTint = MaterialTheme.colorScheme.primary
    val targetIconTint = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant

    Box(modifier = modifier.fillMaxSize()) {
        val t = flightState.progress.coerceIn(0f, 1f)
        val containerColor = lerpColor(sourceContainerColor, targetContainerColor, t)
        val borderAlpha = (1f - t).coerceIn(0f, 1f) * 0.4f
        val controlsReveal = ((t - SearchFlightTokens.CONTROLS_REVEAL_START) /
            (SearchFlightTokens.CONTROLS_REVEAL_END - SearchFlightTokens.CONTROLS_REVEAL_START)).coerceIn(0f, 1f)
        val clearExit = (1f - t / SearchFlightTokens.CLEAR_EXIT_END).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val currentLeft = lerp(source.left, target.left, t)
                    val currentTop = lerp(source.top, target.top, t)
                    val currentWidth = lerp(source.width, target.width, t).roundToInt().coerceAtLeast(1)
                    val currentHeight = lerp(source.height, target.height, t).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(
                        Constraints.fixed(currentWidth, currentHeight)
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(currentLeft.roundToInt(), currentTop.roundToInt())
                    }
                }
        ) {
            if (t > 0.02f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = t }
                        .aperireDropShadow(shape = DockShape, level = AperireShadowLevel.Floating)
                )
            }

            Surface(
                shape = DockShape,
                color = containerColor,
                border = if (borderAlpha > 0.01f) {
                    BorderStroke(0.5.dp, outlineVariant.copy(alpha = borderAlpha))
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize()
            ) {
                val leftInnerStartPad = lerp(4f, 8f, t).dp
                val iconSize = lerp(20f, 22f, t).dp
                val iconGap = lerp(8f, 10f, t).dp
                val stepTint = if (canStep) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                }

                // 结构、边距与按钮槽位宽度严格镜像 ReaderSearchDockContent，确保落位接棒零像素跳变。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(iconGap),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = leftInnerStartPad, end = 8.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = lerpColor(sourceIconTint, targetIconTint, t),
                            modifier = Modifier.size(iconSize)
                        )
                        Text(
                            text = effectiveState.query.trim(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (total > 0) {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.graphicsLayer {
                                    alpha = controlsReveal
                                    val s = lerp(SearchFlightTokens.CONTROLS_REVEAL_INITIAL_SCALE, 1f, controlsReveal)
                                    scaleX = s
                                    scaleY = s
                                }
                            ) {
                                AperireTickerText(
                                    text = stringResource(R.string.reader_search_counter_position, activePos, total),
                                    numericAnchor = activePos.toDouble(),
                                    motion = AperireTickerMotion.Snappy,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    label = "reader_search_flight_counter",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Box(contentAlignment = Alignment.CenterEnd) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.graphicsLayer {
                                alpha = controlsReveal
                                val s = lerp(SearchFlightTokens.CONTROLS_REVEAL_INITIAL_SCALE, 1f, controlsReveal)
                                scaleX = s
                                scaleY = s
                            }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = AperireIcons.KeyboardArrowUp,
                                    contentDescription = null,
                                    tint = stepTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = AperireIcons.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = stepTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (clearExit > 0.01f && effectiveState.query.isNotEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(34.dp)
                                    .graphicsLayer { alpha = clearExit }
                            ) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
