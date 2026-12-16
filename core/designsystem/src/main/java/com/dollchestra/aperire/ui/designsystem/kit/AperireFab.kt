@file:Suppress("MatchingDeclarationName")

package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer

object AperireFabDefaults {
    val Shape: Shape = RoundedCornerShape(16.dp)
    val ContainerHeight: Dp = 56.dp
    val IconOnlySize: Dp = 56.dp
    val ExtendedMinWidth: Dp = 80.dp
    val IconSize: Dp = 24.dp
    val ExtendedStartPadding: Dp = 16.dp
    val ExtendedEndPadding: Dp = 20.dp
    val IconTextSpacing: Dp = 12.dp
    val EdgeSpacing: Dp = 16.dp
    val BottomClearance: Dp = 88.dp
    val ShadowLevel: AperireShadowLevel = AperireShadowLevel.Floating
}

private const val FAB_PRESS_SCALE = 0.95f
private const val FAB_HIDDEN_SCALE = 0.85f
private const val FAB_DISABLED_ALPHA = 0.38f

@Composable
fun AperireFab(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    contentDescription: String? = null,
    enabled: Boolean = true,
    shape: Shape = AperireFabDefaults.Shape,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    AperireFabCore(
        icon = icon,
        onClick = onClick,
        modifier = modifier,
        text = text,
        contentDescription = contentDescription,
        enabled = enabled,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        visibilityAlphaProvider = { 1f },
        visibilityScaleProvider = { 1f },
    )
}

/**
 * 带弹性缩放淡入/淡出与 2D 软阴影零裁切保护的条件显隐 FAB，适用于目录与搜索等列表悬浮定位场景。
 */
@Composable
fun AnimatedAperireFab(
    visible: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    contentDescription: String? = null,
    enabled: Boolean = true,
    shape: Shape = AperireFabDefaults.Shape,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val transition = updateTransition(targetState = visible, label = "aperire_fab_visibility")
    if (!transition.currentState && !transition.targetState) return

    val visibilityAlphaState = transition.animateFloat(
        transitionSpec = { MotionTokens.SmoothPlacementFloat },
        label = "aperire_fab_alpha",
    ) { shown -> if (shown) 1f else 0f }

    val visibilityScaleState = transition.animateFloat(
        transitionSpec = {
            if (targetState) MotionTokens.BouncyInteractiveFloat else MotionTokens.SmoothPlacementFloat
        },
        label = "aperire_fab_scale",
    ) { shown -> if (shown) 1f else FAB_HIDDEN_SCALE }

    AperireFabCore(
        icon = icon,
        onClick = { if (visible) onClick() },
        modifier = modifier.then(if (!visible) Modifier.clearAndSetSemantics {} else Modifier),
        text = text,
        contentDescription = contentDescription,
        enabled = enabled,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        visibilityAlphaProvider = { visibilityAlphaState.value.coerceIn(0f, 1f) },
        visibilityScaleProvider = { visibilityScaleState.value },
    )
}

@Composable
private fun AperireFabCore(
    icon: ImageVector,
    onClick: () -> Unit,
    text: String?,
    contentDescription: String?,
    enabled: Boolean,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    visibilityAlphaProvider: () -> Float,
    visibilityScaleProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) FAB_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "aperire_fab_press_scale",
    )

    val sizeModifier = if (text == null) {
        Modifier.size(AperireFabDefaults.IconOnlySize)
    } else {
        Modifier
            .height(AperireFabDefaults.ContainerHeight)
            .defaultMinSize(minWidth = AperireFabDefaults.ExtendedMinWidth)
    }

    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        enabled = enabled,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
        modifier = modifier
            .aperireShadowBleedGraphicsLayer(level = AperireFabDefaults.ShadowLevel) {
                val combinedScale = visibilityScaleProvider() * pressScaleState.value
                scaleX = combinedScale
                scaleY = combinedScale
                val disabledMultiplier = if (enabled) 1f else FAB_DISABLED_ALPHA
                alpha = visibilityAlphaProvider() * disabledMultiplier
            }
            .aperireDropShadow(shape = shape, level = AperireFabDefaults.ShadowLevel)
            .then(sizeModifier),
    ) {
        if (text == null) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(AperireFabDefaults.IconSize),
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AperireFabDefaults.IconTextSpacing),
                modifier = Modifier.padding(
                    start = AperireFabDefaults.ExtendedStartPadding,
                    end = AperireFabDefaults.ExtendedEndPadding,
                ),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(AperireFabDefaults.IconSize),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(name = "AperireFab Light", showBackground = true)
@Preview(name = "AperireFab Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AperireFabPreview() {
    AperireTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(24.dp),
        ) {
            AperireFab(
                icon = AperireIcons.MyLocation,
                contentDescription = "Locate",
                onClick = {},
            )
            AperireFab(
                icon = AperireIcons.Add,
                text = "New category",
                onClick = {},
            )
        }
    }
}
