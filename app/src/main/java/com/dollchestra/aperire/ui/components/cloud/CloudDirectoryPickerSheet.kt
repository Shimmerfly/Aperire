package com.dollchestra.aperire.ui.components.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.GoogleAuthCancelledException
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.launch

private data class CloudPathCrumb(
    val idOrPath: String,
    val name: String,
    val displayPath: String,
    val depth: Int,
)

private sealed interface PickerLoadState {
    data object Loading : PickerLoadState
    data class Loaded(val folders: List<RemoteFileEntry>, val fileCount: Int) : PickerLoadState
    data class NeedsGoogleAuth(val resolution: GoogleAuthResolutionRequiredException) : PickerLoadState
    data class Error(val message: String) : PickerLoadState
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudDirectoryPickerSheet(
    serviceType: CloudServiceType,
    onDirectorySelected: (CloudScanDirectory) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = 0.80f,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        CloudDirectoryPickerContent(
            serviceType = serviceType,
            onDirectorySelected = onDirectorySelected,
            onCancel = onDismissRequest,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudDirectoryPickerContent(
    serviceType: CloudServiceType,
    onDirectorySelected: (CloudScanDirectory) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    showRootBackButton: Boolean = false,
    onNavigateBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val coroutineScope = rememberCoroutineScope()
    val scanner = remember(context) { AppDataRegistry.cloudDirectoryScanner(context.applicationContext) }
    val googleAuthManager = remember(context) { AppDataRegistry.googleAuthManager(context.applicationContext) }
    val isGoogleDriveReadOnlyEnabled = remember(googleAuthManager) { googleAuthManager.isDriveReadOnlyEnabled }

    LifecycleResumeEffect(googleAuthManager) {
        googleAuthManager.cancelAwaitingBrowserOnResume()
        onPauseOrDispose {}
    }

    val rootCrumb = resolveCloudPickerRootCrumb(
        serviceType = serviceType,
        isGoogleDriveReadOnlyEnabled = isGoogleDriveReadOnlyEnabled,
    )

    var pathStack by remember(serviceType) { mutableStateOf(listOf(rootCrumb)) }
    var reloadNonce by remember(serviceType) { mutableIntStateOf(0) }
    val loadStatesById = remember(serviceType) { mutableStateMapOf<String, PickerLoadState>() }
    var lastLoadedNonceById by remember(serviceType) { mutableStateOf(emptyMap<String, Int>()) }
    val currentCrumb = pathStack.last()

    LaunchedEffect(serviceType, currentCrumb.idOrPath, reloadNonce) {
        val id = currentCrumb.idOrPath
        if (loadStatesById[id] is PickerLoadState.Loaded && lastLoadedNonceById[id] == reloadNonce) {
            return@LaunchedEffect
        }
        loadStatesById[id] = PickerLoadState.Loading
        val result = scanner.browseDirectory(serviceType, id)
        loadStatesById[id] = if (result.isSuccess) {
            val allEntries = result.getOrDefault(emptyList())
            lastLoadedNonceById = lastLoadedNonceById + (id to reloadNonce)
            PickerLoadState.Loaded(
                folders = allEntries.filter { it.isDirectory },
                fileCount = allEntries.count { !it.isDirectory },
            )
        } else {
            val error = result.exceptionOrNull()
            if (error is GoogleAuthResolutionRequiredException) {
                PickerLoadState.NeedsGoogleAuth(error)
            } else {
                PickerLoadState.Error(
                    error?.message ?: currentResources.getString(R.string.accounts_error_unknown)
                )
            }
        }
    }

    AperireSheetDrillDownHost(
        backStack = pathStack,
        onPop = {
            if (pathStack.size > 1) {
                pathStack = pathStack.dropLast(1)
            }
        },
        contentKey = { "${it.depth}:${it.idOrPath}" },
        modifier = modifier.fillMaxWidth(),
    ) { crumb ->
        val loadState = loadStatesById[crumb.idOrPath] ?: PickerLoadState.Loading
        val canStepUp = crumb.depth > 0
        val showBackArrow = canStepUp || (showRootBackButton && onNavigateBack != null)
        val refreshCrumb = {
            loadStatesById.remove(crumb.idOrPath)
            reloadNonce += 1
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            CloudDirectoryPickerHeader(
                serviceType = serviceType,
                displayPath = crumb.displayPath,
                canStepUp = canStepUp,
                showBackArrow = showBackArrow,
                onBackClick = {
                    if (canStepUp && pathStack.size > 1) {
                        pathStack = pathStack.dropLast(1)
                    } else {
                        onNavigateBack?.invoke()
                    }
                },
                onRefresh = refreshCrumb,
            )

            Spacer(modifier = Modifier.height(12.dp))

            CloudDirectoryPickerBody(
                serviceType = serviceType,
                isGoogleDriveReadOnlyEnabled = isGoogleDriveReadOnlyEnabled,
                loadState = loadState,
                onRetry = refreshCrumb,
                onAuthorizeGoogle = { resolution ->
                    val activity = context.findActivity()
                    if (activity == null) {
                        loadStatesById[crumb.idOrPath] = PickerLoadState.Error(
                            currentResources.getString(R.string.accounts_error_unknown)
                        )
                    } else {
                        loadStatesById[crumb.idOrPath] = PickerLoadState.Loading
                        coroutineScope.launch {
                            googleAuthManager.authorizeScopes(
                                activity = activity,
                                scopes = resolution.requiredScopes,
                            ).onSuccess {
                                refreshCrumb()
                            }.onFailure { err ->
                                loadStatesById[crumb.idOrPath] = if (err is GoogleAuthCancelledException) {
                                    PickerLoadState.NeedsGoogleAuth(resolution)
                                } else {
                                    PickerLoadState.Error(
                                        err.message ?: currentResources.getString(R.string.accounts_error_unknown)
                                    )
                                }
                            }
                        }
                    }
                },
                onOpenFolder = { folder ->
                    if (pathStack.last().idOrPath != folder.idOrPath) {
                        pathStack = pathStack + CloudPathCrumb(
                            idOrPath = folder.idOrPath,
                            name = folder.name,
                            displayPath = resolveChildDisplayPath(
                                serviceType = serviceType,
                                parentDisplayPath = crumb.displayPath,
                                childName = folder.name,
                            ),
                            depth = crumb.depth + 1,
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 220.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            CloudDirectoryPickerFooter(
                canSelect = loadState is PickerLoadState.Loaded,
                onCancel = onCancel,
                onConfirm = {
                    onDirectorySelected(
                        CloudScanDirectory(
                            id = "${serviceType.name}:${crumb.idOrPath}",
                            serviceType = serviceType,
                            remotePathOrId = crumb.idOrPath,
                            displayName = crumb.name,
                            displayPath = crumb.displayPath,
                        )
                    )
                },
            )
        }
    }
}

@Composable
private fun CloudDirectoryPickerHeader(
    serviceType: CloudServiceType,
    displayPath: String,
    canStepUp: Boolean,
    showBackArrow: Boolean,
    onBackClick: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            if (showBackArrow) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(
                            if (canStepUp) {
                                R.string.cloud_import_picker_parent_cd
                            } else {
                                DesignSystemR.string.action_back
                            }
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resolveCloudPickerTitle(serviceType),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = displayPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onRefresh) {
            Icon(
                imageVector = AperireIcons.Refresh,
                contentDescription = stringResource(R.string.book_import_rescan),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudDirectoryPickerBody(
    serviceType: CloudServiceType,
    isGoogleDriveReadOnlyEnabled: Boolean,
    loadState: PickerLoadState,
    onRetry: () -> Unit,
    onAuthorizeGoogle: (GoogleAuthResolutionRequiredException) -> Unit,
    onOpenFolder: (RemoteFileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        when (loadState) {
            PickerLoadState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                ) {
                    ContainedLoadingIndicator()
                }
            }

            is PickerLoadState.NeedsGoogleAuth -> {
                CloudDirectoryGoogleAuthCard(
                    isGoogleDriveReadOnlyEnabled = isGoogleDriveReadOnlyEnabled,
                    onAuthorize = { onAuthorizeGoogle(loadState.resolution) },
                )
            }

            is PickerLoadState.Error -> {
                CloudDirectoryErrorCard(
                    message = loadState.message,
                    onRetry = onRetry,
                )
            }

            is PickerLoadState.Loaded -> {
                CloudDirectoryLoadedContent(
                    serviceType = serviceType,
                    isGoogleDriveReadOnlyEnabled = isGoogleDriveReadOnlyEnabled,
                    folders = loadState.folders,
                    fileCount = loadState.fileCount,
                    onOpenFolder = onOpenFolder,
                )
            }
        }
    }
}

@Composable
private fun CloudDirectoryGoogleAuthCard(
    isGoogleDriveReadOnlyEnabled: Boolean,
    onAuthorize: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = stringResource(
                    if (isGoogleDriveReadOnlyEnabled) {
                        R.string.cloud_import_drive_auth_title
                    } else {
                        R.string.cloud_import_drive_app_folder_auth_title
                    }
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(
                    if (isGoogleDriveReadOnlyEnabled) {
                        R.string.cloud_import_drive_auth_desc
                    } else {
                        R.string.cloud_import_drive_app_folder_auth_desc
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onAuthorize,
                shape = PillShape,
            ) {
                Text(text = stringResource(R.string.cloud_import_drive_auth_action))
            }
        }
    }
}

@Composable
private fun CloudDirectoryErrorCard(
    message: String,
    onRetry: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Icon(
                imageVector = AperireIcons.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedButton(
                onClick = onRetry,
                shape = PillShape,
            ) {
                Text(text = stringResource(R.string.transfers_action_retry))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudDirectoryLoadedContent(
    serviceType: CloudServiceType,
    isGoogleDriveReadOnlyEnabled: Boolean,
    folders: List<RemoteFileEntry>,
    fileCount: Int,
    onOpenFolder: (RemoteFileEntry) -> Unit,
) {
    if (folders.isEmpty()) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp, horizontal = 20.dp),
            ) {
                Text(
                    text = stringResource(R.string.cloud_import_picker_no_subfolders),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (fileCount > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.cloud_import_picker_files_hint,
                            fileCount,
                            fileCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (serviceType == CloudServiceType.GoogleDrive && !isGoogleDriveReadOnlyEnabled) {
                    Text(
                        text = stringResource(R.string.cloud_import_picker_drive_app_folder_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(
                items = folders,
                key = { _, item -> item.idOrPath },
            ) { index, folder ->
                ExpressiveSegmentedListItem(
                    onClick = { onOpenFolder(folder) },
                    shapes = ListItemDefaults.expressiveSegmentedShapes(
                        index = index,
                        count = folders.size,
                    ),
                    leadingContent = {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AperireIcons.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                    content = {
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CloudDirectoryPickerFooter(
    canSelect: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onCancel,
            shape = PillShape,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = stringResource(DesignSystemR.string.action_cancel))
        }
        Button(
            onClick = onConfirm,
            enabled = canSelect,
            shape = PillShape,
            modifier = Modifier.weight(1.4f),
        ) {
            Icon(
                imageVector = AperireIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.cloud_import_picker_select_current))
        }
    }
}

@Composable
private fun resolveCloudPickerRootCrumb(
    serviceType: CloudServiceType,
    isGoogleDriveReadOnlyEnabled: Boolean,
): CloudPathCrumb {
    val rootName = when (serviceType) {
        CloudServiceType.WebDAV,
        CloudServiceType.S3 -> "/"
        CloudServiceType.GoogleDrive -> if (isGoogleDriveReadOnlyEnabled) {
            stringResource(R.string.cloud_import_drive_root)
        } else {
            GoogleDriveClient.APP_LIBRARY_ROOT_FOLDER_NAME
        }
        CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_onedrive_root)
    }
    val rootIdOrPath = when (serviceType) {
        CloudServiceType.WebDAV,
        CloudServiceType.S3 -> ""
        CloudServiceType.GoogleDrive -> if (isGoogleDriveReadOnlyEnabled) {
            GoogleDriveClient.DRIVE_ROOT_FOLDER_ID
        } else {
            GoogleDriveClient.APP_LIBRARY_ROOT_SENTINEL_ID
        }
        CloudServiceType.OneDrive -> OneDriveClient.DRIVE_ROOT_FOLDER_ID
    }
    val rootDisplayPath = when (serviceType) {
        CloudServiceType.WebDAV,
        CloudServiceType.S3 -> "/"
        CloudServiceType.GoogleDrive,
        CloudServiceType.OneDrive -> rootName
    }
    return CloudPathCrumb(
        idOrPath = rootIdOrPath,
        name = rootName,
        displayPath = rootDisplayPath,
        depth = 0,
    )
}

@Composable
private fun resolveCloudPickerTitle(serviceType: CloudServiceType): String = when (serviceType) {
    CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_picker_title_webdav)
    CloudServiceType.S3 -> stringResource(R.string.cloud_import_picker_title_s3)
    CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_picker_title_google_drive)
    CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_picker_title_onedrive)
}

private fun resolveChildDisplayPath(
    serviceType: CloudServiceType,
    parentDisplayPath: String,
    childName: String,
): String = when (serviceType) {
    CloudServiceType.WebDAV,
    CloudServiceType.S3 -> {
        if (parentDisplayPath == "/") "/$childName" else "$parentDisplayPath/$childName"
    }
    CloudServiceType.GoogleDrive,
    CloudServiceType.OneDrive -> "$parentDisplayPath / $childName"
}
