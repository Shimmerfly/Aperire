@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.PI
import kotlin.math.sin

private const val ArrowFlipPopScaleDelta = 0.16f
private const val FullTurnDegrees = 360f
private const val HalfTurnDegrees = 180f
private const val TriStateIconSwapMinScale = 0.56f
private const val TriStateIconRelayDegrees = 84f
private const val TriStateIconExitMs = 110
private const val TriStateIconEnterFadeMs = 170
private const val TriStateIconEnterDelayMs = 25
private const val ReshuffleButtonPressScale = 0.88f
private val SortOrderItemMinHeight = 72.dp
private val SortLeadingIconSize = 24.dp
private val ReshuffleActionButtonSize = 34.dp
private val ReshuffleActionIconSize = 18.dp
private val ReshuffleActionTrailingGap = 10.dp
private val TriStateDotHeight = 6.dp
private val TriStateDotInactiveWidth = 6.dp
private val TriStateDotActiveWidth = 14.dp
private val DefaultSectionSpacing = 8.dp

private val TriStateIconExitTween = tween<Float>(
    durationMillis = TriStateIconExitMs,
    easing = MotionTokens.M3AccelerateEasing,
)

private val TriStateIconSwapTransitionSpec = ContentTransform(
    targetContentEnter = fadeIn(
        animationSpec = tween(
            durationMillis = TriStateIconEnterFadeMs,
            delayMillis = TriStateIconEnterDelayMs,
            easing = MotionTokens.M3DecelerateEasing,
        ),
    ) + scaleIn(
        initialScale = TriStateIconSwapMinScale,
        animationSpec = MotionTokens.IconPlayfulFloat,
    ),
    initialContentExit = fadeOut(animationSpec = TriStateIconExitTween) +
        scaleOut(
            targetScale = TriStateIconSwapMinScale,
            animationSpec = TriStateIconExitTween,
        ),
    sizeTransform = SizeTransform(clip = false) { _, _ -> snap() },
)

// region 1. 公开契约与入口

enum class AperireSortOrderOption {
    Ascending,
    Descending,
    Random;

    fun next(): AperireSortOrderOption = when (this) {
        Ascending -> Descending
        Descending -> Random
        Random -> Ascending
    }
}

@Composable
fun <T> AperireSortOptionsSection(
    selectedOrder: AperireSortOrderOption,
    onSelectOrder: (AperireSortOrderOption) -> Unit,
    selectedSortBy: T,
    sortByOptions: List<T>,
    onSortByChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    onReshuffle: (() -> Unit)? = null,
    sortByLabel: @Composable (T) -> String = { it.toString() },
    groupContainerColor: Color = defaultListContainerColor(),
) {
    val sortByEnabled = selectedOrder != AperireSortOrderOption.Random

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DefaultSectionSpacing),
    ) {
        TriStateSortOrderItem(
            selectedOrder = selectedOrder,
            onCycleOrder = { onSelectOrder(selectedOrder.next()) },
            onReshuffle = onReshuffle,
            title = stringResource(R.string.bookshelf_settings_sort_order),
        )

        AperireListGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = sortByOptions,
                key = { it ?: Unit },
            ) { option ->
                AperireRadioItem(
                    title = sortByLabel(option),
                    selected = option == selectedSortBy,
                    enabled = sortByEnabled,
                    onClick = { onSortByChange(option) },
                )
            }
        }
    }
}

@Composable
fun <T> AperireSortOptionsSection(
    isAscending: Boolean,
    onToggleOrder: () -> Unit,
    selectedSortBy: T,
    sortByOptions: List<T>,
    onSortByChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    sortByLabel: @Composable (T) -> String = { it.toString() },
    orderLabel: String = if (isAscending) {
        stringResource(R.string.bookshelf_settings_sort_ascending)
    } else {
        stringResource(R.string.bookshelf_settings_sort_descending)
    },
    groupContainerColor: Color = defaultListContainerColor(),
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DefaultSectionSpacing),
    ) {
        BinarySortOrderItem(
            isAscending = isAscending,
            onClick = onToggleOrder,
            title = stringResource(R.string.bookshelf_settings_sort_order),
            orderLabel = orderLabel,
        )

        AperireListGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = sortByOptions,
                key = { it ?: Unit },
            ) { option ->
                AperireRadioItem(
                    title = sortByLabel(option),
                    selected = option == selectedSortBy,
                    onClick = { onSortByChange(option) },
                )
            }
        }
    }
}

// endregion

// region 2. 三态与双态排序项

@Composable
private fun TriStateSortOrderItem(
    selectedOrder: AperireSortOrderOption,
    onCycleOrder: () -> Unit,
    onReshuffle: (() -> Unit)?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val isRandom = selectedOrder == AperireSortOrderOption.Random

    var reshufflePulse by remember { mutableIntStateOf(0) }
    val reshuffleSpin = remember { Animatable(0f) }
    var reshuffleSpinTarget by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reshufflePulse) {
        if (reshufflePulse == 0) return@LaunchedEffect
        reshuffleSpinTarget += FullTurnDegrees
        reshuffleSpin.animateTo(
            targetValue = reshuffleSpinTarget,
            animationSpec = MotionTokens.SmoothPlacementFloat,
        )
    }

    val activeContainerColor = defaultListContainerColor()
    val activeContentColor = colorScheme.onSurfaceVariant
    val orderLabel = when (selectedOrder) {
        AperireSortOrderOption.Descending -> stringResource(R.string.bookshelf_settings_sort_descending)
        AperireSortOrderOption.Ascending -> stringResource(R.string.bookshelf_settings_sort_ascending)
        AperireSortOrderOption.Random -> stringResource(R.string.bookshelf_settings_sort_random)
    }
    AperireListItemSurface(
        interaction = ListItemInteraction.Clickable(onClick = onCycleOrder),
        shapes = aperireListShapes(index = 0, count = 1),
        colors = aperireListColors(
            containerColor = activeContainerColor,
            contentColor = activeContentColor,
        ),
        leadingContent = {
            TriStateSortLeadingIcon(
                selectedOrder = selectedOrder,
                contentColor = activeContentColor,
            )
        },
        trailingContent = {
            TriStateSortTrailingControls(
                selectedOrder = selectedOrder,
                showReshuffleAction = isRandom && onReshuffle != null,
                reshuffleSpinProvider = { reshuffleSpin.value },
                contentColor = activeContentColor,
                onReshuffleClick = {
                    haptics.click()
                    reshufflePulse++
                    onReshuffle?.invoke()
                },
            )
        },
        modifier = modifier
            .heightIn(min = SortOrderItemMinHeight)
            .semantics { stateDescription = orderLabel },
    ) {
        Column(
            modifier = Modifier.padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            AnimatedContent(
                targetState = selectedOrder to orderLabel,
                transitionSpec = {
                    val enter = slideInVertically(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        initialOffsetY = { it / 2 },
                    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)
                    val exit = slideOutVertically(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        targetOffsetY = { -it / 2 },
                    ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                    (enter togetherWith exit).using(
                        SizeTransform(clip = true) { _, _ -> snap() },
                    )
                },
                contentAlignment = Alignment.CenterStart,
                label = "triStateSortOrderTextTransition",
                modifier = Modifier.clearAndSetSemantics {},
            ) { (_, label) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TriStateSortLeadingIcon(
    selectedOrder: AperireSortOrderOption,
    contentColor: Color,
) {
    val isRandom = selectedOrder == AperireSortOrderOption.Random

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(SortLeadingIconSize),
    ) {
        AnimatedContent(
            targetState = isRandom,
            transitionSpec = { TriStateIconSwapTransitionSpec },
            contentAlignment = Alignment.Center,
            label = "triStateSortLeadingIcon",
        ) { randomMode ->
            val relayRotationState = transition.animateFloat(
                transitionSpec = {
                    if (EnterExitState.Visible isTransitioningTo EnterExitState.PostExit) {
                        TriStateIconExitTween
                    } else {
                        MotionTokens.IconPlayfulFloat
                    }
                },
                label = "triStateSortIconRelayRotation",
            ) { enterExit ->
                when (enterExit) {
                    EnterExitState.PreEnter -> -TriStateIconRelayDegrees
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> TriStateIconRelayDegrees
                }
            }

            if (randomMode) {
                Icon(
                    imageVector = AperireIcons.Shuffle,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(SortLeadingIconSize)
                        .graphicsLayer {
                            rotationZ = relayRotationState.value
                        },
                )
            } else {
                // 箭头进度归属非随机分支生命周期：升序 180° 顺时针翻至降序 360°(0°)，退出至随机态时保持基角、返回时按目标方向同步初始化
                val arrowProgress = remember {
                    Animatable(if (selectedOrder == AperireSortOrderOption.Descending) 1f else 0f)
                }
                LaunchedEffect(selectedOrder) {
                    if (selectedOrder == AperireSortOrderOption.Random) return@LaunchedEffect
                    arrowProgress.animateTo(
                        targetValue = if (selectedOrder == AperireSortOrderOption.Descending) 1f else 0f,
                        animationSpec = MotionTokens.SnappyToggleFloat,
                    )
                }

                Icon(
                    imageVector = AperireIcons.ArrowDownward,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(SortLeadingIconSize)
                        .graphicsLayer {
                            val p = arrowProgress.value
                            rotationZ = HalfTurnDegrees + HalfTurnDegrees * p + relayRotationState.value
                            val pop = 1f + ArrowFlipPopScaleDelta * sin(PI.toFloat() * p.coerceIn(0f, 1f))
                            scaleX = pop
                            scaleY = pop
                        },
                )
            }
        }
    }
}

@Composable
private fun TriStateSortTrailingControls(
    selectedOrder: AperireSortOrderOption,
    showReshuffleAction: Boolean,
    reshuffleSpinProvider: () -> Float,
    contentColor: Color,
    onReshuffleClick: () -> Unit,
) {
    val reshuffleLabel = stringResource(R.string.bookshelf_settings_sort_random)
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = showReshuffleAction,
            enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
                scaleIn(initialScale = 0.72f, animationSpec = MotionTokens.BouncyInteractiveFloat) +
                expandHorizontally(
                    animationSpec = MotionTokens.SmoothPlacementIntSize,
                    expandFrom = Alignment.End,
                ),
            exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
                scaleOut(targetScale = 0.72f, animationSpec = MotionTokens.SnappyNoBounceFloat) +
                shrinkHorizontally(
                    animationSpec = MotionTokens.SnappyNoBounceIntSize,
                    shrinkTowards = Alignment.End,
                ),
        ) {
            val reshuffleInteractionSource = remember { MutableInteractionSource() }
            val isReshufflePressed by reshuffleInteractionSource.collectIsPressedAsState()
            val reshufflePressScaleState = animateFloatAsState(
                targetValue = if (isReshufflePressed) ReshuffleButtonPressScale else 1f,
                animationSpec = MotionTokens.SnappyNoBounceFloat,
                label = "triStateReshufflePressScale",
            )
            Box(modifier = Modifier.padding(end = ReshuffleActionTrailingGap)) {
                Surface(
                    onClick = onReshuffleClick,
                    interactionSource = reshuffleInteractionSource,
                    shape = CircleShape,
                    color = contentColor.copy(alpha = 0.16f),
                    contentColor = contentColor,
                    modifier = Modifier
                        .size(ReshuffleActionButtonSize)
                        .graphicsLayer {
                            val scale = reshufflePressScaleState.value
                            scaleX = scale
                            scaleY = scale
                        }
                        .semantics {
                            role = Role.Button
                            contentDescription = reshuffleLabel
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AperireIcons.Refresh,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .size(ReshuffleActionIconSize)
                                .graphicsLayer {
                                    rotationZ = reshuffleSpinProvider()
                                },
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clearAndSetSemantics {},
        ) {
            for (option in AperireSortOrderOption.entries) {
                val active = option == selectedOrder
                val dotWidth by animateDpAsState(
                    targetValue = if (active) TriStateDotActiveWidth else TriStateDotInactiveWidth,
                    animationSpec = MotionTokens.bouncyInteractive(),
                    label = "triStateSortDotWidth",
                )
                Box(
                    modifier = Modifier
                        .height(TriStateDotHeight)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = if (active) 0.90f else 0.28f)),
                )
            }
        }
    }
}

@Composable
private fun BinarySortOrderItem(
    isAscending: Boolean,
    onClick: () -> Unit,
    title: String,
    orderLabel: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val progressState = animateFloatAsState(
        targetValue = if (isAscending) 1f else 0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "sortOrderProgress",
    )
    val activeContainerColor = defaultListContainerColor()
    val activeContentColor = colorScheme.onSurfaceVariant

    AperireListItemSurface(
        interaction = ListItemInteraction.Clickable(onClick = onClick),
        shapes = aperireListShapes(index = 0, count = 1),
        colors = aperireListColors(
            containerColor = activeContainerColor,
            contentColor = activeContentColor,
        ),
        leadingContent = {
            Icon(
                imageVector = AperireIcons.ArrowDownward,
                contentDescription = null,
                tint = activeContentColor,
                modifier = Modifier
                    .size(SortLeadingIconSize)
                    .graphicsLayer {
                        val p = progressState.value
                        rotationZ = HalfTurnDegrees * p
                        val pop = 1f + ArrowFlipPopScaleDelta * sin(PI.toFloat() * p.coerceIn(0f, 1f))
                        scaleX = pop
                        scaleY = pop
                    },
            )
        },
        modifier = modifier
            .heightIn(min = SortOrderItemMinHeight)
            .semantics { stateDescription = orderLabel },
    ) {
        Column(
            modifier = Modifier.padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )

            AnimatedContent(
                targetState = isAscending to orderLabel,
                transitionSpec = {
                    val up = targetState.first
                    val enter = slideInVertically(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        initialOffsetY = { if (up) it / 2 else -it / 2 },
                    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)
                    val exit = slideOutVertically(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        targetOffsetY = { if (up) -it / 2 else it / 2 },
                    ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                    (enter togetherWith exit).using(
                        SizeTransform(clip = true) { _, _ -> snap() },
                    )
                },
                contentAlignment = Alignment.CenterStart,
                label = "sortOrderTextTransition",
                modifier = Modifier.clearAndSetSemantics {},
            ) { (_, label) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

// endregion

// region 3. 预览

@Preview(name = "Tri-State Sort Order - Light", showBackground = true)
@Composable
private fun TriStateSortOrderLightPreview() {
    AperireTheme {
        var selectedOrder by remember { mutableStateOf(AperireSortOrderOption.Random) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TriStateSortOrderItem(
                selectedOrder = AperireSortOrderOption.Ascending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSortOrderItem(
                selectedOrder = AperireSortOrderOption.Descending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSortOrderItem(
                selectedOrder = selectedOrder,
                onCycleOrder = { selectedOrder = selectedOrder.next() },
                onReshuffle = {},
                title = "排序方向",
            )
        }
    }
}

@Preview(name = "Tri-State Sort Order - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TriStateSortOrderDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TriStateSortOrderItem(
                selectedOrder = AperireSortOrderOption.Ascending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSortOrderItem(
                selectedOrder = AperireSortOrderOption.Descending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSortOrderItem(
                selectedOrder = AperireSortOrderOption.Random,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
        }
    }
}

// endregion
