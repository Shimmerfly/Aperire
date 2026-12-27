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
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.indication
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
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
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
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.isPureDark
import com.materialkolor.ktx.toHct
import com.materialkolor.palettes.TonalPalette
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private const val SortOrderPressScaleDelta = 0.12f
private const val ArrowFlipPopScaleDelta = 0.16f
private const val FullTurnDegrees = 360f
private const val HalfTurnDegrees = 180f
private const val TriStateIconSwapMinScale = 0.56f
private const val TriStateIconRelayDegrees = 84f
private const val TriStateIconExitMs = 110
private const val TriStateIconEnterFadeMs = 170
private const val TriStateIconEnterDelayMs = 25
private const val ReshuffleButtonPressScale = 0.88f
private const val TriadicHueStepDegrees = 120.0
private const val MonochromeChromaThreshold = 6.0
private const val SubtleSchemeChromaCeil = 22.0
private const val SubtleTriadicChromaFloor = 20.0
private const val SubtleTriadicChromaCeil = 34.0
private const val VibrantTriadicChromaScale = 0.92
private const val VibrantTriadicChromaMin = 28.0
private const val VibrantTriadicChromaMax = 48.0
private const val DarkTriadicChromaScale = 0.85
private const val DarkTriadicChromaMin = 22.0
private const val DarkTriadicChromaMax = 42.0
private val SortOrderItemMinHeight = 72.dp
private val SortLeadingIconContainerSize = 38.dp
private val SortLeadingIconSize = 20.dp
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
    groupContainerColor: Color = defaultSegmentedContainerColor(),
) {
    val sortByEnabled = selectedOrder != AperireSortOrderOption.Random

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DefaultSectionSpacing),
    ) {
        TriStateSegmentedSortOrderItem(
            selectedOrder = selectedOrder,
            onCycleOrder = { onSelectOrder(selectedOrder.next()) },
            onReshuffle = onReshuffle,
            title = stringResource(R.string.bookshelf_settings_sort_order),
        )

        AperireSegmentedGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = sortByOptions,
                key = { it ?: Unit },
            ) { option ->
                AperireSegmentedRadioItem(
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
    groupContainerColor: Color = defaultSegmentedContainerColor(),
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DefaultSectionSpacing),
    ) {
        SegmentedSortOrderItem(
            isAscending = isAscending,
            onClick = onToggleOrder,
            title = stringResource(R.string.bookshelf_settings_sort_order),
            orderLabel = orderLabel,
        )

        AperireSegmentedGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = sortByOptions,
                key = { it ?: Unit },
            ) { option ->
                AperireSegmentedRadioItem(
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
private fun TriStateSegmentedSortOrderItem(
    selectedOrder: AperireSortOrderOption,
    onCycleOrder: () -> Unit,
    onReshuffle: (() -> Unit)?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isRandom = selectedOrder == AperireSortOrderOption.Random
    val sortPalettes = remember(
        colorScheme.primary,
        colorScheme.primaryContainer,
        colorScheme.onPrimaryContainer,
        colorScheme.tertiary,
        colorScheme.isDark,
        colorScheme.isPureDark,
    ) {
        resolveSortOrderPalettes(colorScheme)
    }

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

    val targetTone = when (selectedOrder) {
        AperireSortOrderOption.Descending -> sortPalettes.descending
        AperireSortOrderOption.Ascending -> sortPalettes.ascending
        AperireSortOrderOption.Random -> sortPalettes.random
    }
    val activeContainerColor by animateColorAsState(
        targetValue = targetTone.container,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "triStateSortContainerColor",
    )
    val activeContentColor by animateColorAsState(
        targetValue = targetTone.onContainer,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "triStateSortContentColor",
    )
    val iconContainerColor = activeContentColor.copy(alpha = 0.16f)
    val orderLabel = when (selectedOrder) {
        AperireSortOrderOption.Descending -> stringResource(R.string.bookshelf_settings_sort_descending)
        AperireSortOrderOption.Ascending -> stringResource(R.string.bookshelf_settings_sort_ascending)
        AperireSortOrderOption.Random -> stringResource(R.string.bookshelf_settings_sort_random)
    }
    val shapes = ListItemDefaults.aperireSegmentedShapes(index = 0, count = 1)
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = true,
        rippleColor = activeContentColor,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = {
                val nextOrder = selectedOrder.next()
                haptics.toggle(nextOrder != AperireSortOrderOption.Ascending)
                onCycleOrder()
            },
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.aperireSegmentedColors(
                containerColor = activeContainerColor,
                contentColor = activeContentColor,
            ),
            leadingContent = {
                TriStateSortLeadingIcon(
                    selectedOrder = selectedOrder,
                    pressProgressProvider = { pressFeedback.pressProgress.value },
                    iconContainerColor = iconContainerColor,
                    contentColor = activeContentColor,
                )
            },
            content = {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = activeContentColor.copy(alpha = 0.80f),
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
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = activeContentColor,
                            maxLines = 1,
                        )
                    }
                }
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
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .heightIn(min = SortOrderItemMinHeight)
                .indication(interactionSource, pressFeedback.ripple)
                .semantics { stateDescription = orderLabel },
        )
    }
}

@Composable
private fun TriStateSortLeadingIcon(
    selectedOrder: AperireSortOrderOption,
    pressProgressProvider: () -> Float,
    iconContainerColor: Color,
    contentColor: Color,
) {
    val isRandom = selectedOrder == AperireSortOrderOption.Random

    Surface(
        shape = CircleShape,
        color = iconContainerColor,
        modifier = Modifier
            .size(SortLeadingIconContainerSize)
            .graphicsLayer {
                val pressScale = 1f - SortOrderPressScaleDelta * pressProgressProvider()
                scaleX = pressScale
                scaleY = pressScale
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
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
            val reshuffleRipple = rememberLuminousRipple(
                shape = CircleShape,
                color = contentColor,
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
                        .indication(reshuffleInteractionSource, reshuffleRipple)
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
private fun SegmentedSortOrderItem(
    isAscending: Boolean,
    onClick: () -> Unit,
    title: String,
    orderLabel: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    val progressState = animateFloatAsState(
        targetValue = if (isAscending) 1f else 0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "sortOrderProgress",
    )

    val sortPalettes = remember(
        colorScheme.primary,
        colorScheme.primaryContainer,
        colorScheme.onPrimaryContainer,
        colorScheme.tertiary,
        colorScheme.isDark,
        colorScheme.isPureDark,
    ) {
        resolveSortOrderPalettes(colorScheme)
    }

    val targetTone = if (isAscending) sortPalettes.ascending else sortPalettes.descending
    val activeContainerColor by animateColorAsState(
        targetValue = targetTone.container,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "sortOrderContainerColor",
    )
    val activeContentColor by animateColorAsState(
        targetValue = targetTone.onContainer,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "sortOrderContentColor",
    )
    val iconContainerColor = activeContentColor.copy(alpha = 0.16f)
    val shapes = ListItemDefaults.aperireSegmentedShapes(index = 0, count = 1)
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = true,
        rippleColor = activeContentColor,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = {
                haptics.toggle(!isAscending)
                onClick()
            },
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.aperireSegmentedColors(
                containerColor = activeContainerColor,
                contentColor = activeContentColor,
            ),
            leadingContent = {
                Surface(
                    shape = CircleShape,
                    color = iconContainerColor,
                    modifier = Modifier
                        .size(SortLeadingIconContainerSize)
                        .graphicsLayer {
                            val pressScale = 1f - SortOrderPressScaleDelta * pressFeedback.pressProgress.value
                            scaleX = pressScale
                            scaleY = pressScale
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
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
                    }
                }
            },
            content = {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = activeContentColor.copy(alpha = 0.80f),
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
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = activeContentColor,
                            maxLines = 1,
                        )
                    }
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .heightIn(min = SortOrderItemMinHeight)
                .indication(interactionSource, pressFeedback.ripple)
                .semantics { stateDescription = orderLabel },
        )
    }
}

// endregion

// region 3. 三态 HCT 调色

@Immutable
internal data class SortOrderTonePair(
    val container: Color,
    val onContainer: Color,
)

@Immutable
internal data class SortOrderPalettes(
    val ascending: SortOrderTonePair,
    val descending: SortOrderTonePair,
    val random: SortOrderTonePair,
)

internal fun resolveTriadicSortHues(anchorHue: Double): Pair<Double, Double> {
    val normalizedAnchor = normalizeHue(anchorHue)
    val descendingHue = normalizeHue(normalizedAnchor + TriadicHueStepDegrees)
    val randomHue = normalizeHue(normalizedAnchor - TriadicHueStepDegrees)
    return descendingHue to randomHue
}

internal fun resolveSortOrderPalettes(colorScheme: ColorScheme): SortOrderPalettes {
    val isDark = colorScheme.isDark
    val isPureDark = colorScheme.isPureDark
    val ascendingPair = SortOrderTonePair(
        container = colorScheme.primaryContainer,
        onContainer = colorScheme.onPrimaryContainer,
    )
    val primaryHct = colorScheme.primary.toHct()
    val primaryContainerHct = colorScheme.primaryContainer.toHct()
    val tertiaryHct = colorScheme.tertiary.toHct()
    val schemeChroma = max(max(primaryHct.chroma, primaryContainerHct.chroma), tertiaryHct.chroma)

    if (schemeChroma < MonochromeChromaThreshold) {
        val neutralPalette = TonalPalette.fromHueAndChroma(primaryHct.hue, 0.0)
        val ascTone = primaryContainerHct.tone
        return if (isDark) {
            val descendingTone = if (ascTone > 50.0) {
                if (isPureDark) 18 else 22
            } else {
                if (isPureDark) 32 else 36
            }
            val randomTone = if (ascTone > 50.0) {
                if (isPureDark) 26 else 30
            } else {
                if (isPureDark) 18 else 22
            }
            SortOrderPalettes(
                ascending = ascendingPair,
                descending = SortOrderTonePair(
                    container = Color(neutralPalette.tone(descendingTone)),
                    onContainer = Color(neutralPalette.tone(95)),
                ),
                random = SortOrderTonePair(
                    container = Color(neutralPalette.tone(randomTone)),
                    onContainer = Color(neutralPalette.tone(94)),
                ),
            )
        } else {
            val descendingTone = if (ascTone < 50.0) 82 else 78
            SortOrderPalettes(
                ascending = ascendingPair,
                descending = SortOrderTonePair(
                    container = Color(neutralPalette.tone(descendingTone)),
                    onContainer = Color(neutralPalette.tone(14)),
                ),
                random = SortOrderTonePair(
                    container = Color(neutralPalette.tone(90)),
                    onContainer = Color(neutralPalette.tone(16)),
                ),
            )
        }
    }

    val anchorHue = if (primaryContainerHct.chroma >= MonochromeChromaThreshold) {
        primaryContainerHct.hue
    } else {
        primaryHct.hue
    }
    val (descendingHue, randomHue) = resolveTriadicSortHues(anchorHue)
    val baseChroma = if (schemeChroma < SubtleSchemeChromaCeil) {
        val t = (schemeChroma - MonochromeChromaThreshold) / (SubtleSchemeChromaCeil - MonochromeChromaThreshold)
        SubtleTriadicChromaFloor + (SubtleTriadicChromaCeil - SubtleTriadicChromaFloor) * t
    } else {
        (schemeChroma * VibrantTriadicChromaScale).coerceIn(VibrantTriadicChromaMin, VibrantTriadicChromaMax)
    }

    return if (isDark) {
        val chroma = (baseChroma * DarkTriadicChromaScale).coerceIn(DarkTriadicChromaMin, DarkTriadicChromaMax)
        val containerTone = if (isPureDark) 24 else 28
        val descendingPalette = TonalPalette.fromHueAndChroma(descendingHue, chroma)
        val randomPalette = TonalPalette.fromHueAndChroma(randomHue, chroma)
        SortOrderPalettes(
            ascending = ascendingPair,
            descending = SortOrderTonePair(
                container = Color(descendingPalette.tone(containerTone)),
                onContainer = Color(descendingPalette.tone(94)),
            ),
            random = SortOrderTonePair(
                container = Color(randomPalette.tone(containerTone)),
                onContainer = Color(randomPalette.tone(94)),
            ),
        )
    } else {
        val descendingPalette = TonalPalette.fromHueAndChroma(descendingHue, baseChroma)
        val randomPalette = TonalPalette.fromHueAndChroma(randomHue, baseChroma)
        SortOrderPalettes(
            ascending = ascendingPair,
            descending = SortOrderTonePair(
                container = Color(descendingPalette.tone(90)),
                onContainer = Color(descendingPalette.tone(18)),
            ),
            random = SortOrderTonePair(
                container = Color(randomPalette.tone(90)),
                onContainer = Color(randomPalette.tone(18)),
            ),
        )
    }
}

private fun normalizeHue(hue: Double): Double {
    val wrapped = hue % 360.0
    return if (wrapped < 0.0) wrapped + 360.0 else wrapped
}

// endregion

// region 4. 预览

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
            TriStateSegmentedSortOrderItem(
                selectedOrder = AperireSortOrderOption.Ascending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSegmentedSortOrderItem(
                selectedOrder = AperireSortOrderOption.Descending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSegmentedSortOrderItem(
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
            TriStateSegmentedSortOrderItem(
                selectedOrder = AperireSortOrderOption.Ascending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSegmentedSortOrderItem(
                selectedOrder = AperireSortOrderOption.Descending,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
            TriStateSegmentedSortOrderItem(
                selectedOrder = AperireSortOrderOption.Random,
                onCycleOrder = {},
                onReshuffle = {},
                title = "排序方向",
            )
        }
    }
}

// endregion
