package com.dollchestra.aperire.ui.components.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.launch

private data class CloudPathCrumb(
    val idOrPath: String,
    val name: String,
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

    var pathStack by remember(serviceType) {
        mutableStateOf(listOf(CloudPathCrumb(idOrPath = rootIdOrPath, name = rootName)))
    }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loadState by remember { mutableStateOf<PickerLoadState>(PickerLoadState.Loading) }

    val currentCrumb = pathStack.last()
    val currentDisplayPath = remember(pathStack, serviceType) {
        when (serviceType) {
            CloudServiceType.WebDAV,
            CloudServiceType.S3 -> {
                if (pathStack.size == 1) "/"
                else "/" + pathStack.drop(1).joinToString("/") { it.name }
            }
            CloudServiceType.GoogleDrive,
            CloudServiceType.OneDrive -> {
                pathStack.joinToString(" / ") { it.name }
            }
        }
    }

    LaunchedEffect(serviceType, currentCrumb.idOrPath, reloadNonce) {
        loadState = PickerLoadState.Loading
        val result = scanner.browseDirectory(serviceType, currentCrumb.idOrPath)
        loadState = if (result.isSuccess) {
            val allEntries = result.getOrDefault(emptyList())
            val folders = allEntries.filter { it.isDirectory }
            val fileCount = allEntries.count { !it.isDirectory }
            PickerLoadState.Loaded(folders = folders, fileCount = fileCount)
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

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = 0.80f,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (pathStack.size > 1) {
                        IconButton(
                            onClick = { pathStack = pathStack.dropLast(1) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = AperireIcons.ArrowBack,
                                contentDescription = stringResource(R.string.cloud_import_picker_parent_cd),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (serviceType) {
                                CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_picker_title_webdav)
                                CloudServiceType.S3 -> stringResource(R.string.cloud_import_picker_title_s3)
                                CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_picker_title_google_drive)
                                CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_picker_title_onedrive)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentDisplayPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { reloadNonce += 1 }) {
                    Icon(
                        imageVector = AperireIcons.Refresh,
                        contentDescription = stringResource(R.string.book_import_rescan),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 220.dp)
            ) {
                when (val state = loadState) {
                    PickerLoadState.Loading -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        ) {
                            ContainedLoadingIndicator()
                        }
                    }

                    is PickerLoadState.NeedsGoogleAuth -> {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = AperireIcons.LockOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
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
                                    fontWeight = FontWeight.SemiBold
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
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val activity = context.findActivity()
                                        if (activity == null) {
                                            loadState = PickerLoadState.Error(
                                                currentResources.getString(R.string.accounts_error_unknown)
                                            )
                                        } else {
                                            loadState = PickerLoadState.Loading
                                            coroutineScope.launch {
                                                googleAuthManager.authorizeScopes(
                                                    activity = activity,
                                                    scopes = state.resolution.requiredScopes
                                                ).onSuccess {
                                                    reloadNonce += 1
                                                }.onFailure { err ->
                                                    loadState = if (err is GoogleAuthCancelledException) {
                                                        PickerLoadState.NeedsGoogleAuth(state.resolution)
                                                    } else {
                                                        PickerLoadState.Error(
                                                            err.message ?: currentResources.getString(R.string.accounts_error_unknown)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    shape = PillShape
                                ) {
                                    Text(text = stringResource(R.string.cloud_import_drive_auth_action))
                                }
                            }
                        }
                    }

                    is PickerLoadState.Error -> {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = AperireIcons.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedButton(
                                    onClick = { reloadNonce += 1 },
                                    shape = PillShape
                                ) {
                                    Text(text = stringResource(R.string.transfers_action_retry))
                                }
                            }
                        }
                    }

                    is PickerLoadState.Loaded -> {
                        if (state.folders.isEmpty()) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceBright,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp, horizontal = 20.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.cloud_import_picker_no_subfolders),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (state.fileCount > 0) {
                                        Text(
                                            text = pluralStringResource(
                                                R.plurals.cloud_import_picker_files_hint,
                                                state.fileCount,
                                                state.fileCount
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (serviceType == CloudServiceType.GoogleDrive && !isGoogleDriveReadOnlyEnabled) {
                                        Text(
                                            text = stringResource(R.string.cloud_import_picker_drive_app_folder_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(
                                    items = state.folders,
                                    key = { _, item -> item.idOrPath }
                                ) { index, folder ->
                                    ExpressiveSegmentedListItem(
                                        onClick = {
                                            pathStack = pathStack + CloudPathCrumb(
                                                idOrPath = folder.idOrPath,
                                                name = folder.name
                                            )
                                        },
                                        shapes = ListItemDefaults.expressiveSegmentedShapes(
                                            index = index,
                                            count = state.folders.size
                                        ),
                                        leadingContent = {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = AperireIcons.Folder,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.size(20.dp)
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
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingContent = {
                                            Icon(
                                                imageVector = AperireIcons.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.outline
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismissRequest,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = stringResource(DesignSystemR.string.action_cancel))
                }
                Button(
                    onClick = {
                        val selected = CloudScanDirectory(
                            id = "${serviceType.name}:${currentCrumb.idOrPath}",
                            serviceType = serviceType,
                            remotePathOrId = currentCrumb.idOrPath,
                            displayName = currentCrumb.name,
                            displayPath = currentDisplayPath,
                        )
                        onDirectorySelected(selected)
                    },
                    enabled = loadState is PickerLoadState.Loaded,
                    shape = PillShape,
                    modifier = Modifier.weight(1.4f)
                ) {
                    Icon(
                        imageVector = AperireIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.cloud_import_picker_select_current))
                }
            }
        }
    }
}
