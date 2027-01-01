package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp as lerpTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.blur.aperireBackdropLayer
import com.dollchestra.aperire.ui.designsystem.blur.aperireTopBarBlur
import com.dollchestra.aperire.ui.designsystem.blur.rememberAperireBlurBackdrop
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import kotlin.math.roundToInt

// region 1. 入口与契约

private const val SlotContent = 0
private const val SlotTopBar = 1
private const val SlotBottomBar = 2
private const val SlotSnackbar = 3
private const val SlotFab = 4
private const val SlotExtendedHeader = 5

private val DefaultTopBarHeight = 64.dp
private val DefaultExtendedHeaderHeight = 56.dp
private val FabEdgeSpacing = 16.dp

enum class AperireTopBarTier {
    Primary,
    Secondary,
}

val LocalTitleMenuAnchor = compositionLocalOf { true }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireScaffold(
    title: String,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = true,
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
    AperireScaffoldImpl(
        titleText = title,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        tier = tier,
        collapsingTitle = collapsingTitle && title.isNotBlank(),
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
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@JvmName("AperireScaffoldWithComposableTitle")
@Composable
fun AperireScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = true,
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
    AperireScaffoldImpl(
        titleText = null,
        title = title,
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
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AperireScaffoldImpl(
    titleText: String?,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = true,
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
    val initialWindowWidthPx = LocalWindowInfo.current.containerSize.width
    val isEmbeddedDetail = LocalEmbeddedInDetailPane.current
    val effectiveOnBack = if (isEmbeddedDetail) null else onBack
    val effectiveBottomInset = resolveEffectiveBottomInset(isEmbeddedDetail, bottomInset)
    val safeMetrics = rememberScaffoldSafeMetrics(effectiveBottomInset, contentBottomSpacing)
    val hasExtendedHeader = extendedHeader != null
    val hasExtendedHeaderState = rememberUpdatedState(hasExtendedHeader)

    val measuredScaffoldWidthPx = remember { mutableIntStateOf(initialWindowWidthPx) }
    val estimatedHeaderDp = safeMetrics.topBarInsetTop + DefaultTopBarHeight +
        if (hasExtendedHeader) DefaultExtendedHeaderHeight else 0.dp
    val measuredTopBarHeightPx = remember {
        mutableIntStateOf(with(density) { estimatedHeaderDp.roundToPx() })
    }
    val measuredBottomBarHeightPx = remember { mutableIntStateOf(0) }

    val pageContentPadding = remember {
        DynamicScaffoldPaddingValues(
            density = density,
            horizontal = contentHorizontalPadding,
            maxContentWidthDp = contentWidth.maxWidthDp,
            safeLeftDp = safeMetrics.safeLeftDp,
            safeRightDp = safeMetrics.safeRightDp,
            scaffoldWidthPxProvider = { measuredScaffoldWidthPx.intValue },
            topBarHeightPxProvider = { measuredTopBarHeightPx.intValue },
            extendedHeaderHeightPxProvider = { 0 },
            bottomBarHeightPxProvider = { measuredBottomBarHeightPx.intValue },
            contentTopSpacing = contentTopSpacing,
            bottomBaseDp = safeMetrics.resolvedBottomBase,
            bottomSpacingDp = safeMetrics.resolvedBottomSpacing,
        )
    }
    SideEffect {
        pageContentPadding.update(
            density = density,
            horizontal = contentHorizontalPadding,
            maxContentWidthDp = contentWidth.maxWidthDp,
            safeLeftDp = safeMetrics.safeLeftDp,
            safeRightDp = safeMetrics.safeRightDp,
            contentTopSpacing = contentTopSpacing,
            bottomBaseDp = safeMetrics.resolvedBottomBase,
            bottomSpacingDp = safeMetrics.resolvedBottomSpacing,
        )
    }

    val mainTab = bottomInset == AperireBottomInset.MainFloatingBar && !isEmbeddedDetail
    val searchBar = if (mainTab) LocalMainSearchBar.current else null
    val effectiveScrollBehavior = resolveScaffoldScrollBehavior(
        scrollBehavior = scrollBehavior,
        collapsingTitle = collapsingTitle,
        needsVisualScroll = featherEnabled || collapsingTitle || hasExtendedHeader,
    )
    val barBackdrop = rememberAperireBlurBackdrop(
        enabled = featherEnabled,
        backgroundColor = containerColor,
    )
    val topBarContainerColor = if (featherEnabled && barBackdrop == null) containerColor else Color.Transparent
    val scaffoldModifier = buildScaffoldContainerModifier(
        containerColor = containerColor,
        effectiveScrollBehavior = effectiveScrollBehavior,
        hasSearchBar = searchBar != null,
        onWidthChange = { width ->
            if (width > 0 && measuredScaffoldWidthPx.intValue != width) {
                measuredScaffoldWidthPx.intValue = width
            }
        },
        modifier = modifier,
    )

    CompositionLocalProvider(
        LocalContentColor provides contentColor,
    ) {
        AperireScaffoldLayout(
            modifier = scaffoldModifier,
            horizontalSafeInsets = safeMetrics.horizontalSafeInsets,
            navigationBarsInsets = safeMetrics.navigationBarsInsets,
            effectiveBottomInset = effectiveBottomInset,
            resolvedBottomBase = safeMetrics.resolvedBottomBase,
            contentSlot = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .aperireBackdropLayer(barBackdrop),
                ) {
                    content(pageContentPadding)
                }
            },
            topBarSlot = {
                AperireScaffoldTopBarSlot(
                    titleText = titleText,
                    title = title,
                    collapsingTitle = collapsingTitle,
                    tier = tier,
                    mainTab = mainTab,
                    searchBar = searchBar,
                    featherEnabled = featherEnabled,
                    barBackdrop = barBackdrop,
                    containerColor = containerColor,
                    topBarContainerColor = topBarContainerColor,
                    safeStartDp = safeMetrics.safeStartDp,
                    safeEndDp = safeMetrics.safeEndDp,
                    topBarInsetTop = safeMetrics.topBarInsetTop,
                    onBack = effectiveOnBack,
                    navigationIcon = navigationIcon,
                    actions = actions,
                    scrollBehavior = effectiveScrollBehavior,
                    extendedHeader = if (effectiveScrollBehavior != null) extendedHeader else null,
                    onHeightChange = { height ->
                        if (measuredTopBarHeightPx.intValue != height) {
                            measuredTopBarHeightPx.intValue = height
                        }
                    },
                )
            },
            bottomBarSlot = {
                Box(
                    modifier = Modifier.onSizeChanged { size ->
                        if (measuredBottomBarHeightPx.intValue != size.height) {
                            measuredBottomBarHeightPx.intValue = size.height
                        }
                    },
                ) {
                    bottomBar()
                }
            },
            snackbarSlot = snackbarHost,
            fabSlot = floatingActionButton,
            extendedHeaderSlot = {},
        )
    }
}

private data class ScaffoldSafeMetrics(
    val navigationBarsInsets: WindowInsets,
    val horizontalSafeInsets: WindowInsets,
    val safeLeftDp: Dp,
    val safeRightDp: Dp,
    val safeStartDp: Dp,
    val safeEndDp: Dp,
    val topBarInsetTop: Dp,
    val resolvedBottomBase: Dp,
    val resolvedBottomSpacing: Dp,
)

private fun resolveEffectiveBottomInset(
    isEmbeddedDetail: Boolean,
    bottomInset: AperireBottomInset,
): AperireBottomInset = if (isEmbeddedDetail && bottomInset == AperireBottomInset.SystemBar) {
    AperireBottomInset.MainFloatingBar
} else {
    bottomInset
}

@Composable
private fun rememberScaffoldSafeMetrics(
    effectiveBottomInset: AperireBottomInset,
    contentBottomSpacing: Dp?,
): ScaffoldSafeMetrics {
    val layoutDirection = LocalLayoutDirection.current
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
    return ScaffoldSafeMetrics(
        navigationBarsInsets = navigationBarsInsets,
        horizontalSafeInsets = horizontalSafeInsets,
        safeLeftDp = safeLeftDp,
        safeRightDp = safeRightDp,
        safeStartDp = safeStartDp,
        safeEndDp = safeEndDp,
        topBarInsetTop = topBarInsetTop,
        resolvedBottomBase = resolvedBottomBase,
        resolvedBottomSpacing = resolvedBottomSpacing,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun resolveScaffoldScrollBehavior(
    scrollBehavior: TopAppBarScrollBehavior?,
    collapsingTitle: Boolean,
    needsVisualScroll: Boolean,
): TopAppBarScrollBehavior? = scrollBehavior ?: when {
    collapsingTitle -> TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    needsVisualScroll -> TopAppBarDefaults.pinnedScrollBehavior()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun buildScaffoldContainerModifier(
    containerColor: Color,
    effectiveScrollBehavior: TopAppBarScrollBehavior?,
    hasSearchBar: Boolean,
    onWidthChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
): Modifier {
    val base = modifier
        .fillMaxSize()
        .background(containerColor)
        .onSizeChanged { size -> onWidthChange(size.width) }
    if (effectiveScrollBehavior == null || hasSearchBar) return base
    val clampedScrollConnection = remember(effectiveScrollBehavior) {
        effectiveScrollBehavior.clampedNestedScrollConnection()
    }
    return base.nestedScroll(clampedScrollConnection)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AperireScaffoldTopBarSlot(
    titleText: String?,
    title: @Composable () -> Unit,
    collapsingTitle: Boolean,
    tier: AperireTopBarTier,
    mainTab: Boolean,
    searchBar: (@Composable () -> Unit)?,
    featherEnabled: Boolean,
    barBackdrop: com.dollchestra.aperire.ui.designsystem.blur.LayerBackdrop?,
    containerColor: Color,
    topBarContainerColor: Color,
    safeStartDp: Dp,
    safeEndDp: Dp,
    topBarInsetTop: Dp,
    onHeightChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
    extendedHeader: (@Composable () -> Unit)? = null,
) {
    val hasExtendedHeader = extendedHeader != null
    val topModifier = modifier
        .fillMaxWidth()
        .aperireTopBarBlur(
            backdrop = barBackdrop,
            surfaceColor = containerColor,
            enabled = featherEnabled,
            progressive = !hasExtendedHeader,
        )
        .then(
            if (hasExtendedHeader && topBarContainerColor.alpha > 0f) {
                Modifier.background(topBarContainerColor)
            } else {
                Modifier
            },
        )
        .onSizeChanged { size -> onHeightChange(size.height) }
    val regularBar: @Composable (Modifier) -> Unit = { barModifier ->
        AperireTopAppBar(
            titleText = titleText,
            title = title,
            collapsingTitle = collapsingTitle,
            tier = tier,
            containerColor = if (hasExtendedHeader) Color.Transparent else topBarContainerColor,
            onBack = onBack,
            navigationIcon = navigationIcon,
            actions = {
                if (mainTab) LocalMainSearchAction.current?.invoke()
                LocalScaffoldTopBarLeadingAction.current?.invoke(this)
                actions()
            },
            scrollBehavior = scrollBehavior,
            modifier = barModifier,
        )
    }
    if (!mainTab) {
        if (extendedHeader == null) {
            regularBar(topModifier)
        } else {
            Column(modifier = topModifier) {
                regularBar(Modifier.fillMaxWidth())
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = safeStartDp, end = safeEndDp),
                    contentAlignment = Alignment.Center,
                ) {
                    extendedHeader()
                }
            }
        }
        return
    }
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
                sizeTransform = SizeTransform { _, _ -> MotionTokens.ExpressiveCollapseIntSize },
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

@Composable
private fun AperireScaffoldLayout(
    horizontalSafeInsets: WindowInsets,
    navigationBarsInsets: WindowInsets,
    effectiveBottomInset: AperireBottomInset,
    resolvedBottomBase: Dp,
    contentSlot: @Composable () -> Unit,
    topBarSlot: @Composable () -> Unit,
    bottomBarSlot: @Composable () -> Unit,
    snackbarSlot: @Composable () -> Unit,
    fabSlot: @Composable () -> Unit,
    extendedHeaderSlot: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        contents = listOf(
            contentSlot,
            topBarSlot,
            bottomBarSlot,
            snackbarSlot,
            fabSlot,
            extendedHeaderSlot,
        ),
    ) { measurables, constraints ->
        val layoutWidth = constraints.maxWidth
        val layoutHeight = constraints.maxHeight
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val topBarPlaceables = measurables[SlotTopBar].map { it.measure(looseConstraints) }
        val extendedHeaderPlaceables = measurables[SlotExtendedHeader].map { it.measure(looseConstraints) }
        val bottomBarPlaceables = measurables[SlotBottomBar].map { it.measure(looseConstraints) }
        val bottomBarHeight = bottomBarPlaceables.maxOfOrNull { it.height } ?: 0

        val fabPlaceables = measurables[SlotFab].map { it.measure(looseConstraints) }
        val fabWidth = fabPlaceables.maxOfOrNull { it.width } ?: 0
        val fabHeight = fabPlaceables.maxOfOrNull { it.height } ?: 0

        val leftInsetPx = horizontalSafeInsets.getLeft(this, layoutDirection)
        val rightInsetPx = horizontalSafeInsets.getRight(this, layoutDirection)
        val systemBottomPx = navigationBarsInsets.getBottom(this)
        val fabSpacingPx = FabEdgeSpacing.roundToPx()

        val snackbarPlaceables = measurables[SlotSnackbar].map {
            it.measure(
                looseConstraints.copy(
                    maxWidth = (looseConstraints.maxWidth - leftInsetPx - rightInsetPx).coerceAtLeast(0),
                )
            )
        }
        val snackbarWidth = snackbarPlaceables.maxOfOrNull { it.width } ?: 0
        val snackbarHeight = snackbarPlaceables.maxOfOrNull { it.height } ?: 0
        val contentPlaceables = measurables[SlotContent].map { it.measure(constraints) }

        val bottomBasePx = when (effectiveBottomInset) {
            AperireBottomInset.SystemBar -> systemBottomPx
            AperireBottomInset.MainFloatingBar -> resolvedBottomBase.roundToPx()
        }
        val fabOffsetFromBottom = resolveFabOffsetFromBottom(fabHeight, bottomBarHeight, bottomBasePx, fabSpacingPx)
        val snackbarOffsetFromBottom = resolveSnackbarOffsetFromBottom(
            snackbarHeight = snackbarHeight,
            fabHeight = fabHeight,
            fabOffsetFromBottom = fabOffsetFromBottom,
            bottomBarHeight = bottomBarHeight,
            effectiveBottomInset = effectiveBottomInset,
            bottomBasePx = bottomBasePx,
            systemBottomPx = systemBottomPx,
            fabSpacingPx = fabSpacingPx,
        )

        layout(layoutWidth, layoutHeight) {
            contentPlaceables.forEach { it.place(0, 0) }
            extendedHeaderPlaceables.forEach { it.place(0, 0) }
            topBarPlaceables.forEach { it.place(0, 0) }
            bottomBarPlaceables.forEach { it.place(0, layoutHeight - bottomBarHeight) }

            if (snackbarHeight > 0) {
                val snackbarX = leftInsetPx +
                    ((layoutWidth - leftInsetPx - rightInsetPx - snackbarWidth) / 2).coerceAtLeast(0)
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

private fun resolveFabOffsetFromBottom(
    fabHeight: Int,
    bottomBarHeight: Int,
    bottomBasePx: Int,
    fabSpacingPx: Int,
): Int {
    if (fabHeight <= 0) return 0
    return if (bottomBarHeight > 0) bottomBarHeight + fabSpacingPx else bottomBasePx + fabSpacingPx
}

private fun resolveSnackbarOffsetFromBottom(
    snackbarHeight: Int,
    fabHeight: Int,
    fabOffsetFromBottom: Int,
    bottomBarHeight: Int,
    effectiveBottomInset: AperireBottomInset,
    bottomBasePx: Int,
    systemBottomPx: Int,
    fabSpacingPx: Int,
): Int {
    if (snackbarHeight <= 0) return 0
    return when {
        fabHeight > 0 -> fabOffsetFromBottom + fabHeight + fabSpacingPx
        bottomBarHeight > 0 -> bottomBarHeight + fabSpacingPx
        effectiveBottomInset == AperireBottomInset.MainFloatingBar -> bottomBasePx
        else -> systemBottomPx + fabSpacingPx
    }
}

// endregion

// region 2. 顶缘溶解遮罩与滚动工具

fun LazyListState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()

fun LazyGridState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()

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
    contentTopSpacing: Dp,
    bottomBaseDp: Dp,
    bottomSpacingDp: Dp,
) : PaddingValues {
    private var density by mutableStateOf(density)
    private var horizontal by mutableStateOf(horizontal)
    private var maxContentWidthDp by mutableStateOf(maxContentWidthDp)
    private var safeLeftDp by mutableStateOf(safeLeftDp)
    private var safeRightDp by mutableStateOf(safeRightDp)
    private var contentTopSpacing by mutableStateOf(contentTopSpacing)
    private var bottomBaseDp by mutableStateOf(bottomBaseDp)
    private var bottomSpacingDp by mutableStateOf(bottomSpacingDp)

    fun update(
        density: Density,
        horizontal: Dp,
        maxContentWidthDp: Dp,
        safeLeftDp: Dp,
        safeRightDp: Dp,
        contentTopSpacing: Dp,
        bottomBaseDp: Dp,
        bottomSpacingDp: Dp,
    ) {
        if (this.density != density) this.density = density
        if (this.horizontal != horizontal) this.horizontal = horizontal
        if (this.maxContentWidthDp != maxContentWidthDp) this.maxContentWidthDp = maxContentWidthDp
        if (this.safeLeftDp != safeLeftDp) this.safeLeftDp = safeLeftDp
        if (this.safeRightDp != safeRightDp) this.safeRightDp = safeRightDp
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AperireTopAppBar(
    titleText: String?,
    collapsingTitle: Boolean,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    containerColor: Color = Color.Transparent,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val resolvedColors = TopAppBarDefaults.topAppBarColors(
        containerColor = containerColor,
        scrolledContainerColor = containerColor,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val resolvedNavigationIcon: @Composable () -> Unit = when {
        navigationIcon != null -> navigationIcon
        onBack != null -> {
            {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            }
        }
        else -> { {} }
    }

    val insets = stableStatusBarsTopInsets().union(
        stableNavigationBarsInsets().union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    )
    if (collapsingTitle && scrollBehavior != null) {
        AperireCollapsingTopAppBar(
            titleText = titleText,
            title = title,
            scrollBehavior = scrollBehavior,
            windowInsets = insets,
            navigationIcon = resolvedNavigationIcon,
            actions = actions,
            colors = resolvedColors,
            modifier = modifier,
        )
    } else {
        TopAppBar(
            title = { ProvideTextStyle(tier.titleStyle(), content = title) },
            navigationIcon = resolvedNavigationIcon,
            actions = actions,
            windowInsets = insets,
            scrollBehavior = scrollBehavior,
            colors = resolvedColors,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AperireCollapsingTopAppBar(
    titleText: String?,
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    windowInsets: WindowInsets,
    colors: TopAppBarColors,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val state = scrollBehavior.state
    val fraction = state.collapsedFraction
    val expandedStyle = MaterialTheme.typography.displaySmall.copy(
        fontWeight = FontWeight.Bold,
        textMotion = TextMotion.Animated,
    )
    val collapsedStyle = MaterialTheme.typography.titleLarge.copy(
        fontWeight = FontWeight.Bold,
        textMotion = TextMotion.Animated,
    )
    val textMeasurer = rememberTextMeasurer()
    val measureSample = titleText?.takeIf { it.isNotBlank() } ?: "Ag"
    val expandedTitle = textMeasurer.measure(measureSample, expandedStyle, softWrap = false, maxLines = 1)
    val collapsedTitle = textMeasurer.measure(measureSample, collapsedStyle, softWrap = false, maxLines = 1)
    val interpolatedStyle = lerpTextStyle(expandedStyle, collapsedStyle, fraction)

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                state = rememberDraggableState { delta -> state.heightOffset += delta },
                orientation = Orientation.Vertical,
                enabled = !scrollBehavior.isPinned,
                onDragStopped = { velocity ->
                    scrollBehavior.nestedScrollConnection.onPostFling(
                        consumed = Velocity.Zero,
                        available = Velocity(0f, velocity),
                    )
                },
            )
            .drawBehind {
                val bg = lerpColor(colors.containerColor, colors.scrolledContainerColor, state.collapsedFraction)
                if (bg.alpha > 0f) drawRect(bg)
            }
            .semantics { isTraversalGroup = true }
            .pointerInput(Unit) {}
            .windowInsetsPadding(windowInsets)
            .clipToBounds(),
        content = {
            Box {
                CompositionLocalProvider(LocalContentColor provides colors.navigationIconContentColor) {
                    navigationIcon()
                }
            }
            if (titleText != null) {
                Text(
                    text = titleText,
                    modifier = Modifier.semantics { heading() },
                    color = colors.titleContentColor,
                    style = interpolatedStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Box(modifier = Modifier.semantics { heading() }) {
                    CompositionLocalProvider(
                        LocalContentColor provides colors.titleContentColor,
                        LocalTitleMenuAnchor provides true,
                    ) {
                        ProvideTextStyle(interpolatedStyle, content = title)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(LocalContentColor provides colors.actionIconContentColor) {
                    actions()
                }
            }
        },
    ) { measurables, constraints ->
        val iconPadding = 4.dp.roundToPx()
        val titlePadding = 16.dp.roundToPx()
        val iconConstraints = constraints.copy(
            minWidth = 0,
            minHeight = 0,
            maxWidth = (constraints.maxWidth - 2 * iconPadding).coerceAtLeast(0),
        )
        val navigation = measurables[0].measure(iconConstraints)
        val actionIcons = measurables[2].measure(iconConstraints)
        val collapsedHeight = maxOf(
            TopAppBarDefaults.LargeAppBarCollapsedHeight.roundToPx(),
            collapsedTitle.size.height,
            navigation.height,
            actionIcons.height,
        )
        val expandedBottomPadding = (28.dp.toPx() - (expandedTitle.size.height - expandedTitle.lastBaseline))
            .coerceAtLeast(0f)
        val expandedHeight = maxOf(
            TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight.roundToPx(),
            collapsedHeight + expandedTitle.size.height + expandedBottomPadding.roundToInt(),
        )
        val collapseRange = (expandedHeight - collapsedHeight).toFloat()
        if (state.heightOffsetLimit != -collapseRange) {
            val previousFraction = state.collapsedFraction
            state.heightOffsetLimit = -collapseRange
            state.heightOffset = -collapseRange * previousFraction
        }

        val collapsedStart = maxOf(titlePadding, navigation.width + 2 * iconPadding)
        val collapsedEnd = maxOf(titlePadding, actionIcons.width + 2 * iconPadding)
        val horizontalFraction = LinearOutSlowInEasing.transform(fraction)
        val titleStart = lerp(titlePadding.toFloat(), collapsedStart.toFloat(), horizontalFraction)
        val titleEnd = lerp(titlePadding.toFloat(), collapsedEnd.toFloat(), horizontalFraction)
        val titlePlaceable = measurables[1].measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = (constraints.maxWidth - titleStart - titleEnd).roundToInt().coerceAtLeast(0),
            ),
        )
        val height = constraints.constrainHeight((expandedHeight + state.heightOffset).roundToInt())
        val refExpandedH = if (titleText != null) expandedTitle.size.height else titlePlaceable.height
        val refCollapsedH = if (titleText != null) collapsedTitle.size.height else titlePlaceable.height
        val expandedTitleY = expandedHeight - expandedBottomPadding - refExpandedH
        val collapsedTitleY = (collapsedHeight - refCollapsedH) / 2f
        val titleY = lerp(expandedTitleY, collapsedTitleY, fraction)

        layout(constraints.maxWidth, height) {
            navigation.placeRelative(iconPadding, (collapsedHeight - navigation.height) / 2)
            titlePlaceable.placeRelativeWithLayer(0, 0) {
                translationX = if (layoutDirection == LayoutDirection.Ltr) titleStart else -titleStart
                translationY = titleY
            }
            actionIcons.placeRelative(
                constraints.maxWidth - iconPadding - actionIcons.width,
                (collapsedHeight - actionIcons.height) / 2,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun stableNavigationBarsInsets(): WindowInsets = WindowInsets.navigationBarsIgnoringVisibility

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun stableStatusBarsTopInsets(): WindowInsets =
    WindowInsets.statusBarsIgnoringVisibility.only(WindowInsetsSides.Top)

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
