@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.PI
import kotlin.math.sin

private const val SortOrderPressScaleDelta = 0.12f
private val SortLeadingIconContainerSize = 38.dp
private val SortLeadingIconSize = 20.dp
private val DefaultSectionSpacing = 8.dp

@Composable
fun <T> SortOptionsSection(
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
        verticalArrangement = Arrangement.spacedBy(DefaultSectionSpacing)
    ) {
        SegmentedSortOrderItem(
            isAscending = isAscending,
            onClick = onToggleOrder,
            title = stringResource(R.string.bookshelf_settings_sort_order),
            orderLabel = orderLabel,
        )

        SegmentedGroup(
            containerColor = groupContainerColor,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = sortByOptions,
                key = { it ?: Unit }
            ) { option ->
                SegmentedRadioItem(
                    title = sortByLabel(option),
                    selected = option == selectedSortBy,
                    onClick = { onSortByChange(option) },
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
        label = "sortOrderProgress"
    )

    val activeContainerColor = if (isAscending) colorScheme.primaryContainer else colorScheme.tertiaryContainer
    val activeContentColor = if (isAscending) colorScheme.onPrimaryContainer else colorScheme.onTertiaryContainer
    val iconContainerColor = activeContentColor.copy(alpha = 0.16f)
    val shapes = ListItemDefaults.expressiveSegmentedShapes(index = 0, count = 1)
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
            colors = ListItemDefaults.expressiveSegmentedColors(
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
                        }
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
                                    rotationZ = 180f * p
                                    val pop = 1f + 0.16f * sin(PI.toFloat() * p.coerceIn(0f, 1f))
                                    scaleX = pop
                                    scaleY = pop
                                }
                        )
                    }
                }
            },
            content = {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = activeContentColor.copy(alpha = 0.80f)
                    )

                    AnimatedContent(
                        targetState = isAscending to orderLabel,
                        transitionSpec = {
                            val up = targetState.first
                            val enter = slideInVertically(
                                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                                initialOffsetY = { if (up) it / 2 else -it / 2 }
                            ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)
                            val exit = slideOutVertically(
                                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                                targetOffsetY = { if (up) -it / 2 else it / 2 }
                            ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                            (enter togetherWith exit).using(
                                SizeTransform(clip = true) { _, _ -> snap() }
                            )
                        },
                        contentAlignment = Alignment.CenterStart,
                        label = "sortOrderTextTransition",
                        modifier = Modifier.clearAndSetSemantics {}
                    ) { (_, label) ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = activeContentColor,
                            maxLines = 1
                        )
                    }
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple)
                .semantics { stateDescription = orderLabel },
        )
    }
}
