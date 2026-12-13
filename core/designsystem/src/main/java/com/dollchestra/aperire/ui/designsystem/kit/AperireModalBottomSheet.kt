package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SHEET_DISMISS_DRAG_THRESHOLD = 72.dp
private val SHEET_PREDICTIVE_BACK_SHIFT = 48.dp
private val SHEET_SHADOW_ELEVATION = 8.dp
private val SHEET_DRAG_HANDLE_HEIGHT = 48.dp
private val SIDE_SHEET_CORNER_RADIUS = 28.dp
private val SIDE_SHEET_VERTICAL_PADDING = 12.dp
private val SIDE_SHEET_END_SHAPE = RoundedCornerShape(
    topStart = SIDE_SHEET_CORNER_RADIUS,
    bottomStart = SIDE_SHEET_CORNER_RADIUS,
)
private val SIDE_SHEET_START_SHAPE = RoundedCornerShape(
    topEnd = SIDE_SHEET_CORNER_RADIUS,
    bottomEnd = SIDE_SHEET_CORNER_RADIUS,
)
private const val SHEET_BACK_SCRIM_ATTENUATION = 0.5f
private const val SHEET_ENTER_DURATION_MS = 220
private const val SHEET_EXIT_DURATION_MS = 180
private const val SHEET_DISMISS_VELOCITY_THRESHOLD = 900f
private const val SHEET_DEFAULT_MAX_HEIGHT_FRACTION = 0.75f

enum class AdaptiveSheetEdge {
    Start,
    End,
}

/**
 * 协调模态抽屉内的滑块拖动透视预览状态：拖动滑块时淡出遮罩、背景与无关控件，仅保留当前滑块悬浮。
 */
@Stable
class SliderPeekController {
    var activeSliderToken: Any? by mutableStateOf(null)
        private set

    val isPeeking: Boolean
        get() = activeSliderToken != null

    fun beginPeek(token: Any) {
        activeSliderToken = token
    }

    fun endPeek(token: Any) {
        if (activeSliderToken === token) {
            activeSliderToken = null
        }
    }

    fun clear() {
        activeSliderToken = null
    }
}

val LocalSliderPeekController = staticCompositionLocalOf<SliderPeekController?> { null }
val LocalSliderPeekProgress = compositionLocalOf<() -> Float> { { 0f } }

@Composable
fun Modifier.fadeDuringSliderPeek(shadowBleed: AperireShadowLevel? = null): Modifier {
    if (LocalSliderPeekController.current == null) return this
    val peekProgress = LocalSliderPeekProgress.current
    return if (shadowBleed != null) {
        this.aperireShadowBleedGraphicsLayer(level = shadowBleed) {
            alpha = (1f - peekProgress()).coerceIn(0f, 1f)
        }
    } else {
        this.graphicsLayer {
            alpha = (1f - peekProgress()).coerceIn(0f, 1f)
        }
    }
}

/**
 * Aperire 标准模态底部抽屉容器。
 * 统一收口圆角形状、默认容器色、跳过半展开态、最大高度上限以及忙碌态禁止关闭拦截。
 * 公开签名不暴露 ExperimentalMaterial3Api 类型，调用方无需额外 @OptIn。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissible: Boolean = true,
    skipPartiallyExpanded: Boolean = true,
    maxHeightFraction: Float = SHEET_DEFAULT_MAX_HEIGHT_FRACTION,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(maxHeightFraction > 0f && maxHeightFraction <= 1f) {
        "maxHeightFraction must be in (0f, 1f], got $maxHeightFraction"
    }
    val currentDismissible by rememberUpdatedState(dismissible)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (skipPartiallyExpanded) {
            setOf(SheetValue.Hidden, SheetValue.Expanded)
        } else {
            setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
        },
        confirmValueChange = { targetValue ->
            currentDismissible || targetValue != SheetValue.Hidden
        },
    )
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    val density = LocalDensity.current
    // 限高必须施加在 content 内部而非 ModalBottomSheet.modifier 上，
    // 否则会覆盖其内部 draggableAnchors 读取到的父容器高度，导致贴底锚点错算。
    val contentMaxHeightModifier = if (maxHeightFraction < 1f && windowHeightPx > 0) {
        val maxContentHeight = (with(density) { (windowHeightPx * maxHeightFraction).toDp() } - SHEET_DRAG_HANDLE_HEIGHT)
            .coerceAtLeast(0.dp)
        Modifier.heightIn(max = maxContentHeight)
    } else {
        Modifier
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (currentDismissible) {
                onDismissRequest()
            }
        },
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = AdaptiveBreakpoints.ModalSheetMaxWidth,
        shape = SheetShape,
        containerColor = containerColor,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = dismissible,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(contentMaxHeightModifier),
            content = content,
        )
    }
}

/**
 * 同窗口内渲染的模态底部抽屉容器。
 * 避免独立 Dialog Window 关闭时因焦点空窗触发服务端 IME 闪现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireInWindowModalSheet(
    visible: Boolean,
    heightFraction: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    peekController: SliderPeekController? = null,
    sideSheetEdge: AdaptiveSheetEdge? = null,
    sideSheetWidth: Dp = AdaptiveBreakpoints.SideSheetWidth,
    content: @Composable ColumnScope.() -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val adaptiveLayout = currentAperireAdaptiveLayout()
    val isSideSheet = adaptiveLayout.isExpanded && sideSheetEdge != null
    val resolvedSideEdge = sideSheetEdge ?: AdaptiveSheetEdge.End
    val dismissThresholdPx = with(density) { SHEET_DISMISS_DRAG_THRESHOLD.toPx() }
    val backShiftMaxPx = with(density) { SHEET_PREDICTIVE_BACK_SHIFT.toPx() }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentPeekController by rememberUpdatedState(peekController)

    val dragOffsetPxState = remember { mutableFloatStateOf(0f) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }
    val backProgressState = rememberPredictiveBackProgressState()
    val peekProgressState = animateFloatAsState(
        targetValue = if (peekController?.isPeeking == true) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "in_window_sheet_slider_peek"
    )

    val dismissSheet = remember(focusManager, keyboardController) {
        {
            currentPeekController?.clear()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            currentOnDismiss()
        }
    }

    var wasVisible by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (wasVisible && !visible) {
            currentPeekController?.clear()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
        wasVisible = visible
    }

    ScopedNavigationBackHandler(
        progressState = backProgressState,
        isBackEnabled = visible,
        onBackComplete = dismissSheet,
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = SHEET_ENTER_DURATION_MS,
                easing = MotionTokens.M3DecelerateEasing
            )
        ),
        exit = fadeOut(
            animationSpec = tween(
                durationMillis = SHEET_EXIT_DURATION_MS,
                easing = MotionTokens.M3AccelerateEasing
            )
        ),
        modifier = modifier.fillMaxSize()
    ) {
        DisposableEffect(isSideSheet) {
            snapBackJob?.cancel()
            dragOffsetPxState.floatValue = 0f
            onDispose {
                snapBackJob?.cancel()
                currentPeekController?.clear()
            }
        }

        val backProgressProvider = rememberLatchedBackProgress(
            progressState = backProgressState,
            visible = visible,
        )
        val peekProgressProvider = remember(peekProgressState) { { peekProgressState.value } }
        val handleDragStopped: (Float) -> Unit = { directedVelocity ->
            if (dragOffsetPxState.floatValue > dismissThresholdPx ||
                directedVelocity > SHEET_DISMISS_VELOCITY_THRESHOLD
            ) {
                dismissSheet()
            } else {
                snapBackJob?.cancel()
                snapBackJob = scope.launch {
                    animate(
                        initialValue = dragOffsetPxState.floatValue,
                        targetValue = 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat
                    ) { value, _ ->
                        dragOffsetPxState.floatValue = value
                    }
                }
            }
        }
        CompositionLocalProvider(
            LocalSliderPeekController provides peekController,
            LocalSliderPeekProgress provides peekProgressProvider
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BottomSheetDefaults.ScrimColor)
                        .graphicsLayer {
                            val backProgress = backProgressProvider()
                            alpha = ((1f - backProgress * SHEET_BACK_SCRIM_ATTENUATION) * (1f - peekProgressState.value))
                                .coerceIn(0f, 1f)
                        }
                        .pointerInput(dismissSheet) {
                            detectTapGestures { dismissSheet() }
                        }
                )

                InWindowSheetContainer(
                    isSideSheet = isSideSheet,
                    isStartEdge = resolvedSideEdge == AdaptiveSheetEdge.Start,
                    isLtr = layoutDirection == LayoutDirection.Ltr,
                    heightFraction = heightFraction,
                    sideSheetWidth = sideSheetWidth,
                    backShiftMaxPx = backShiftMaxPx,
                    dragOffsetPxProvider = { dragOffsetPxState.floatValue },
                    backProgressProvider = backProgressProvider,
                    peekProgressProvider = peekProgressProvider,
                    onDragDelta = { directedDelta ->
                        dragOffsetPxState.floatValue =
                            (dragOffsetPxState.floatValue + directedDelta).coerceAtLeast(0f)
                    },
                    onDragStart = { snapBackJob?.cancel() },
                    onDragStop = handleDragStopped,
                    modifier = Modifier.align(
                        when {
                            !isSideSheet -> Alignment.BottomCenter
                            resolvedSideEdge == AdaptiveSheetEdge.Start -> Alignment.CenterStart
                            else -> Alignment.CenterEnd
                        }
                    ),
                    content = content,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnimatedVisibilityScope.InWindowSheetContainer(
    isSideSheet: Boolean,
    isStartEdge: Boolean,
    isLtr: Boolean,
    heightFraction: Float,
    sideSheetWidth: Dp,
    backShiftMaxPx: Float,
    dragOffsetPxProvider: () -> Float,
    backProgressProvider: () -> Float,
    peekProgressProvider: () -> Float,
    onDragDelta: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDragStop: (Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetContainerColor = MaterialTheme.colorScheme.surfaceContainer
    val sheetContentColor = contentColorFor(sheetContainerColor)
    val sideDismissSign = if (isStartEdge == isLtr) -1f else 1f
    val sheetShape = when {
        !isSideSheet -> SheetShape
        isStartEdge -> SIDE_SHEET_START_SHAPE
        else -> SIDE_SHEET_END_SHAPE
    }
    val sheetSizeModifier = if (isSideSheet) {
        Modifier
            .widthIn(max = sideSheetWidth)
            .fillMaxWidth()
            .fillMaxHeight()
    } else {
        Modifier
            .widthIn(max = AdaptiveBreakpoints.ModalSheetMaxWidth)
            .fillMaxWidth()
            .fillMaxHeight(heightFraction)
    }
    val sheetEnter = if (isSideSheet) {
        slideInHorizontally(
            animationSpec = MotionTokens.SmoothPlacementIntOffset,
            initialOffsetX = { fullWidth -> (fullWidth * sideDismissSign).toInt() }
        )
    } else {
        slideInVertically(
            animationSpec = MotionTokens.SmoothPlacementIntOffset,
            initialOffsetY = { it }
        )
    }
    val sheetExit = if (isSideSheet) {
        slideOutHorizontally(
            animationSpec = tween(
                durationMillis = SHEET_EXIT_DURATION_MS,
                easing = MotionTokens.M3AccelerateEasing
            ),
            targetOffsetX = { fullWidth -> (fullWidth * sideDismissSign).toInt() }
        )
    } else {
        slideOutVertically(
            animationSpec = tween(
                durationMillis = SHEET_EXIT_DURATION_MS,
                easing = MotionTokens.M3AccelerateEasing
            ),
            targetOffsetY = { it }
        )
    }
    val sideSafeInsetsModifier = if (isSideSheet) {
        val horizontalSide = if (isStartEdge) WindowInsetsSides.Start else WindowInsetsSides.End
        val outerSafeInsets = WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .only(horizontalSide + WindowInsetsSides.Bottom)
        Modifier
            .windowInsetsPadding(WindowInsets.statusBars.union(outerSafeInsets))
            .padding(vertical = SIDE_SHEET_VERTICAL_PADDING)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .imePadding()
            .then(sheetSizeModifier)
            .animateEnterExit(enter = sheetEnter, exit = sheetExit)
            .graphicsLayer {
                val totalShift = dragOffsetPxProvider() + backProgressProvider() * backShiftMaxPx
                if (isSideSheet) {
                    translationX = totalShift * sideDismissSign
                } else {
                    translationY = totalShift
                }
            }
            .then(
                if (isSideSheet) {
                    Modifier.draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta -> onDragDelta(delta * sideDismissSign) },
                        onDragStarted = { onDragStart() },
                        onDragStopped = { velocity -> onDragStop(velocity * sideDismissSign) }
                    )
                } else {
                    Modifier
                }
            )
            .pointerInput(Unit) {
                // 拦截抽屉表面空白处点击，避免穿透到底层遮罩触发关闭
                detectTapGestures { }
            }
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = (1f - peekProgressProvider()).coerceIn(0f, 1f)
                    shadowElevation = SHEET_SHADOW_ELEVATION.toPx()
                    shape = sheetShape
                    clip = true
                }
                .background(sheetContainerColor)
        )

        CompositionLocalProvider(LocalContentColor provides sheetContentColor) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(sheetShape)
                    .then(sideSafeInsetsModifier)
            ) {
                if (!isSideSheet) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = (1f - peekProgressProvider()).coerceIn(0f, 1f)
                            }
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState(onDragDelta),
                                onDragStarted = { onDragStart() },
                                onDragStopped = { velocity -> onDragStop(velocity) }
                            )
                    ) {
                        BottomSheetDefaults.DragHandle()
                    }
                }

                content()
            }
        }
    }
}
