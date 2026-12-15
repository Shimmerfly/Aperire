package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import com.dollchestra.aperire.domain.system.ReaderMemoryPolicy
import com.dollchestra.aperire.domain.system.ReaderPreloadScope
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.roundToInt

private object MemoryPolicySectionDefaults {
    val CardGridGap = 10.dp
    val CardPadding = 14.dp
    val CardIdleCorner = 16.dp
    val CardSelectedCorner = 22.dp
    val CardBorderWidth = 1.5.dp
    val IconBadgeSize = 36.dp
    val IconSize = 20.dp
    val CheckIconSize = 20.dp
    val MeterBarHeight = 4.dp
    val MeterBarGap = 4.dp
    val CustomPanelTopGap = 10.dp
    const val PRESSED_SCALE = 0.97f
    const val METER_SEGMENT_COUNT = 3
    val PreloadScopeItems = listOf(
        ReaderPreloadScope.Off,
        ReaderPreloadScope.NextOnly,
        ReaderPreloadScope.Standard,
        ReaderPreloadScope.Expanded,
    )
}

@Composable
internal fun DeveloperMemoryPolicySection(
    selectedPolicy: ReaderMemoryPolicy,
    customConfig: ReaderMemoryConfig,
    onSelectPolicy: (ReaderMemoryPolicy) -> Unit,
    onUpdateCustomConfig: (ReaderMemoryConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MemoryPolicySectionDefaults.CardGridGap)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MemoryPolicySectionDefaults.CardGridGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
            ) {
                MemoryPolicyPresetCard(
                    policy = ReaderMemoryPolicy.Conservative,
                    config = ReaderMemoryConfig.CONSERVATIVE,
                    selected = selectedPolicy == ReaderMemoryPolicy.Conservative,
                    onClick = { onSelectPolicy(ReaderMemoryPolicy.Conservative) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                MemoryPolicyPresetCard(
                    policy = ReaderMemoryPolicy.Standard,
                    config = ReaderMemoryConfig.STANDARD,
                    selected = selectedPolicy == ReaderMemoryPolicy.Standard,
                    onClick = { onSelectPolicy(ReaderMemoryPolicy.Standard) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(MemoryPolicySectionDefaults.CardGridGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
            ) {
                MemoryPolicyPresetCard(
                    policy = ReaderMemoryPolicy.Performance,
                    config = ReaderMemoryConfig.PERFORMANCE,
                    selected = selectedPolicy == ReaderMemoryPolicy.Performance,
                    onClick = { onSelectPolicy(ReaderMemoryPolicy.Performance) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                MemoryPolicyPresetCard(
                    policy = ReaderMemoryPolicy.Custom,
                    config = customConfig.normalized(),
                    selected = selectedPolicy == ReaderMemoryPolicy.Custom,
                    onClick = { onSelectPolicy(ReaderMemoryPolicy.Custom) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        AnimatedVisibility(
            visible = selectedPolicy == ReaderMemoryPolicy.Custom,
            enter = expandVertically(
                animationSpec = MotionTokens.SmoothPlacementIntSize,
                expandFrom = Alignment.Top,
            ) + fadeIn(animationSpec = MotionTokens.SnappyNoBounceFloat),
            exit = shrinkVertically(
                animationSpec = MotionTokens.SmoothPlacementIntSize,
                shrinkTowards = Alignment.Top,
            ) + fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat),
        ) {
            CustomMemoryTuningPanel(
                config = customConfig.normalized(),
                onUpdateConfig = onUpdateCustomConfig,
                modifier = Modifier.padding(top = MemoryPolicySectionDefaults.CustomPanelTopGap),
            )
        }
    }
}

@Composable
private fun MemoryPolicyPresetCard(
    policy: ReaderMemoryPolicy,
    config: ReaderMemoryConfig,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) MemoryPolicySectionDefaults.PRESSED_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "memory_card_press_scale",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "memory_card_check",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) {
            MemoryPolicySectionDefaults.CardSelectedCorner
        } else {
            MemoryPolicySectionDefaults.CardIdleCorner
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "memory_card_corner",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceBright
        },
        label = "memory_card_container",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "memory_card_border",
    )
    val badgeContainerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "memory_card_icon_bg",
    )
    val badgeContentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "memory_card_icon_fg",
    )

    val titleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val summaryColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val summaryText = stringResource(
        if (config.enableWebViewPrewarm) {
            R.string.developer_memory_policy_summary_pooled
        } else {
            R.string.developer_memory_policy_summary_cold
        },
        config.maxCachedChapters,
    )

    Surface(
        onClick = {
            haptics.tick()
            onClick()
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(MemoryPolicySectionDefaults.CardBorderWidth, borderColor),
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics {
                this.selected = selected
                this.role = Role.RadioButton
            },
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxHeight()
                .padding(MemoryPolicySectionDefaults.CardPadding),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(MemoryPolicySectionDefaults.IconBadgeSize)
                        .clip(CircleShape)
                        .background(badgeContainerColor),
                ) {
                    Icon(
                        imageVector = policy.cardIcon(),
                        contentDescription = null,
                        tint = badgeContentColor,
                        modifier = Modifier.size(MemoryPolicySectionDefaults.IconSize),
                    )
                }
                Icon(
                    imageVector = AperireIcons.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(MemoryPolicySectionDefaults.CheckIconSize)
                        .graphicsLayer {
                            alpha = checkProgress
                            scaleX = checkProgress
                            scaleY = checkProgress
                        },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(policy.titleRes()),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            MemoryFootprintMeter(
                activeSegments = config.footprintTier,
                selected = selected,
            )
        }
    }
}

@Composable
private fun MemoryFootprintMeter(
    activeSegments: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val activeColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
    val inactiveColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(MemoryPolicySectionDefaults.MeterBarGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        repeat(MemoryPolicySectionDefaults.METER_SEGMENT_COUNT) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(MemoryPolicySectionDefaults.MeterBarHeight)
                    .clip(CircleShape)
                    .background(if (index < activeSegments) activeColor else inactiveColor),
            )
        }
    }
}

@Composable
private fun CustomMemoryTuningPanel(
    config: ReaderMemoryConfig,
    onUpdateConfig: (ReaderMemoryConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val budgetLabel = remember(config.maxCacheBytes, context) {
        Formatter.formatShortFileSize(context, config.maxCacheBytes.toLong())
    }

    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        item(key = "custom_prewarm") {
            SegmentedSwitchItem(
                title = stringResource(R.string.developer_memory_custom_prewarm),
                subtitle = stringResource(R.string.developer_memory_custom_prewarm_desc),
                icon = AperireIcons.Memory,
                checked = config.enableWebViewPrewarm,
                onCheckedChange = { enabled ->
                    onUpdateConfig(config.copy(enableWebViewPrewarm = enabled))
                },
            )
        }
        item(key = "custom_chapter_limit") {
            SegmentedSliderItem(
                title = stringResource(R.string.developer_memory_custom_chapter_limit),
                subtitle = stringResource(R.string.developer_memory_custom_chapter_limit_desc, budgetLabel),
                valueBadgeText = stringResource(
                    R.string.developer_memory_custom_chapter_limit_badge,
                    config.maxCachedChapters,
                ),
                value = config.maxCachedChapters.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(
                        ReaderMemoryConfig.MIN_CACHED_CHAPTERS,
                        ReaderMemoryConfig.MAX_CACHED_CHAPTERS,
                    )
                    if (next != config.maxCachedChapters) {
                        onUpdateConfig(config.copy(maxCachedChapters = next))
                    }
                },
                valueRange = ReaderMemoryConfig.MIN_CACHED_CHAPTERS.toFloat()..ReaderMemoryConfig.MAX_CACHED_CHAPTERS.toFloat(),
                defaultValue = ReaderMemoryConfig.DEFAULT_CACHED_CHAPTERS.toFloat(),
                step = 1f,
            )
        }
        item(key = "custom_preload_scope") {
            SegmentedDropdownItem(
                title = stringResource(R.string.developer_memory_custom_preload_scope),
                icon = AperireIcons.Bolt,
                selectedValue = config.preloadScope,
                options = MemoryPolicySectionDefaults.PreloadScopeItems,
                onOptionSelected = { scope ->
                    onUpdateConfig(config.copy(preloadScope = scope))
                },
                labelProvider = { scope -> stringResource(scope.labelRes()) },
            )
        }
        item(key = "custom_prepared_dom") {
            SegmentedSwitchItem(
                title = stringResource(R.string.developer_memory_custom_prepared_dom),
                subtitle = stringResource(R.string.developer_memory_custom_prepared_dom_desc),
                icon = AperireIcons.Layers,
                checked = config.enablePreparedDom,
                onCheckedChange = { enabled ->
                    onUpdateConfig(config.copy(enablePreparedDom = enabled))
                },
            )
        }
        item(key = "custom_image_prewarm") {
            SegmentedSwitchItem(
                title = stringResource(R.string.developer_memory_custom_image_prewarm),
                subtitle = stringResource(R.string.developer_memory_custom_image_prewarm_desc),
                icon = AperireIcons.Image,
                checked = config.enableImagePrewarm,
                onCheckedChange = { enabled ->
                    onUpdateConfig(config.copy(enableImagePrewarm = enabled))
                },
            )
        }
        item(key = "custom_aggressive_trim") {
            SegmentedSwitchItem(
                title = stringResource(R.string.developer_memory_custom_aggressive_trim),
                subtitle = stringResource(R.string.developer_memory_custom_aggressive_trim_desc),
                icon = AperireIcons.Delete,
                checked = config.aggressiveTrim,
                onCheckedChange = { enabled ->
                    onUpdateConfig(config.copy(aggressiveTrim = enabled))
                },
            )
        }
    }
}

private fun ReaderMemoryPolicy.cardIcon(): ImageVector = when (this) {
    ReaderMemoryPolicy.Conservative -> AperireIcons.Memory
    ReaderMemoryPolicy.Standard -> AperireIcons.Tune
    ReaderMemoryPolicy.Performance -> AperireIcons.Bolt
    ReaderMemoryPolicy.Custom -> AperireIcons.Settings
}

private fun ReaderMemoryPolicy.titleRes(): Int = when (this) {
    ReaderMemoryPolicy.Conservative -> R.string.developer_memory_policy_conservative
    ReaderMemoryPolicy.Standard -> R.string.developer_memory_policy_standard
    ReaderMemoryPolicy.Performance -> R.string.developer_memory_policy_performance
    ReaderMemoryPolicy.Custom -> R.string.developer_memory_policy_custom
}

private fun ReaderPreloadScope.labelRes(): Int = when (this) {
    ReaderPreloadScope.Off -> R.string.developer_memory_preload_off
    ReaderPreloadScope.NextOnly -> R.string.developer_memory_preload_next_only
    ReaderPreloadScope.Standard -> R.string.developer_memory_preload_standard
    ReaderPreloadScope.Expanded -> R.string.developer_memory_preload_expanded
}

@Preview(name = "Memory Policy Grid - Light", showBackground = true)
@Preview(name = "Memory Policy Grid - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DeveloperMemoryPolicyGridPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            DeveloperMemoryPolicySection(
                selectedPolicy = ReaderMemoryPolicy.Standard,
                customConfig = ReaderMemoryConfig.CONSERVATIVE.copy(maxCachedChapters = 6),
                onSelectPolicy = {},
                onUpdateCustomConfig = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Preview(name = "Memory Policy Custom Expanded - Light", showBackground = true)
@Preview(name = "Memory Policy Custom Expanded - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DeveloperMemoryPolicyCustomPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            DeveloperMemoryPolicySection(
                selectedPolicy = ReaderMemoryPolicy.Custom,
                customConfig = ReaderMemoryConfig(
                    enableWebViewPrewarm = false,
                    maxCachedChapters = 6,
                    preloadScope = ReaderPreloadScope.NextOnly,
                    enablePreparedDom = false,
                    enableImagePrewarm = false,
                    aggressiveTrim = true,
                ),
                onSelectPolicy = {},
                onUpdateCustomConfig = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
