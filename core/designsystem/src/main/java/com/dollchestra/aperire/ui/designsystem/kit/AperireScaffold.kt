package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer

// region 1. 入口与契约

private const val SlotContent = 0
private const val SlotTopBar = 1
private const val SlotBottomBar = 2
private const val SlotSnackbar = 3
private const val SlotFab = 4
private const val SlotMorphingTitle = 5
private const val SlotExtendedHeader = 6

private val TopBarFadeInset = 8.dp
private val ExtendedHeaderFeatherBleed = 14.dp
private val ExtendedHeaderFadeInset = 4.dp
private val CollapsingTitleRange = 58.dp
private const val CollapsingTitleExpandedScale = 1.30f
private val DefaultTopBarHeight = 64.dp
private val DefaultExtendedHeaderHeight = 56.dp
private val CollapsingTitleExpandedSpacing = 12.dp
private val CollapsingTitlePlaceholderHeight = 52.dp
private val CollapsingTitleMaxHeight = 48.dp
private val NavigationIconReservedOffset = 56.dp
private val FabEdgeSpacing = 16.dp
private const val ExtendedHeaderDetectionTolerancePx = 2
private const val TopEdgeFadeMinAlpha = 0.001f

enum class AperireTopBarTier {
    Primary,
    Secondary,
}

val LocalMainSearchBar = compositionLocalOf<(@Composable () -> Unit)?> { null }
val LocalMainSearchAction = compositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * 可选顶栏前置动作槽位，由顶层导航容器按路由注入（例如设置子界面的全局云端下载进度图标）。
 */
val LocalScaffoldTopBarLeadingAction = compositionLocalOf<(@Composable RowScope.() -> Unit)?> { null }

/**
 * 嵌入双栏详情槽位时由宿主注入：自动隐藏冗余返回按钮并为主界面悬浮导航预留底部滚动空间。
 */
val LocalEmbeddedInDetailPane = compositionLocalOf { false }

private val LocalAperireTopBarHeightPxProvider = compositionLocalOf<(() -> Int)?> { null }

@Composable
private fun AperireTopBarTier.titleStyle(): TextStyle = when (this) {
    AperireTopBarTier.Primary -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
    AperireTopBarTier.Secondary -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
}

enum class AperireBottomInset {
    SystemBar,
    MainFloatingBar,
}

sealed interface AperireContentWidth {
    val maxWidthDp: Dp

    data object Readable : AperireContentWidth {
        override val maxWidthDp: Dp = AdaptiveBreakpoints.ReadableContentMaxWidth
    }

    data object Wide : AperireContentWidth {
        override val maxWidthDp: Dp = AdaptiveBreakpoints.WideContentMaxWidth
    }

    data object FullBleed : AperireContentWidth {
        override val maxWidthDp: Dp = Dp.Unspecified
    }

    data class Custom(override val maxWidthDp: Dp) : AperireContentWidth
}

object AperireScaffoldDefaults {
    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.canvasContainer

    val ContentHorizontalPadding: Dp = 16.dp
    val FeatherThreshold: Dp = 20.dp
}

private val TopBarContentSpacing: Dp = 8.dp
private val BottomContentSpacing: Dp = 32.dp
private val MainTabBottomContentSpacing: Dp = 16.dp
private val DefaultFeatherBleed: Dp = 20.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireScaffold(
    title: String,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    featherEnabled: Boolean = true,
    bottomInset: AperireBottomInset = AperireBottomInset.SystemBar,
    contentWidth: AperireContentWidth = AperireContentWidth.Readable,
    extendedHeader: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    contentHorizontalPadding: Dp = AperireScaffoldDefaults.ContentHorizontalPadding,
    contentTopSpacing: Dp = TopBarContentSpacing,
    contentBottomSpacing: Dp? = null,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    AperireScaffold(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        tier = tier,
        collapsingTitle = collapsingTitle,
        onBack = onBack,
        actions = actions,
        navigationIcon = navigationIcon,
        scrollBehavior = scrollBehavior,
        featherEnabled = featherEnabled,
        bottomInset = bottomInset,
        contentWidth = contentWidth,
        extendedHeader = extendedHeader,
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        contentHorizontalPadding = contentHorizontalPadding,
        contentTopSpacing = contentTopSpacing,
        contentBottomSpacing = contentBottomSpacing,
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@JvmName("AperireScaffoldWithComposableTitle")
@Composable
fun AperireScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    featherEnabled: Boolean = true,
    bottomInset: AperireBottomInset = AperireBottomInset.SystemBar,
    contentWidth: AperireContentWidth = AperireContentWidth.Readable,
    extendedHeader: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    contentHorizontalPadding: Dp = AperireScaffoldDefaults.ContentHorizontalPadding,
    contentTopSpacing: Dp = TopBarContentSpacing,
    contentBottomSpacing: Dp? = null,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    val containerColor = AperireScaffoldDefaults.containerColor
    val contentColor = contentColorFor(containerColor)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val initialWindowWidthPx = LocalWindowInfo.current.containerSize.width
    val isEmbeddedDetail = LocalEmbeddedInDetailPane.current
    val effectiveOnBack = if (isEmbeddedDetail) null else onBack
    val effectiveBottomInset = if (isEmbeddedDetail && bottomInset == AperireBottomInset.SystemBar) {
        AperireBottomInset.MainFloatingBar
    } else {
        bottomInset
    }

    val navigationBarsInsets = stableNavigationBarsInsets()
    val horizontalSafeInsets = navigationBarsInsets
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal)
    val horizontalSafePadding = horizontalSafeInsets.asPaddingValues()
    val safeLeftDp = horizontalSafePadding.calculateLeftPadding(LayoutDirection.Ltr)
    val safeRightDp = horizontalSafePadding.calculateRightPadding(LayoutDirection.Ltr)
    val safeStartDp = if (layoutDirection == LayoutDirection.Ltr) safeLeftDp else safeRightDp
    val safeEndDp = if (layoutDirection == LayoutDirection.Ltr) safeRightDp else safeLeftDp
    val navBarsBottom = navigationBarsInsets.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val topBarInsetTop = stableStatusBarsTopInsets().asPaddingValues().calculateTopPadding()
    val estimatedTopBarHeightDp = topBarInsetTop + DefaultTopBarHeight
    val resolvedBottomBase = when (effectiveBottomInset) {
        AperireBottomInset.SystemBar -> navBarsBottom
        AperireBottomInset.MainFloatingBar -> AperireDockMetrics.resolveBottomOffset(
            navigationBarBottom = navBarsBottom,
            mandatoryGesturesBottom = mandatoryGesturesBottom,
        ) + AperireDockMetrics.Height + AperireDockMetrics.ContentGap
    }
    val resolvedBottomSpacing = contentBottomSpacing ?: when (effectiveBottomInset) {
        AperireBottomInset.SystemBar -> BottomContentSpacing
        AperireBottomInset.MainFloatingBar -> MainTabBottomContentSpacing
    }
    val collapsingHeaderDp = if (collapsingTitle) CollapsingTitlePlaceholderHeight else 0.dp
    val hasExtendedHeader = extendedHeader != null
    val hasExtendedHeaderState = rememberUpdatedState(hasExtendedHeader)

    val measuredScaffoldWidthPx = remember { mutableIntStateOf(initialWindowWidthPx) }
    val measuredTopBarHeightPx = remember {
        mutableIntStateOf(with(density) { estimatedTopBarHeightDp.roundToPx() })
    }
    val topBarHeightPxProvider = remember { { measuredTopBarHeightPx.intValue } }

    val measuredExtendedHeaderPx = remember {
        mutableIntStateOf(
            if (hasExtendedHeader) with(density) { DefaultExtendedHeaderHeight.roundToPx() } else 0
        )
    }
    val measuredBottomBarHeightPx = remember { mutableIntStateOf(0) }

    val pageContentPadding = remember {
        DynamicScaffoldPaddingValues(
            density = density,
            horizontal = contentHorizontalPadding,
            maxContentWidthDp = contentWidth.maxWidthDp,
            safeLeftDp = safeLeftDp,
            safeRightDp = safeRightDp,
            scaffoldWidthPxProvider = { measuredScaffoldWidthPx.intValue },
            topBarHeightPxProvider = { measuredTopBarHeightPx.intValue },
            extendedHeaderHeightPxProvider = {
                if (hasExtendedHeaderState.value) measuredExtendedHeaderPx.intValue else 0
            },
            bottomBarHeightPxProvider = { measuredBottomBarHeightPx.intValue },
            collapsingHeaderDp = collapsingHeaderDp,
            contentTopSpacing = contentTopSpacing,
            bottomBaseDp = resolvedBottomBase,
            bottomSpacingDp = resolvedBottomSpacing,
        )
    }
    SideEffect {
        pageContentPadding.update(
            density = density,
            horizontal = contentHorizontalPadding,
            maxContentWidthDp = contentWidth.maxWidthDp,
            safeLeftDp = safeLeftDp,
            safeRightDp = safeRightDp,
            collapsingHeaderDp = collapsingHeaderDp,
            contentTopSpacing = contentTopSpacing,
            bottomBaseDp = resolvedBottomBase,
            bottomSpacingDp = resolvedBottomSpacing,
        )
    }

    val needsVisualScroll = featherEnabled || collapsingTitle || hasExtendedHeader
    val effectiveScrollBehavior = scrollBehavior ?: if (needsVisualScroll) {
        TopAppBarDefaults.pinnedScrollBehavior()
    } else {
        null
    }
    val baseScaffoldModifier = modifier
        .fillMaxSize()
        .background(containerColor)
        .onSizeChanged { size ->
            if (size.width > 0 && measuredScaffoldWidthPx.intValue != size.width) {
                measuredScaffoldWidthPx.intValue = size.width
            }
        }
    val scaffoldModifier = if (effectiveScrollBehavior != null) {
        val clampedScrollConnection = remember(effectiveScrollBehavior) {
            effectiveScrollBehavior.clampedNestedScrollConnection()
        }
        baseScaffoldModifier.nestedScroll(clampedScrollConnection)
    } else {
        baseScaffoldModifier
    }

    CompositionLocalProvider(
        LocalContentColor provides contentColor,
        LocalAperireTopBarHeightPxProvider provides topBarHeightPxProvider,
    ) {
        Layout(
            modifier = scaffoldModifier,
            contents = listOf(
                {
                    val contentModifier = if (featherEnabled && effectiveScrollBehavior != null) {
                        val collapseRangePx = if (collapsingTitle) {
                            with(density) { CollapsingTitlePlaceholderHeight.toPx() }
                        } else {
                            0f
                        }
                        val fadeScrollOffsetProvider = remember(effectiveScrollBehavior, collapseRangePx) {
                            { -(effectiveScrollBehavior.state.contentOffset) - collapseRangePx }
                        }
                        val fadeHeaderHeightProvider = remember(hasExtendedHeader) {
                            {
                                val baseTopPx = measuredTopBarHeightPx.intValue
                                if (hasExtendedHeader) baseTopPx + measuredExtendedHeaderPx.intValue else baseTopPx
                            }
                        }
                        Modifier
                            .fillMaxSize()
                            .aperireTopEdgeFade(
                                scrollOffsetPxProvider = fadeScrollOffsetProvider,
                                headerHeightPxProvider = fadeHeaderHeightProvider,
                                topBarHeightPxProvider = topBarHeightPxProvider,
                            )
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(modifier = contentModifier) {
                        content(pageContentPadding)
                    }
                },
                {
                    val mainTab = bottomInset == AperireBottomInset.MainFloatingBar && !isEmbeddedDetail
                    val searchBar = if (mainTab) LocalMainSearchBar.current else null
                    val topModifier = Modifier.fillMaxWidth().onSizeChanged { size ->
                        if (measuredTopBarHeightPx.intValue != size.height) {
                            measuredTopBarHeightPx.intValue = size.height
                        }
                    }
                    val regularBar: @Composable (Modifier) -> Unit = { barModifier ->
                        AperireTopAppBar(
                            title = if (collapsingTitle) ({}) else title,
                            tier = tier,
                            onBack = effectiveOnBack,
                            navigationIcon = navigationIcon,
                            actions = {
                                if (mainTab) LocalMainSearchAction.current?.invoke()
                                LocalScaffoldTopBarLeadingAction.current?.invoke(this)
                                actions()
                            },
                            scrollBehavior = effectiveScrollBehavior,
                            modifier = barModifier,
                        )
                    }
                    if (!mainTab) {
                        regularBar(topModifier)
                    } else {
                        AnimatedContent(
                            targetState = searchBar,
                            contentKey = { it != null },
                            modifier = topModifier.clipToBounds(),
                            contentAlignment = Alignment.TopCenter,
                            transitionSpec = {
                                val opening = targetState != null
                                ContentTransform(
                                    targetContentEnter = if (opening) {
                                        slideInVertically(MotionTokens.ExpressiveCollapseIntOffset) { -it }
                                    } else EnterTransition.None,
                                    initialContentExit = if (opening) ExitTransition.None else {
                                        slideOutVertically(MotionTokens.ExpressiveCollapseIntOffset) { -it }
                                    },
                                    targetContentZIndex = if (opening) 1f else 0f,
                                    sizeTransform = null,
                                )
                            },
                            label = "main_top_search",
                        ) { field ->
                            if (field == null) {
                                regularBar(Modifier.fillMaxWidth())
                            } else {
                                Box(Modifier.padding(start = safeStartDp, end = safeEndDp, top = topBarInsetTop)) {
                                    field()
                                }
                            }
                        }
                    }
                },
                {
                    Box(
                        modifier = Modifier.onSizeChanged { size ->
                            if (measuredBottomBarHeightPx.intValue != size.height) {
                                measuredBottomBarHeightPx.intValue = size.height
                            }
                        }
                    ) {
                        bottomBar()
                    }
                },
                { snackbarHost() },
                { floatingActionButton() },
                {
                    if (collapsingTitle && effectiveScrollBehavior != null) {
                        val centeredHorizontalDp = resolveCenteredHorizontalPaddingDp(
                            maxContentWidthDp = contentWidth.maxWidthDp,
                            horizontal = contentHorizontalPadding,
                            scaffoldWidthPx = measuredScaffoldWidthPx.intValue,
                            density = density,
                            safeLeftDp = safeLeftDp,
                            safeRightDp = safeRightDp,
                        )
                        val expandedStartPaddingDp = maxOf(
                            safeStartDp + centeredHorizontalDp,
                            safeStartDp + AperireScaffoldDefaults.ContentHorizontalPadding,
                        )
                        CollapsingMorphingTitle(
                            title = title,
                            scrollBehavior = effectiveScrollBehavior,
                            hasNavigationIcon = navigationIcon != null || effectiveOnBack != null,
                            topBarInsetTop = topBarInsetTop,
                            safeStartPadding = safeStartDp,
                            safeEndPadding = safeEndDp,
                            expandedStartPadding = expandedStartPaddingDp,
                            topBarHeightPxProvider = topBarHeightPxProvider,
                            titleStyle = tier.titleStyle(),
                        )
                    }
                },
                {
                    if (extendedHeader != null && effectiveScrollBehavior != null) {
                        val placeholderHeightPx = with(density) { CollapsingTitlePlaceholderHeight.toPx() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = safeStartDp, end = safeEndDp)
                                .onSizeChanged { size ->
                                    if (measuredExtendedHeaderPx.intValue != size.height) {
                                        measuredExtendedHeaderPx.intValue = size.height
                                    }
                                }
                                .graphicsLayer {
                                    val topBarHeightPx = topBarHeightPxProvider().toFloat()
                                    val startYPx = topBarHeightPx + (if (collapsingTitle) placeholderHeightPx else 0f)
                                    val scrollOffset = (-effectiveScrollBehavior.state.contentOffset).coerceAtLeast(0f)
                                    translationY = (startYPx - scrollOffset).coerceAtLeast(topBarHeightPx)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            extendedHeader()
                        }
                    }
                },
            ),
        ) { measurables, constraints ->
            val layoutWidth = constraints.maxWidth
            val layoutHeight = constraints.maxHeight
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

            val contentMeasurables = measurables[SlotContent]
            val topBarMeasurables = measurables[SlotTopBar]
            val bottomBarMeasurables = measurables[SlotBottomBar]
            val snackbarMeasurables = measurables[SlotSnackbar]
            val fabMeasurables = measurables[SlotFab]
            val morphingTitleMeasurables = measurables[SlotMorphingTitle]
            val extendedHeaderMeasurables = measurables[SlotExtendedHeader]

            val topBarPlaceables = topBarMeasurables.map { it.measure(looseConstraints) }
            val extendedHeaderPlaceables = extendedHeaderMeasurables.map { it.measure(looseConstraints) }
            val bottomBarPlaceables = bottomBarMeasurables.map { it.measure(looseConstraints) }
            val bottomBarHeight = bottomBarPlaceables.maxOfOrNull { it.height } ?: 0

            val fabPlaceables = fabMeasurables.map { it.measure(looseConstraints) }
            val fabWidth = fabPlaceables.maxOfOrNull { it.width } ?: 0
            val fabHeight = fabPlaceables.maxOfOrNull { it.height } ?: 0

            val morphingTitlePlaceables = morphingTitleMeasurables.map { it.measure(looseConstraints) }

            val leftInsetPx = horizontalSafeInsets.getLeft(this, layoutDirection)
            val rightInsetPx = horizontalSafeInsets.getRight(this, layoutDirection)
            val systemBottomPx = navigationBarsInsets.getBottom(this)
            val fabSpacingPx = FabEdgeSpacing.roundToPx()

            val snackbarPlaceables = snackbarMeasurables.map {
                it.measure(
                    looseConstraints.copy(
                        maxWidth = (looseConstraints.maxWidth - leftInsetPx - rightInsetPx).coerceAtLeast(0),
                    )
                )
            }
            val snackbarWidth = snackbarPlaceables.maxOfOrNull { it.width } ?: 0
            val snackbarHeight = snackbarPlaceables.maxOfOrNull { it.height } ?: 0

            val contentPlaceables = contentMeasurables.map { it.measure(constraints) }

            val fabBottomBasePx = when (effectiveBottomInset) {
                AperireBottomInset.SystemBar -> systemBottomPx
                AperireBottomInset.MainFloatingBar -> resolvedBottomBase.roundToPx()
            }
            val fabOffsetFromBottom = if (fabHeight > 0) {
                if (bottomBarHeight > 0) {
                    bottomBarHeight + fabSpacingPx
                } else {
                    fabBottomBasePx + fabSpacingPx
                }
            } else {
                0
            }

            val snackbarOffsetFromBottom = if (snackbarHeight > 0) {
                when {
                    fabHeight > 0 -> fabOffsetFromBottom + fabHeight + fabSpacingPx
                    bottomBarHeight > 0 -> bottomBarHeight + fabSpacingPx
                    effectiveBottomInset == AperireBottomInset.MainFloatingBar -> resolvedBottomBase.roundToPx()
                    else -> systemBottomPx + fabSpacingPx
                }
            } else {
                0
            }

            layout(layoutWidth, layoutHeight) {
                contentPlaceables.forEach { it.place(0, 0) }
                extendedHeaderPlaceables.forEach { it.place(0, 0) }
                morphingTitlePlaceables.forEach { it.place(0, 0) }
                topBarPlaceables.forEach { it.place(0, 0) }
                bottomBarPlaceables.forEach { it.place(0, layoutHeight - bottomBarHeight) }

                if (snackbarHeight > 0) {
                    val snackbarX = leftInsetPx + ((layoutWidth - leftInsetPx - rightInsetPx - snackbarWidth) / 2).coerceAtLeast(0)
                    snackbarPlaceables.forEach {
                        it.place(snackbarX, layoutHeight - snackbarOffsetFromBottom - snackbarHeight)
                    }
                }

                if (fabHeight > 0) {
                    val fabX = if (layoutDirection == LayoutDirection.Ltr) {
                        layoutWidth - fabSpacingPx - rightInsetPx - fabWidth
                    } else {
                        fabSpacingPx + leftInsetPx
                    }
                    fabPlaceables.forEach {
                        it.place(fabX, layoutHeight - fabOffsetFromBottom - fabHeight)
                    }
                }
            }
        }
    }
}

// endregion

// region 2. 顶缘溶解遮罩与滚动工具

fun LazyListState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()

fun LazyGridState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()

/**
 * 滚动内容顶缘 Alpha 溶解修饰符：仅对可滚动内容层执行 [BlendMode.DstOut] 顶缘渐变擦除，
 * 不覆盖底层画布与氛围光影；静止于顶部时保持 [CompositingStrategy.Auto] 零离屏开销。
 */
@Composable
fun Modifier.aperireTopEdgeFade(
    scrollOffsetPxProvider: () -> Float,
    headerHeightPxProvider: (() -> Int)? = null,
    topBarHeightPxProvider: (() -> Int)? = null,
): Modifier {
    val defaultTopBarHeightPxProvider = LocalAperireTopBarHeightPxProvider.current
    val resolvedHeaderHeightPxProvider = headerHeightPxProvider ?: defaultTopBarHeightPxProvider ?: { 0 }
    val resolvedTopBarHeightPxProvider = topBarHeightPxProvider ?: defaultTopBarHeightPxProvider ?: resolvedHeaderHeightPxProvider
    val currentScrollOffsetPxProvider by rememberUpdatedState(scrollOffsetPxProvider)
    val density = LocalDensity.current
    val thresholdPx = with(density) { AperireScaffoldDefaults.FeatherThreshold.toPx() }

    return this
        .graphicsLayer {
            val alpha = resolveTopEdgeFadeAlpha(
                enabled = true,
                scrollOffsetPx = currentScrollOffsetPxProvider(),
                thresholdPx = thresholdPx,
            )
            // 仅在真正执行 DstOut 擦除的帧启用离屏合成，静止顶部零 FBO 分配。
            compositingStrategy = if (alpha > TopEdgeFadeMinAlpha) {
                CompositingStrategy.Offscreen
            } else {
                CompositingStrategy.Auto
            }
        }
        .drawWithCache {
            val headerHeightPx = resolvedHeaderHeightPxProvider()
            val topBarHeightPx = resolvedTopBarHeightPxProvider()
            if (headerHeightPx <= 0) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }

            val hasExtendedHeader = headerHeightPx > topBarHeightPx + ExtendedHeaderDetectionTolerancePx
            val fadeInsetPx = if (hasExtendedHeader) {
                ExtendedHeaderFadeInset.toPx()
            } else {
                TopBarFadeInset.toPx()
            }
            val fadeStartPx = (headerHeightPx.toFloat() - fadeInsetPx).coerceAtLeast(0f)
            val effectiveBleedPx = if (hasExtendedHeader) {
                minOf(DefaultFeatherBleed.toPx(), ExtendedHeaderFeatherBleed.toPx())
            } else {
                DefaultFeatherBleed.toPx()
            }
            val fadeEndPx = (headerHeightPx.toFloat() + effectiveBleedPx)
                .coerceAtLeast(fadeStartPx + 1f)
            val startFraction = (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f)
            val span = 1f - startFraction

            val eraseBrush = Brush.verticalGradient(
                0.00f to Color.Black,
                startFraction to Color.Black,
                (startFraction + span * 0.38f) to Color.Black.copy(alpha = 0.78f),
                (startFraction + span * 0.72f) to Color.Black.copy(alpha = 0.32f),
                1.00f to Color.Transparent,
                startY = 0f,
                endY = fadeEndPx,
            )
            val rectSize = Size(size.width, fadeEndPx)

            onDrawWithContent {
                drawContent()
                val alpha = resolveTopEdgeFadeAlpha(
                    enabled = true,
                    scrollOffsetPx = currentScrollOffsetPxProvider(),
                    thresholdPx = thresholdPx,
                )
                if (alpha > TopEdgeFadeMinAlpha) {
                    drawRect(
                        brush = eraseBrush,
                        size = rectSize,
                        alpha = alpha,
                        blendMode = BlendMode.DstOut,
                    )
                }
            }
        }
}

internal fun resolveTopEdgeFadeAlpha(
    enabled: Boolean,
    scrollOffsetPx: Float,
    thresholdPx: Float,
): Float {
    if (!enabled) return 0f
    return when {
        thresholdPx > 0f -> (scrollOffsetPx / thresholdPx).coerceIn(0f, 1f)
        scrollOffsetPx > 0f -> 1f
        else -> 0f
    }
}

/**
 * 约束 [TopAppBarScrollBehavior.state] 的 `contentOffset <= 0f`，防止嵌套的下拉刷新或越界手势
 * 消费正向位移后产生无法经 NestedScroll 归零的正漂移。
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun TopAppBarScrollBehavior.clampedNestedScrollConnection(): NestedScrollConnection {
    val delegate = nestedScrollConnection
    return object : NestedScrollConnection {
        private fun clampContentOffset() {
            if (state.contentOffset > 0f) {
                state.contentOffset = 0f
            }
        }

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val consumed = delegate.onPreScroll(available, source)
            clampContentOffset()
            return consumed
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            val result = delegate.onPostScroll(consumed, available, source)
            clampContentOffset()
            return result
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val consumed = delegate.onPreFling(available)
            clampContentOffset()
            return consumed
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val result = delegate.onPostFling(consumed, available)
            clampContentOffset()
            return result
        }
    }
}

// endregion

// region 3. 顶栏与折叠标题内部实现

@Stable
private class DynamicScaffoldPaddingValues(
    density: Density,
    horizontal: Dp,
    maxContentWidthDp: Dp,
    safeLeftDp: Dp,
    safeRightDp: Dp,
    private val scaffoldWidthPxProvider: () -> Int,
    private val topBarHeightPxProvider: () -> Int,
    private val extendedHeaderHeightPxProvider: () -> Int,
    private val bottomBarHeightPxProvider: () -> Int,
    collapsingHeaderDp: Dp,
    contentTopSpacing: Dp,
    bottomBaseDp: Dp,
    bottomSpacingDp: Dp,
) : PaddingValues {
    private var density by mutableStateOf(density)
    private var horizontal by mutableStateOf(horizontal)
    private var maxContentWidthDp by mutableStateOf(maxContentWidthDp)
    private var safeLeftDp by mutableStateOf(safeLeftDp)
    private var safeRightDp by mutableStateOf(safeRightDp)
    private var collapsingHeaderDp by mutableStateOf(collapsingHeaderDp)
    private var contentTopSpacing by mutableStateOf(contentTopSpacing)
    private var bottomBaseDp by mutableStateOf(bottomBaseDp)
    private var bottomSpacingDp by mutableStateOf(bottomSpacingDp)

    fun update(
        density: Density,
        horizontal: Dp,
        maxContentWidthDp: Dp,
        safeLeftDp: Dp,
        safeRightDp: Dp,
        collapsingHeaderDp: Dp,
        contentTopSpacing: Dp,
        bottomBaseDp: Dp,
        bottomSpacingDp: Dp,
    ) {
        if (this.density != density) this.density = density
        if (this.horizontal != horizontal) this.horizontal = horizontal
        if (this.maxContentWidthDp != maxContentWidthDp) this.maxContentWidthDp = maxContentWidthDp
        if (this.safeLeftDp != safeLeftDp) this.safeLeftDp = safeLeftDp
        if (this.safeRightDp != safeRightDp) this.safeRightDp = safeRightDp
        if (this.collapsingHeaderDp != collapsingHeaderDp) this.collapsingHeaderDp = collapsingHeaderDp
        if (this.contentTopSpacing != contentTopSpacing) this.contentTopSpacing = contentTopSpacing
        if (this.bottomBaseDp != bottomBaseDp) this.bottomBaseDp = bottomBaseDp
        if (this.bottomSpacingDp != bottomSpacingDp) this.bottomSpacingDp = bottomSpacingDp
    }

    private fun resolveCenteredHorizontalPadding(): Dp = resolveCenteredHorizontalPaddingDp(
        maxContentWidthDp = maxContentWidthDp,
        horizontal = horizontal,
        scaffoldWidthPx = scaffoldWidthPxProvider(),
        density = density,
        safeLeftDp = safeLeftDp,
        safeRightDp = safeRightDp,
    )

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        safeLeftDp + resolveCenteredHorizontalPadding()

    override fun calculateTopPadding(): Dp = with(density) {
        topBarHeightPxProvider().toDp() +
            collapsingHeaderDp +
            extendedHeaderHeightPxProvider().toDp() +
            contentTopSpacing
    }

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        safeRightDp + resolveCenteredHorizontalPadding()

    override fun calculateBottomPadding(): Dp = with(density) {
        maxOf(bottomBarHeightPxProvider().toDp(), bottomBaseDp) + bottomSpacingDp
    }
}

private fun resolveCenteredHorizontalPaddingDp(
    maxContentWidthDp: Dp,
    horizontal: Dp,
    scaffoldWidthPx: Int,
    density: Density,
    safeLeftDp: Dp,
    safeRightDp: Dp,
): Dp {
    if (maxContentWidthDp == Dp.Unspecified || scaffoldWidthPx <= 0) return horizontal
    val safeWidthDp = with(density) { scaffoldWidthPx.toDp() } - safeLeftDp - safeRightDp
    return ((safeWidthDp - maxContentWidthDp) / 2f).coerceAtLeast(horizontal)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AperireTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val resolvedColors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val resolvedNavigationIcon: @Composable () -> Unit = when {
        navigationIcon != null -> navigationIcon
        onBack != null -> {
            {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        }
        else -> { {} }
    }

    TopAppBar(
        title = {
            ProvideTextStyle(value = tier.titleStyle()) {
                title()
            }
        },
        navigationIcon = resolvedNavigationIcon,
        actions = actions,
        windowInsets = stableStatusBarsTopInsets()
            .union(
                stableNavigationBarsInsets()
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal)
            ),
        scrollBehavior = scrollBehavior,
        colors = resolvedColors,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun stableNavigationBarsInsets(): WindowInsets = WindowInsets.navigationBarsIgnoringVisibility

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun stableStatusBarsTopInsets(): WindowInsets =
    WindowInsets.statusBarsIgnoringVisibility.only(WindowInsetsSides.Top)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsingMorphingTitle(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    hasNavigationIcon: Boolean,
    topBarInsetTop: Dp,
    safeStartPadding: Dp,
    safeEndPadding: Dp,
    expandedStartPadding: Dp,
    topBarHeightPxProvider: () -> Int,
    titleStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val rangePx = with(density) { CollapsingTitleRange.toPx() }
    val titleHorizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding
    val startXPx = with(density) { expandedStartPadding.toPx() }
    val collapsedStartDp = safeStartPadding + if (hasNavigationIcon) NavigationIconReservedOffset else titleHorizontalPadding
    val endXPx = with(density) { collapsedStartDp.toPx() }
    val expandedSpacingPx = with(density) { CollapsingTitleExpandedSpacing.toPx() }
    val topBarInsetTopPx = with(density) { topBarInsetTop.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .layout { measurable, constraints ->
                val layoutWidth = constraints.maxWidth
                val startMarginPx = expandedStartPadding.roundToPx()
                val endMarginPx = (safeEndPadding + titleHorizontalPadding).roundToPx()
                val maxTitleWidthPx = ((layoutWidth - startMarginPx - endMarginPx) / CollapsingTitleExpandedScale)
                    .toInt()
                    .coerceAtLeast(0)
                val maxTitleHeightPx = minOf(CollapsingTitleMaxHeight.roundToPx(), constraints.maxHeight)
                    .coerceAtLeast(0)
                val titleConstraints = constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxWidth = maxTitleWidthPx,
                    maxHeight = maxTitleHeightPx,
                )
                val placeable = measurable.measure(titleConstraints)

                layout(layoutWidth, placeable.height) {
                    val x = if (isLtr) 0 else layoutWidth - placeable.width
                    placeable.place(x, 0)
                }
            }
            .graphicsLayer {
                val measuredTotalTopBarPx = topBarHeightPxProvider().toFloat()
                val barContentHeightPx = (measuredTotalTopBarPx - topBarInsetTopPx)
                    .coerceAtLeast(DefaultTopBarHeight.toPx())
                val startYPx = measuredTotalTopBarPx + expandedSpacingPx

                val scrollOffset = (-scrollBehavior.state.contentOffset).coerceAtLeast(0f)
                val progress = (scrollOffset / rangePx).coerceIn(0f, 1f)

                val centeredOffsetPx = ((barContentHeightPx - size.height) / 2f).coerceAtLeast(0f)
                val endYPx = topBarInsetTopPx + centeredOffsetPx

                val currentStartX = if (isLtr) startXPx else -startXPx
                val currentEndX = if (isLtr) endXPx else -endXPx

                translationX = currentStartX + (currentEndX - currentStartX) * progress
                translationY = startYPx - (startYPx - endYPx) * progress
                val scale = 1f + (CollapsingTitleExpandedScale - 1f) * (1f - progress)
                scaleX = scale
                scaleY = scale
                transformOrigin = if (isLtr) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
            }
    ) {
        ProvideTextStyle(value = titleStyle) {
            title()
        }
    }
}

// endregion

@Preview(name = "AperireScaffold - Light", showBackground = true)
@Composable
private fun AperireScaffoldPreview() {
    AperireTheme {
        AperireScaffold(
            title = "外观与排版",
            collapsingTitle = true,
            onBack = {},
            actions = {
                IconButton(onClick = {}) {
                    Icon(AperireIcons.MoreVert, contentDescription = null)
                }
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                AperireSectionHeader("阅读器偏好")
            }
        }
    }
}

@Preview(name = "AperireScaffold - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AperireScaffoldDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AperireScaffold(
            title = "阅读数据与偏好",
            collapsingTitle = true,
            onBack = {}
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                AperireSectionHeader("字体设置")
            }
        }
    }
}
