package com.dollchestra.aperire.ui.designsystem.kit

import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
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
private const val SHEET_EXIT_DURATION_MS = 180
private const val SHEET_DISSOLVE_DURATION_MS = 150
private const val SHEET_DISSOLVE_SCALE_DROP = 0.03f
private val SHEET_DISSOLVE_SHIFT_Y = 8.dp
private val SHEET_DISSOLVE_TRANSFORM_ORIGIN = TransformOrigin(0.5f, 1f)
private const val SHEET_DISMISS_VELOCITY_THRESHOLD = 900f
private const val SHEET_DEFAULT_MAX_HEIGHT_FRACTION = 0.75f
private val ZERO_PEEK_PROGRESS: () -> Float = { 0f }
@OptIn(ExperimentalMaterial3Api::class)
private val EXPANDED_ONLY_SHEET_VALUES = setOf(SheetValue.Hidden, SheetValue.Expanded)

enum class AperireAdaptiveSheetEdge {
    Start,
    End,
}

enum class AperireSheetDismissStyle {
    Slide,
    Dissolve,
}

/**
 * 协调模态抽屉内的滑块拖动透视预览状态：拖动滑块时淡出遮罩、背景与无关控件，仅保留当前滑块悬浮。
 */
@Stable
class AperireSliderPeekController {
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

val LocalAperireSliderPeekController = staticCompositionLocalOf<AperireSliderPeekController?> { null }
val LocalAperireSliderPeekProgress = staticCompositionLocalOf { ZERO_PEEK_PROGRESS }

@Stable
internal class SheetBackInterceptState {
    private val handlers = mutableStateListOf<() -> Unit>()

    val hasActiveInterceptor: Boolean
        get() = handlers.isNotEmpty()

    fun register(onPop: () -> Unit): () -> Unit {
        handlers.add(onPop)
        return { handlers.remove(onPop) }
    }

    fun popTop(): Boolean {
        val top = handlers.lastOrNull() ?: return false
        top()
        return true
    }
}

internal val LocalSheetBackInterceptState = staticCompositionLocalOf<SheetBackInterceptState?> { null }
internal val LocalSheetContainerColor = staticCompositionLocalOf { Color.Unspecified }
val LocalSheetDismissAction = staticCompositionLocalOf<((AperireSheetDismissStyle) -> Unit)?> { null }

@Composable
fun Modifier.fadeDuringSliderPeek(shadowBleed: AperireShadowLevel? = null): Modifier {
    if (LocalAperireSliderPeekController.current == null) return this
    val peekProgress = LocalAperireSliderPeekProgress.current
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
 * Aperire 统一模态抽屉底座。
 *
 * - 紧凑与中等屏宽下统一基于 Material 3 [ModalBottomSheet]，共享外观、嵌套滚动下拉与原生预测式返回动画；
 * - 展开宽屏且指定 [sideSheetEdge] 时，自动切换为同容器色与手势契约的侧边抽屉；
 * - 底座双形态均统一接管并消费系统导航栏安全边距（底边及横屏侧边），内容子树无需重复追加 `navigationBarsPadding()`；
 * - 通过 [fixedHeightFraction]、[peekController] 与 [dismissOnBackPress] 向阅读器及详情页扩展定高、滑块透视预览与二级返回栈。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissible: Boolean = true,
    dismissOnBackPress: Boolean = dismissible,
    maxHeightFraction: Float = SHEET_DEFAULT_MAX_HEIGHT_FRACTION,
    fixedHeightFraction: Float? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    peekController: AperireSliderPeekController? = null,
    sideSheetEdge: AperireAdaptiveSheetEdge? = null,
    sideSheetWidth: Dp = AdaptiveBreakpoints.SideSheetWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(maxHeightFraction > 0f && maxHeightFraction <= 1f) {
        "maxHeightFraction must be in (0f, 1f], got $maxHeightFraction"
    }
    if (fixedHeightFraction != null) {
        require(fixedHeightFraction > 0f && fixedHeightFraction <= 1f) {
            "fixedHeightFraction must be in (0f, 1f], got $fixedHeightFraction"
        }
    }

    val adaptiveLayout = currentAperireAdaptiveLayout()
    if (adaptiveLayout.isExpanded && sideSheetEdge != null) {
        AdaptiveModalSideSheet(
            sideEdge = sideSheetEdge,
            sideSheetWidth = sideSheetWidth,
            dismissible = dismissible,
            dismissOnBackPress = dismissOnBackPress,
            containerColor = containerColor,
            peekController = peekController,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            content = content,
        )
    } else {
        StandardModalBottomSheet(
            onDismissRequest = onDismissRequest,
            dismissible = dismissible,
            dismissOnBackPress = dismissOnBackPress,
            maxHeightFraction = maxHeightFraction,
            fixedHeightFraction = fixedHeightFraction,
            containerColor = containerColor,
            peekController = peekController,
            modifier = modifier,
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandardModalBottomSheet(
    onDismissRequest: () -> Unit,
    dismissible: Boolean,
    dismissOnBackPress: Boolean,
    maxHeightFraction: Float,
    fixedHeightFraction: Float?,
    containerColor: Color,
    peekController: AperireSliderPeekController?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentDismissible by rememberUpdatedState(dismissible)
    val currentDismissOnBackPress by rememberUpdatedState(dismissOnBackPress)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val backInterceptState = remember { SheetBackInterceptState() }
    val effectiveDismissOnBackPress = dismissOnBackPress && !backInterceptState.hasActiveInterceptor
    var isDismissing by remember { mutableStateOf(false) }
    val dissolveProgress = remember { Animatable(0f) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = EXPANDED_ONLY_SHEET_VALUES,
        confirmValueChange = { targetValue ->
            currentDismissible || targetValue != SheetValue.Hidden
        },
    )
    // 定高与限高必须施加在 content 内部而非 ModalBottomSheet.modifier 上，
    // 否则会覆盖其内部 draggableAnchors 读取到的父容器高度，导致贴底锚点错算。
    val contentHeightModifier = resolveSheetContentHeightModifier(
        windowHeightPx = LocalWindowInfo.current.containerSize.height,
        density = LocalDensity.current,
        maxHeightFraction = maxHeightFraction,
        fixedHeightFraction = fixedHeightFraction,
    )

    val resolvedContentColor = contentColorFor(containerColor)
    if (peekController != null) {
        DisposableEffect(peekController) {
            onDispose { peekController.clear() }
        }
    }
    val peekProgressProvider = rememberSliderPeekProgressProvider(
        peekController = peekController,
        label = "modal_sheet_slider_peek",
    )
    val handleDismiss = remember(peekController) {
        {
            if (currentDismissible && !isDismissing) {
                isDismissing = true
                peekController?.clear()
                currentOnDismissRequest()
            }
        }
    }
    val animateDismiss: (AperireSheetDismissStyle) -> Unit =
        remember(peekController, sheetState, scope, focusManager, keyboardController, dissolveProgress) {
            { style ->
                if (currentDismissible && !isDismissing) {
                    isDismissing = true
                    peekController?.clear()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    scope.launch {
                        try {
                            when (style) {
                                AperireSheetDismissStyle.Slide -> sheetState.hide()
                                AperireSheetDismissStyle.Dissolve -> dissolveProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = SHEET_DISSOLVE_DURATION_MS,
                                        easing = MotionTokens.M3AccelerateEasing,
                                    ),
                                )
                            }
                        } finally {
                            currentOnDismissRequest()
                        }
                    }
                }
            }
        }
    val properties = remember(effectiveDismissOnBackPress) {
        ModalBottomSheetProperties(shouldDismissOnBackPress = effectiveDismissOnBackPress)
    }
    val dragHandleContent: @Composable () -> Unit = remember(peekController, peekProgressProvider, dissolveProgress) {
        {
            Box(
                modifier = Modifier.graphicsLayer {
                    val peekVis = if (peekController != null) (1f - peekProgressProvider()).coerceIn(0f, 1f) else 1f
                    val dissolveVis = (1f - dissolveProgress.value).coerceIn(0f, 1f)
                    alpha = peekVis * dissolveVis
                },
            ) {
                BottomSheetDefaults.DragHandle()
            }
        }
    }
    val sheetBodyContent: @Composable ColumnScope.() -> Unit = {
        SheetEscapeDismissEffect(
            enabled = (dismissOnBackPress && dismissible) || backInterceptState.hasActiveInterceptor,
            onEscape = {
                if (!backInterceptState.popTop() && currentDismissOnBackPress && currentDismissible) {
                    animateDismiss(AperireSheetDismissStyle.Slide)
                }
            },
        )
        val body: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(contentHeightModifier)
                    .graphicsLayer {
                        val d = dissolveProgress.value
                        if (d > 0f) {
                            alpha = (1f - d).coerceIn(0f, 1f)
                            val scale = 1f - d * SHEET_DISSOLVE_SCALE_DROP
                            scaleX = scale
                            scaleY = scale
                            translationY = d * SHEET_DISSOLVE_SHIFT_Y.toPx()
                            transformOrigin = SHEET_DISSOLVE_TRANSFORM_ORIGIN
                        }
                    },
                content = content,
            )
        }
        if (peekController != null) {
            CompositionLocalProvider(
                LocalSheetBackInterceptState provides backInterceptState,
                LocalSheetContainerColor provides containerColor,
                LocalSheetDismissAction provides animateDismiss,
                LocalAperireSliderPeekController provides peekController,
                LocalAperireSliderPeekProgress provides peekProgressProvider,
                content = body,
            )
        } else {
            CompositionLocalProvider(
                LocalSheetBackInterceptState provides backInterceptState,
                LocalSheetContainerColor provides containerColor,
                LocalSheetDismissAction provides animateDismiss,
                content = body,
            )
        }
    }

    ModalBottomSheetHost(
        onDismissRequest = handleDismiss,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = containerColor,
        contentColor = resolvedContentColor,
        scrimColor = BottomSheetDefaults.ScrimColor,
        peekEnabled = peekController != null,
        peekProgressProvider = peekProgressProvider,
        dissolveProgressProvider = { dissolveProgress.value },
        dragHandle = dragHandleContent,
        properties = properties,
        content = sheetBodyContent,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModalBottomSheetHost(
    onDismissRequest: () -> Unit,
    sheetState: androidx.compose.material3.SheetState,
    containerColor: Color,
    contentColor: Color,
    scrimColor: Color,
    peekEnabled: Boolean,
    peekProgressProvider: () -> Float,
    dissolveProgressProvider: () -> Float,
    dragHandle: @Composable () -> Unit,
    properties: ModalBottomSheetProperties,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 将 peekProgressProvider() 与 dissolveProgressProvider() 的组合期读取隔离在最小宿主层，使内容子树在动画期免于重组。
    val peekVisibility = if (peekEnabled) (1f - peekProgressProvider()).coerceIn(0f, 1f) else 1f
    val dissolveVisibility = (1f - dissolveProgressProvider()).coerceIn(0f, 1f)
    val surfaceVisibility = peekVisibility * dissolveVisibility
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = AdaptiveBreakpoints.ModalSheetMaxWidth,
        shape = SheetShape,
        containerColor = containerColor.copy(alpha = containerColor.alpha * surfaceVisibility),
        contentColor = contentColor,
        scrimColor = scrimColor.copy(alpha = scrimColor.alpha * surfaceVisibility),
        dragHandle = dragHandle,
        contentWindowInsets = {
            BottomSheetDefaults.modalWindowInsets.union(
                WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal),
            )
        },
        properties = properties,
        content = content,
    )
}

@Composable
private fun SheetEscapeDismissEffect(
    enabled: Boolean,
    onEscape: () -> Unit,
) {
    val view = LocalView.current
    val currentOnEscape by rememberUpdatedState(onEscape)
    DisposableEffect(view, enabled) {
        val window = generateSequence<Any>(view) { (it as? View)?.parent }
            .firstNotNullOfOrNull { it as? DialogWindowProvider }
            ?.window
        val originalCallback = window?.callback
        if (!enabled || window == null || originalCallback == null) {
            onDispose {}
        } else {
            val wrappedCallback = object : Window.Callback by originalCallback {
                override fun dispatchKeyEvent(event: AndroidKeyEvent): Boolean {
                    if (event.keyCode == AndroidKeyEvent.KEYCODE_ESCAPE) {
                        if (window.superDispatchKeyEvent(event)) {
                            return true
                        }
                        if (event.action == AndroidKeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            currentOnEscape()
                        }
                        return true
                    }
                    return originalCallback.dispatchKeyEvent(event)
                }
            }
            window.callback = wrappedCallback
            onDispose {
                if (window.callback === wrappedCallback) {
                    window.callback = originalCallback
                }
            }
        }
    }
}

private fun resolveSheetContentHeightModifier(
    windowHeightPx: Int,
    density: Density,
    maxHeightFraction: Float,
    fixedHeightFraction: Float?,
): Modifier = when {
    fixedHeightFraction != null && windowHeightPx > 0 -> {
        val targetHeight = (with(density) { (windowHeightPx * fixedHeightFraction).toDp() } - SHEET_DRAG_HANDLE_HEIGHT)
            .coerceAtLeast(0.dp)
        Modifier.height(targetHeight)
    }
    fixedHeightFraction != null -> Modifier.fillMaxHeight(fixedHeightFraction)
    maxHeightFraction < 1f && windowHeightPx > 0 -> {
        val maxContentHeight = (with(density) { (windowHeightPx * maxHeightFraction).toDp() } - SHEET_DRAG_HANDLE_HEIGHT)
            .coerceAtLeast(0.dp)
        Modifier.heightIn(max = maxContentHeight)
    }
    else -> Modifier
}

@Composable
private fun rememberSliderPeekProgressProvider(
    peekController: AperireSliderPeekController?,
    label: String,
): () -> Float {
    if (peekController == null) return ZERO_PEEK_PROGRESS
    val peekProgressState = animateFloatAsState(
        targetValue = if (peekController.isPeeking) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = label,
    )
    return remember(peekProgressState) { { peekProgressState.value } }
}

private class SideSheetJobHolder {
    var snapBackJob: Job? = null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaptiveModalSideSheet(
    sideEdge: AperireAdaptiveSheetEdge,
    sideSheetWidth: Dp,
    dismissible: Boolean,
    dismissOnBackPress: Boolean,
    containerColor: Color,
    peekController: AperireSliderPeekController?,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isStartEdge = sideEdge == AperireAdaptiveSheetEdge.Start
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val sideDismissSign = if (isStartEdge == isLtr) -1f else 1f
    val dismissThresholdPx = with(density) { SHEET_DISMISS_DRAG_THRESHOLD.toPx() }
    val backShiftMaxPx = with(density) { SHEET_PREDICTIVE_BACK_SHIFT.toPx() }

    val currentDismissible by rememberUpdatedState(dismissible)
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val currentPeekController by rememberUpdatedState(peekController)
    val backInterceptState = remember { SheetBackInterceptState() }
    val effectiveDismissOnBackPress = dismissOnBackPress && !backInterceptState.hasActiveInterceptor

    // 0f = 完全展开，1f = 位于屏外；单一进度源驱动进出场与遮罩透明度
    val revealProgress = remember { Animatable(1f) }
    val dissolveProgress = remember { Animatable(0f) }
    val dragOffsetPxState = remember { mutableFloatStateOf(0f) }
    val jobHolder = remember { SideSheetJobHolder() }
    var isDismissing by remember { mutableStateOf(false) }
    val backProgressState = rememberPredictiveBackProgressState()
    val backProgressProvider = rememberLatchedBackProgress(
        progressState = backProgressState,
        visible = !isDismissing,
    )
    val peekProgressProvider = rememberSliderPeekProgressProvider(
        peekController = peekController,
        label = "side_sheet_slider_peek",
    )

    LaunchedEffect(Unit) {
        revealProgress.animateTo(
            targetValue = 0f,
            animationSpec = MotionTokens.SmoothPlacementFloat,
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            jobHolder.snapBackJob?.cancel()
            currentPeekController?.clear()
        }
    }

    val animateDismiss: (AperireSheetDismissStyle) -> Unit =
        remember(focusManager, keyboardController, scope, revealProgress, dissolveProgress) {
            { style ->
                if (currentDismissible && !isDismissing) {
                    isDismissing = true
                    jobHolder.snapBackJob?.cancel()
                    currentPeekController?.clear()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    scope.launch {
                        try {
                            when (style) {
                                AperireSheetDismissStyle.Slide -> revealProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = SHEET_EXIT_DURATION_MS,
                                        easing = MotionTokens.M3AccelerateEasing,
                                    ),
                                )
                                AperireSheetDismissStyle.Dissolve -> dissolveProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = SHEET_DISSOLVE_DURATION_MS,
                                        easing = MotionTokens.M3AccelerateEasing,
                                    ),
                                )
                            }
                        } finally {
                            currentOnDismiss()
                        }
                    }
                }
            }
        }

    ScopedNavigationBackHandler(
        progressState = backProgressState,
        isBackEnabled = dismissible && effectiveDismissOnBackPress && !isDismissing,
        onBackComplete = { animateDismiss(AperireSheetDismissStyle.Slide) },
    )

    val handleDragStopped: (Float) -> Unit = { directedVelocity ->
        if (currentDismissible &&
            (dragOffsetPxState.floatValue > dismissThresholdPx || directedVelocity > SHEET_DISMISS_VELOCITY_THRESHOLD)
        ) {
            animateDismiss(AperireSheetDismissStyle.Slide)
        } else {
            jobHolder.snapBackJob?.cancel()
            jobHolder.snapBackJob = scope.launch {
                animate(
                    initialValue = dragOffsetPxState.floatValue,
                    targetValue = 0f,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                ) { value, _ ->
                    dragOffsetPxState.floatValue = value
                }
            }
        }
    }

    val sheetShape = if (isStartEdge) SIDE_SHEET_START_SHAPE else SIDE_SHEET_END_SHAPE
    val sheetContentColor = contentColorFor(containerColor)
    val horizontalSide = if (isStartEdge) WindowInsetsSides.Start else WindowInsetsSides.End
    val outerSafeInsets = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .only(horizontalSide + WindowInsetsSides.Bottom)

    CompositionLocalProvider(
        LocalSheetBackInterceptState provides backInterceptState,
        LocalSheetContainerColor provides containerColor,
        LocalSheetDismissAction provides animateDismiss,
        LocalAperireSliderPeekController provides peekController,
        LocalAperireSliderPeekProgress provides peekProgressProvider,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .semantics { isTraversalGroup = true },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BottomSheetDefaults.ScrimColor)
                    .graphicsLayer {
                        val revealAlpha = (1f - revealProgress.value).coerceIn(0f, 1f)
                        val dissolveAlpha = (1f - dissolveProgress.value).coerceIn(0f, 1f)
                        val backFactor = 1f - backProgressProvider() * SHEET_BACK_SCRIM_ATTENUATION
                        val peekFactor = 1f - peekProgressProvider()
                        alpha = (revealAlpha * dissolveAlpha * backFactor * peekFactor).coerceIn(0f, 1f)
                    }
                    .then(
                        if (dismissible) {
                            Modifier.semantics {
                                onClick {
                                    animateDismiss(AperireSheetDismissStyle.Slide)
                                    true
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(animateDismiss) {
                        detectTapGestures { animateDismiss(AperireSheetDismissStyle.Slide) }
                    },
            )

            Box(
                modifier = Modifier
                    .align(if (isStartEdge) Alignment.CenterStart else Alignment.CenterEnd)
                    .imePadding()
                    .widthIn(max = sideSheetWidth)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .semantics { isTraversalGroup = true }
                    .graphicsLayer {
                        val slidePx = revealProgress.value * size.width
                        val totalShift = slidePx + dragOffsetPxState.floatValue + backProgressProvider() * backShiftMaxPx
                        translationX = totalShift * sideDismissSign
                        val d = dissolveProgress.value
                        if (d > 0f) {
                            alpha = (1f - d).coerceIn(0f, 1f)
                            val scale = 1f - d * SHEET_DISSOLVE_SCALE_DROP
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                    .draggable(
                        orientation = Orientation.Horizontal,
                        enabled = dismissible && !isDismissing,
                        state = rememberDraggableState { delta ->
                            dragOffsetPxState.floatValue =
                                (dragOffsetPxState.floatValue + delta * sideDismissSign).coerceAtLeast(0f)
                        },
                        onDragStarted = { jobHolder.snapBackJob?.cancel() },
                        onDragStopped = { velocity -> handleDragStopped(velocity * sideDismissSign) },
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    },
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
                        .background(containerColor),
                )

                CompositionLocalProvider(LocalContentColor provides sheetContentColor) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(sheetShape)
                            .windowInsetsPadding(WindowInsets.statusBars.union(outerSafeInsets))
                            .padding(vertical = SIDE_SHEET_VERTICAL_PADDING),
                        content = content,
                    )
                }
            }
        }
    }
}
