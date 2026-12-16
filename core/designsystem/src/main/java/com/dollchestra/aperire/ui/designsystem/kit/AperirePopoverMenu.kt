package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

private const val PopoverClosedScale = 0.72f
private const val PopoverAlphaFullProgress = 0.45f
private const val PopoverBorderAlpha = 0.35f
private const val PopoverDividerAlpha = 0.25f
private const val DisabledContentAlpha = 0.38f
private val PopoverSlideOffset = 10.dp
private val PopoverTonalElevation = 6.dp
private val PopoverTitleMinHeight = 38.dp
private val PopoverActionHeight = 38.dp
private val PopoverExitSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 700f
)

private val AlwaysInteractive: () -> Boolean = { true }
private val LocalPopoverInteractive = staticCompositionLocalOf { AlwaysInteractive }

enum class AperireMenuItemVariant {
    Default,
    Destructive
}

enum class PopoverDirection {
    Auto,
    Above,
    Below
}

private enum class ResolvedPopoverPlacement {
    Above,
    Below
}

enum class PopoverAlignment {
    Start,
    Center,
    End
}

@Composable
fun AperirePopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Center,
    width: Dp = 260.dp,
    gap: Dp = 8.dp,
    maxHeight: Dp = 320.dp,
    focusable: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val inspectionMode = LocalInspectionMode.current
    if (inspectionMode && !expanded) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    var isMounted by remember { mutableStateOf(inspectionMode && expanded) }
    val progressAnim = remember { Animatable(if (inspectionMode && expanded) 1f else 0f) }

    LaunchedEffect(expanded) {
        if (expanded) {
            val needsFirstFrame = !isMounted
            isMounted = true
            // 仅在全新挂载 PopupWindow 时等待首帧完成布局，避免开场动效在窗口上屏前被吞掉。
            if (needsFirstFrame) {
                withFrameNanos {}
            }
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = MotionTokens.BouncyInteractiveFloat
            )
        } else if (isMounted) {
            progressAnim.animateTo(
                targetValue = 0f,
                animationSpec = PopoverExitSpring
            )
            isMounted = false
        }
    }

    if (!expanded && !isMounted) return

    val latestExpanded by rememberUpdatedState(expanded)
    val interactiveProvider = remember { { latestExpanded } }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val shadowLevel = AperireShadowLevel.Panel
    val positionProvider = remember(direction, alignment, gap, density) {
        val gapPx = with(density) { gap.roundToPx() }
        val bleedHorizontalPx = with(density) { shadowLevel.bleedHorizontal.roundToPx() }
        val bleedTopPx = with(density) { shadowLevel.bleedTop.roundToPx() }
        val bleedBottomPx = with(density) { shadowLevel.bleedBottom.roundToPx() }
        AperireAnchorPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            bleedHorizontalPx = bleedHorizontalPx,
            bleedTopPx = bleedTopPx,
            bleedBottomPx = bleedBottomPx
        )
    }

    val dismissBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = dismissBackState,
        isBackEnabled = expanded && !focusable,
        onBackComplete = { currentOnDismissRequest() },
    )

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = currentOnDismissRequest,
        properties = PopupProperties(
            focusable = expanded && focusable,
            dismissOnClickOutside = expanded
        )
    ) {
        // 外层承接缩放、位移与透明度离屏层并预留阴影安全留白，避免 Popup 窗口与 alpha 离屏层裁切 2D 阴影。
        val slideOffsetPx = with(density) { PopoverSlideOffset.toPx() }
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val pivotX = when (alignment) {
            PopoverAlignment.Start -> if (isRtl) 0.8f else 0.2f
            PopoverAlignment.Center -> 0.5f
            PopoverAlignment.End -> if (isRtl) 0.2f else 0.8f
        }
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val progress = progressAnim.value
                    val currentScale = lerp(PopoverClosedScale, 1f, progress)
                        .coerceAtLeast(PopoverClosedScale)
                    val isAbove = positionProvider.resolvedPlacement == ResolvedPopoverPlacement.Above
                    val directionSign = if (isAbove) 1f else -1f
                    scaleX = currentScale
                    scaleY = currentScale
                    translationY = (1f - progress) * slideOffsetPx * directionSign
                    alpha = (progress / PopoverAlphaFullProgress).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(
                        pivotFractionX = pivotX,
                        pivotFractionY = if (isAbove) 1f else 0f
                    )
                }
                .padding(shadowLevel.bleedInsets)
        ) {
            CompositionLocalProvider(LocalPopoverInteractive provides interactiveProvider) {
                Surface(
                    shape = ExpressiveShapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = PopoverTonalElevation,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = PopoverBorderAlpha)
                    ),
                    modifier = modifier
                        .width(width)
                        .aperireDropShadow(shape = ExpressiveShapes.large, level = shadowLevel)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        if (title != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PopoverTitleMinHeight)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = PopoverDividerAlpha),
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .padding(top = 4.dp, bottom = 6.dp)
                            )
                        } else if (header != null) {
                            header()
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxHeight)
                                .verticalScroll(rememberScrollState()),
                            content = content
                        )

                        if (footer != null) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = PopoverDividerAlpha),
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .padding(top = 6.dp, bottom = 4.dp)
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                footer()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AperireMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    variant: AperireMenuItemVariant = AperireMenuItemVariant.Default,
    enabled: Boolean = true
) {
    val haptics = AperireHaptics.current
    val isInteractive = LocalPopoverInteractive.current
    val containerColor = if (selected) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha)
        selected -> MaterialTheme.colorScheme.onTertiaryContainer
        variant == AperireMenuItemVariant.Destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(ExpressiveShapes.medium)
            .background(containerColor)
            .semantics { semanticsSelected = selected }
            .clickable(enabled = enabled, role = Role.Button) {
                if (!isInteractive()) return@clickable
                haptics.click()
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    leadingIcon()
                }
            }
        }

        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = fontWeight,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )

        if (trailingContent != null) {
            trailingContent()
        }
    }
}

@Composable
fun AperireMenuAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    val isInteractive = LocalPopoverInteractive.current
    val contentColor = MaterialTheme.colorScheme.primary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = PopoverActionHeight)
            .padding(horizontal = 6.dp)
            .clip(ExpressiveShapes.small)
            .clickable(role = Role.Button) {
                if (!isInteractive()) return@clickable
                haptics.click()
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    leadingIcon()
                }
            }
        }

        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )
    }
}

private class AperireAnchorPositionProvider(
    private val direction: PopoverDirection,
    private val alignment: PopoverAlignment,
    private val gapPx: Int,
    private val bleedHorizontalPx: Int,
    private val bleedTopPx: Int,
    private val bleedBottomPx: Int
) : PopupPositionProvider {
    var resolvedPlacement by mutableStateOf(
        if (direction == PopoverDirection.Above) ResolvedPopoverPlacement.Above else ResolvedPopoverPlacement.Below
    )
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val cardWidth = (popupContentSize.width - bleedHorizontalPx * 2).coerceAtLeast(0)
        val cardHeight = (popupContentSize.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0)
        val isRtl = layoutDirection == LayoutDirection.Rtl

        val desiredCardX = when (alignment) {
            PopoverAlignment.Start -> if (isRtl) anchorBounds.right - cardWidth else anchorBounds.left
            PopoverAlignment.Center -> anchorBounds.left + (anchorBounds.width - cardWidth) / 2
            PopoverAlignment.End -> if (isRtl) anchorBounds.left else anchorBounds.right - cardWidth
        }
        val x = (desiredCardX - bleedHorizontalPx)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        val spaceAbove = (anchorBounds.top - gapPx).coerceAtLeast(0)
        val spaceBelow = (windowSize.height - anchorBounds.bottom - gapPx).coerceAtLeast(0)

        val fitsAbove = spaceAbove >= cardHeight
        val fitsBelow = spaceBelow >= cardHeight

        val placement = when (direction) {
            PopoverDirection.Auto -> {
                if (fitsBelow) {
                    ResolvedPopoverPlacement.Below
                } else if (fitsAbove) {
                    ResolvedPopoverPlacement.Above
                } else if (spaceAbove > spaceBelow) {
                    ResolvedPopoverPlacement.Above
                } else {
                    ResolvedPopoverPlacement.Below
                }
            }
            PopoverDirection.Above -> {
                if (fitsAbove || spaceAbove >= spaceBelow) {
                    ResolvedPopoverPlacement.Above
                } else {
                    ResolvedPopoverPlacement.Below
                }
            }
            PopoverDirection.Below -> {
                if (fitsBelow || spaceBelow >= spaceAbove) {
                    ResolvedPopoverPlacement.Below
                } else {
                    ResolvedPopoverPlacement.Above
                }
            }
        }

        if (resolvedPlacement != placement) {
            resolvedPlacement = placement
        }

        val desiredCardY = when (placement) {
            ResolvedPopoverPlacement.Above -> anchorBounds.top - cardHeight - gapPx
            ResolvedPopoverPlacement.Below -> anchorBounds.bottom + gapPx
        }
        val y = (desiredCardY - bleedTopPx)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))

        return IntOffset(x, y)
    }
}
