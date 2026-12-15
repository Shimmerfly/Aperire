package com.dollchestra.aperire.ui.components.cloud

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.decodePercentUtf8
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private val CLOUD_SERVICE_DISPLAY_ORDER = listOf(
    CloudServiceType.WebDAV,
    CloudServiceType.S3,
    CloudServiceType.GoogleDrive,
    CloudServiceType.OneDrive,
)

private val FORMAT_GRID_GAP = 8.dp
private val FORMAT_GRID_MEDIUM_BREAKPOINT = 600.dp
private val FORMAT_GRID_EXPANDED_BREAKPOINT = 840.dp

@StringRes
fun CloudServiceType.displayLabelRes(): Int = when (this) {
    CloudServiceType.WebDAV -> R.string.cloud_import_source_webdav
    CloudServiceType.S3 -> R.string.cloud_import_source_s3
    CloudServiceType.GoogleDrive -> R.string.cloud_import_source_google_drive
    CloudServiceType.OneDrive -> R.string.cloud_import_source_onedrive
}

@StringRes
fun CloudServiceType.addDirLabelRes(): Int = when (this) {
    CloudServiceType.WebDAV -> R.string.cloud_import_add_webdav_dir
    CloudServiceType.S3 -> R.string.cloud_import_add_s3_dir
    CloudServiceType.GoogleDrive -> R.string.cloud_import_add_drive_dir
    CloudServiceType.OneDrive -> R.string.cloud_import_add_onedrive_dir
}

@Composable
fun CloudServiceBrandIcon(
    serviceType: CloudServiceType,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    webDavTint: Color = LocalContentColor.current,
) {
    when (serviceType) {
        CloudServiceType.OneDrive -> Icon(
            painter = painterResource(R.drawable.ic_onedrive),
            contentDescription = contentDescription,
            tint = Color.Unspecified,
            modifier = modifier,
        )
        CloudServiceType.GoogleDrive -> Icon(
            painter = painterResource(R.drawable.ic_google_drive),
            contentDescription = contentDescription,
            tint = Color.Unspecified,
            modifier = modifier,
        )
        CloudServiceType.S3 -> Icon(
            painter = painterResource(R.drawable.ic_s3),
            contentDescription = contentDescription,
            tint = Color.Unspecified,
            modifier = modifier,
        )
        CloudServiceType.WebDAV -> Icon(
            imageVector = AperireIcons.Cloud,
            contentDescription = contentDescription,
            tint = webDavTint,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DirectoryListSection(
    directories: List<String>,
    isExcluded: Boolean,
    emptyHint: String,
    addBtnLabel: String,
    onAddClick: () -> Unit,
    onRemoveClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    persistedUris: Set<String> = emptySet(),
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (directories.isEmpty()) {
            DirectoryEmptyHintCard(hint = emptyHint)
        } else {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = directories,
                    key = { it },
                ) { path ->
                    val isRevoked = !isExcluded && path !in persistedUris
                    val displayPath = remember(path) { formatDisplayPath(path) }
                    ExpressiveSegmentedListItem(
                        onClick = if (isRevoked) onAddClick else null,
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = if (isExcluded || isRevoked) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isRevoked -> AperireIcons.Lock
                                            isExcluded -> AperireIcons.FolderOff
                                            else -> AperireIcons.Folder
                                        },
                                        contentDescription = null,
                                        tint = if (isExcluded || isRevoked) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        },
                        content = {
                            Text(
                                text = displayPath,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = if (isRevoked) {
                            {
                                Text(
                                    text = stringResource(R.string.book_management_dir_permission_revoked),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else {
                            null
                        },
                        trailingContent = {
                            IconButton(onClick = { onRemoveClick(path) }) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.book_management_remove_dir),
                                    tint = MaterialTheme.colorScheme.outline,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onAddClick,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = addBtnLabel)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudDirectoryListSection(
    directories: List<CloudScanDirectory>,
    configuredServices: Set<CloudServiceType>,
    onAddServiceClick: (CloudServiceType) -> Unit,
    onRemoveClick: (String) -> Unit,
    onConfigureCloudAccounts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (directories.isEmpty()) {
            DirectoryEmptyHintCard(hint = stringResource(R.string.cloud_import_dirs_empty))
        } else {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = directories,
                    key = { it.id },
                ) { dir ->
                    CloudDirectoryRow(
                        dir = dir,
                        isConfigured = dir.serviceType in configuredServices,
                        onRemoveClick = { onRemoveClick(dir.id) },
                        onConfigureCloudAccounts = onConfigureCloudAccounts,
                    )
                }
            }
        }

        CloudDirectoryAddActions(
            configuredServices = configuredServices,
            onAddServiceClick = onAddServiceClick,
            onConfigureCloudAccounts = onConfigureCloudAccounts,
        )
    }
}

@Composable
private fun DirectoryEmptyHintCard(hint: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = defaultSegmentedContainerColor(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudDirectoryRow(
    dir: CloudScanDirectory,
    isConfigured: Boolean,
    onRemoveClick: () -> Unit,
    onConfigureCloudAccounts: () -> Unit,
) {
    val serviceLabel = stringResource(dir.serviceType.displayLabelRes())
    ExpressiveSegmentedListItem(
        onClick = if (!isConfigured) onConfigureCloudAccounts else null,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = if (isConfigured) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CloudServiceBrandIcon(
                        serviceType = dir.serviceType,
                        webDavTint = if (isConfigured) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        content = {
            Text(
                text = dir.displayPath,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = if (isConfigured) {
                    serviceLabel
                } else {
                    stringResource(R.string.cloud_import_account_not_connected, serviceLabel)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isConfigured) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        },
        trailingContent = {
            IconButton(onClick = onRemoveClick) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = stringResource(R.string.book_management_remove_dir),
                    tint = MaterialTheme.colorScheme.outline,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CloudDirectoryAddActions(
    configuredServices: Set<CloudServiceType>,
    onAddServiceClick: (CloudServiceType) -> Unit,
    onConfigureCloudAccounts: () -> Unit,
) {
    val activeServices = remember(configuredServices) {
        CLOUD_SERVICE_DISPLAY_ORDER.filter { it in configuredServices }
    }
    if (activeServices.isEmpty()) {
        OutlinedButton(
            onClick = onConfigureCloudAccounts,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = AperireIcons.Cloud,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.cloud_import_configure_accounts))
        }
        return
    }

    activeServices.chunked(2).forEach { rowServices ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            rowServices.forEach { service ->
                OutlinedButton(
                    onClick = { onAddServiceClick(service) },
                    shape = PillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = AperireIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(service.addDirLabelRes()),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun BookFormatFilterGrid(
    supportedExtensions: Set<String>,
    onToggleExtension: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            BookFormat.entries.forEach { format ->
                val isSelected = format.extension in supportedExtensions
                val isLastSelected = isSelected && supportedExtensions.size <= 1
                AperireFilterChip(
                    label = format.displayName,
                    selected = isSelected,
                    onClick = {
                        if (!isLastSelected) {
                            onToggleExtension(format.extension)
                        }
                    },
                    labelTextAlign = TextAlign.Center,
                )
            }
        },
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val gapPx = FORMAT_GRID_GAP.roundToPx()
        val maxWidth = constraints.maxWidth
        val columns = when {
            maxWidth < FORMAT_GRID_MEDIUM_BREAKPOINT.roundToPx() -> 2
            maxWidth < FORMAT_GRID_EXPANDED_BREAKPOINT.roundToPx() -> 3
            else -> 4
        }
        val cellWidth = ((maxWidth - gapPx * (columns - 1)) / columns).coerceAtLeast(0)
        val childConstraints = Constraints(
            minWidth = cellWidth,
            maxWidth = cellWidth,
            minHeight = 0,
            maxHeight = constraints.maxHeight,
        )
        val placeables = measurables.map { it.measure(childConstraints) }
        val rowCount = (placeables.size + columns - 1) / columns
        val rowHeights = IntArray(rowCount)
        placeables.forEachIndexed { index, placeable ->
            val row = index / columns
            if (placeable.height > rowHeights[row]) {
                rowHeights[row] = placeable.height
            }
        }
        val totalHeight = rowHeights.sum() + gapPx * (rowCount - 1).coerceAtLeast(0)

        layout(maxWidth, totalHeight) {
            var y = 0
            for (row in 0 until rowCount) {
                var x = 0
                val rowStart = row * columns
                val rowEnd = minOf(rowStart + columns, placeables.size)
                for (index in rowStart until rowEnd) {
                    placeables[index].placeRelative(x, y)
                    x += cellWidth + gapPx
                }
                y += rowHeights[row] + gapPx
            }
        }
    }
}

@Composable
fun formatFileSizeLabel(sizeKb: Int): String = when {
    sizeKb <= 0 -> stringResource(R.string.book_management_size_unlimited)
    sizeKb >= 1024 -> stringResource(R.string.book_management_size_mb, sizeKb / 1024)
    else -> stringResource(R.string.book_management_size_kb, sizeKb)
}

fun formatDisplayPath(uriOrPath: String): String {
    val decoded = decodePercentUtf8(uriOrPath)
    val extracted = when {
        decoded.contains("primary:") -> decoded.substringAfter("primary:")
        decoded.contains("document/") -> decoded.substringAfter("document/")
        decoded.contains("tree/") -> decoded.substringAfter("tree/")
        else -> decoded
    }.trim('/')
    return extracted.ifEmpty { "/" }
}
