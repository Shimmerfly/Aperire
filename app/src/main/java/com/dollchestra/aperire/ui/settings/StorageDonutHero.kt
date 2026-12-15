package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.system.StorageBreakdown
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireArcGauge
import com.dollchestra.aperire.ui.designsystem.kit.AperireArcGaugeDefaults
import com.dollchestra.aperire.ui.designsystem.kit.ArcGaugeSlice
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import java.util.Locale
import kotlin.math.roundToInt

private object StorageDonutDefaults {
    const val DIMMED_CONTENT_ALPHA = 0.45f

    const val BYTES_PER_KIB = 1024.0
    const val BYTES_PER_MIB_DOUBLE = 1024.0 * 1024.0
    const val BYTES_PER_GIB_DOUBLE = 1024.0 * 1024.0 * 1024.0
    const val COMPACT_INTEGER_THRESHOLD = 100.0

    val ChartDiameter = 196.dp
    val StrokeWidth = 22.dp
    val GapWidth = 5.dp
    val LegendIconBoxSize = 38.dp
    val LegendIconSize = 20.dp
}

@Immutable
data class StorageCategoryItem(
    val id: String,
    @get:StringRes val nameRes: Int,
    val bytes: Long,
    val color: Color,
    val containerColor: Color,
    val icon: ImageVector,
)

internal val SAMPLE_STORAGE_BREAKDOWN = StorageBreakdown(
    bookBytes = 200L * BYTES_PER_MIB,
    onlineCacheBytes = 96L * BYTES_PER_MIB,
    resourceBytes = 64L * BYTES_PER_MIB,
    appDataBytes = 40L * BYTES_PER_MIB,
    temporaryCacheBytes = 36L * BYTES_PER_MIB,
)

internal fun StorageBreakdown.toThemedStorageCategories(
    accentColors: ExpressiveAccentColors = ExpressiveAccentColors.from(isDark = false),
): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = "books",
        nameRes = R.string.storage_category_books,
        bytes = bookBytes,
        color = accentColors.teal.onContainer,
        containerColor = accentColors.teal.container,
        icon = AperireIcons.MenuBook,
    ),
    StorageCategoryItem(
        id = "online_cache",
        nameRes = R.string.storage_category_online_cache,
        bytes = onlineCacheBytes,
        color = accentColors.blue.onContainer,
        containerColor = accentColors.blue.container,
        icon = AperireIcons.CloudDownload,
    ),
    StorageCategoryItem(
        id = "resources",
        nameRes = R.string.storage_category_resources,
        bytes = resourceBytes,
        color = accentColors.amber.onContainer,
        containerColor = accentColors.amber.container,
        icon = AperireIcons.PermMedia,
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = appDataBytes,
        color = accentColors.purple.onContainer,
        containerColor = accentColors.purple.container,
        icon = AperireIcons.Storage,
    ),
    StorageCategoryItem(
        id = "temp_cache",
        nameRes = R.string.storage_category_temp_cache,
        bytes = temporaryCacheBytes,
        color = accentColors.coral.onContainer,
        containerColor = accentColors.coral.container,
        icon = AperireIcons.Cached,
    ),
)

@Composable
fun StorageDonutHero(
    items: List<StorageCategoryItem>,
    modifier: Modifier = Modifier,
) {
    var focusedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(items) {
        if (focusedId != null && items.none { it.id == focusedId }) {
            focusedId = null
        }
    }

    val totalBytes = remember(items) { items.sumOf { it.bytes } }
    val focusedIndex = remember(items, focusedId) {
        focusedId?.let { id -> items.indexOfFirst { it.id == id } } ?: -1
    }
    val focusedItem = items.getOrNull(focusedIndex)
    val gaugeSlices = remember(items, totalBytes, focusedId) {
        items.map { item ->
            val fraction = if (totalBytes > 0L) item.bytes.toFloat() / totalBytes else 0f
            ArcGaugeSlice(
                key = item.id,
                fraction = fraction,
                color = item.color,
                alpha = if (focusedId == null || focusedId == item.id) {
                    1f
                } else {
                    AperireArcGaugeDefaults.DimmedSliceAlpha
                },
            )
        }
    }

    val toggleFocus: (String) -> Unit = { id ->
        focusedId = if (focusedId == id) null else id
    }

    val centerMetric = remember(focusedItem, totalBytes) {
        formatDonutCenterMetric(focusedItem?.bytes ?: totalBytes)
    }
    val centerSubtitle = if (focusedItem != null) {
        stringResource(focusedItem.nameRes)
    } else {
        stringResource(R.string.data_backup_storage_total)
    }
    val centerState = StorageGaugeCenterState(
        focusOrder = focusedIndex,
        metric = centerMetric,
        subtitle = centerSubtitle,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AperireArcGauge(
            slices = gaugeSlices,
            centerState = centerState,
            diameter = StorageDonutDefaults.ChartDiameter,
            strokeWidth = StorageDonutDefaults.StrokeWidth,
            gapWidth = StorageDonutDefaults.GapWidth,
            onSliceClick = toggleFocus,
            onCenterClick = { focusedId = null },
            centerClickEnabled = focusedId != null,
            centerTransitionDirection = { initial, target ->
                if (target.focusOrder >= initial.focusOrder) 1 else -1
            },
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp),
        ) { state ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.metric.value,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = state.metric.unit,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = state.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        SectionHeader(
            title = stringResource(R.string.data_backup_storage_breakdown),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
        )

        StorageSegmentedLegendList(
            items = items,
            totalBytes = totalBytes,
            focusedId = focusedId,
            onToggleFocus = toggleFocus,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StorageSegmentedLegendList(
    items: List<StorageCategoryItem>,
    totalBytes: Long,
    focusedId: String?,
    onToggleFocus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        items(
            items = items,
            key = { it.id },
        ) { item ->
            val isFocused = focusedId == item.id
            val isDimmed = focusedId != null && !isFocused
            val contentAlpha by animateFloatAsState(
                targetValue = if (isDimmed) StorageDonutDefaults.DIMMED_CONTENT_ALPHA else 1f,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "storage_legend_alpha_${item.id}",
            )
            val percentage = if (totalBytes > 0L) {
                ((item.bytes.toFloat() / totalBytes) * 100f).roundToInt()
            } else {
                0
            }
            val sizeLabel = remember(item.bytes) { item.bytes.formatFileSize() }

            ExpressiveSegmentedListItem(
                selected = isFocused,
                onClick = { onToggleFocus(item.id) },
                colors = ListItemDefaults.expressiveSegmentedColors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = item.containerColor.copy(alpha = contentAlpha),
                        modifier = Modifier.size(StorageDonutDefaults.LegendIconBoxSize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = item.color.copy(alpha = contentAlpha),
                                modifier = Modifier.size(StorageDonutDefaults.LegendIconSize),
                            )
                        }
                    }
                },
                content = {
                    Text(
                        text = stringResource(item.nameRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                    )
                },
                supportingContent = {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    )
                },
                trailingContent = {
                    Surface(
                        shape = CircleShape,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = contentAlpha)
                        },
                    ) {
                        Text(
                            text = "$percentage%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isFocused) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = contentAlpha)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                },
            )
        }
    }
}

@Immutable
private data class StorageGaugeCenterState(
    val focusOrder: Int,
    val metric: StorageMetricDisplay,
    val subtitle: String,
)

internal data class StorageMetricDisplay(
    val value: String,
    val unit: String,
)

internal fun formatDonutCenterMetric(totalBytes: Long): StorageMetricDisplay {
    if (totalBytes <= 0L) return StorageMetricDisplay("0", "B")
    val bytesDouble = totalBytes.toDouble()
    return when {
        bytesDouble < StorageDonutDefaults.BYTES_PER_KIB -> {
            StorageMetricDisplay(totalBytes.toString(), "B")
        }
        bytesDouble < StorageDonutDefaults.BYTES_PER_MIB_DOUBLE -> {
            StorageMetricDisplay(formatCompactDecimal(bytesDouble / StorageDonutDefaults.BYTES_PER_KIB), "KB")
        }
        bytesDouble < StorageDonutDefaults.BYTES_PER_GIB_DOUBLE -> {
            StorageMetricDisplay(formatCompactDecimal(bytesDouble / StorageDonutDefaults.BYTES_PER_MIB_DOUBLE), "MB")
        }
        else -> {
            StorageMetricDisplay(formatCompactDecimal(bytesDouble / StorageDonutDefaults.BYTES_PER_GIB_DOUBLE), "GB")
        }
    }
}

private fun formatCompactDecimal(value: Double): String =
    if (value >= StorageDonutDefaults.COMPACT_INTEGER_THRESHOLD) {
        value.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }

@Preview(name = "Storage Donut Hero Preview", showBackground = true)
@Composable
private fun StorageDonutHeroPreview() {
    AperireTheme {
        val accentColors = MaterialTheme.accentColors
        StorageDonutHero(
            items = SAMPLE_STORAGE_BREAKDOWN.toThemedStorageCategories(accentColors),
        )
    }
}
