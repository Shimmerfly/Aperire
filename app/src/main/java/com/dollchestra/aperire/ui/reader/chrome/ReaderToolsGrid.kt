package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.reader.rememberReaderChromePalette

private const val TOOLS_GRID_COLUMNS = 3
private val TOOL_CELL_SHAPE = RoundedCornerShape(14.dp)
private val TOOL_GRID_GAP = 8.dp
private val TOOL_ICON_SIZE = 20.dp

@Immutable
data class ReaderToolGridItem(
    val id: String,
    val label: String,
    val sublabel: String,
    val icon: ImageVector,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
fun ReaderToolsGrid(
    items: List<ReaderToolGridItem>,
    modifier: Modifier = Modifier,
) {
    val chromePalette = rememberReaderChromePalette()
    val haptics = AperireHaptics.current
    val rows = items.chunked(TOOLS_GRID_COLUMNS)

    Column(
        verticalArrangement = Arrangement.spacedBy(TOOL_GRID_GAP),
        modifier = modifier.fillMaxWidth(),
    ) {
        rows.forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(TOOL_GRID_GAP),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowItems.forEach { item ->
                    val isActive = item.active && item.enabled
                    val containerColor = if (isActive) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        chromePalette.surfaceElevated
                    }
                    val contentColor = when {
                        !item.enabled -> chromePalette.muted.copy(alpha = 0.42f)
                        isActive -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> chromePalette.content
                    }
                    val sublabelColor = when {
                        !item.enabled -> chromePalette.muted.copy(alpha = 0.35f)
                        isActive -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                        else -> chromePalette.muted
                    }
                    Surface(
                        onClick = {
                            if (!item.enabled) return@Surface
                            haptics.click()
                            item.onClick()
                        },
                        enabled = item.enabled,
                        shape = TOOL_CELL_SHAPE,
                        color = containerColor,
                        contentColor = contentColor,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier.size(TOOL_ICON_SIZE),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.sublabel.isNotBlank()) {
                                Text(
                                    text = item.sublabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sublabelColor,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                repeat(TOOLS_GRID_COLUMNS - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
