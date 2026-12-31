package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderDockMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.rememberLatchedBackProgress
import com.dollchestra.aperire.ui.designsystem.kit.rememberPressStateIndication
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.isPureDark
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// region 1. 对外契约与 Dock 主入口

private object DockTokens {
    val HorizontalMargin = 20.dp
    val ContainerMaxWidth = 560.dp
    val SubPanelMaxWidth = 480.dp
    val SubPanelBottomGap = 10.dp
    val SubPanelPadding = 14.dp
    val ActionSlotSize = 48.dp
    val ActionIconSize = 24.dp
    val CardCorner = 16.dp
    val CardShape = RoundedCornerShape(CardCorner)
    val CardHeight = 52.dp
    val CardBorderWidth = 0.5.dp
    val CardHorizontalPadding = 14.dp
    val CardIconLabelGap = 10.dp
    const val PANEL_COLUMNS = 2
    const val PANEL_ROWS_PER_PAGE = 3
    const val PANEL_ITEMS_PER_PAGE = PANEL_COLUMNS * PANEL_ROWS_PER_PAGE
    val PanelRowSpacing = 6.dp
    val PanelColSpacing = 8.dp
    val PanelPageSpacing = 12.dp
    val PanelHorizontalPadding = 10.dp
    val PanelVerticalPadding = 14.dp
    val EdgeTriggerWidth = 34.dp
    val EdgeBottomSlop = 6.dp
    val EdgeTopSlop = 28.dp
    const val EDGE_DWELL_DURATION_NS = 360_000_000L
    const val EDGE_COOLDOWN_DURATION_NS = 300_000_000L
    const val EDGE_SCROLL_DURATION_MS = 280
    const val PRE_LIFT_DELAY_MS = 140L
    const val PRE_LIFT_HANDOFF_LIFT = 0.45f
    const val PRE_LIFT_SCALE_BOOST = 0.032f
    val PreLiftFloatY = 2.dp
    val PreLiftShadowElevation = 6.dp
    const val PEEK_SCALE_BOOST = 0.045f
    val PeekNudgeY = 7.dp
    const val PEEK_TILT_DEG = -1.1f
    val PeekShadowElevation = 9.dp
    const val PEEK_DOCK_PULSE_SCALE_BOOST = 0.09f
    val DockSlotWellBorderRest = 0.75.dp
    val DockSlotWellBorderActive = 1.2.dp
    const val ICON_PRESS_SCALE = 0.85f
    const val ICON_ROTATE_SWAP_DEG = 76f
    const val ICON_AXIS_FLIP_DEG = 24f
    const val ICON_MORE_SPIN_DEG = 90f
    const val ICON_SWAP_MIN_SCALE = 0.62f
    const val ICON_POP_MIN_SCALE = 0.72f
    const val ICON_ENTER_FADE_MS = 150
    const val ICON_EXIT_MS = 115
    const val ICON_BOUNCE_POP_SCALE_VELOCITY = 8.2f
    const val ICON_BOUNCE_POP_TILT_VELOCITY = -340f
    const val ICON_TAP_POP_SCALE_VELOCITY = 5.2f
    const val ICON_TAP_POP_TILT_VELOCITY = -270f
    const val ICON_REWIND_ROTATION_VELOCITY = -1120f
    const val ICON_REWIND_SCALE_VELOCITY = 4.2f
    val BackParallaxOffset = 56.dp
    const val BACK_ALPHA_FACTOR = 0.85f
    const val BACK_SCALE_FACTOR = 0.06f
    val SubPanelBackShift = 24.dp
    const val SUB_PANEL_BACK_ALPHA_FACTOR = 0.85f
    const val SUB_PANEL_BACK_SCALE_FACTOR = 0.08f
    val PanelTransformOrigin = TransformOrigin(0.5f, 1f)
}

private enum class ReaderIconMotion {
    RotateSwap,
    BouncePop,
    AxisFlip,
    RewindNudge,
    TapPop,
}

private fun ReaderDockAction.iconMotion(): ReaderIconMotion = when (this) {
    ReaderDockAction.ThemeMode,
    ReaderDockAction.Brightness,
    ReaderDockAction.ScreenOrientation -> ReaderIconMotion.RotateSwap
    ReaderDockAction.Bookmark,
    ReaderDockAction.AutoTurn,
    ReaderDockAction.KeepScreenOn,
    ReaderDockAction.BookStyle,
    ReaderDockAction.OneHandedMode,
    ReaderDockAction.ChineseConversion -> ReaderIconMotion.BouncePop
    ReaderDockAction.PageMode,
    ReaderDockAction.WritingMode -> ReaderIconMotion.AxisFlip
    ReaderDockAction.JumpBack -> ReaderIconMotion.RewindNudge
    ReaderDockAction.Toc,
    ReaderDockAction.Gallery,
    ReaderDockAction.Note,
    ReaderDockAction.Settings,
    ReaderDockAction.Search,
    ReaderDockAction.ReadAloud -> ReaderIconMotion.TapPop
}

private class MutableRef<T>(var value: T)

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

sealed interface DockActionItem {
    val action: ReaderDockAction
    val contentDescription: String
    val label: String
    val enabled: Boolean get() = true
    val dismissOnInvoke: Boolean get() = this is SheetLauncher

    data class SheetLauncher(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isSheetOpen: Boolean = false,
        override val enabled: Boolean = true,
        override val dismissOnInvoke: Boolean = true,
        val onClick: () -> Unit
    ) : DockActionItem

    data class PanelLauncher(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isPanelOpen: Boolean = false,
        val isHighlighted: Boolean = isPanelOpen,
        override val enabled: Boolean = true,
        val onOpenPanel: () -> Unit
    ) : DockActionItem {
        override val dismissOnInvoke: Boolean = false
    }

    data class ToggleShortcut(
        override val action: ReaderDockAction,
        val inactiveIcon: ImageVector,
        val activeIcon: ImageVector = inactiveIcon,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isActive: Boolean,
        override val enabled: Boolean = true,
        val onToggle: () -> Unit
    ) : DockActionItem

    data class CycleShortcut(
        override val action: ReaderDockAction,
        val icon: ImageVector,
        override val contentDescription: String,
        override val label: String = contentDescription,
        val isHighlighted: Boolean = false,
        override val enabled: Boolean = true,
        val onCycle: () -> Unit
    ) : DockActionItem
}

@Composable
fun ReaderDock(
    visible: Boolean,
    currentChapterTitle: String,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentProgressPercent: Float = 0f,
    currentChapterIndex: Int = -1,
    chapters: List<Chapter> = emptyList(),
    chapterBreakpoints: FloatArray = FloatArray(0),
    visibleDividers: List<Float> = emptyList(),
    canPrevChapter: Boolean = false,
    canNextChapter: Boolean = false,
    onPrevChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    actions: List<DockActionItem> = emptyList(),
    activePanel: ReaderDockPanel = ReaderDockPanel.Progress,
    onSelectPanel: (ReaderDockPanel) -> Unit = {},
    onReorderActions: (List<ReaderDockAction>) -> Unit = {},
    shouldAutoPeekReorder: Boolean = false,
    onConsumeReorderPeek: () -> Unit = {},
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
    val lastVisibleBarModeRef = remember { MutableRef(ReaderBottomBarMode.Controls) }
    val displayBarMode = if (isDockVisible) {
        lastVisibleBarModeRef.value = barMode
        barMode
    } else {
        lastVisibleBarModeRef.value
    }

    AnimatedVisibility(
        visible = isDockVisible,
        enter = resolveDockEnterTransition(displayBarMode, suppressEnterAnimation),
        exit = resolveDockExitTransition(displayBarMode),
        modifier = modifier
    ) {
        ReportSnapshotObstruction()
        val haptics = AperireHaptics.current

        val actionOrder = remember(actions) { actions.map { it.action } }
        val itemsByAction = remember(actions) { actions.associateBy { it.action } }
        val reorderState = rememberDockReorderState(actionOrder)
        val peekState = rememberDockReorderPeekState()
        var manualPeekNonce by remember { mutableIntStateOf(0) }
        var handledManualPeekNonce by remember { mutableIntStateOf(0) }
        var hasPlayedAutoPeekInSession by remember { mutableStateOf(false) }

        SideEffect {
            reorderState.haptics = haptics
            reorderState.onCommit = onReorderActions
        }
        LaunchedEffect(actionOrder) { reorderState.syncExternal(actionOrder) }

        val orderedActions = remember(reorderState.order, itemsByAction) {
            reorderState.order.mapNotNull(itemsByAction::get)
        }
        val isControlsActive = barMode == ReaderBottomBarMode.Controls
        val hasOverflow = orderedActions.size > ReaderDockMath.PINNED_SLOT_COUNT
        val pinnedActions = remember(orderedActions) {
            orderedActions.take(ReaderDockMath.PINNED_SLOT_COUNT)
        }
        val overflowActions = remember(orderedActions) {
            orderedActions.drop(ReaderDockMath.PINNED_SLOT_COUNT)
        }
        val resolvedPanel = resolveDockPanel(activePanel, hasOverflow)
        val isMoreActionsOpen = resolvedPanel == ReaderDockPanel.MoreActions
        val isReorderActive = isControlsActive && hasOverflow && isMoreActionsOpen
        val canDragPinned = isControlsActive && hasOverflow && resolvedPanel !is ReaderDockPanel.ActionConfig

        DockReorderLifecycleEffects(
            isControlsActive = isControlsActive,
            isMoreActionsOpen = isMoreActionsOpen,
            canDragPinned = canDragPinned,
            reorderState = reorderState,
            peekState = peekState,
        )

        val dockBackProgress = rememberLatchedBackProgress(
            progressState = backProgressState,
            visible = isDockVisible,
            isActiveTarget = { isDockBackTarget(barMode, resolvedPanel) },
        )
        val panelShadowBleedH = maxOf(
            AperireShadowLevel.Panel.bleedHorizontal,
            AperireShadowLevel.Floating.bleedHorizontal
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .cancelPeekOnTouch(peekState)
                .dockRootPredictiveBack(dockBackProgress)
                .readerDockRootInsetsLayout(shadowBleedH = panelShadowBleedH)
                .onPlaced { reorderState.updateRoot(it) },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = DockTokens.ContainerMaxWidth + panelShadowBleedH * 2)
                    .fillMaxWidth()
            ) {
                AnimatedVisibility(
                    visible = displayBarMode == ReaderBottomBarMode.Controls,
                    enter = dockSubPanelHostEnterTransition(),
                    exit = dockSubPanelHostExitTransition(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ReaderDockPanelHost(
                        resolvedPanel = resolvedPanel,
                        panelShadowBleedH = panelShadowBleedH,
                        currentChapterTitle = currentChapterTitle,
                        currentProgressPercent = currentProgressPercent,
                        currentChapterIndex = currentChapterIndex,
                        chapters = chapters,
                        chapterBreakpoints = chapterBreakpoints,
                        visibleDividers = visibleDividers,
                        canPrevChapter = canPrevChapter,
                        canNextChapter = canNextChapter,
                        onProgressChange = onProgressChange,
                        onPrevChapter = onPrevChapter,
                        onNextChapter = onNextChapter,
                        overflowActions = overflowActions,
                        pinnedCount = pinnedActions.size,
                        reorderState = reorderState,
                        peekState = peekState,
                        isReorderActive = isReorderActive,
                        shouldAutoPeek = shouldAutoPeekReorder && !hasPlayedAutoPeekInSession,
                        manualPeekNonce = manualPeekNonce,
                        handledManualPeekNonce = handledManualPeekNonce,
                        onConsumeAutoPeek = {
                            hasPlayedAutoPeekInSession = true
                            onConsumeReorderPeek()
                        },
                        onConsumeManualPeek = { handledManualPeekNonce = it },
                        onDismissMoreActions = { onSelectPanel(ReaderDockPanel.Progress) },
                        backProgressState = backProgressState,
                        actionConfigContent = actionConfigContent
                    )
                }

                ReaderDockCapsuleBar(
                    displayBarMode = displayBarMode,
                    isControlsActive = isControlsActive,
                    hasActions = orderedActions.isNotEmpty(),
                    pinnedActions = pinnedActions,
                    hasOverflow = hasOverflow,
                    isMoreActionsOpen = isMoreActionsOpen,
                    canDragPinned = canDragPinned,
                    reorderState = reorderState,
                    peekState = peekState,
                    panelShadowBleedH = panelShadowBleedH,
                    onEnsureMoreActionsOpen = {
                        if (resolvedPanel != ReaderDockPanel.MoreActions) {
                            onSelectPanel(ReaderDockPanel.MoreActions)
                        }
                    },
                    onToggleMoreActions = {
                        onSelectPanel(
                            if (isMoreActionsOpen) ReaderDockPanel.Progress else ReaderDockPanel.MoreActions
                        )
                    },
                    onTriggerManualPeek = {
                        if (!isMoreActionsOpen) {
                            onSelectPanel(ReaderDockPanel.MoreActions)
                        }
                        manualPeekNonce++
                    },
                    searchDockContent = searchDockContent,
                    readAloudDockContent = readAloudDockContent,
                    onCapsuleBoundsOnScreen = onCapsuleBoundsOnScreen,
                    capsuleAlphaProvider = capsuleAlphaProvider,
                )
            }

            val ghostItem = reorderState.draggingAction?.let(itemsByAction::get)
            if (isControlsActive && ghostItem != null) {
                MorphingGhost(
                    state = reorderState,
                    item = ghostItem,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }
    }
}

private fun resolveDockPanel(activePanel: ReaderDockPanel, hasOverflow: Boolean): ReaderDockPanel =
    if (activePanel == ReaderDockPanel.MoreActions && !hasOverflow) {
        ReaderDockPanel.Progress
    } else {
        activePanel
    }

private fun isDockBackTarget(barMode: ReaderBottomBarMode, resolvedPanel: ReaderDockPanel): Boolean =
    (barMode == ReaderBottomBarMode.Controls && resolvedPanel == ReaderDockPanel.Progress) ||
        barMode == ReaderBottomBarMode.Search

private fun resolveDockEnterTransition(
    displayBarMode: ReaderBottomBarMode,
    suppressEnterAnimation: Boolean,
): EnterTransition = when {
    suppressEnterAnimation -> EnterTransition.None
    displayBarMode == ReaderBottomBarMode.Search -> fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
        animationSpec = MotionTokens.bouncyInteractive(),
        initialScale = 0.93f,
        transformOrigin = DockTokens.PanelTransformOrigin
    )
    else -> slideInVertically(
        animationSpec = MotionTokens.smoothPlacement(),
        initialOffsetY = { it }
    ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
        animationSpec = MotionTokens.smoothPlacement(),
        initialScale = 0.96f,
        transformOrigin = DockTokens.PanelTransformOrigin
    )
}

private fun resolveDockExitTransition(displayBarMode: ReaderBottomBarMode): ExitTransition =
    if (displayBarMode == ReaderBottomBarMode.Search) {
        fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.94f,
            transformOrigin = DockTokens.PanelTransformOrigin
        )
    } else {
        slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.96f,
            transformOrigin = DockTokens.PanelTransformOrigin
        )
    }

private fun dockSubPanelHostEnterTransition(): EnterTransition =
    fadeIn(MotionTokens.smoothPlacement()) +
        scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            initialScale = 0.92f,
            transformOrigin = DockTokens.PanelTransformOrigin
        ) +
        slideInVertically(MotionTokens.SmoothPlacementIntOffset) { it / 10 }

private fun dockSubPanelHostExitTransition(): ExitTransition =
    fadeOut(MotionTokens.smoothPlacement()) +
        scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.92f,
            transformOrigin = DockTokens.PanelTransformOrigin
        ) +
        slideOutVertically(MotionTokens.SmoothPlacementIntOffset) { it / 10 }

@Composable
private fun DockReorderLifecycleEffects(
    isControlsActive: Boolean,
    isMoreActionsOpen: Boolean,
    canDragPinned: Boolean,
    reorderState: DockReorderState,
    peekState: DockReorderPeekState,
) {
    LaunchedEffect(isControlsActive, canDragPinned) {
        if (!isControlsActive || !canDragPinned) {
            reorderState.cancelOrFinishDrag()
        }
    }
    LaunchedEffect(isControlsActive, isMoreActionsOpen, reorderState.isDragging) {
        if (!isControlsActive || !isMoreActionsOpen || reorderState.isDragging) {
            peekState.cancel()
        }
    }
    DisposableEffect(reorderState, peekState) {
        onDispose {
            peekState.cancel()
            reorderState.cancelOrFinishDrag()
        }
    }
}

@Composable
private fun ReaderDockCapsuleBar(
    displayBarMode: ReaderBottomBarMode,
    isControlsActive: Boolean,
    hasActions: Boolean,
    pinnedActions: List<DockActionItem>,
    hasOverflow: Boolean,
    isMoreActionsOpen: Boolean,
    canDragPinned: Boolean,
    reorderState: DockReorderState,
    peekState: DockReorderPeekState,
    panelShadowBleedH: Dp,
    onEnsureMoreActionsOpen: () -> Unit,
    onToggleMoreActions: () -> Unit,
    onTriggerManualPeek: () -> Unit,
    searchDockContent: (@Composable () -> Unit)?,
    readAloudDockContent: (@Composable () -> Unit)?,
    onCapsuleBoundsOnScreen: ((Rect) -> Unit)?,
    capsuleAlphaProvider: () -> Float,
) {
    val hasContent = when (displayBarMode) {
        ReaderBottomBarMode.Controls -> hasActions
        ReaderBottomBarMode.Search -> searchDockContent != null
        ReaderBottomBarMode.ReadAloud -> readAloudDockContent != null
        ReaderBottomBarMode.Hidden -> false
    }
    if (!hasContent) return

    val slotWellRevealState = animateFloatAsState(
        targetValue = if (isControlsActive && (isMoreActionsOpen || reorderState.isDragging)) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dock_slot_well_reveal"
    )
    val dockDropCueState = animateFloatAsState(
        targetValue = if (isControlsActive && reorderState.isDraggingFromOverflow) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dock_slot_drop_cue"
    )
    val currentView = LocalView.current
    AperireDockSurface(
        modifier = Modifier
            .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                alpha = capsuleAlphaProvider().coerceIn(0f, 1f)
            }
            .padding(horizontal = panelShadowBleedH)
            .widthIn(max = DockTokens.SubPanelMaxWidth)
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (onCapsuleBoundsOnScreen != null) {
                    computeBoundsOnScreen(currentView, coords)?.let(onCapsuleBoundsOnScreen)
                }
            }
    ) {
        AnimatedContent(
            targetState = displayBarMode,
            transitionSpec = { dockCapsuleContentTransitionSpec() },
            contentAlignment = Alignment.Center,
            label = "reader_dock_capsule_mode",
            modifier = Modifier.fillMaxSize()
        ) { capsuleMode ->
            when (capsuleMode) {
                ReaderBottomBarMode.Controls -> PinnedDockBarContent(
                    pinnedActions = pinnedActions,
                    hasOverflow = hasOverflow,
                    isMoreActionsOpen = isMoreActionsOpen,
                    canDragPinned = canDragPinned,
                    reorderState = reorderState,
                    peekState = peekState,
                    slotWellRevealProvider = { slotWellRevealState.value },
                    dockDropCueProvider = { dockDropCueState.value },
                    onEnsureMoreActionsOpen = onEnsureMoreActionsOpen,
                    onToggleMoreActions = onToggleMoreActions,
                    onTriggerManualPeek = onTriggerManualPeek,
                )
                ReaderBottomBarMode.Search -> searchDockContent?.invoke()
                ReaderBottomBarMode.ReadAloud -> readAloudDockContent?.invoke()
                ReaderBottomBarMode.Hidden -> Unit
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
        AperireShadowLevel.Floating.bleedHorizontal
    )
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
            animationSpec = MotionTokens.smoothPlacement(),
            initialScale = 0.96f,
            transformOrigin = DockTokens.PanelTransformOrigin
        ),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.96f,
            transformOrigin = DockTokens.PanelTransformOrigin
        ),
        modifier = modifier
    ) {
        ReportSnapshotObstruction()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .readerDockRootInsetsLayout(shadowBleedH = shadowBleedH),
            contentAlignment = Alignment.BottomCenter
        ) {
            AperireDockSurface(
                modifier = Modifier
                    .padding(horizontal = shadowBleedH)
                    .widthIn(max = DockTokens.SubPanelMaxWidth)
                    .fillMaxWidth(),
                content = content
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
        .displayCutoutPadding()
        .windowInsetsPadding(navInsets.only(WindowInsetsSides.Horizontal))
        .layout { measurable, constraints ->
            val bottomPx = AperireDockMetrics.resolveBottomOffsetPx(
                navigationBarBottomPx = navInsets.getBottom(this),
                mandatoryGesturesBottomPx = gestureInsets.getBottom(this),
                imeBottomPx = imeInsets.getBottom(this),
                bottomMarginPx = AperireDockMetrics.BottomMargin.roundToPx(),
            )
            val topPx = AperireDockMetrics.BottomMargin.roundToPx()
            val horizontalPx = (DockTokens.HorizontalMargin - shadowBleedH).roundToPx().coerceAtLeast(0)
            val placeable = measurable.measure(
                constraints.offset(horizontal = -horizontalPx * 2, vertical = -(topPx + bottomPx)),
            )
            val width = constraints.constrainWidth(placeable.width + horizontalPx * 2)
            val height = constraints.constrainHeight(placeable.height + topPx + bottomPx)
            layout(width, height) { placeable.placeRelative(horizontalPx, topPx) }
        }
}

private fun AnimatedContentTransitionScope<ReaderBottomBarMode>.dockCapsuleContentTransitionSpec(): ContentTransform {
    val smooth = MotionTokens.smoothPlacement<Float>()
    val snappy = MotionTokens.snappyToggle<Float>()
    val contentTransform = (fadeIn(smooth) + scaleIn(smooth, initialScale = 0.96f)) togetherWith
        (fadeOut(snappy) + scaleOut(smooth, targetScale = 0.96f))
    return contentTransform.using(SizeTransform(clip = false))
}

@Composable
private fun ReaderDockPanelHost(
    resolvedPanel: ReaderDockPanel,
    panelShadowBleedH: Dp,
    currentChapterTitle: String,
    currentProgressPercent: Float,
    currentChapterIndex: Int,
    chapters: List<Chapter>,
    chapterBreakpoints: FloatArray,
    visibleDividers: List<Float>,
    canPrevChapter: Boolean,
    canNextChapter: Boolean,
    onProgressChange: (Float) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    overflowActions: List<DockActionItem>,
    pinnedCount: Int,
    reorderState: DockReorderState,
    peekState: DockReorderPeekState,
    isReorderActive: Boolean,
    shouldAutoPeek: Boolean,
    manualPeekNonce: Int,
    handledManualPeekNonce: Int,
    onConsumeAutoPeek: () -> Unit,
    onConsumeManualPeek: (Int) -> Unit,
    onDismissMoreActions: () -> Unit,
    backProgressState: PredictiveBackProgressState?,
    actionConfigContent: (@Composable (ReaderDockAction) -> Unit)?
) {
    AnimatedContent(
        targetState = resolvedPanel,
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = { dockPanelTransitionSpec() },
        label = "reader_dock_panel_transition",
        modifier = Modifier.fillMaxWidth()
    ) { panel ->
        when (panel) {
            ReaderDockPanel.Progress -> {
                ReaderProgressPanel(
                    isVisible = resolvedPanel == ReaderDockPanel.Progress,
                    currentChapterTitle = currentChapterTitle,
                    currentProgressPercent = currentProgressPercent,
                    currentChapterIndex = currentChapterIndex,
                    chapters = chapters,
                    chapterBreakpoints = chapterBreakpoints,
                    visibleDividers = visibleDividers,
                    canPrevChapter = canPrevChapter,
                    canNextChapter = canNextChapter,
                    onProgressChange = onProgressChange,
                    onPrevChapter = onPrevChapter,
                    onNextChapter = onNextChapter,
                    modifier = Modifier.padding(horizontal = panelShadowBleedH)
                )
            }
            ReaderDockPanel.MoreActions -> {
                val subPanelBackProgress = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = resolvedPanel == ReaderDockPanel.MoreActions,
                )
                val isPanelSettled = !transition.isRunning && resolvedPanel == ReaderDockPanel.MoreActions
                ActionPanelSection(
                    overflowActions = overflowActions,
                    pinnedCount = pinnedCount,
                    reorderState = reorderState,
                    peekState = peekState,
                    reorderEnabled = isReorderActive,
                    isPanelSettled = isPanelSettled,
                    shouldAutoPeek = shouldAutoPeek,
                    manualPeekNonce = manualPeekNonce,
                    handledManualPeekNonce = handledManualPeekNonce,
                    onConsumeAutoPeek = onConsumeAutoPeek,
                    onConsumeManualPeek = onConsumeManualPeek,
                    onDismissRequest = onDismissMoreActions,
                    modifier = Modifier.dockSubPanelPredictiveBack(subPanelBackProgress),
                )
            }
            is ReaderDockPanel.ActionConfig -> {
                val subPanelBackProgress = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = resolvedPanel == panel,
                )
                DockSubPanelSurface(
                    modifier = Modifier.dockSubPanelPredictiveBack(subPanelBackProgress),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(DockTokens.SubPanelPadding)
                    ) {
                        actionConfigContent?.invoke(panel.action)
                    }
                }
            }
        }
    }
}

private fun Modifier.dockRootPredictiveBack(
    backProgressProvider: () -> Float,
): Modifier = graphicsLayer {
    val p = backProgressProvider()
    if (p > 0f) {
        alpha = (1f - p * DockTokens.BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
        translationY = p * DockTokens.BackParallaxOffset.toPx()
        val scale = 1f - p * DockTokens.BACK_SCALE_FACTOR
        scaleX = scale
        scaleY = scale
        transformOrigin = DockTokens.PanelTransformOrigin
    }
}

@Composable
private fun PinnedDockBarContent(
    pinnedActions: List<DockActionItem>,
    hasOverflow: Boolean,
    isMoreActionsOpen: Boolean,
    canDragPinned: Boolean,
    reorderState: DockReorderState,
    peekState: DockReorderPeekState,
    slotWellRevealProvider: () -> Float,
    dockDropCueProvider: () -> Float,
    onEnsureMoreActionsOpen: () -> Unit,
    onToggleMoreActions: () -> Unit,
    onTriggerManualPeek: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        pinnedActions.forEachIndexed { index, action ->
            val isPeekDockTarget = peekState.dockSlotIndex == index
            ReorderSlot(
                state = reorderState,
                index = index,
                action = action.action,
                enabled = canDragPinned,
                wellShape = CircleShape,
                onBeforeStartDrag = onEnsureMoreActionsOpen,
                dockWellRevealProvider = slotWellRevealProvider,
                dockDropCueProvider = dockDropCueProvider,
                dockPulseProvider = if (isPeekDockTarget) {
                    { peekState.dockPulse.value }
                } else {
                    null
                },
                modifier = Modifier.size(DockTokens.ActionSlotSize)
            ) {
                DockActionButton(action = action)
            }
        }

        if (hasOverflow) {
            MoreActionButton(
                isOpen = isMoreActionsOpen,
                onClick = onToggleMoreActions,
                onLongClick = onTriggerManualPeek
            )
        }
    }
}

private fun Modifier.cancelPeekOnTouch(peekState: DockReorderPeekState): Modifier =
    pointerInput(peekState) {
        awaitEachGesture {
            var active = true
            while (active) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (peekState.isPlaying && event.changes.any { it.changedToDownIgnoreConsumed() }) {
                    peekState.cancel()
                }
                active = event.changes.any { it.pressed }
            }
        }
    }

// endregion

// region 2. 动作按钮与二级面板容器

private fun AnimatedContentTransitionScope<ReaderDockPanel>.dockPanelTransitionSpec(): ContentTransform {
    val smooth = MotionTokens.smoothPlacement<Float>()
    val smoothOffset = MotionTokens.SmoothPlacementIntOffset
    val origin = DockTokens.PanelTransformOrigin
    val isInitialProgress = initialState == ReaderDockPanel.Progress
    val isTargetProgress = targetState == ReaderDockPanel.Progress
    val contentTransform = when {
        isInitialProgress && !isTargetProgress -> {
            (fadeIn(smooth) +
                scaleIn(MotionTokens.bouncyInteractive(), initialScale = 0.90f, transformOrigin = origin) +
                slideInVertically(smoothOffset) { it / 12 }) togetherWith
                (fadeOut(smooth) + scaleOut(smooth, targetScale = 0.94f, transformOrigin = origin))
        }
        !isInitialProgress && isTargetProgress -> {
            (fadeIn(smooth) + scaleIn(smooth, initialScale = 0.94f, transformOrigin = origin)) togetherWith
                (fadeOut(smooth) +
                    scaleOut(smooth, targetScale = 0.90f, transformOrigin = origin) +
                    slideOutVertically(smoothOffset) { it / 12 })
        }
        else -> {
            val dir = if (targetState is ReaderDockPanel.ActionConfig && initialState is ReaderDockPanel.MoreActions) 1 else -1
            (slideInHorizontally(smoothOffset) { dir * it / 4 } + fadeIn(smooth)) togetherWith
                (slideOutHorizontally(smoothOffset) { -dir * it / 4 } + fadeOut(smooth))
        }
    }
    return contentTransform.using(SizeTransform(clip = false) { _, _ -> MotionTokens.smoothPlacement() })
}

private fun Modifier.dockSubPanelPredictiveBack(
    backProgressProvider: () -> Float,
): Modifier = graphicsLayer {
    val p = backProgressProvider()
    if (p > 0f) {
        alpha = (1f - p * DockTokens.SUB_PANEL_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
        translationY = p * DockTokens.SubPanelBackShift.toPx()
        val scale = 1f - p * DockTokens.SUB_PANEL_BACK_SCALE_FACTOR
        scaleX = scale
        scaleY = scale
        transformOrigin = DockTokens.PanelTransformOrigin
    }
}

@Composable
private fun DockSubPanelSurface(
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val panelShadowBleedH = AperireShadowLevel.Panel.bleedHorizontal
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = panelShadowBleedH,
                end = panelShadowBleedH,
                top = AperireShadowLevel.Panel.bleedTop,
                bottom = DockTokens.SubPanelBottomGap
            )
    ) {
        Surface(
            shape = ExpressiveShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = surfaceModifier
                .widthIn(max = DockTokens.SubPanelMaxWidth)
                .fillMaxWidth()
                .aperireDropShadow(
                    shape = ExpressiveShapes.large,
                    level = AperireShadowLevel.Panel
                ),
            content = content
        )
    }
}

internal fun DockActionItem.invoke() {
    when (this) {
        is DockActionItem.SheetLauncher -> onClick()
        is DockActionItem.PanelLauncher -> onOpenPanel()
        is DockActionItem.ToggleShortcut -> onToggle()
        is DockActionItem.CycleShortcut -> onCycle()
    }
}

internal fun DockActionItem.displayIcon(): ImageVector = when (this) {
    is DockActionItem.SheetLauncher -> icon
    is DockActionItem.PanelLauncher -> icon
    is DockActionItem.ToggleShortcut -> if (isActive) activeIcon else inactiveIcon
    is DockActionItem.CycleShortcut -> icon
}

internal fun DockActionItem.isItemActive(): Boolean = when (this) {
    is DockActionItem.SheetLauncher -> isSheetOpen
    is DockActionItem.PanelLauncher -> isPanelOpen || isHighlighted
    is DockActionItem.ToggleShortcut -> isActive
    is DockActionItem.CycleShortcut -> isHighlighted
}

/**
 * 阅读器次要功能面板：与底部 Dock 同树内联渲染、叠放于进度控制区位置，
 * 使面板磁贴与 Dock 槽位共享 [DockReorderState] 的根坐标系以支持跨区拖拽重排。
 * 面板槽位全局索引自 [ReaderDockMath.PINNED_SLOT_COUNT] 起按 2 列行优先编号。
 */
@Composable
private fun ActionPanelSection(
    overflowActions: List<DockActionItem>,
    pinnedCount: Int,
    reorderState: DockReorderState,
    peekState: DockReorderPeekState,
    reorderEnabled: Boolean,
    isPanelSettled: Boolean,
    shouldAutoPeek: Boolean,
    manualPeekNonce: Int,
    handledManualPeekNonce: Int,
    onConsumeAutoPeek: () -> Unit,
    onConsumeManualPeek: (Int) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pages = remember(overflowActions) {
        overflowActions.chunked(DockTokens.PANEL_ITEMS_PER_PAGE)
    }
    val pageCount = pages.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    val rowsToReserve = if (pageCount > 1) {
        DockTokens.PANEL_ROWS_PER_PAGE
    } else {
        ((overflowActions.size + DockTokens.PANEL_COLUMNS - 1) / DockTokens.PANEL_COLUMNS)
            .coerceAtLeast(1)
    }
    val pagerHeight = DockTokens.CardHeight * rowsToReserve +
        DockTokens.PanelRowSpacing * (rowsToReserve - 1)

    val panelCoordinatesRef = remember { MutableRef<LayoutCoordinates?>(null) }
    val pageTurnJobRef = remember { MutableRef<Job?>(null) }

    val edgeWidthPx = with(density) { DockTokens.EdgeTriggerWidth.toPx() }
    val topSlopPx = with(density) { DockTokens.EdgeTopSlop.toPx() }
    val bottomSlopPx = with(density) { DockTokens.EdgeBottomSlop.toPx() }
    val verticalPaddingPx = with(density) { DockTokens.PanelVerticalPadding.toPx() }
    val rowPitchPx = with(density) { (DockTokens.CardHeight + DockTokens.PanelRowSpacing).toPx() }

    val resolvePanelBounds: () -> Rect? = remember(reorderState) {
        {
            val root = reorderState.root
            val coords = panelCoordinatesRef.value
            if (root != null && coords != null && root.isAttached && coords.isAttached) {
                root.localBoundingBoxOf(coords, clipBounds = false)
            } else {
                null
            }
        }
    }

    LaunchedEffect(pagerState, reorderState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.currentPage }
            .collect { (isScrolling, currentPage) ->
                val isPageTurning = pageTurnJobRef.value?.isActive == true
                reorderState.hitTestSuspended = isScrolling || isPageTurning
                if (!isScrolling && !isPageTurning) {
                    reorderState.activeOverflowPage = currentPage
                }
            }
    }

    DisposableEffect(reorderState) {
        reorderState.overflowItemsPerPage = DockTokens.PANEL_ITEMS_PER_PAGE
        reorderState.onBeforeSettle = { pageTurnJobRef.value?.join() }
        onDispose {
            pageTurnJobRef.value?.cancel()
            pageTurnJobRef.value = null
            reorderState.activeOverflowPage = 0
            reorderState.hitTestSuspended = false
            reorderState.onBeforeSettle = null
        }
    }

    val latestConsumeAutoPeek by rememberUpdatedState(onConsumeAutoPeek)
    val latestConsumeManualPeek by rememberUpdatedState(onConsumeManualPeek)

    LaunchedEffect(
        isPanelSettled,
        shouldAutoPeek,
        manualPeekNonce,
        handledManualPeekNonce,
        reorderEnabled,
        reorderState.isDragging,
        pagerState.isScrollInProgress,
        overflowActions.size,
        pinnedCount
    ) {
        val canTriggerPeek = isPanelSettled && reorderEnabled && !reorderState.isDragging
        if (!canTriggerPeek || pagerState.isScrollInProgress) return@LaunchedEffect

        val isManualTrigger = manualPeekNonce > handledManualPeekNonce
        val isAutoTrigger = !isManualTrigger && shouldAutoPeek
        if (!isManualTrigger && !isAutoTrigger) return@LaunchedEffect

        val targets = resolveReorderPeekTargets(
            overflowCount = overflowActions.size,
            pinnedCount = pinnedCount,
            currentPage = pagerState.currentPage
        ) ?: return@LaunchedEffect

        if (isManualTrigger) {
            latestConsumeManualPeek(manualPeekNonce)
        } else {
            latestConsumeAutoPeek()
        }
        peekState.play(targetCardSlot = targets.first, targetDockSlot = targets.second)
    }

    // 仅以拖拽开关与页数为键，避免 currentPage 在滚动过半时变化把 animateScrollToPage 中途取消
    LaunchedEffect(reorderState.isDragging, pageCount) {
        if (!reorderState.isDragging || pageCount <= 1) return@LaunchedEffect
        var activeDir = 0
        var dwellStartNs = 0L
        var cooldownUntilNs = 0L

        while (reorderState.isDragging) {
            val triggerDir = withFrameNanos { frameNs ->
                if (!reorderState.isDragging) return@withFrameNanos 0
                if (pageTurnJobRef.value?.isActive == true || pagerState.isScrollInProgress || frameNs < cooldownUntilNs) {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos 0
                }
                val bounds = resolvePanelBounds() ?: run {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos 0
                }
                val dir = computeDragEdgeDirection(
                    pointer = reorderState.currentPointer,
                    panelBounds = bounds,
                    edgeWidthPx = edgeWidthPx,
                    topSlopPx = topSlopPx,
                    bottomSlopPx = bottomSlopPx,
                    currentPage = pagerState.currentPage,
                    pageCount = pageCount
                )
                if (dir == 0 || dir != activeDir) {
                    activeDir = dir
                    dwellStartNs = if (dir != 0) frameNs else 0L
                    return@withFrameNanos 0
                }
                if (frameNs - dwellStartNs >= DockTokens.EDGE_DWELL_DURATION_NS) {
                    activeDir = 0
                    dwellStartNs = 0L
                    return@withFrameNanos dir
                }
                0
            }

            if (triggerDir != 0) {
                val targetPage = (pagerState.currentPage + triggerDir).coerceIn(0, pageCount - 1)
                if (targetPage != pagerState.currentPage) {
                    val bounds = resolvePanelBounds()
                    val desiredRow = if (bounds != null && rowPitchPx > 0f) {
                        ((reorderState.currentPointer.y - bounds.top - verticalPaddingPx) / rowPitchPx)
                            .toInt()
                            .coerceIn(0, DockTokens.PANEL_ROWS_PER_PAGE - 1)
                    } else {
                        0
                    }
                    reorderState.moveDraggingToPage(
                        targetPage = targetPage,
                        desiredRow = desiredRow,
                        flipDirection = triggerDir
                    )
                    val previousJob = pageTurnJobRef.value
                    reorderState.hitTestSuspended = true
                    val newJob = scope.launch {
                        previousJob?.cancelAndJoin()
                        pagerState.animateScrollToPage(
                            page = targetPage,
                            animationSpec = tween(
                                durationMillis = DockTokens.EDGE_SCROLL_DURATION_MS,
                                easing = MotionTokens.M3EmphasizedEasing
                            )
                        )
                    }
                    pageTurnJobRef.value = newJob
                    try {
                        newJob.join()
                    } finally {
                        if (pageTurnJobRef.value === newJob) {
                            pageTurnJobRef.value = null
                        }
                        reorderState.hitTestSuspended = pagerState.isScrollInProgress
                        if (!pagerState.isScrollInProgress) {
                            reorderState.activeOverflowPage = pagerState.currentPage
                        }
                    }
                    withFrameNanos { finishNs ->
                        cooldownUntilNs = finishNs + DockTokens.EDGE_COOLDOWN_DURATION_NS
                    }
                }
            }
        }
    }

    DockSubPanelSurface(
        modifier = modifier,
        surfaceModifier = Modifier.onPlaced { panelCoordinatesRef.value = it }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = DockTokens.PanelVerticalPadding)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = pageCount,
                userScrollEnabled = !reorderState.isDragging && !reorderState.isSettling,
                contentPadding = PaddingValues(horizontal = DockTokens.PanelHorizontalPadding),
                pageSpacing = DockTokens.PanelPageSpacing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pagerHeight)
            ) { pageIndex ->
                val pageActions = pages.getOrElse(pageIndex) { emptyList() }
                val isPageActive = pageIndex == pagerState.currentPage
                Column(
                    verticalArrangement = Arrangement.spacedBy(DockTokens.PanelRowSpacing),
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                ) {
                    pageActions.chunked(DockTokens.PANEL_COLUMNS).forEachIndexed { row, rowActions ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(DockTokens.PanelColSpacing),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowActions.forEachIndexed { col, action ->
                                val slotIndex = ReaderDockMath.PINNED_SLOT_COUNT +
                                    pageIndex * DockTokens.PANEL_ITEMS_PER_PAGE +
                                    row * DockTokens.PANEL_COLUMNS +
                                    col
                                val isTileActive = action.isItemActive() && action.enabled
                                val isPeekCardTarget = peekState.cardSlotIndex == slotIndex
                                ReorderSlot(
                                    state = reorderState,
                                    index = slotIndex,
                                    action = action.action,
                                    enabled = reorderEnabled,
                                    canStartDrag = isPageActive && !pagerState.isScrollInProgress,
                                    wellShape = if (isTileActive) PillShape else DockTokens.CardShape,
                                    peekLiftProvider = if (isPeekCardTarget) {
                                        { peekState.cardLift.value }
                                    } else {
                                        null
                                    },
                                    peekNudgeProvider = if (isPeekCardTarget) {
                                        { peekState.cardNudge.value }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(DockTokens.CardHeight)
                                ) {
                                    ActionPanelCard(
                                        action = action,
                                        onClick = {
                                            if (!action.enabled || pagerState.isScrollInProgress) return@ActionPanelCard
                                            haptics.click()
                                            if (action.dismissOnInvoke) {
                                                onDismissRequest()
                                            }
                                            action.invoke()
                                        }
                                    )
                                }
                            }
                            if (rowActions.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (pageCount > 1) {
                ActionPanelPageIndicator(
                    pageCount = pageCount,
                    currentPage = pagerState.currentPage,
                    onSelectPage = { page ->
                        scope.launch { pagerState.animateScrollToPage(page) }
                    }
                )
            }
        }
    }
}

@Composable
private fun ActionPanelPageIndicator(
    pageCount: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        repeat(pageCount) { index ->
            val isSelected = index == currentPage
            val selectedProgress by animateFloatAsState(
                targetValue = if (isSelected) 1f else 0f,
                animationSpec = MotionTokens.snappyToggle(),
                label = "more_actions_dot_progress"
            )
            val width = lerp(6f, 18f, selectedProgress).dp
            val color = lerpColor(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f),
                MaterialTheme.colorScheme.primary,
                selectedProgress
            )
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(color)
                    .clickable { onSelectPage(index) }
            )
        }
    }
}

private data class ActionTilePalette(
    val container: Color,
    val content: Color,
    val border: Color
)

private fun resolveActionTilePalette(
    colorScheme: ColorScheme,
    isActive: Boolean,
    enabled: Boolean
): ActionTilePalette {
    val isDark = colorScheme.isDark
    return when {
        !enabled -> ActionTilePalette(
            container = colorScheme.surfaceContainerHighest.copy(alpha = if (isDark) 0.28f else 0.45f),
            content = colorScheme.onSurface.copy(alpha = 0.38f),
            border = Color.Transparent
        )
        isActive -> ActionTilePalette(
            container = lerpColor(
                colorScheme.primaryContainer,
                colorScheme.surfaceContainerHigh,
                if (isDark) 0.18f else 0.12f
            ),
            content = colorScheme.onPrimaryContainer,
            border = colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.16f)
        )
        colorScheme.isPureDark -> ActionTilePalette(
            container = colorScheme.surfaceContainerHighest,
            content = colorScheme.onSurface,
            border = colorScheme.onSurface.copy(alpha = 0.05f)
        )
        isDark -> ActionTilePalette(
            container = lerpColor(colorScheme.surfaceContainerHigh, colorScheme.surfaceContainerHighest, 0.72f),
            content = colorScheme.onSurface,
            border = colorScheme.onSurface.copy(alpha = 0.04f)
        )
        else -> ActionTilePalette(
            container = lerpColor(colorScheme.surfaceContainerHighest, colorScheme.outlineVariant, 0.16f),
            content = colorScheme.onSurface,
            border = colorScheme.outlineVariant.copy(alpha = 0.18f)
        )
    }
}

@Composable
private fun ActionPanelCard(
    action: DockActionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = action.isItemActive() && action.enabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var tapTick by remember { mutableIntStateOf(0) }
    val colorScheme = MaterialTheme.colorScheme
    val inactivePalette = resolveActionTilePalette(colorScheme, isActive = false, enabled = action.enabled)
    val activePalette = resolveActionTilePalette(colorScheme, isActive = true, enabled = action.enabled)
    val activeProgressState = animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = MotionTokens.snappyToggle(),
        label = "action_tile_active_progress"
    )
    val contentColor = lerpColor(inactivePalette.content, activePalette.content, activeProgressState.value)
    val cardShape = remember(activeProgressState) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                val p = activeProgressState.value
                val radiusPx = with(density) { lerp(DockTokens.CardCorner.toPx(), size.height / 2f, p) }.coerceAtLeast(0f)
                return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radiusPx, radiusPx)))
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val p = activeProgressState.value
                val radiusPx = lerp(DockTokens.CardCorner.toPx(), size.height / 2f, p).coerceAtLeast(0f)
                val corner = CornerRadius(radiusPx, radiusPx)
                drawRoundRect(
                    color = lerpColor(inactivePalette.container, activePalette.container, p),
                    cornerRadius = corner
                )
                val border = lerpColor(inactivePalette.border, activePalette.border, p)
                if (border.alpha > 0f) {
                    drawRoundRect(
                        color = border,
                        cornerRadius = corner,
                        style = Stroke(width = DockTokens.CardBorderWidth.toPx())
                    )
                }
            }
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = rememberPressStateIndication(color = contentColor),
                enabled = action.enabled,
                role = Role.Button,
                onClick = {
                    tapTick++
                    onClick()
                }
            )
            .padding(horizontal = DockTokens.CardHorizontalPadding)
    ) {
        AnimatedActionIcon(
            icon = action.displayIcon(),
            contentDescription = action.contentDescription,
            tint = contentColor,
            motion = action.action.iconMotion(),
            isActive = isActive,
            isPressed = isPressed,
            tapTick = tapTick,
            label = "action_panel_icon_anim_${action.action.name}"
        )

        Spacer(modifier = Modifier.width(DockTokens.CardIconLabelGap))

        AnimatedContent(
            targetState = action.label,
            transitionSpec = {
                fadeIn(MotionTokens.smoothPlacement())
                    .togetherWith(fadeOut(MotionTokens.smoothPlacement()))
            },
            label = "action_panel_label_anim_${action.action.name}",
            modifier = Modifier.weight(1f, fill = false)
        ) { labelText ->
            Text(
                text = labelText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DockActionButton(
    action: DockActionItem,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var tapTick by remember { mutableIntStateOf(0) }
    val isHighlighted = action.isItemActive() && action.enabled

    val highlightProgress by animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dock_action_icon_highlight"
    )
    val iconColor = if (!action.enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    } else {
        lerpColor(
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.primary,
            highlightProgress
        )
    }

    IconButton(
        enabled = action.enabled,
        interactionSource = interactionSource,
        onClick = {
            haptics.click()
            tapTick++
            action.invoke()
        },
        modifier = modifier.size(DockTokens.ActionSlotSize)
    ) {
        AnimatedActionIcon(
            icon = action.displayIcon(),
            contentDescription = action.contentDescription,
            tint = iconColor,
            motion = action.action.iconMotion(),
            isActive = isHighlighted,
            isPressed = isPressed,
            tapTick = tapTick,
            label = "dock_action_anim_${action.action.name}"
        )
    }
}

private fun iconSwapTransition(minScale: Float, axisFlip: Boolean): ContentTransform {
    val enterFade = fadeIn(tween(DockTokens.ICON_ENTER_FADE_MS, easing = MotionTokens.M3DecelerateEasing))
    val enterScale = scaleIn(animationSpec = MotionTokens.iconPlayful(), initialScale = minScale)
    val exitFade = fadeOut(tween(DockTokens.ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing))
    val exitScale = scaleOut(
        animationSpec = tween(DockTokens.ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing),
        targetScale = minScale,
    )
    return if (axisFlip) {
        val enterSlide = slideInVertically(MotionTokens.iconPlayful()) { it / 3 }
        val exitSlide = slideOutVertically(
            tween(DockTokens.ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing)
        ) { -it / 3 }
        (enterFade + enterScale + enterSlide).togetherWith(exitFade + exitScale + exitSlide)
    } else {
        (enterFade + enterScale).togetherWith(exitFade + exitScale)
    }
}

@Composable
private fun SpinSwapIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    minScale: Float,
    axisFlip: Boolean,
    enterRotationDeg: Float,
    exitRotationDeg: Float,
    label: String,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = { iconSwapTransition(minScale = minScale, axisFlip = axisFlip) },
        modifier = modifier,
        label = label
    ) { iconVector ->
        val swapRotationState = if (enterRotationDeg != 0f || exitRotationDeg != 0f) {
            transition.animateFloat(
                transitionSpec = {
                    if (EnterExitState.Visible isTransitioningTo EnterExitState.PostExit) {
                        tween(DockTokens.ICON_EXIT_MS, easing = MotionTokens.M3AccelerateEasing)
                    } else {
                        MotionTokens.IconPlayfulFloat
                    }
                },
                label = "${label}_swap_rot"
            ) { enterExit ->
                when (enterExit) {
                    EnterExitState.PreEnter -> enterRotationDeg
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> exitRotationDeg
                }
            }
        } else {
            null
        }
        Icon(
            imageVector = iconVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(DockTokens.ActionIconSize)
                .graphicsLayer {
                    if (swapRotationState != null) {
                        rotationZ = swapRotationState.value
                    }
                }
        )
    }
}

@Composable
private fun rememberIconImpulseModifier(
    motion: ReaderIconMotion,
    isActive: Boolean,
    pressScaleState: androidx.compose.runtime.State<Float>,
    tapTick: Int
): Modifier {
    val usesImpulse = motion == ReaderIconMotion.BouncePop ||
        motion == ReaderIconMotion.TapPop ||
        motion == ReaderIconMotion.RewindNudge
    if (!usesImpulse) {
        return Modifier.graphicsLayer {
            val scale = pressScaleState.value
            scaleX = scale
            scaleY = scale
        }
    }

    val scaleImpulse = remember { Animatable(1f) }
    val rotationImpulse = remember { Animatable(0f) }
    var hadPreviousActive by remember { mutableStateOf(false) }
    var wasActive by remember { mutableStateOf(isActive) }

    LaunchedEffect(isActive) {
        if (hadPreviousActive && isActive && !wasActive) {
            if (motion == ReaderIconMotion.BouncePop) {
                launch {
                    scaleImpulse.animateTo(
                        targetValue = 1f,
                        initialVelocity = DockTokens.ICON_BOUNCE_POP_SCALE_VELOCITY,
                        animationSpec = MotionTokens.IconPlayfulFloat
                    )
                }
                launch {
                    rotationImpulse.animateTo(
                        targetValue = 0f,
                        initialVelocity = DockTokens.ICON_BOUNCE_POP_TILT_VELOCITY,
                        animationSpec = MotionTokens.IconWiggleFloat
                    )
                }
            } else if (motion == ReaderIconMotion.TapPop) {
                launch {
                    scaleImpulse.animateTo(
                        targetValue = 1f,
                        initialVelocity = DockTokens.ICON_TAP_POP_SCALE_VELOCITY,
                        animationSpec = MotionTokens.IconPlayfulFloat
                    )
                }
            }
        } else if (hadPreviousActive && !isActive && wasActive) {
            launch { scaleImpulse.animateTo(1f, MotionTokens.SmoothPlacementFloat) }
            launch { rotationImpulse.animateTo(0f, MotionTokens.SmoothPlacementFloat) }
        }
        hadPreviousActive = true
        wasActive = isActive
    }

    if (motion == ReaderIconMotion.RewindNudge || motion == ReaderIconMotion.TapPop) {
        LaunchedEffect(tapTick) {
            if (tapTick <= 0) return@LaunchedEffect
            val (scaleVel, rotVel) = if (motion == ReaderIconMotion.RewindNudge) {
                DockTokens.ICON_REWIND_SCALE_VELOCITY to DockTokens.ICON_REWIND_ROTATION_VELOCITY
            } else {
                DockTokens.ICON_TAP_POP_SCALE_VELOCITY to DockTokens.ICON_TAP_POP_TILT_VELOCITY
            }
            launch {
                scaleImpulse.animateTo(1f, initialVelocity = scaleVel, animationSpec = MotionTokens.IconPlayfulFloat)
            }
            launch {
                rotationImpulse.animateTo(0f, initialVelocity = rotVel, animationSpec = MotionTokens.IconWiggleFloat)
            }
        }
    }

    return Modifier.graphicsLayer {
        val scale = pressScaleState.value * scaleImpulse.value
        scaleX = scale
        scaleY = scale
        rotationZ = rotationImpulse.value
    }
}

@Composable
private fun AnimatedActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    motion: ReaderIconMotion,
    isActive: Boolean,
    isPressed: Boolean,
    tapTick: Int,
    label: String
) {
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) DockTokens.ICON_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "${label}_press"
    )
    val impulseModifier = rememberIconImpulseModifier(
        motion = motion,
        isActive = isActive,
        pressScaleState = pressScaleState,
        tapTick = tapTick
    )

    if (motion == ReaderIconMotion.TapPop || motion == ReaderIconMotion.RewindNudge) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = impulseModifier.size(DockTokens.ActionIconSize)
        )
        return
    }

    val swapAngle = when (motion) {
        ReaderIconMotion.RotateSwap -> DockTokens.ICON_ROTATE_SWAP_DEG
        ReaderIconMotion.AxisFlip -> DockTokens.ICON_AXIS_FLIP_DEG
        else -> 0f
    }
    val minScale = if (motion == ReaderIconMotion.RotateSwap) {
        DockTokens.ICON_SWAP_MIN_SCALE
    } else {
        DockTokens.ICON_POP_MIN_SCALE
    }
    SpinSwapIcon(
        icon = icon,
        contentDescription = contentDescription,
        tint = tint,
        minScale = minScale,
        axisFlip = motion == ReaderIconMotion.AxisFlip,
        enterRotationDeg = -swapAngle,
        exitRotationDeg = swapAngle,
        label = label,
        modifier = impulseModifier
    )
}

@Composable
private fun MoreActionButton(
    isOpen: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) DockTokens.ICON_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "more_action_press_scale"
    )
    val openProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "more_action_icon_open"
    )
    val iconColor = lerpColor(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.primary,
        openProgress
    )
    val spinDeg = if (isOpen) -DockTokens.ICON_MORE_SPIN_DEG else DockTokens.ICON_MORE_SPIN_DEG

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(DockTokens.ActionSlotSize)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = DockTokens.ActionSlotSize / 2),
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onClick()
                },
                onLongClick = {
                    haptics.longPress()
                    onLongClick()
                }
            )
    ) {
        SpinSwapIcon(
            icon = if (isOpen) AperireIcons.Close else AperireIcons.MoreHoriz,
            contentDescription = stringResource(R.string.reader_dock_more_actions),
            tint = iconColor,
            minScale = DockTokens.ICON_SWAP_MIN_SCALE,
            axisFlip = false,
            enterRotationDeg = spinDeg,
            exitRotationDeg = spinDeg,
            label = "more_action_icon_spin",
            modifier = Modifier.graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
        )
    }
}

// endregion

// region 3. 跨区拖拽重排状态机与形变浮影

/**
 * 指尖跟随的形变浮影：面板磁贴（16dp 圆角宽卡 + 文字）与 Dock 圆钮之间按 [DockReorderState.morph]
 * 连续插值尺寸、圆角、图标位置与文字透明度；全部几何读取都在 layout / draw 阶段完成。
 */
@Composable
private fun MorphingGhost(
    state: DockReorderState,
    item: DockActionItem,
    modifier: Modifier = Modifier
) {
    val isActive = item.isItemActive() && item.enabled
    val palette = resolveActionTilePalette(
        colorScheme = MaterialTheme.colorScheme,
        isActive = isActive,
        enabled = item.enabled
    )
    val containerColor = palette.container
    val contentColor = palette.content

    val restCardShape = if (isActive) PillShape else DockTokens.CardShape

    fun Density.iconX(): Float {
        val centeredX = (state.ghostSize().width - DockTokens.ActionIconSize.toPx()) / 2f
        return lerp(DockTokens.CardHorizontalPadding.toPx(), centeredX, state.morph.value)
    }

    Box(
        modifier = modifier
            .layout { measurable, _ ->
                val size = state.ghostSize()
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val center = state.ghostCenter()
                val size = state.ghostSize()
                translationX = center.x - size.width / 2f
                translationY = center.y - size.height / 2f
                val l = state.lift.value
                val m = state.morph.value
                scaleX = 1f + 0.06f * l
                scaleY = 1f + 0.06f * l
                shadowElevation = 12.dp.toPx() * l
                shape = when {
                    m <= 0.001f -> restCardShape
                    m >= 0.999f -> CircleShape
                    else -> {
                        val startCornerPx = if (isActive) size.height / 2f else DockTokens.CardCorner.toPx()
                        RoundedCornerShape(lerp(startCornerPx, size.height / 2f, m))
                    }
                }
                clip = true
            }
            .background(containerColor)
    ) {
        Icon(
            imageVector = item.displayIcon(),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer { translationX = iconX() }
                .size(DockTokens.ActionIconSize)
        )
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer {
                    translationX = iconX() + DockTokens.ActionIconSize.toPx() + DockTokens.CardIconLabelGap.toPx()
                    alpha = (1f - state.morph.value * 2f).coerceIn(0f, 1f)
                }
        )
    }
}

internal sealed interface ReorderPhase {
    data object Idle : ReorderPhase
    data class Dragging(val action: ReaderDockAction) : ReorderPhase
    data class Settling(val action: ReaderDockAction) : ReorderPhase

    val isIdle: Boolean get() = this is Idle
    val isDragging: Boolean get() = this is Dragging
    val isSettling: Boolean get() = this is Settling
}

internal fun resolveReorderPeekTargets(
    overflowCount: Int,
    pinnedCount: Int,
    currentPage: Int,
    itemsPerPage: Int = DockTokens.PANEL_ITEMS_PER_PAGE,
    columns: Int = DockTokens.PANEL_COLUMNS
): Pair<Int, Int>? {
    if (overflowCount <= 0 || pinnedCount <= 0) return null
    if (itemsPerPage <= 0 || columns <= 0) return null
    val pageStart = currentPage.coerceAtLeast(0) * itemsPerPage
    if (pageStart >= overflowCount) return null
    val pageItems = (overflowCount - pageStart).coerceAtMost(itemsPerPage)
    val lastRowFirstIndex = ((pageItems - 1) / columns) * columns
    val cardSlotIndex = ReaderDockMath.PINNED_SLOT_COUNT + pageStart + lastRowFirstIndex
    val dockSlotIndex = if (pinnedCount > 1) 1 else 0
    return cardSlotIndex to dockSlotIndex
}

@Stable
internal class DockReorderPeekState(private val scope: CoroutineScope) {
    var cardSlotIndex by mutableIntStateOf(-1)
        private set
    var dockSlotIndex by mutableIntStateOf(-1)
        private set

    internal val cardLift = Animatable(0f)
    internal val cardNudge = Animatable(0f)
    internal val dockPulse = Animatable(0f)

    private var activeJob: Job? = null

    val isPlaying: Boolean
        get() = cardSlotIndex >= 0 || dockSlotIndex >= 0

    fun play(targetCardSlot: Int, targetDockSlot: Int) {
        activeJob?.cancel()
        cardSlotIndex = targetCardSlot
        dockSlotIndex = targetDockSlot
        activeJob = scope.launch {
            try {
                cardLift.snapTo(0f)
                cardNudge.snapTo(0f)
                dockPulse.snapTo(0f)
                coroutineScope {
                    launch { cardLift.animateTo(1f, MotionTokens.BouncyInteractiveFloat) }
                    launch { cardNudge.animateTo(1f, MotionTokens.BouncyInteractiveFloat) }
                }
                dockPulse.animateTo(1f, MotionTokens.SnappyToggleFloat)
                dockPulse.animateTo(0f, MotionTokens.SmoothPlacementFloat)
                coroutineScope {
                    launch { cardNudge.animateTo(0f, MotionTokens.BouncyInteractiveFloat) }
                    launch { cardLift.animateTo(0f, MotionTokens.SmoothPlacementFloat) }
                }
            } finally {
                if (cardLift.value > 0.001f || cardNudge.value > 0.001f || dockPulse.value > 0.001f) {
                    cardLift.snapTo(0f)
                    cardNudge.snapTo(0f)
                    dockPulse.snapTo(0f)
                }
                cardSlotIndex = -1
                dockSlotIndex = -1
            }
        }
    }

    fun cancel() {
        if (!isPlaying && activeJob == null) return
        activeJob?.cancel()
        activeJob = null
        val hasActiveMotion = cardLift.value > 0.001f || cardNudge.value > 0.001f || dockPulse.value > 0.001f
        if (!hasActiveMotion || !scope.isActive) {
            cardSlotIndex = -1
            dockSlotIndex = -1
            return
        }
        activeJob = scope.launch {
            try {
                coroutineScope {
                    launch { cardNudge.animateTo(0f, MotionTokens.SnappyNoBounceFloat) }
                    launch { cardLift.animateTo(0f, MotionTokens.SnappyNoBounceFloat) }
                    launch { dockPulse.animateTo(0f, MotionTokens.SnappyNoBounceFloat) }
                }
            } finally {
                cardSlotIndex = -1
                dockSlotIndex = -1
            }
        }
    }
}

@Composable
private fun rememberDockReorderPeekState(): DockReorderPeekState {
    val scope = rememberCoroutineScope()
    return remember { DockReorderPeekState(scope) }
}

internal fun computeDragEdgeDirection(
    pointer: Offset,
    panelBounds: Rect,
    edgeWidthPx: Float,
    topSlopPx: Float,
    bottomSlopPx: Float,
    currentPage: Int,
    pageCount: Int
): Int {
    if (pageCount <= 1) return 0
    if (pointer.y < panelBounds.top - topSlopPx || pointer.y > panelBounds.bottom + bottomSlopPx) {
        return 0
    }
    return when {
        currentPage > 0 && pointer.x <= panelBounds.left + edgeWidthPx -> -1
        currentPage < pageCount - 1 && pointer.x >= panelBounds.right - edgeWidthPx -> 1
        else -> 0
    }
}

/**
 * Dock 常驻槽位与更多面板槽位的统一拖拽重排状态机。
 *
 * 两个区域共享一条一维序列：`[0, PINNED_SLOT_COUNT)` 为 Dock 槽位，其后为分页面板槽位。
 * 分页切换时通过 [beyondViewportPageCount] 保活各页槽位节点，并由 [activeOverflowPage]
 * 约束命中范围，仅在当前可见页与常驻 Dock 间做交换。
 */
@Stable
internal class DockReorderState internal constructor(
    initialOrder: List<ReaderDockAction>,
    private val scope: CoroutineScope
) {
    var order by mutableStateOf(initialOrder)
        private set

    var phase by mutableStateOf<ReorderPhase>(ReorderPhase.Idle)
        private set

    val draggingAction: ReaderDockAction?
        get() = when (val p = phase) {
            ReorderPhase.Idle -> null
            is ReorderPhase.Dragging -> p.action
            is ReorderPhase.Settling -> p.action
        }

    val isSettling: Boolean
        get() = phase is ReorderPhase.Settling

    val isDragging: Boolean
        get() = phase is ReorderPhase.Dragging

    val isDraggingFromOverflow: Boolean
        get() = isDragging && draggingIndex >= ReaderDockMath.PINNED_SLOT_COUNT

    internal val isSettlingJobActive: Boolean
        get() = settleJob?.isActive == true

    private var pointer by mutableStateOf(Offset.Zero)
    internal val currentPointer: Offset
        get() = pointer

    private val settleCenter = Animatable(Offset.Zero, Offset.VectorConverter)
    internal val morph = Animatable(0f)
    internal val lift = Animatable(0f)

    internal var root: LayoutCoordinates? = null
    private var lastRootOriginInRoot: Offset? = null
    internal var haptics: AperireHaptics? = null
    internal var onCommit: (List<ReaderDockAction>) -> Unit = {}

    internal var previousSlotOf: Map<ReaderDockAction, Int> = emptyMap()
        private set

    internal var activeOverflowPage by mutableIntStateOf(0)
    internal var overflowItemsPerPage: Int = DockTokens.PANEL_ITEMS_PER_PAGE
    internal var hitTestSuspended: Boolean = false
    internal var onBeforeSettle: (suspend () -> Unit)? = null

    private val slotCoordinates = HashMap<Int, LayoutCoordinates>()
    internal var boundsProvider: ((Int) -> Rect?)? = null

    private var draggingIndex by mutableIntStateOf(-1)
    private var grabOffset = Offset.Zero
    private var grabSize = Size.Zero
    private var cachedDockSlotSize = Size.Zero
    private var cachedCardSlotSize = Size.Zero
    private var hasCardSlotSize = false
    private var settleJob: Job? = null

    internal fun isPinnedSlot(index: Int): Boolean = index < ReaderDockMath.PINNED_SLOT_COUNT

    internal fun overflowPageOf(index: Int): Int? {
        if (isPinnedSlot(index)) return null
        val pageSize = overflowItemsPerPage.coerceAtLeast(1)
        return (index - ReaderDockMath.PINNED_SLOT_COUNT) / pageSize
    }

    internal fun isSameLayoutZone(from: Int, to: Int): Boolean {
        val fromPinned = isPinnedSlot(from)
        if (fromPinned != isPinnedSlot(to)) return false
        if (fromPinned) return true
        return overflowPageOf(from) == overflowPageOf(to)
    }

    internal fun isSlotInteractable(index: Int): Boolean {
        if (isPinnedSlot(index)) return true
        return overflowPageOf(index) == activeOverflowPage
    }

    private fun morphTargetOf(index: Int): Float = if (isPinnedSlot(index)) 1f else 0f

    internal fun updateRoot(coordinates: LayoutCoordinates) {
        root = coordinates
        if (coordinates.isAttached) {
            updateRootOrigin(coordinates.positionInRoot())
        }
    }

    internal fun updateRootOrigin(newOrigin: Offset) {
        val prevOrigin = lastRootOriginInRoot
        lastRootOriginInRoot = newOrigin
        if (prevOrigin != null && phase is ReorderPhase.Dragging) {
            val rootShift = newOrigin - prevOrigin
            if (rootShift != Offset.Zero) {
                pointer -= rootShift
            }
        }
    }

    internal fun registerSlot(index: Int, coordinates: LayoutCoordinates) {
        slotCoordinates[index] = coordinates
        if (!isPinnedSlot(index) && (!hasCardSlotSize || cachedCardSlotSize == Size.Zero)) {
            val resolvedSize = boundsOf(index)?.size ?: coordinates.size.toSize()
            if (resolvedSize.width > 0f && resolvedSize.height > 0f) {
                cachedCardSlotSize = resolvedSize
                hasCardSlotSize = true
            }
        }
    }

    internal fun unregisterSlot(index: Int, coordinates: LayoutCoordinates) {
        if (slotCoordinates[index] === coordinates) {
            slotCoordinates.remove(index)
        }
    }

    internal fun boundsOf(index: Int): Rect? {
        boundsProvider?.invoke(index)?.let { return it }
        val r = root ?: return null
        val c = slotCoordinates[index] ?: return null
        if (!r.isAttached || !c.isAttached) return null
        return r.localBoundingBoxOf(c, clipBounds = false)
    }

    fun syncExternal(newOrder: List<ReaderDockAction>) {
        if (draggingAction != null && newOrder.toSet() == order.toSet()) return
        cancelOrFinishDrag()
        order = newOrder
    }

    fun cancelOrFinishDrag() {
        settleJob?.cancel()
        settleJob = null
        if (phase is ReorderPhase.Dragging) {
            onCommit(order)
        }
        phase = ReorderPhase.Idle
        draggingIndex = -1
        previousSlotOf = emptyMap()
        if (scope.isActive) {
            scope.launch {
                lift.snapTo(0f)
            }
        }
    }

    internal fun startDrag(index: Int, localOffset: Offset, initialLift: Float = 0f) {
        if (index !in order.indices) return
        val bounds = boundsOf(index) ?: return
        cancelOrFinishDrag()
        val action = order[index]
        root?.takeIf { it.isAttached }?.let { lastRootOriginInRoot = it.positionInRoot() }
        draggingIndex = index
        phase = ReorderPhase.Dragging(action)
        previousSlotOf = emptyMap()
        grabSize = bounds.size
        cachedDockSlotSize = boundsOf(0)?.size ?: grabSize
        val cardBounds = boundsOf(ReaderDockMath.PINNED_SLOT_COUNT)?.size
        hasCardSlotSize = cardBounds != null
        cachedCardSlotSize = cardBounds ?: grabSize
        pointer = bounds.topLeft + localOffset
        grabOffset = pointer - bounds.center
        val clampedLift = initialLift.coerceIn(0f, 1f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { morph.snapTo(morphTargetOf(index)) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (clampedLift > 0f) {
                lift.snapTo(clampedLift)
            }
            lift.animateTo(1f, MotionTokens.BouncyInteractiveFloat)
        }
        haptics?.longPress()
    }

    internal fun drag(delta: Offset) {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        pointer += delta
        if (hitTestSuspended) return

        val currentBounds = boundsOf(draggingIndex)
        val currentCenter = currentBounds?.center ?: pointer
        val currentDistSq = (pointer.x - currentCenter.x) * (pointer.x - currentCenter.x) +
            (pointer.y - currentCenter.y) * (pointer.y - currentCenter.y)

        var bestTarget = -1
        var minTargetDistSq = Float.MAX_VALUE
        for (i in order.indices) {
            if (i == draggingIndex || !isSlotInteractable(i)) continue
            val b = boundsOf(i) ?: continue
            if (b.contains(pointer)) {
                val dx = pointer.x - b.center.x
                val dy = pointer.y - b.center.y
                val distSq = dx * dx + dy * dy
                if (distSq < minTargetDistSq) {
                    minTargetDistSq = distSq
                    bestTarget = i
                }
            }
        }
        if (bestTarget < 0 || minTargetDistSq >= currentDistSq) return
        commitSlotMove(bestTarget)
    }

    /**
     * 边缘自动翻页时，把当前被拖起项同步迁入目标页最贴近当前指针的入口槽位，
     * 保证松手或继续拖动时占位空槽与浮影始终位于同一可见页。
     */
    internal fun moveDraggingToPage(
        targetPage: Int,
        desiredRow: Int,
        flipDirection: Int
    ) {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        val pageSize = overflowItemsPerPage.coerceAtLeast(1)
        val overflowStart = ReaderDockMath.PINNED_SLOT_COUNT
        if (order.size <= overflowStart) return

        val pageStart = overflowStart + targetPage * pageSize
        if (pageStart > order.lastIndex) return
        val pageEnd = (pageStart + pageSize - 1).coerceAtMost(order.lastIndex)
        val entryCol = if (flipDirection > 0) 0 else DockTokens.PANEL_COLUMNS - 1
        val clampedRow = desiredRow.coerceIn(0, DockTokens.PANEL_ROWS_PER_PAGE - 1)
        val targetSlot = (pageStart + clampedRow * DockTokens.PANEL_COLUMNS + entryCol)
            .coerceIn(pageStart, pageEnd)

        activeOverflowPage = targetPage
        if (targetSlot == draggingIndex) {
            haptics?.tick()
            return
        }
        commitSlotMove(targetSlot)
    }

    private fun commitSlotMove(targetIndex: Int) {
        previousSlotOf = order.withIndex().associate { (i, action) -> action to i }
        order = order.toMutableList().apply { add(targetIndex, removeAt(draggingIndex)) }
        val crossesZone = isPinnedSlot(targetIndex) != isPinnedSlot(draggingIndex)
        draggingIndex = targetIndex
        if (crossesZone) {
            scope.launch { morph.animateTo(morphTargetOf(targetIndex), MotionTokens.BouncyInteractiveFloat) }
        }
        haptics?.tick()
    }

    internal fun endDrag() {
        if (draggingIndex < 0 || phase !is ReorderPhase.Dragging) return
        val action = draggingAction ?: return
        val settledSlotIndex = draggingIndex
        val start = ghostCenter()
        draggingIndex = -1
        phase = ReorderPhase.Settling(action)
        onCommit(order)
        val job = scope.launch {
            settleCenter.snapTo(start)
            onBeforeSettle?.invoke()
            val target = boundsOf(settledSlotIndex)
            coroutineScope {
                if (target != null) launch { settleCenter.animateTo(target.center, MotionTokens.SmoothPlacementOffset) }
                launch { lift.animateTo(0f, MotionTokens.SmoothPlacementFloat) }
            }
            if (phase == ReorderPhase.Settling(action)) {
                phase = ReorderPhase.Idle
                previousSlotOf = emptyMap()
            }
            if (settleJob === coroutineContext[Job]) {
                settleJob = null
            }
        }
        if (job.isActive) {
            settleJob = job
        }
    }

    internal fun ghostSize(): Size {
        if (!hasCardSlotSize) {
            boundsOf(ReaderDockMath.PINNED_SLOT_COUNT)?.size?.let {
                cachedCardSlotSize = it
                hasCardSlotSize = true
            }
        }
        return androidx.compose.ui.geometry.lerp(cachedCardSlotSize, cachedDockSlotSize, morph.value)
    }

    internal fun ghostCenter(): Offset {
        if (phase is ReorderPhase.Settling) return settleCenter.value
        val size = ghostSize()
        val sx = if (grabSize.width > 0f) size.width / grabSize.width else 1f
        val sy = if (grabSize.height > 0f) size.height / grabSize.height else 1f
        return pointer - Offset(grabOffset.x * sx, grabOffset.y * sy)
    }
}

@Composable
internal fun rememberDockReorderState(initialOrder: List<ReaderDockAction>): DockReorderState {
    val scope = rememberCoroutineScope()
    return remember { DockReorderState(initialOrder, scope) }
}

/**
 * 可重排槽位：固定占据布局空间，被拖起的动作在原位留下凹槽虚影，
 * 被挤开的动作同区内做 FLIP 平移让位，跨区则原地弹性浮现；
 * 长按前段提供按压蓄力浮起反馈，并支持与活物微抬 / 底栏显槽在 Draw 阶段无重组联动。
 */
@Composable
private fun ReorderSlot(
    state: DockReorderState,
    index: Int,
    action: ReaderDockAction,
    enabled: Boolean,
    wellShape: Shape,
    modifier: Modifier = Modifier,
    canStartDrag: Boolean = true,
    onBeforeStartDrag: (() -> Unit)? = null,
    peekLiftProvider: (() -> Float)? = null,
    peekNudgeProvider: (() -> Float)? = null,
    dockWellRevealProvider: (() -> Float)? = null,
    dockDropCueProvider: (() -> Float)? = null,
    dockPulseProvider: (() -> Float)? = null,
    content: @Composable () -> Unit
) {
    val isPlaceholder = state.draggingAction == action
    val shift = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val appear = remember { Animatable(1f) }
    val preLift = remember { Animatable(0f) }
    val isPreLifting by remember { derivedStateOf { preLift.value > 0.001f } }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(enabled) {
        if (!enabled && preLift.value > 0f) {
            preLift.animateTo(0f, MotionTokens.SnappyNoBounceFloat)
        }
    }

    LaunchedEffect(action, index) {
        animateSlotPlacement(state, action, index, shift, appear)
    }

    val slotColors = resolveReorderSlotColors(MaterialTheme.colorScheme)
    val currentSlotIndex by rememberUpdatedState(index)
    val latestCanStartDrag by rememberUpdatedState(canStartDrag)
    val latestOnBeforeStartDrag by rememberUpdatedState(onBeforeStartDrag)
    val placedCoordsRef = remember { MutableRef<LayoutCoordinates?>(null) }

    DisposableEffect(state, index) {
        onDispose {
            placedCoordsRef.value?.let { state.unregisterSlot(index, it) }
            placedCoordsRef.value = null
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
        modifier = modifier
            .zIndex(if (peekLiftProvider != null || isPreLifting) 1f else 0f)
            .onPlaced {
                placedCoordsRef.value = it
                state.registerSlot(index, it)
            }
            .reorderSlotGesture(
                enabled = enabled,
                state = state,
                preLift = preLift,
                coroutineScope = coroutineScope,
                slotIndexProvider = { currentSlotIndex },
                canStartDragProvider = { latestCanStartDrag },
                onBeforeStartDragProvider = { latestOnBeforeStartDrag }
            )
            .reorderSlotWells(
                isPlaceholder = isPlaceholder,
                wellShape = wellShape,
                slotColors = slotColors,
                preLift = preLift,
                peekLiftProvider = peekLiftProvider,
                dockWellRevealProvider = dockWellRevealProvider,
                dockDropCueProvider = dockDropCueProvider,
                dockPulseProvider = dockPulseProvider
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,
            modifier = Modifier.reorderSlotTransform(
                isPlaceholder = isPlaceholder,
                wellShape = wellShape,
                appear = appear,
                shift = shift,
                preLift = preLift,
                peekLiftProvider = peekLiftProvider,
                peekNudgeProvider = peekNudgeProvider,
                dockPulseProvider = dockPulseProvider
            )
        ) {
            content()
        }
    }
}

private suspend fun animateSlotPlacement(
    state: DockReorderState,
    action: ReaderDockAction,
    index: Int,
    shift: Animatable<Offset, AnimationVector2D>,
    appear: Animatable<Float, AnimationVector1D>
) {
    if (state.draggingAction == action) {
        shift.snapTo(Offset.Zero)
        return
    }
    val from = state.previousSlotOf[action]
    if (from == null || from == index) {
        shift.snapTo(Offset.Zero)
        return
    }
    val fromBounds = state.boundsOf(from)
    val toBounds = state.boundsOf(index)
    if (fromBounds != null && toBounds != null && state.isSameLayoutZone(from, index)) {
        try {
            shift.snapTo(fromBounds.center - toBounds.center)
            shift.animateTo(Offset.Zero, MotionTokens.SmoothPlacementOffset)
        } finally {
            shift.snapTo(Offset.Zero)
        }
    } else {
        shift.snapTo(Offset.Zero)
        appear.snapTo(0f)
        appear.animateTo(1f, MotionTokens.BouncyInteractiveFloat)
    }
}

private fun Modifier.reorderSlotWells(
    isPlaceholder: Boolean,
    wellShape: Shape,
    slotColors: ReorderSlotColors,
    preLift: Animatable<Float, AnimationVector1D>,
    peekLiftProvider: (() -> Float)?,
    dockWellRevealProvider: (() -> Float)?,
    dockDropCueProvider: (() -> Float)?,
    dockPulseProvider: (() -> Float)?
): Modifier = drawBehind {
    val peekLift = peekLiftProvider?.invoke() ?: 0f
    val placeholderAlpha = if (isPlaceholder) 1f else maxOf(preLift.value, peekLift)
    val hasDockWell = dockWellRevealProvider != null || dockPulseProvider != null
    if (!isPlaceholder && hasDockWell) {
        drawDockSlotWell(
            colors = slotColors,
            reveal = dockWellRevealProvider?.invoke() ?: 0f,
            dropCue = dockDropCueProvider?.invoke() ?: 0f,
            pulse = dockPulseProvider?.invoke() ?: 0f
        )
    }
    if (placeholderAlpha > 0.001f) {
        drawPlaceholderWell(
            wellShape = wellShape,
            fillColor = slotColors.wellFill,
            borderColor = slotColors.wellBorder,
            alpha = placeholderAlpha
        )
    }
}

private fun Modifier.reorderSlotTransform(
    isPlaceholder: Boolean,
    wellShape: Shape,
    appear: Animatable<Float, AnimationVector1D>,
    shift: Animatable<Offset, AnimationVector2D>,
    preLift: Animatable<Float, AnimationVector1D>,
    peekLiftProvider: (() -> Float)?,
    peekNudgeProvider: (() -> Float)?,
    dockPulseProvider: (() -> Float)?
): Modifier = graphicsLayer {
    val a = appear.value
    val pre = preLift.value
    val peekLift = peekLiftProvider?.invoke() ?: 0f
    val peekNudge = peekNudgeProvider?.invoke() ?: 0f
    val dockPulse = dockPulseProvider?.invoke() ?: 0f
    val lift = maxOf(pre, peekLift)

    alpha = if (isPlaceholder) 0f else a
    translationX = shift.value.x
    translationY = shift.value.y -
        DockTokens.PreLiftFloatY.toPx() * pre +
        DockTokens.PeekNudgeY.toPx() * peekNudge
    val scaleBoost = 1f +
        DockTokens.PRE_LIFT_SCALE_BOOST * pre +
        DockTokens.PEEK_SCALE_BOOST * peekLift +
        DockTokens.PEEK_DOCK_PULSE_SCALE_BOOST * dockPulse
    val combinedScale = (0.82f + 0.18f * a) * scaleBoost
    scaleX = combinedScale
    scaleY = combinedScale
    rotationZ = DockTokens.PEEK_TILT_DEG * peekNudge
    shadowElevation = DockTokens.PreLiftShadowElevation.toPx() * pre +
        DockTokens.PeekShadowElevation.toPx() * peekLift
    shape = wellShape
    clip = lift > 0.001f
}

private data class ReorderSlotColors(
    val wellFill: Color,
    val wellBorder: Color,
    val dockWellFill: Color,
    val dockWellBaseAlpha: Float,
    val dockWellBorderRestAlpha: Float,
    val dockAccent: Color
)

private fun resolveReorderSlotColors(colorScheme: ColorScheme): ReorderSlotColors {
    val isDark = colorScheme.isDark
    val isPureDark = colorScheme.isPureDark
    val dockWellFill = if (isPureDark || isDark) {
        colorScheme.surfaceContainerHighest
    } else {
        lerpColor(colorScheme.surfaceContainerHighest, colorScheme.outlineVariant, 0.16f)
    }
    val dockWellBaseAlpha = when {
        isPureDark -> 0.72f
        isDark -> 0.52f
        else -> 0.62f
    }
    return ReorderSlotColors(
        wellFill = colorScheme.onSurfaceVariant,
        wellBorder = colorScheme.outlineVariant,
        dockWellFill = dockWellFill,
        dockWellBaseAlpha = dockWellBaseAlpha,
        dockWellBorderRestAlpha = if (isDark) 0.28f else 0.34f,
        dockAccent = colorScheme.primary
    )
}

private fun Modifier.reorderSlotGesture(
    enabled: Boolean,
    state: DockReorderState,
    preLift: Animatable<Float, AnimationVector1D>,
    coroutineScope: CoroutineScope,
    slotIndexProvider: () -> Int,
    canStartDragProvider: () -> Boolean,
    onBeforeStartDragProvider: () -> (() -> Unit)?
): Modifier = pointerInput(enabled) {
    if (!enabled) return@pointerInput
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
    val preLiftDelay = DockTokens.PRE_LIFT_DELAY_MS.coerceAtMost(longPressTimeout / 2L)
    val tensionDurationMs = (longPressTimeout - preLiftDelay).coerceAtLeast(1L)

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!canStartDragProvider() || !state.phase.isIdle) return@awaitEachGesture

        val positionAfterDelay = awaitHoldWithoutMovement(
            pointerId = down.id,
            origin = down.position,
            touchSlop = touchSlop,
            durationMs = preLiftDelay
        ) ?: return@awaitEachGesture
        if (!canStartDragProvider() || !state.phase.isIdle) return@awaitEachGesture

        val tensionJob = coroutineScope.launch {
            preLift.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = tensionDurationMs.toInt(),
                    easing = MotionTokens.M3DecelerateEasing
                )
            )
        }
        val positionAfterTension = awaitHoldWithoutMovement(
            pointerId = down.id,
            origin = down.position,
            touchSlop = touchSlop,
            durationMs = tensionDurationMs,
            initialPosition = positionAfterDelay
        )
        tensionJob.cancel()

        if (positionAfterTension == null || !canStartDragProvider()) {
            coroutineScope.launch {
                preLift.animateTo(0f, MotionTokens.BouncyInteractiveFloat)
            }
            return@awaitEachGesture
        }

        val handoffLift = preLift.value * DockTokens.PRE_LIFT_HANDOFF_LIFT
        coroutineScope.launch { preLift.snapTo(0f) }
        onBeforeStartDragProvider()?.invoke()
        state.startDrag(slotIndexProvider(), positionAfterTension, initialLift = handoffLift)
        if (!state.isDragging) return@awaitEachGesture

        var endedNormally = false
        try {
            endedNormally = trackActiveReorderDrag(down.id, state)
        } finally {
            if (endedNormally) {
                state.endDrag()
            } else {
                state.cancelOrFinishDrag()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitHoldWithoutMovement(
    pointerId: PointerId,
    origin: Offset,
    touchSlop: Float,
    durationMs: Long,
    initialPosition: Offset = origin
): Offset? {
    var lastPosition = initialPosition
    var held = true
    val interrupted = withTimeoutOrNull(durationMs) {
        while (held) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId }
            val stillHolding = change != null && change.pressed && !change.isConsumed
            if (!stillHolding) {
                held = false
            } else {
                lastPosition = change.position
                if ((change.position - origin).getDistance() > touchSlop) {
                    held = false
                }
            }
        }
    }
    return if (held && interrupted == null) lastPosition else null
}

// 拖拽激活后切至 Initial 阶段消费移动与抬手，避免内层 clickable 在原地长按松手时误触发
private suspend fun AwaitPointerEventScope.trackActiveReorderDrag(
    pointerId: PointerId,
    state: DockReorderState
): Boolean {
    var tracking = true
    var endedNormally = false
    while (tracking) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == pointerId }
        if (change == null) {
            tracking = false
        } else if (!change.pressed) {
            change.consume()
            endedNormally = true
            tracking = false
        } else {
            val delta = change.positionChange()
            change.consume()
            if (delta != Offset.Zero) {
                state.drag(delta)
            }
        }
    }
    return endedNormally
}

private fun DrawScope.drawDockSlotWell(
    colors: ReorderSlotColors,
    reveal: Float,
    dropCue: Float,
    pulse: Float
) {
    if (reveal <= 0.001f && pulse <= 0.001f) return
    val radius = size.minDimension / 2f
    if (reveal > 0.001f) {
        drawCircle(
            color = colors.dockWellFill.copy(alpha = colors.dockWellBaseAlpha * reveal),
            radius = radius
        )
    }
    if (pulse > 0.001f) {
        drawCircle(
            color = colors.dockAccent.copy(alpha = 0.20f * pulse),
            radius = radius
        )
    }
    val accentMix = maxOf(dropCue, pulse)
    val strokeColor = lerpColor(
        colors.wellBorder.copy(alpha = colors.dockWellBorderRestAlpha * reveal),
        colors.dockAccent.copy(alpha = 0.42f * maxOf(reveal, pulse)),
        accentMix
    )
    val strokeWidthPx = lerp(
        DockTokens.DockSlotWellBorderRest.toPx(),
        DockTokens.DockSlotWellBorderActive.toPx(),
        accentMix
    )
    if (strokeColor.alpha > 0.001f) {
        drawCircle(
            color = strokeColor,
            radius = (radius - strokeWidthPx / 2f).coerceAtLeast(0f),
            style = Stroke(width = strokeWidthPx)
        )
    }
}

private fun DrawScope.drawPlaceholderWell(
    wellShape: Shape,
    fillColor: Color,
    borderColor: Color,
    alpha: Float
) {
    val outline = wellShape.createOutline(size, layoutDirection, this)
    val fill = fillColor.copy(alpha = 0.08f * alpha)
    val border = borderColor.copy(alpha = 0.6f * alpha)
    val stroke = Stroke(width = 1.dp.toPx())
    when (outline) {
        is Outline.Rounded -> {
            val cornerRadius = outline.roundRect.topLeftCornerRadius
            drawRoundRect(color = fill, cornerRadius = cornerRadius)
            drawRoundRect(color = border, cornerRadius = cornerRadius, style = stroke)
        }
        is Outline.Rectangle -> {
            drawRect(color = fill)
            drawRect(color = border, style = stroke)
        }
        is Outline.Generic -> {
            drawPath(path = outline.path, color = fill)
            drawPath(path = outline.path, color = border, style = stroke)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderDockPreview() {
    AperireTheme {
        ReaderDock(
            visible = true,
            currentChapterTitle = "第一章 初始之地",
            currentProgressPercent = 0.42f,
            chapters = listOf(
                Chapter(bookId = 1, index = 0, title = "序章"),
                Chapter(bookId = 1, index = 1, title = "第一章 初始之地"),
                Chapter(bookId = 1, index = 2, title = "第二章 异界之风")
            ),
            chapterBreakpoints = floatArrayOf(0f, 0.3f, 0.7f),
            visibleDividers = listOf(0.3f, 0.7f),
            canPrevChapter = true,
            canNextChapter = true,
            onProgressChange = {},
            actions = listOf(
                DockActionItem.SheetLauncher(
                    action = ReaderDockAction.Toc,
                    icon = AperireIcons.Toc,
                    contentDescription = stringResource(R.string.reader_drawer_tab_toc),
                    onClick = {}
                )
            )
        )
    }
}

// endregion
