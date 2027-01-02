package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneListShape
import com.dollchestra.aperire.ui.designsystem.kit.rememberLatchedBackProgress
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import com.dollchestra.aperire.ui.reader.ReaderChromePalette
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import com.dollchestra.aperire.ui.reader.rememberReaderChromePalette
import kotlin.math.abs
import kotlin.math.roundToInt

private object GroundedDeckTokens {
    val FloatingHorizontalMargin = 20.dp
    val FloatingMaxWidth = 480.dp
    val DeckContentMaxWidth = 640.dp
    val NavLiveDotSize = 6.dp
    val ToolsSwipeDistance = 60.dp
    val ToolsFlingVelocity = 1000.dp
    const val TOOLS_HANDOFF = 0.08f
    val PanelPadding = 16.dp
    val BackParallaxOffset = 48.dp
    const val BACK_ALPHA_FACTOR = 0.85f
    const val SUB_PANEL_BACK_ALPHA_FACTOR = 0.75f
    val SubPanelBackParallaxOffset = 12.dp
    val PanelTransformOrigin = TransformOrigin(0.5f, 1f)
}

sealed interface ReaderDockPanel {
    data object Progress : ReaderDockPanel
    data object MoreActions : ReaderDockPanel
    data class ActionConfig(val action: ReaderDockAction) : ReaderDockPanel
}

enum class ReaderBottomBarMode {
    Hidden,
    Controls,
    Search,
    ReadAloud,
}

@Immutable
data class ReaderDeckProgressData(
    val currentChapterTitle: String,
    val currentProgressPercent: Float = 0f,
    val currentChapterIndex: Int = -1,
    val chapters: List<Chapter> = emptyList(),
    val chapterBreakpoints: FloatArray = FloatArray(0),
    val visibleDividers: List<Float> = emptyList(),
    val canPrevChapter: Boolean = false,
    val canNextChapter: Boolean = false,
    val canJumpBack: Boolean = false,
    val onProgressChange: (Float) -> Unit = {},
    val onPrevChapter: () -> Unit = {},
    val onNextChapter: () -> Unit = {},
    val onJumpBack: (() -> Unit)? = null,
)

@Immutable
data class ReaderDeckNavCallbacks(
    val onOpenToc: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val isPlaybackActive: Boolean = false,
)

@Composable
fun ReaderDock(
    visible: Boolean,
    currentChapterTitle: String,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    progressData: ReaderDeckProgressData = ReaderDeckProgressData(
        currentChapterTitle = currentChapterTitle,
        onProgressChange = onProgressChange,
    ),
    activePanel: ReaderDockPanel = ReaderDockPanel.Progress,
    onSelectPanel: (ReaderDockPanel) -> Unit = {},
    navCallbacks: ReaderDeckNavCallbacks = ReaderDeckNavCallbacks(),
    toolsItems: List<ReaderToolGridItem> = emptyList(),
    backProgressState: PredictiveBackProgressState? = null,
    actionConfigContent: (@Composable (ReaderDockAction) -> Unit)? = null,
    barMode: ReaderBottomBarMode = if (visible) ReaderBottomBarMode.Controls else ReaderBottomBarMode.Hidden,
    searchDockContent: (@Composable () -> Unit)? = null,
    readAloudDockContent: (@Composable () -> Unit)? = null,
    onCapsuleBoundsOnScreen: ((Rect) -> Unit)? = null,
    capsuleAlphaProvider: () -> Float = { 1f },
    suppressEnterAnimation: Boolean = false,
) {
    val isDockVisible = barMode != ReaderBottomBarMode.Hidden
    val lastVisibleBarModeRef = remember { Ref<ReaderBottomBarMode>().apply { value = ReaderBottomBarMode.Controls } }
    val displayBarMode = if (isDockVisible) {
        lastVisibleBarModeRef.value = barMode
        barMode
    } else {
        lastVisibleBarModeRef.value ?: ReaderBottomBarMode.Controls
    }

    AnimatedVisibility(
        visible = isDockVisible,
        enter = resolveDockEnterTransition(displayBarMode, suppressEnterAnimation),
        exit = resolveDockExitTransition(displayBarMode),
        modifier = modifier,
    ) {
        ReportSnapshotObstruction()
        val dockBackProgress = rememberLatchedBackProgress(
            progressState = backProgressState,
            visible = isDockVisible,
            isActiveTarget = { isDockBackTarget(barMode, activePanel) },
        )

        if (displayBarMode == ReaderBottomBarMode.Controls) {
            GroundedReaderControlDeck(
                progressData = progressData,
                activePanel = activePanel,
                onSelectPanel = onSelectPanel,
                navCallbacks = navCallbacks,
                toolsItems = toolsItems,
                actionConfigContent = actionConfigContent,
                backProgressState = backProgressState,
                backProgressProvider = dockBackProgress,
            )
        } else {
            FloatingMiniBarCapsule(
                displayBarMode = displayBarMode,
                searchDockContent = searchDockContent,
                readAloudDockContent = readAloudDockContent,
                onCapsuleBoundsOnScreen = onCapsuleBoundsOnScreen,
                capsuleAlphaProvider = capsuleAlphaProvider,
                backProgressProvider = dockBackProgress,
            )
        }
    }
}

@Composable
private fun GroundedReaderControlDeck(
    progressData: ReaderDeckProgressData,
    activePanel: ReaderDockPanel,
    onSelectPanel: (ReaderDockPanel) -> Unit,
    navCallbacks: ReaderDeckNavCallbacks,
    toolsItems: List<ReaderToolGridItem>,
    actionConfigContent: (@Composable (ReaderDockAction) -> Unit)?,
    backProgressState: PredictiveBackProgressState?,
    backProgressProvider: () -> Float,
) {
    val chromePalette = rememberReaderChromePalette()
    Surface(
        shape = StandaloneListShape.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        color = chromePalette.surface,
        contentColor = chromePalette.content,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = backProgressProvider()
                if (p > 0f) {
                    alpha = (1f - p * GroundedDeckTokens.BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                    translationY = p * GroundedDeckTokens.BackParallaxOffset.toPx()
                }
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout
                        .union(WindowInsets.navigationBars)
                        .only(WindowInsetsSides.Horizontal),
                )
                .navigationBarsPadding(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AnimatedContent(
                    // Progress and tools share a gesture-driven height; never animate it a second time.
                    targetState = if (activePanel == ReaderDockPanel.MoreActions) ReaderDockPanel.Progress else activePanel,
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = { deckUpperTransitionSpec() },
                    label = "grounded_deck_upper_panel",
                    modifier = Modifier.fillMaxWidth().clipToBounds(),
                ) { panel ->
                    if (panel !is ReaderDockPanel.ActionConfig) {
                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = GroundedDeckTokens.DeckContentMaxWidth)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            ) {
                                ProgressToolsPanel(
                                    tools = toolsItems,
                                    expanded = activePanel == ReaderDockPanel.MoreActions,
                                    enabled = activePanel !is ReaderDockPanel.ActionConfig,
                                    backProgressState = backProgressState,
                                    onSelectPanel = onSelectPanel,
                                ) {
                                    ReaderProgressPanel(
                                        isVisible = activePanel == ReaderDockPanel.Progress,
                                        currentChapterTitle = progressData.currentChapterTitle,
                                        currentProgressPercent = progressData.currentProgressPercent,
                                        currentChapterIndex = progressData.currentChapterIndex,
                                        chapters = progressData.chapters,
                                        chapterBreakpoints = progressData.chapterBreakpoints,
                                        visibleDividers = progressData.visibleDividers,
                                        canPrevChapter = progressData.canPrevChapter,
                                        canNextChapter = progressData.canNextChapter,
                                        canJumpBack = progressData.canJumpBack,
                                        onProgressChange = progressData.onProgressChange,
                                        onPrevChapter = progressData.onPrevChapter,
                                        onNextChapter = progressData.onNextChapter,
                                        onJumpBack = progressData.onJumpBack,
                                    )
                                }
                            }
                        }
                    } else {
                        val subPanelBackProgress = rememberLatchedBackProgress(
                            progressState = backProgressState,
                            visible = activePanel == panel,
                            isActiveTarget = { activePanel == panel },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val p = subPanelBackProgress()
                                    if (p > 0f) {
                                        alpha = (1f - p * GroundedDeckTokens.SUB_PANEL_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                                        translationY = p * GroundedDeckTokens.SubPanelBackParallaxOffset.toPx()
                                    }
                                },
                        ) {
                            Box(Modifier.padding(vertical = GroundedDeckTokens.PanelPadding)) {
                                actionConfigContent?.invoke(panel.action)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = chromePalette.border)

            GroundedPrimaryNavBar(
                activePanel = activePanel,
                isPlaybackActive = navCallbacks.isPlaybackActive,
                chromePalette = chromePalette,
                onOpenToc = navCallbacks.onOpenToc,
                onToggleAppearance = {
                    val target = ReaderDockPanel.ActionConfig(ReaderDockAction.Brightness)
                    onSelectPanel(if (activePanel == target) ReaderDockPanel.Progress else target)
                },
                onOpenSettings = navCallbacks.onOpenSettings,
                onTogglePlayback = {
                    val isPlaybackOpen = activePanel == ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud) ||
                        activePanel == ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)
                    onSelectPanel(
                        if (isPlaybackOpen) {
                            ReaderDockPanel.Progress
                        } else {
                            ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)
                        },
                    )
                },
                onToggleTools = {
                    onSelectPanel(
                        if (activePanel == ReaderDockPanel.MoreActions) {
                            ReaderDockPanel.Progress
                        } else {
                            ReaderDockPanel.MoreActions
                        },
                    )
                },
                modifier = Modifier
                    .widthIn(max = GroundedDeckTokens.DeckContentMaxWidth)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ProgressToolsPanel(
    tools: List<ReaderToolGridItem>,
    expanded: Boolean,
    enabled: Boolean,
    backProgressState: PredictiveBackProgressState?,
    onSelectPanel: (ReaderDockPanel) -> Unit,
    modifier: Modifier = Modifier,
    progress: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val threshold = with(density) { GroundedDeckTokens.ToolsSwipeDistance.toPx() }
    val fling = with(density) { GroundedDeckTokens.ToolsFlingVelocity.toPx() }
    val travel = remember { Ref<Float>() }
    var fraction by remember { mutableFloatStateOf(if (expanded) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    var gestureId by remember { mutableIntStateOf(0) }
    val selectPanel by rememberUpdatedState(onSelectPanel)
    val toolsOpen by rememberUpdatedState(expanded)
    val back = rememberLatchedBackProgress(
        progressState = backProgressState,
        visible = expanded && enabled,
        isActiveTarget = { expanded && enabled },
    )
    LaunchedEffect(expanded, dragging, gestureId) {
        val owner = gestureId
        val target = if (expanded) 1f else 0f
        if (!dragging && fraction != target) {
            animate(fraction, target, animationSpec = MotionTokens.SnappyNoBounceFloat) { value, _ ->
                if (!dragging && owner == gestureId) fraction = value.coerceIn(0f, 1f)
            }
        }
    }
    Layout(
        modifier = modifier.fillMaxWidth().pointerInput(enabled, tools.isNotEmpty(), threshold) {
            if (!enabled || tools.isEmpty()) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, Offset.Zero)
                var movement = Offset.Zero
                val start = fraction
                var captured = start > 0f && start < 1f
                if (captured) {
                    gestureId++
                    dragging = true
                    down.consume()
                }
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        // Local positions move with the deck; accumulate event deltas in a fixed frame.
                        val delta = change.position - change.previousPosition
                        movement += delta
                        tracker.addPosition(change.uptimeMillis, movement)
                        var dragY = delta.y
                        if (!captured) {
                            if (!change.pressed) break
                            val slop = viewConfiguration.touchSlop
                            if (maxOf(abs(movement.x), abs(movement.y)) <= slop) continue
                            if (abs(movement.x) >= abs(movement.y)) break
                            dragY = movement.y - kotlin.math.sign(movement.y) * slop
                            captured = true
                            gestureId++
                            dragging = true
                        }
                        change.consume()
                        val span = travel.value ?: threshold
                        fraction = (fraction - dragY / span).coerceIn(0f, 1f)
                        if (!change.pressed) {
                            val velocity = -tracker.calculateVelocity().y
                            val direction = if (toolsOpen) -1f else 1f
                            val distance = (fraction - start) * span * direction
                            if (distance >= threshold || (distance > 0f && velocity * direction >= fling)) {
                                selectPanel(if (toolsOpen) ReaderDockPanel.Progress else ReaderDockPanel.MoreActions)
                            }
                            break
                        }
                    }
                } finally {
                    if (captured) dragging = false
                }
            }
        },
        content = {
            Box { progress() }
            ReaderToolsGrid(items = tools)
        },
    ) { children, constraints ->
        val padding = GroundedDeckTokens.PanelPadding.roundToPx()
        val inner = constraints.offset(vertical = -2 * padding)
        val header = children[0].measure(inner)
        val grid = children[1].measure(inner)
        val range = grid.height - header.height
        val span = if (range > 0) range.toFloat() else threshold
        travel.value = span
        val position = (fraction * (1f - back())).coerceIn(0f, 1f)
        val height = header.height + (range * position).roundToInt() + 2 * padding
        // Place one layer at a time. The outer viewport is the only clipping boundary.
        layout(header.width, constraints.constrainHeight(height)) {
            val handoff = GroundedDeckTokens.TOOLS_HANDOFF
            if (position <= handoff) {
                header.placeRelativeWithLayer(0, padding) { alpha = (1f - position / handoff).coerceAtLeast(0f) }
            } else {
                grid.placeRelativeWithLayer(0, padding) { alpha = ((position - handoff) / handoff).coerceAtMost(1f) }
            }
        }
    }
}

@Composable
private fun GroundedPrimaryNavBar(
    activePanel: ReaderDockPanel,
    isPlaybackActive: Boolean,
    chromePalette: ReaderChromePalette,
    onOpenToc: () -> Unit,
    onToggleAppearance: () -> Unit,
    onOpenSettings: () -> Unit,
    onTogglePlayback: () -> Unit,
    onToggleTools: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAppearanceOpen = activePanel == ReaderDockPanel.ActionConfig(ReaderDockAction.Brightness)
    val isPlaybackOpen = activePanel == ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud) ||
        activePanel == ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)
    val isToolsOpen = activePanel == ReaderDockPanel.MoreActions

    NavigationBar(
        modifier = modifier,
        containerColor = Color.Transparent,
        windowInsets = WindowInsets(0), // The deck already applies navigation bar and cutout insets.
    ) {
        GroundedNavTab(
            label = stringResource(R.string.reader_toc),
            icon = AperireIcons.Toc,
            selected = false,
            showLiveDot = false,
            chromePalette = chromePalette,
            onClick = onOpenToc,
        )
        GroundedNavTab(
            label = stringResource(R.string.reader_nav_appearance),
            icon = if (isAppearanceOpen) AperireIcons.PaletteFilled else AperireIcons.Palette,
            selected = isAppearanceOpen,
            showLiveDot = false,
            chromePalette = chromePalette,
            onClick = onToggleAppearance,
        )
        GroundedNavTab(
            label = stringResource(R.string.reader_settings_cat_typography),
            icon = AperireIcons.Tune,
            selected = false,
            showLiveDot = false,
            chromePalette = chromePalette,
            onClick = onOpenSettings,
        )
        GroundedNavTab(
            label = stringResource(R.string.reader_action_read_aloud),
            icon = if (isPlaybackOpen) AperireIcons.HeadphonesFilled else AperireIcons.Headphones,
            selected = isPlaybackOpen,
            showLiveDot = isPlaybackActive,
            chromePalette = chromePalette,
            onClick = onTogglePlayback,
        )
        GroundedNavTab(
            label = stringResource(R.string.reader_nav_tools),
            icon = if (isToolsOpen) AperireIcons.GridViewFilled else AperireIcons.GridView,
            selected = isToolsOpen,
            showLiveDot = false,
            chromePalette = chromePalette,
            onClick = onToggleTools,
        )
    }
}

@Composable
private fun RowScope.GroundedNavTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showLiveDot: Boolean,
    chromePalette: ReaderChromePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    NavigationBarItem(
        selected = selected,
        modifier = modifier,
        onClick = {
            haptics.click()
            onClick()
        },
        colors = NavigationBarItemDefaults.colors(
            selectedTextColor = chromePalette.content,
            unselectedIconColor = chromePalette.muted,
            unselectedTextColor = chromePalette.muted,
        ),
        icon = {
            Box {
                Icon(imageVector = icon, contentDescription = null)
                if (showLiveDot) {
                    Box(
                        modifier = Modifier.align(Alignment.TopEnd)
                            .size(GroundedDeckTokens.NavLiveDotSize)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                }
            }
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun FloatingMiniBarCapsule(
    displayBarMode: ReaderBottomBarMode,
    searchDockContent: (@Composable () -> Unit)?,
    readAloudDockContent: (@Composable () -> Unit)?,
    onCapsuleBoundsOnScreen: ((Rect) -> Unit)?,
    capsuleAlphaProvider: () -> Float,
    backProgressProvider: () -> Float,
) {
    val hasContent = when (displayBarMode) {
        ReaderBottomBarMode.Search -> searchDockContent != null
        ReaderBottomBarMode.ReadAloud -> readAloudDockContent != null
        else -> false
    }
    if (!hasContent) return

    val shadowBleedH = maxOf(
        AperireShadowLevel.Panel.bleedHorizontal,
        AperireShadowLevel.Floating.bleedHorizontal,
    )
    val currentView = LocalView.current
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = backProgressProvider()
                if (p > 0f) {
                    alpha = (1f - p * GroundedDeckTokens.BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                    translationY = p * GroundedDeckTokens.BackParallaxOffset.toPx()
                }
            }
            .readerDockRootInsetsLayout(shadowBleedH = shadowBleedH),
    ) {
        AperireDockSurface(
            modifier = Modifier
                .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                    alpha = capsuleAlphaProvider().coerceIn(0f, 1f)
                }
                .padding(horizontal = shadowBleedH)
                .widthIn(max = GroundedDeckTokens.FloatingMaxWidth)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    if (onCapsuleBoundsOnScreen != null) {
                        computeBoundsOnScreen(currentView, coords)?.let(onCapsuleBoundsOnScreen)
                    }
                },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                when (displayBarMode) {
                    ReaderBottomBarMode.Search -> searchDockContent?.invoke()
                    ReaderBottomBarMode.ReadAloud -> readAloudDockContent?.invoke()
                    else -> Unit
                }
            }
        }
    }
}

@Composable
internal fun ReaderStandaloneDockContainer(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shadowBleedH = maxOf(
        AperireShadowLevel.Panel.bleedHorizontal,
        AperireShadowLevel.Floating.bleedHorizontal,
    )
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it },
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
            animationSpec = MotionTokens.smoothPlacement(),
            initialScale = 0.96f,
            transformOrigin = GroundedDeckTokens.PanelTransformOrigin,
        ),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it },
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.96f,
            transformOrigin = GroundedDeckTokens.PanelTransformOrigin,
        ),
        modifier = modifier,
    ) {
        ReportSnapshotObstruction()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .readerDockRootInsetsLayout(shadowBleedH = shadowBleedH),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AperireDockSurface(
                modifier = Modifier
                    .padding(horizontal = shadowBleedH)
                    .widthIn(max = GroundedDeckTokens.FloatingMaxWidth)
                    .fillMaxWidth(),
                content = content,
            )
        }
    }
}

@Composable
private fun Modifier.readerDockRootInsetsLayout(shadowBleedH: Dp): Modifier {
    val navInsets = WindowInsets.navigationBars
    val gestureInsets = WindowInsets.mandatorySystemGestures
    val imeInsets = WindowInsets.ime
    return this
        .windowInsetsPadding(
            WindowInsets.displayCutout.union(navInsets).only(WindowInsetsSides.Horizontal),
        )
        .layout { measurable, constraints ->
            val bottomPx = AperireDockMetrics.resolveBottomOffsetPx(
                navigationBarBottomPx = navInsets.getBottom(this),
                mandatoryGesturesBottomPx = gestureInsets.getBottom(this),
                imeBottomPx = imeInsets.getBottom(this),
                bottomMarginPx = AperireDockMetrics.BottomMargin.roundToPx(),
            )
            val topPx = AperireDockMetrics.BottomMargin.roundToPx()
            val horizontalPx = (GroundedDeckTokens.FloatingHorizontalMargin - shadowBleedH)
                .roundToPx()
                .coerceAtLeast(0)
            val placeable = measurable.measure(
                constraints.offset(horizontal = -horizontalPx * 2, vertical = -(topPx + bottomPx)),
            )
            val width = constraints.constrainWidth(placeable.width + horizontalPx * 2)
            val height = constraints.constrainHeight(placeable.height + topPx + bottomPx)
            layout(width, height) { placeable.placeRelative(horizontalPx, topPx) }
        }
}

private fun isDockBackTarget(barMode: ReaderBottomBarMode, activePanel: ReaderDockPanel): Boolean =
    (barMode == ReaderBottomBarMode.Controls && activePanel == ReaderDockPanel.Progress) ||
        barMode == ReaderBottomBarMode.Search

private fun resolveDockEnterTransition(
    displayBarMode: ReaderBottomBarMode,
    suppressEnterAnimation: Boolean,
): EnterTransition = when {
    suppressEnterAnimation -> EnterTransition.None
    displayBarMode == ReaderBottomBarMode.Search -> fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
        animationSpec = MotionTokens.bouncyInteractive(),
        initialScale = 0.93f,
        transformOrigin = GroundedDeckTokens.PanelTransformOrigin,
    )
    else -> slideInVertically(
        animationSpec = MotionTokens.smoothPlacement(),
        initialOffsetY = { it },
    ) + fadeIn(animationSpec = MotionTokens.smoothPlacement())
}

private fun resolveDockExitTransition(displayBarMode: ReaderBottomBarMode): ExitTransition =
    if (displayBarMode == ReaderBottomBarMode.Search) {
        fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.94f,
            transformOrigin = GroundedDeckTokens.PanelTransformOrigin,
        )
    } else {
        slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it },
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
    }

private fun AnimatedContentTransitionScope<ReaderDockPanel>.deckUpperTransitionSpec(): ContentTransform {
    val smooth = MotionTokens.smoothPlacement<Float>()
    return (fadeIn(smooth) togetherWith fadeOut(smooth))
        .using(SizeTransform(clip = false) { _, _ -> MotionTokens.smoothPlacement() })
}

@Preview(showBackground = true)
@Composable
private fun ReaderDockPreview() {
    AperireTheme {
        ReaderDock(
            visible = true,
            currentChapterTitle = "第 5 章 · 霜降夜泊",
            onProgressChange = {},
            progressData = ReaderDeckProgressData(
                currentChapterTitle = "第 5 章 · 霜降夜泊",
                currentProgressPercent = 0.352f,
                canPrevChapter = true,
                canNextChapter = true,
                canJumpBack = true,
            ),
        )
    }
}
