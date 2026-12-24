package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventState
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner

@Immutable
private data class WindowNavigationBackScope(
    val hostWindowOwner: NavigationEventDispatcherOwner?,
    val enabled: Boolean,
)

private val LocalWindowNavigationBackScope = compositionLocalOf<WindowNavigationBackScope?> { null }

val LocalPredictiveBackEnabled = staticCompositionLocalOf { true }

val LocalPredictiveBackFallback = staticCompositionLocalOf<(() -> Boolean)?> { null }

private val ZeroBackProgress: () -> Float = { 0f }

@Composable
private fun rememberCurrentWindowNavigationOwner(): NavigationEventDispatcherOwner? {
    val view = LocalView.current
    return remember(view) { view.findViewTreeNavigationEventDispatcherOwner() }
        ?: view.findViewTreeNavigationEventDispatcherOwner()
}

/**
 * 为舞台槽位或标签页建立同窗口返回作用域；[enabled] 为 `false` 时自动级联禁用同窗口子树内的返回处理器。
 *
 * 刻意不覆写 [androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner]，
 * 避免 `ModalBottomSheet`、`Dialog` 等独立 `ComponentDialog` 窗口的子组合继承宿主窗口的分发器，
 * 导致弹窗获焦后系统返回手势无法派发至弹窗自身。
 */
@Composable
fun NavigationBackScope(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val currentWindowOwner = rememberCurrentWindowNavigationOwner()
    val parentScope = LocalWindowNavigationBackScope.current
    val parentEnabled = if (parentScope != null && parentScope.hostWindowOwner === currentWindowOwner) {
        parentScope.enabled
    } else {
        true
    }
    val currentScope = remember(currentWindowOwner, parentEnabled, enabled) {
        WindowNavigationBackScope(
            hostWindowOwner = currentWindowOwner,
            enabled = parentEnabled && enabled,
        )
    }
    CompositionLocalProvider(
        LocalWindowNavigationBackScope provides currentScope,
        content = content,
    )
}

@Composable
fun isNavigationBackScopeEnabled(): Boolean {
    val scope = LocalWindowNavigationBackScope.current ?: return true
    val currentWindowOwner = rememberCurrentWindowNavigationOwner()
    return if (scope.hostWindowOwner === currentWindowOwner) scope.enabled else true
}

@Composable
fun ScopedNavigationBackHandler(
    state: NavigationEventState<out NavigationEventInfo>,
    isBackEnabled: Boolean = true,
    onBackComplete: () -> Unit,
) {
    val effectiveEnabled = isBackEnabled && isNavigationBackScopeEnabled()
    NavigationBackHandler(
        state = state,
        isBackEnabled = effectiveEnabled,
        onBackCompleted = onBackComplete,
    )
}

/**
 * 基于 [NavigationEventHandler] 的同步预测式返回桥接器，面向命令式物理转场控制器。
 *
 * 直接接收系统手势同步回调，避免 `LaunchedEffect` 观察 `transitionState` 与 `onBackCompleted` 产生帧竞态及宿主逐帧重组。
 */
@Composable
fun NavigationBackGestureHandler(
    enabled: Boolean,
    onBackStart: (NavigationEvent) -> Unit = {},
    onBackProgress: (NavigationEvent) -> Unit = {},
    onBackCancel: () -> Unit = {},
    onBackComplete: () -> Unit,
) {
    val dispatcherOwner = LocalNavigationEventDispatcherOwner.current ?: return
    val effectiveEnabled = enabled && isNavigationBackScopeEnabled()
    val predictiveBackEnabled = LocalPredictiveBackEnabled.current
    val predictiveBackFallback = LocalPredictiveBackFallback.current
    val currentPredictiveBackEnabled by rememberUpdatedState(predictiveBackEnabled)
    val currentPredictiveBackFallback by rememberUpdatedState(predictiveBackFallback)
    val currentOnBackStart by rememberUpdatedState(onBackStart)
    val currentOnBackProgress by rememberUpdatedState(onBackProgress)
    val currentOnBackCancel by rememberUpdatedState(onBackCancel)
    val currentOnBackComplete by rememberUpdatedState(onBackComplete)

    val handler = remember {
        object : NavigationEventHandler<NavigationEventInfo>(
            initialInfo = NavigationEventInfo.None,
            isBackEnabled = effectiveEnabled,
        ) {
            override fun onBackStarted(event: NavigationEvent) {
                if (!currentPredictiveBackEnabled) return
                currentOnBackStart(event)
            }

            override fun onBackProgressed(event: NavigationEvent) {
                if (!currentPredictiveBackEnabled) return
                currentOnBackProgress(event)
            }

            override fun onBackCancelled() {
                if (!currentPredictiveBackEnabled) return
                currentOnBackCancel()
            }

            override fun onBackCompleted() {
                if (!currentPredictiveBackEnabled && currentPredictiveBackFallback?.invoke() == true) return
                currentOnBackComplete()
            }
        }
    }

    SideEffect {
        handler.isBackEnabled = effectiveEnabled
    }

    DisposableEffect(dispatcherOwner, handler) {
        dispatcherOwner.navigationEventDispatcher.addHandler(handler)
        onDispose {
            handler.remove()
        }
    }
}

/**
 * 预测式返回进度与提交代际状态源：
 * 在 `onBackComplete` 触发时原子递增 `commitGeneration`，使消费方在绘制阶段即可识别
 * “手势已提交”而非“手势被取消”，避免 `transitionState` 先于退场转场归 `Idle` 导致闪回原位。
 */
@Stable
class PredictiveBackProgressState internal constructor(
    internal val navigationState: NavigationEventState<out NavigationEventInfo>,
) {
    internal var commitGeneration by mutableLongStateOf(0L)
        private set

    internal fun liveProgress(): Float {
        val state = navigationState.transitionState as? NavigationEventTransitionState.InProgress ?: return 0f
        return state.latestEvent.progress.coerceIn(0f, 1f)
    }

    internal fun onBackCommitted() {
        commitGeneration += 1L
    }
}

@Composable
fun rememberPredictiveBackProgressState(): PredictiveBackProgressState {
    val navigationState = rememberNavigationEventState(NavigationEventInfo.None)
    return remember(navigationState) {
        PredictiveBackProgressState(navigationState)
    }
}

@Composable
fun ScopedNavigationBackHandler(
    progressState: PredictiveBackProgressState,
    isBackEnabled: Boolean = true,
    onBackComplete: () -> Unit,
) {
    ScopedNavigationBackHandler(
        state = progressState.navigationState,
        isBackEnabled = isBackEnabled,
        onBackComplete = {
            progressState.onBackCommitted()
            onBackComplete()
        },
    )
}

private class LatchedBackProgressHolder {
    var lastDrawnProgress = 0f
    var lastLiveGeneration = -1L
    var lockedProgress: Float? = null
    var reopenGeneration by mutableIntStateOf(0)

    fun reset() {
        lastDrawnProgress = 0f
        lastLiveGeneration = -1L
        lockedProgress = null
        reopenGeneration += 1
    }
}

/**
 * 为单个可视/退场目标锁存预测式返回进度：
 * - [isActiveTarget] 为 `true` 且手势进行中时，实时透传并记录最后一次绘制的进度及对应提交代际；
 * - 手势提交（`commitGeneration` 推进）时锁定该绘制进度贯穿退场，消除闪回原位后再重播退场动画；
 * - 手势取消（代际不变且进度归零）时自然恢复为 `0f`；
 * - 退场中途重新打开（[visible] 恢复为 `true` 且存在已锁存进度）时在提交后同帧解锁复位。
 */
@Composable
fun rememberLatchedBackProgress(
    progressState: PredictiveBackProgressState?,
    visible: Boolean,
    isActiveTarget: () -> Boolean = { true },
): () -> Float {
    val predictiveBackEnabled = LocalPredictiveBackEnabled.current
    if (progressState == null || !predictiveBackEnabled) return ZeroBackProgress
    val holder = remember(progressState) { LatchedBackProgressHolder() }
    SideEffect {
        if (visible && holder.lockedProgress != null) {
            holder.reset()
        }
    }
    val latestIsActive by rememberUpdatedState(isActiveTarget)

    return remember(progressState, holder) {
        {
            holder.reopenGeneration
            holder.lockedProgress ?: run {
                val commitGen = progressState.commitGeneration
                if (holder.lastLiveGeneration >= 0L && commitGen != holder.lastLiveGeneration) {
                    holder.lastDrawnProgress.also { holder.lockedProgress = it }
                } else if (latestIsActive()) {
                    val live = progressState.liveProgress()
                    if (live > 0f) {
                        holder.lastDrawnProgress = live
                        holder.lastLiveGeneration = commitGen
                    } else {
                        holder.lastDrawnProgress = 0f
                        holder.lastLiveGeneration = -1L
                    }
                    live
                } else {
                    holder.lastDrawnProgress = 0f
                    holder.lastLiveGeneration = -1L
                    0f
                }
            }
        }
    }
}
