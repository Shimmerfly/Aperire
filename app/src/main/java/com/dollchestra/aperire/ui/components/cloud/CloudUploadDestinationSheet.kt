package com.dollchestra.aperire.ui.components.cloud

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.GoogleAuthCancelledException
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.extractLocalRelativeSubdirectories
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.CloudUploadDestination
import com.dollchestra.aperire.domain.library.CloudUploadRequest
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitch
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.aperireSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.launch

private sealed interface CloudUploadSheetPage {
    data object Destination : CloudUploadSheetPage
    data class DirectoryPicker(val serviceType: CloudServiceType) : CloudUploadSheetPage
}

/**
 * 本地书籍上传目标目录选择底部抽屉。
 *
 * 复用已配置的 WebDAV / Google Drive 凭据与绑定云盘目录；选择 Google Drive 上传时按需预检并拉起 `drive.file` 增量写权限。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudUploadDestinationSheet(
    books: List<Book>,
    onDismissRequest: () -> Unit,
    onEnqueued: (count: Int) -> Unit,
    onOpenAccounts: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val appContext = context.applicationContext
    val coroutineScope = rememberCoroutineScope()

    val webDavStore = remember(appContext) { AppDataRegistry.webDavConfigStore(appContext) }
    val s3Store = remember(appContext) { AppDataRegistry.s3ConfigStore(appContext) }
    val googleStore = remember(appContext) { AppDataRegistry.googleAccountStore(appContext) }
    val oneDriveStore = remember(appContext) { AppDataRegistry.oneDriveAccountStore(appContext) }
    val bookMgmtStore = remember(appContext) { AppDataRegistry.bookManagementSettingsStore(appContext) }
    val googleAuthManager = remember(appContext) { AppDataRegistry.googleAuthManager(appContext) }
    val transferManager = remember(appContext) { AppDataRegistry.transferManager(appContext) }

    val webDavConfig by webDavStore.configFlow.collectAsStateWithLifecycle(initialValue = WebDavConfig.DEFAULT)
    val s3Config by s3Store.configFlow.collectAsStateWithLifecycle(initialValue = S3Config.DEFAULT)
    val googleProfile by googleStore.profileFlow.collectAsStateWithLifecycle(initialValue = GoogleAccountProfile.DEFAULT)
    val oneDriveProfile by oneDriveStore.profileFlow.collectAsStateWithLifecycle(initialValue = OneDriveAccountProfile.DEFAULT)
    val bookMgmtSettings by bookMgmtStore.settingsState.collectAsStateWithLifecycle()

    val localBooks = remember(books) {
        books.filter { it.resolveImportOrigin() == BookImportOrigin.Local && it.hasLocalSource && it.isOnShelf }
    }
    val skippedCloudCount = (books.size - localBooks.size).coerceAtLeast(0)
    val relativeDirsByBookId = remember(localBooks, bookMgmtSettings.scanDirectories) {
        localBooks.associate { book ->
            book.id to book.extractLocalRelativeSubdirectories(bookMgmtSettings.scanDirectories)
        }
    }
    val sampleRelativeDirs = remember(relativeDirsByBookId) {
        relativeDirsByBookId.values.firstOrNull { it.isNotEmpty() }.orEmpty()
    }
    val hasAnyRelativeDirectory = sampleRelativeDirs.isNotEmpty()
    var preserveLocalStructure by remember { mutableStateOf(true) }
    val haptics = AperireHaptics.current

    val availableServices = remember(
        webDavConfig.isValid,
        s3Config.isValid,
        googleProfile.isConfigured,
        oneDriveProfile.isConfigured
    ) {
        buildList {
            if (webDavConfig.isValid) add(CloudServiceType.WebDAV)
            if (s3Config.isValid) add(CloudServiceType.S3)
            if (googleProfile.isConfigured) add(CloudServiceType.GoogleDrive)
            if (oneDriveProfile.isConfigured) add(CloudServiceType.OneDrive)
        }
    }

    var selectedService by remember(availableServices) {
        mutableStateOf(availableServices.firstOrNull())
    }
    var customDirectoryByService by remember {
        mutableStateOf<Map<CloudServiceType, CloudScanDirectory>>(emptyMap())
    }
    var selectedDirectory by remember { mutableStateOf<CloudScanDirectory?>(null) }
    var activePickerService by remember { mutableStateOf<CloudServiceType?>(null) }
    var isAuthorizing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val driveRootLabel = if (googleAuthManager.isDriveReadOnlyEnabled) {
        stringResource(R.string.cloud_import_drive_root)
    } else {
        GoogleDriveClient.APP_LIBRARY_ROOT_FOLDER_NAME
    }
    val driveRootFolderId = if (googleAuthManager.isDriveReadOnlyEnabled) {
        GoogleDriveClient.DRIVE_ROOT_FOLDER_ID
    } else {
        GoogleDriveClient.APP_LIBRARY_ROOT_SENTINEL_ID
    }
    val oneDriveRootLabel = stringResource(R.string.cloud_import_onedrive_root)
    val candidateDirectoriesByService = remember(
        availableServices,
        bookMgmtSettings.cloudScanDirectories,
        customDirectoryByService,
        driveRootLabel,
        driveRootFolderId,
        oneDriveRootLabel
    ) {
        availableServices.associateWith { service ->
            val bound = bookMgmtSettings.cloudScanDirectories.filter { it.serviceType == service }
            val custom = customDirectoryByService[service]
            buildList {
                if (custom != null && bound.none { it.remotePathOrId == custom.remotePathOrId }) {
                    add(custom)
                }
                addAll(bound)
                if (isEmpty()) {
                    add(
                        when (service) {
                            CloudServiceType.WebDAV,
                            CloudServiceType.S3 -> CloudScanDirectory(
                                id = "${service.name}:",
                                serviceType = service,
                                remotePathOrId = "",
                                displayName = "/",
                                displayPath = "/"
                            )
                            CloudServiceType.GoogleDrive -> CloudScanDirectory(
                                id = "${service.name}:$driveRootFolderId",
                                serviceType = service,
                                remotePathOrId = driveRootFolderId,
                                displayName = driveRootLabel,
                                displayPath = driveRootLabel
                            )
                            CloudServiceType.OneDrive -> CloudScanDirectory(
                                id = "${service.name}:${OneDriveClient.DRIVE_ROOT_FOLDER_ID}",
                                serviceType = service,
                                remotePathOrId = OneDriveClient.DRIVE_ROOT_FOLDER_ID,
                                displayName = oneDriveRootLabel,
                                displayPath = oneDriveRootLabel
                            )
                        }
                    )
                }
            }
        }
    }
    val candidateDirectories = selectedService?.let { candidateDirectoriesByService[it] }.orEmpty()

    LaunchedEffect(selectedService, candidateDirectories) {
        val current = selectedDirectory
        if (current == null || current.serviceType != selectedService ||
            candidateDirectories.none { it.remotePathOrId == current.remotePathOrId }
        ) {
            selectedDirectory = candidateDirectories.firstOrNull()
        }
        errorMessage = null
    }

    fun submitUpload(directory: CloudScanDirectory) {
        val requests = localBooks.map { book ->
            val relativeDirs = if (preserveLocalStructure) {
                relativeDirsByBookId[book.id].orEmpty()
            } else {
                emptyList()
            }
            val destination = CloudUploadDestination(
                serviceType = directory.serviceType,
                parentRemoteIdOrPath = directory.remotePathOrId,
                directoryDisplayPath = directory.displayPath,
                relativeSubdirectories = relativeDirs
            )
            CloudUploadRequest(
                bookId = book.id,
                fileName = resolveBookUploadFileName(book),
                displayTitle = book.title,
                localFileUri = book.fileUri,
                fileSize = book.fileSize,
                destination = destination
            )
        }
        val accepted = transferManager.enqueueUploads(requests)
        onDismissRequest()
        onEnqueued(accepted)
    }

    LifecycleResumeEffect(googleAuthManager) {
        googleAuthManager.cancelAwaitingBrowserOnResume()
        onPauseOrDispose {}
    }

    val backStack = remember(activePickerService) {
        if (activePickerService == null) {
            listOf(CloudUploadSheetPage.Destination)
        } else {
            listOf(
                CloudUploadSheetPage.Destination,
                CloudUploadSheetPage.DirectoryPicker(activePickerService!!),
            )
        }
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = 0.80f,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        AperireSheetDrillDownHost(
            backStack = backStack,
            onPop = { activePickerService = null },
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            when (page) {
                is CloudUploadSheetPage.DirectoryPicker -> {
                    CloudDirectoryPickerContent(
                        serviceType = page.serviceType,
                        showRootBackButton = true,
                        onNavigateBack = { activePickerService = null },
                        onDirectorySelected = { picked ->
                            customDirectoryByService = customDirectoryByService + (page.serviceType to picked)
                            selectedDirectory = picked
                            activePickerService = null
                        },
                        onCancel = { activePickerService = null },
                    )
                }
                CloudUploadSheetPage.Destination -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
            Text(
                text = stringResource(R.string.cloud_upload_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            val subtitle = when {
                localBooks.size == 1 -> localBooks.first().title
                else -> pluralStringResource(
                    R.plurals.cloud_upload_sheet_books_count,
                    localBooks.size,
                    localBooks.size
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (skippedCloudCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = pluralStringResource(
                        R.plurals.cloud_upload_sheet_skipped_cloud,
                        skippedCloudCount,
                        skippedCloudCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (availableServices.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_upload_no_service_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.cloud_upload_no_service_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onOpenAccounts != null) {
                            FilledTonalButton(
                                onClick = {
                                    onDismissRequest()
                                    onOpenAccounts()
                                },
                                shape = PillShape
                            ) {
                                Text(text = stringResource(R.string.cloud_upload_configure_account))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onDismissRequest,
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Text(text = stringResource(DesignSystemR.string.action_cancel))
                }
                return@Column
            }

            if (availableServices.size > 1 && selectedService != null) {
                AperireButtonGroup(
                    items = availableServices,
                    selectedItem = selectedService!!,
                    onSelectItem = { selectedService = it },
                    variant = AperireButtonGroupVariant.Scrollable,
                    customIcon = { service ->
                        when (service) {
                            CloudServiceType.WebDAV -> Icon(
                                imageVector = AperireIcons.Cloud,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            CloudServiceType.S3 -> Icon(
                                painter = painterResource(R.drawable.ic_s3),
                                contentDescription = null,
                                tint = Color.Unspecified,
                                modifier = Modifier.size(18.dp)
                            )
                            CloudServiceType.GoogleDrive -> Icon(
                                painter = painterResource(R.drawable.ic_google_drive),
                                contentDescription = null,
                                tint = Color.Unspecified,
                                modifier = Modifier.size(18.dp)
                            )
                            CloudServiceType.OneDrive -> Icon(
                                painter = painterResource(R.drawable.ic_onedrive),
                                contentDescription = null,
                                tint = Color.Unspecified,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    itemLabel = { service ->
                        when (service) {
                            CloudServiceType.WebDAV -> stringResource(R.string.accounts_service_webdav)
                            CloudServiceType.S3 -> stringResource(R.string.accounts_service_s3)
                            CloudServiceType.GoogleDrive -> stringResource(R.string.accounts_service_google_drive)
                            CloudServiceType.OneDrive -> stringResource(R.string.accounts_service_onedrive)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.cloud_upload_target_directory),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                AperireDirectionalSwitchContent(
                    targetState = selectedService,
                    orderedItems = availableServices,
                    transition = AperireSwitchTransition.SharedAxis(clip = false),
                    label = "cloud_upload_service_directories",
                    modifier = Modifier.fillMaxWidth(),
                ) { targetService ->
                    val serviceDirectories = targetService?.let { candidateDirectoriesByService[it] }.orEmpty()
                    val totalItems = serviceDirectories.size + 1
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        serviceDirectories.forEachIndexed { index, directory ->
                            val isSelected = selectedDirectory?.remotePathOrId == directory.remotePathOrId &&
                                selectedDirectory?.serviceType == directory.serviceType
                            AperireSegmentedListItem(
                                onClick = { selectedDirectory = directory },
                                shapes = ListItemDefaults.aperireSegmentedShapes(
                                    index = index,
                                    count = totalItems
                                ),
                                leadingContent = {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = AperireIcons.Folder,
                                                contentDescription = null,
                                                tint = if (isSelected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                },
                                content = {
                                    Text(
                                        text = directory.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = directory.displayPath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingContent = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = AperireIcons.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AperireSegmentedListItem(
                            onClick = { activePickerService = targetService },
                            shapes = ListItemDefaults.aperireSegmentedShapes(
                                index = serviceDirectories.size,
                                count = totalItems
                            ),
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AperireIcons.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            content = {
                                Text(
                                    text = stringResource(R.string.cloud_upload_browse_directory),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (hasAnyRelativeDirectory && selectedDirectory != null) {
                    val activeDir = selectedDirectory!!
                    val previewDirPath = remember(activeDir, sampleRelativeDirs, preserveLocalStructure) {
                        CloudUploadDestination(
                            serviceType = activeDir.serviceType,
                            parentRemoteIdOrPath = activeDir.remotePathOrId,
                            directoryDisplayPath = activeDir.displayPath,
                            relativeSubdirectories = if (preserveLocalStructure) sampleRelativeDirs else emptyList()
                        ).resolveDisplayDirectory()
                    }
                    val distinctRelativeDirCount = remember(relativeDirsByBookId) {
                        relativeDirsByBookId.values.toSet().size
                    }
                    val previewSubtitle = when {
                        !preserveLocalStructure -> stringResource(
                            R.string.cloud_upload_preserve_structure_flat_preview,
                            previewDirPath
                        )
                        distinctRelativeDirCount > 1 -> stringResource(
                            R.string.cloud_upload_preserve_structure_preview_sample,
                            previewDirPath
                        )
                        else -> stringResource(
                            R.string.cloud_upload_preserve_structure_preview_single,
                            previewDirPath
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    AperireSegmentedListItem(
                        onClick = {
                            haptics.toggle(!preserveLocalStructure)
                            preserveLocalStructure = !preserveLocalStructure
                        },
                        shapes = ListItemDefaults.aperireSegmentedShapes(index = 0, count = 1),
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = if (preserveLocalStructure) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = AperireIcons.AccountTree,
                                        contentDescription = null,
                                        tint = if (preserveLocalStructure) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        content = {
                            Text(
                                text = stringResource(R.string.cloud_upload_preserve_structure_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        supportingContent = {
                            Text(
                                text = previewSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingContent = {
                            AperireSwitch(
                                checked = preserveLocalStructure,
                                onCheckedChange = { preserveLocalStructure = it }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismissRequest,
                    enabled = !isAuthorizing,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = stringResource(DesignSystemR.string.action_cancel))
                }
                Button(
                    onClick = {
                        val target = selectedDirectory ?: return@Button
                        if (localBooks.isEmpty()) return@Button
                        if (target.serviceType == CloudServiceType.GoogleDrive) {
                            isAuthorizing = true
                            errorMessage = null
                            coroutineScope.launch {
                                val tokenResult = googleAuthManager.getDriveWriteAccessToken()
                                if (tokenResult.isSuccess) {
                                    isAuthorizing = false
                                    submitUpload(target)
                                } else {
                                    val err = tokenResult.exceptionOrNull()
                                    if (err is GoogleAuthResolutionRequiredException) {
                                        val activity = context.findActivity()
                                        if (activity == null) {
                                            isAuthorizing = false
                                            errorMessage = currentResources.getString(R.string.accounts_error_unknown)
                                        } else {
                                            googleAuthManager.authorizeScopes(activity, err.requiredScopes)
                                                .onSuccess {
                                                    isAuthorizing = false
                                                    submitUpload(target)
                                                }
                                                .onFailure { authErr ->
                                                    isAuthorizing = false
                                                    if (authErr !is GoogleAuthCancelledException) {
                                                        errorMessage = authErr.message
                                                            ?: currentResources.getString(R.string.transfers_status_upload_failed)
                                                    }
                                                }
                                        }
                                    } else {
                                        isAuthorizing = false
                                        errorMessage = err?.message
                                            ?: currentResources.getString(R.string.transfers_status_upload_failed)
                                    }
                                }
                            }
                        } else {
                            submitUpload(target)
                        }
                    },
                    enabled = !isAuthorizing && selectedDirectory != null && localBooks.isNotEmpty(),
                    shape = PillShape,
                    modifier = Modifier.weight(1.4f)
                ) {
                    if (isAuthorizing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = AperireIcons.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.cloud_upload_action_start))
                }
            }
        }
            }
        }
    }
}

private fun resolveBookUploadFileName(book: Book): String {
    val ext = book.format.trim().lowercase().ifBlank { "epub" }
    val rawOriginal = book.originalFileName.trim()
    if (rawOriginal.isNotBlank()) {
        return if (rawOriginal.contains('.')) rawOriginal else "$rawOriginal.$ext"
    }
    val safeTitle = book.title.trim().ifBlank { "book" }
    return "$safeTitle.$ext"
}
