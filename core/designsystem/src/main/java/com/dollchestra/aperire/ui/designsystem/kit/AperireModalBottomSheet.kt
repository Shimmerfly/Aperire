package com.dollchestra.aperire.ui.designsystem.kit

import android.app.Dialog
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner

private val SHEET_DISMISS_DRAG_THRESHOLD = 72.dp
private val SHEET_PREDICTIVE_BACK_SHIFT = 48.dp
private val SHEET_SHADOW_ELEVATION = 8.dp
private val SHEET_DRAG_HANDLE_HEIGHT = 48.dp
private val SIDE_SHEET_CORNER_RADIUS = 16.dp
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
private const val SHEET_IME_PORTRAIT_FALLBACK_FRACTION = 0.30f
private const val SHEET_IME_LANDSCAPE_FALLBACK_FRACTION = 0.45f
private val SHEET_IME_MIN_RECORDABLE_HEIGHT = 120.dp
private const val SHEET_IME_SETTLE_DEBOUNCE_MS = 120L
private const val SHEET_IME_PREALLOCATE_TIMEOUT_MS = 380L
private const val SHEET_IME_RISING_SAFETY_TIMEOUT_MS = 760L
private val ZERO_PEEK_PROGRESS: () -> Float = { 0f }
private val ZERO_WINDOW_INSETS = WindowInsets(0, 0, 0, 0)

internal object SheetImeHeightMemory {
    private var portraitHeightPx: Int = 0
    private var landscapeHeightPx: Int = 0

    fun get(isLandscape: Boolean): Int = if (isLandscape) landscapeHeightPx else portraitHeightPx

    fun record(isLandscape: Boolean, heightPx: Int) {
        if (heightPx <= 0) return
        if (isLandscape) {
            landscapeHeightPx = heightPx
        } else {
            portraitHeightPx = heightPx
        }
    }

    internal fun resetForTest() {
        portraitHeightPx = 0
        landscapeHeightPx = 0
    }
}

private class DynamicBottomWindowInsets(
    private val bottomPxProvider: () -> Int,
) : WindowInsets {
    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getTop(density: Density): Int = 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getBottom(density: Density): Int = bottomPxProvider().coerceAtLeast(0)
}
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

private class SheetImeDismissHolder {
    var hide: () -> Unit = {}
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
 * - 底座双形态均统一接管并消费导航栏与软键盘（IME）安全边距，并保证返回分级顺序为
 *   「先收键盘 → 再退二级钻取栈 → 最后关抽屉」，内容子树无需重复追加 `navigationBarsPadding()` 或 `imePadding()`；
 * - 通过 [fixedHeightFraction]、[expectImeOnShow]、[peekController] 与 [dismissOnBackPress]
 *   向阅读器及详情页扩展定高、自动聚焦预占键盘高度（一次展开到位）、滑块透视预览与二级返回栈。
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
    expectImeOnShow: Boolean = false,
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
            expectImeOnShow = expectImeOnShow,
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
    expectImeOnShow: Boolean,
    containerColor: Color,
    peekController: AperireSliderPeekController?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentDismissible by rememberUpdatedState(dismissible)
    val currentDismissOnBackPress by rememberUpdatedState(dismissOnBackPress)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val scope = rememberCoroutineScope()
    val backInterceptState = remember { SheetBackInterceptState() }
    // 在独立 Dialog 子组合中同步回写 IME 可见性（仅在 0 <-> >0 布尔跳变时更新，避免键盘帧动画重组外层）。
    var isDialogImeVisible by remember { mutableStateOf(false) }
    val effectiveDismissOnBackPress =
        dismissOnBackPress && !backInterceptState.hasActiveInterceptor && !isDialogImeVisible
    var isDismissing by remember { mutableStateOf(false) }
    val dissolveProgress = remember { Animatable(0f) }
    val hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
    val preallocatedImeState = rememberSheetPreallocatedImeState(
        expectImeOnShow = expectImeOnShow,
        fixedHeightFraction = fixedHeightFraction,
        windowHeightPx = hostWindowHeightPx,
    )
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = EXPANDED_ONLY_SHEET_VALUES,
        confirmValueChange = { targetValue ->
            currentDismissible || targetValue != SheetValue.Hidden
        },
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
    val imeDismissHolder = remember { SheetImeDismissHolder() }
    val handleDismiss = remember(peekController, imeDismissHolder) {
        {
            if (currentDismissible && !isDismissing) {
                isDismissing = true
                peekController?.clear()
                imeDismissHolder.hide()
                currentOnDismissRequest()
            }
        }
    }
    val animateDismiss: (AperireSheetDismissStyle) -> Unit =
        remember(peekController, sheetState, scope, dissolveProgress, imeDismissHolder) {
            { style ->
                if (currentDismissible && !isDismissing) {
                    isDismissing = true
                    peekController?.clear()
                    imeDismissHolder.hide()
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
            StandardSheetDragHandle(
                peekEnabled = peekController != null,
                peekProgressProvider = peekProgressProvider,
                dissolveProgressProvider = { dissolveProgress.value },
            )
        }
    }
    val sheetBodyContent: @Composable ColumnScope.() -> Unit = {
        val hideDialogIme = rememberHideImeAction()
        SideEffect {
            imeDismissHolder.hide = hideDialogIme
        }
        DisposableEffect(hideDialogIme) {
            onDispose { hideDialogIme() }
        }

        val imeInsets = WindowInsets.ime
        val navInsets = WindowInsets.navigationBars
        val statusInsets = WindowInsets.statusBars
        val imeVisible = rememberIsImeVisible(imeInsets)
        SideEffect {
            if (isDialogImeVisible != imeVisible) {
                isDialogImeVisible = imeVisible
            }
        }
        SheetImeHeightSyncEffect(
            imeInsets = imeInsets,
            preallocatedState = preallocatedImeState,
        )

        SheetEscapeDismissEffect(
            enabled = imeVisible || (dismissOnBackPress && dismissible) || backInterceptState.hasActiveInterceptor,
            onEscape = {
                when {
                    imeVisible -> hideDialogIme()
                    backInterceptState.popTop() -> Unit
                    currentDismissOnBackPress && currentDismissible -> animateDismiss(AperireSheetDismissStyle.Slide)
                }
            },
        )
        SheetImeBackIntercept(
            imeVisible = imeVisible,
            enabled = !isDismissing,
            onHideIme = hideDialogIme,
        )

        SheetContentProviders(
            backInterceptState = backInterceptState,
            containerColor = containerColor,
            animateDismiss = animateDismiss,
            peekController = peekController,
            peekProgressProvider = peekProgressProvider,
        ) {
            NavigationBackScope(enabled = !imeVisible) {
                // 定高与限高必须施加在 content 内部而非 ModalBottomSheet.modifier 上，
                // 否则会覆盖其内部 draggableAnchors 读取到的父容器高度，导致贴底锚点错算。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sheetContentHeight(
                            windowHeightPx = hostWindowHeightPx,
                            maxHeightFraction = maxHeightFraction,
                            fixedHeightFraction = fixedHeightFraction,
                            imeInsets = imeInsets,
                            preallocatedImeInsets = preallocatedImeState.insets,
                            navInsets = navInsets,
                            statusInsets = statusInsets,
                        )
                        .sheetDissolveGraphicsLayer(dissolveProgress),
                    content = content,
                )
            }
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
        preallocatedImeInsets = preallocatedImeState.insets,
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
    preallocatedImeInsets: WindowInsets,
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
            BottomSheetDefaults.modalWindowInsets
                .union(WindowInsets.ime)
                .union(preallocatedImeInsets)
                .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
        },
        properties = properties,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandardSheetDragHandle(
    peekEnabled: Boolean,
    peekProgressProvider: () -> Float,
    dissolveProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.graphicsLayer {
            val peekVis = if (peekEnabled) (1f - peekProgressProvider()).coerceIn(0f, 1f) else 1f
            val dissolveVis = (1f - dissolveProgressProvider()).coerceIn(0f, 1f)
            alpha = peekVis * dissolveVis
        },
    ) {
        BottomSheetDefaults.DragHandle()
    }
}

@Composable
private fun rememberHideImeAction(): () -> Unit {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    return remember(focusManager, keyboardController) {
        {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
}

@Composable
private fun SheetImeBackIntercept(
    imeVisible: Boolean,
    enabled: Boolean,
    onHideIme: () -> Unit,
) {
    // IME 可见时暂停内容区二级返回处理器，确保返回优先级严格为：先收键盘 -> 再退钻取栈 -> 最后关抽屉。
    val imeBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = imeBackState,
        isBackEnabled = imeVisible && enabled,
        onBackComplete = onHideIme,
    )
}

@Composable
private fun SheetContentProviders(
    backInterceptState: SheetBackInterceptState,
    containerColor: Color,
    animateDismiss: (AperireSheetDismissStyle) -> Unit,
    peekController: AperireSliderPeekController?,
    peekProgressProvider: () -> Float,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSheetBackInterceptState provides backInterceptState,
        LocalSheetContainerColor provides containerColor,
        LocalSheetDismissAction provides animateDismiss,
        LocalAperireSliderPeekController provides peekController,
        LocalAperireSliderPeekProgress provides peekProgressProvider,
        content = content,
    )
}

@Composable
private fun rememberIsImeVisible(imeInsets: WindowInsets = WindowInsets.ime): Boolean {
    val density = LocalDensity.current
    val visibleState = remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    return visibleState.value
}

@Composable
private fun SheetEscapeDismissEffect(
    enabled: Boolean,
    onEscape: () -> Unit,
) {
    val view = LocalView.current
    val currentOnEscape by rememberUpdatedState(onEscape)
    DisposableEffect(view, enabled) {
        val window = view.findHostDialogWindow()
        val originalCallback = if (enabled) window?.callback else null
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

private fun View.findHostDialogWindow(): Window? =
    generateSequence<Any>(this) { (it as? View)?.parent }
        .firstNotNullOfOrNull { it as? DialogWindowProvider }
        ?.window
        ?: (findViewTreeNavigationEventDispatcherOwner() as? Dialog)?.window
        ?: (findViewTreeLifecycleOwner() as? Dialog)?.window

@Stable
private class SheetPreallocatedImeState(
    val enabled: Boolean,
    val isLandscape: Boolean,
    val animatable: Animatable<Float, *>,
    val insets: WindowInsets,
)

@Composable
private fun rememberSheetPreallocatedImeState(
    expectImeOnShow: Boolean,
    fixedHeightFraction: Float?,
    windowHeightPx: Int,
): SheetPreallocatedImeState {
    val enabled = expectImeOnShow && fixedHeightFraction == null
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val initialPx = remember(enabled, isLandscape, windowHeightPx) {
        if (enabled) resolvePredictedImeHeightPx(isLandscape, windowHeightPx) else 0
    }
    val animatable = remember { Animatable(initialPx.toFloat()) }
    val insets = remember(animatable) {
        DynamicBottomWindowInsets { animatable.value.roundToInt() }
    }
    return remember(enabled, isLandscape, animatable, insets) {
        SheetPreallocatedImeState(
            enabled = enabled,
            isLandscape = isLandscape,
            animatable = animatable,
            insets = insets,
        )
    }
}

private fun Modifier.sheetDissolveGraphicsLayer(
    dissolveProgress: Animatable<Float, *>,
): Modifier = graphicsLayer {
    val d = dissolveProgress.value
    if (d > 0f) {
        alpha = (1f - d).coerceIn(0f, 1f)
        val scale = 1f - d * SHEET_DISSOLVE_SCALE_DROP
        scaleX = scale
        scaleY = scale
        translationY = d * SHEET_DISSOLVE_SHIFT_Y.toPx()
        transformOrigin = SHEET_DISSOLVE_TRANSFORM_ORIGIN
    }
}

@Composable
private fun SheetImeHeightSyncEffect(
    imeInsets: WindowInsets,
    preallocatedState: SheetPreallocatedImeState,
) {
    val density = LocalDensity.current
    val minRecordablePx = with(density) { SHEET_IME_MIN_RECORDABLE_HEIGHT.roundToPx() }
    val isLandscape = preallocatedState.isLandscape
    val preallocateEnabled = preallocatedState.enabled
    val preallocatedImeAnim = preallocatedState.animatable

    // 观察所有抽屉内稳定后的真实 IME 高度并缓存，供后续 expectImeOnShow 抽屉首帧精确预占。
    LaunchedEffect(imeInsets, density, isLandscape, preallocateEnabled) {
        var preallocateReleased = !preallocateEnabled
        val releasePreallocate: suspend (liveImePx: Int) -> Unit = { liveImePx ->
            if (!preallocateReleased) {
                preallocateReleased = true
                if (liveImePx >= preallocatedImeAnim.value.roundToInt()) {
                    preallocatedImeAnim.snapTo(0f)
                } else {
                    preallocatedImeAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                    )
                }
            }
        }
        if (preallocateEnabled) {
            launch {
                delay(SHEET_IME_PREALLOCATE_TIMEOUT_MS)
                val liveImePx = imeInsets.getBottom(density)
                if (liveImePx <= 0) {
                    releasePreallocate(0)
                } else {
                    // Keyboard is already rising; allow it to finish settling instead of dropping mid-flight.
                    delay(SHEET_IME_RISING_SAFETY_TIMEOUT_MS - SHEET_IME_PREALLOCATE_TIMEOUT_MS)
                    releasePreallocate(imeInsets.getBottom(density))
                }
            }
        }
        snapshotFlow { imeInsets.getBottom(density) }
            .distinctUntilChanged()
            .collectLatest { imeBottomPx ->
                if (imeBottomPx >= minRecordablePx) {
                    delay(SHEET_IME_SETTLE_DEBOUNCE_MS)
                    SheetImeHeightMemory.record(isLandscape = isLandscape, heightPx = imeBottomPx)
                    releasePreallocate(imeBottomPx)
                }
            }
    }
}

private fun resolvePredictedImeHeightPx(
    isLandscape: Boolean,
    windowHeightPx: Int,
): Int {
    val cached = SheetImeHeightMemory.get(isLandscape)
    if (cached > 0) return cached
    if (windowHeightPx <= 0) return 0
    val fallbackFraction = if (isLandscape) {
        SHEET_IME_LANDSCAPE_FALLBACK_FRACTION
    } else {
        SHEET_IME_PORTRAIT_FALLBACK_FRACTION
    }
    return (windowHeightPx * fallbackFraction).roundToInt()
}

private fun Modifier.sheetContentHeight(
    windowHeightPx: Int,
    maxHeightFraction: Float,
    fixedHeightFraction: Float?,
    imeInsets: WindowInsets,
    preallocatedImeInsets: WindowInsets = ZERO_WINDOW_INSETS,
    navInsets: WindowInsets,
    statusInsets: WindowInsets,
): Modifier = when {
    fixedHeightFraction != null && windowHeightPx <= 0 -> fillMaxHeight(fixedHeightFraction)
    windowHeightPx <= 0 -> this
    else -> layout { measurable, constraints ->
        val dragHandlePx = SHEET_DRAG_HANDLE_HEIGHT.roundToPx()
        val imeBottomPx = maxOf(imeInsets.getBottom(this), preallocatedImeInsets.getBottom(this))
        val navBottomPx = navInsets.getBottom(this)
        val statusTopPx = statusInsets.getTop(this)
        val effectiveBottomPx = maxOf(imeBottomPx, navBottomPx)
        val extraImePx = (imeBottomPx - navBottomPx).coerceAtLeast(0)

        val childConstraints = if (fixedHeightFraction != null) {
            // 扣除超出导航栏的 IME 增量，保持定高抽屉总高与顶边位置恒定。
            val targetPx = ((windowHeightPx * fixedHeightFraction).roundToInt() - dragHandlePx - extraImePx)
                .coerceAtLeast(0)
                .coerceAtMost(constraints.maxHeight)
            constraints.copy(minHeight = targetPx, maxHeight = targetPx)
        } else {
            val nominalMaxPx = ((windowHeightPx * maxHeightFraction).roundToInt() - dragHandlePx)
                .coerceAtLeast(0)
            val availableAboveImePx = (windowHeightPx - statusTopPx - dragHandlePx - effectiveBottomPx)
                .coerceAtLeast(0)
            val maxPx = minOf(nominalMaxPx, availableAboveImePx)
                .coerceAtMost(constraints.maxHeight)
            constraints.copy(
                minHeight = constraints.minHeight.coerceAtMost(maxPx),
                maxHeight = maxPx,
            )
        }
        val placeable = measurable.measure(childConstraints)
        layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
        }
    }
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
    val imeVisible = rememberIsImeVisible()
    val effectiveDismissOnBackPress = dismissOnBackPress && !backInterceptState.hasActiveInterceptor && !imeVisible
    val hideSideSheetIme = rememberHideImeAction()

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
            hideSideSheetIme()
        }
    }

    val animateDismiss: (AperireSheetDismissStyle) -> Unit =
        remember(hideSideSheetIme, scope, revealProgress, dissolveProgress) {
            { style ->
                if (currentDismissible && !isDismissing) {
                    isDismissing = true
                    jobHolder.snapBackJob?.cancel()
                    currentPeekController?.clear()
                    hideSideSheetIme()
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

    SheetImeBackIntercept(
        imeVisible = imeVisible,
        enabled = !isDismissing,
        onHideIme = hideSideSheetIme,
    )
    ScopedNavigationBackHandler(
        progressState = backProgressState,
        isBackEnabled = dismissible && effectiveDismissOnBackPress && !isDismissing,
        onBackComplete = { animateDismiss(AperireSheetDismissStyle.Slide) },
    )

    val handleDragStopped: (Float) -> Unit = { directedVelocity ->
        val shouldDismiss = currentDismissible &&
            (dragOffsetPxState.floatValue > dismissThresholdPx || directedVelocity > SHEET_DISMISS_VELOCITY_THRESHOLD)
        if (shouldDismiss) {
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

    SheetContentProviders(
        backInterceptState = backInterceptState,
        containerColor = containerColor,
        animateDismiss = animateDismiss,
        peekController = peekController,
        peekProgressProvider = peekProgressProvider,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .semantics { isTraversalGroup = true },
        ) {
            SideSheetScrim(
                dismissible = dismissible,
                alphaProvider = {
                    val revealAlpha = (1f - revealProgress.value).coerceIn(0f, 1f)
                    val dissolveAlpha = (1f - dissolveProgress.value).coerceIn(0f, 1f)
                    val backFactor = 1f - backProgressProvider() * SHEET_BACK_SCRIM_ATTENUATION
                    val peekFactor = 1f - peekProgressProvider()
                    (revealAlpha * dissolveAlpha * backFactor * peekFactor).coerceIn(0f, 1f)
                },
                onDismiss = { animateDismiss(AperireSheetDismissStyle.Slide) },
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
                    NavigationBackScope(enabled = !imeVisible) {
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SideSheetScrim(
    dismissible: Boolean,
    alphaProvider: () -> Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BottomSheetDefaults.ScrimColor)
            .graphicsLayer { alpha = alphaProvider() }
            .then(
                if (dismissible) {
                    Modifier.semantics {
                        onClick {
                            onDismiss()
                            true
                        }
                    }
                } else {
                    Modifier
                }
            )
            .pointerInput(onDismiss) {
                detectTapGestures { onDismiss() }
            },
    )
}
