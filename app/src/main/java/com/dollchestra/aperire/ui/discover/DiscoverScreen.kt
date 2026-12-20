package com.dollchestra.aperire.ui.discover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.FeedSpec
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterRole
import com.dollchestra.aperire.domain.extension.MatchedTargetType
import com.dollchestra.aperire.domain.extension.ResolvedUrlMatch
import com.dollchestra.aperire.domain.extension.UserCollectionSpec
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private sealed interface DiscoverTabItem {
    val label: String

    data class Feed(val spec: FeedSpec) : DiscoverTabItem {
        override val label: String get() = spec.label
    }

    data class Collection(val spec: UserCollectionSpec) : DiscoverTabItem {
        override val label: String get() = spec.label
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onOpenWorkDetail: (extensionId: String, workId: String, title: String) -> Unit,
    onOpenOnlineChapter: (extensionId: String, workId: String, chapterId: String) -> Unit,
    onOpenAuthor: (extensionId: String, authorId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenExtensionLogin: (extensionId: String) -> Unit = {},
    onOpenExtensionDetail: (extensionId: String) -> Unit = {},
    onOpenExtensionManagement: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollToTopController: DockScrollToTopController? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)

    var showSourceMenu by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var isResolvingUrl by remember { mutableStateOf(false) }
    var urlResolveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.ensureLoaded()
    }

    LaunchedEffect(viewModel) {
        viewModel.refreshErrors.collect { err ->
            val result = snackbarHostState.showSnackbar(
                message = resolveDiscoverErrorMessage(context, err),
                actionLabel = currentResources.getString(R.string.discover_retry),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.pullToRefresh()
            }
        }
    }

    LaunchedEffect(state.listScopeKey) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(state.isSelectionMode) {
        currentOnSelectionModeChange(state.isSelectionMode)
    }

    DisposableEffect(Unit) {
        onDispose { currentOnSelectionModeChange(false) }
    }

    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
    )

    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = state.isSelectionMode,
        onBackComplete = viewModel::exitSelectionMode,
    )

    val dispatchResolvedUrl: (ResolvedUrlMatch) -> Unit = { match ->
        dispatchMatchedTarget(
            match = match,
            onOpenWorkDetail = onOpenWorkDetail,
            onOpenOnlineChapter = onOpenOnlineChapter,
            onOpenAuthor = onOpenAuthor,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        AperireScaffold(
            title = {
                DiscoverTopBarTitle(
                    extensionsCount = state.extensions.size,
                    selectedName = state.selectedExtension?.manifest?.name,
                    menuExpanded = showSourceMenu,
                    onToggleMenu = { showSourceMenu = !showSourceMenu },
                    onDismissMenu = { showSourceMenu = false },
                    extensions = state.extensions,
                    selectedId = state.selectedExtensionId,
                    onSelectExtension = { id ->
                        showSourceMenu = false
                        viewModel.selectExtension(id)
                    },
                )
            },
            tier = AperireTopBarTier.Primary,
            featherEnabled = false,
            bottomInset = AperireBottomInset.MainFloatingBar,
            contentWidth = AperireContentWidth.Wide,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            actions = {
                DiscoverTopBarActions(
                    state = state,
                    showAccountMenu = showAccountMenu,
                    onOpenUrlDialog = {
                        urlResolveError = null
                        showUrlDialog = true
                    },
                    onToggleAccountMenu = { showAccountMenu = !showAccountMenu },
                    onDismissAccountMenu = { showAccountMenu = false },
                    onOpenExtensionLogin = { extId ->
                        showAccountMenu = false
                        onOpenExtensionLogin(extId)
                    },
                    onSignOut = {
                        showAccountMenu = false
                        viewModel.signOutCurrentExtension()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.discover_account_signed_out)
                            )
                        }
                    },
                    onOpenExtensionDetail = { extId ->
                        showAccountMenu = false
                        onOpenExtensionDetail(extId)
                    },
                    onOpenExtensionManagement = {
                        showAccountMenu = false
                        onOpenExtensionManagement()
                    },
                )
                actions()
            },
        ) { contentPadding ->
            DiscoverMainContent(
                state = state,
                listState = listState,
                contentPadding = contentPadding,
                onSelectFeed = viewModel::selectFeed,
                onSelectCollection = viewModel::selectCollection,
                onSelectBarFilter = viewModel::updateSelectFilter,
                onOpenFilterSheet = { viewModel.openFilterSheet() },
                onToggleSelectionMode = {
                    if (state.isSelectionMode) viewModel.exitSelectionMode() else viewModel.enterSelectionMode()
                },
                onOpenExtensionLogin = onOpenExtensionLogin,
                onOpenExtensionManagement = onOpenExtensionManagement,
                onRefresh = viewModel::refresh,
                onPullToRefresh = viewModel::pullToRefresh,
                onResetFilters = viewModel::resetActiveFilters,
                onLoadNextPage = viewModel::loadNextPage,
                onWorkClick = { workId, title ->
                    if (state.isSelectionMode) {
                        viewModel.toggleWorkSelection(workId)
                    } else {
                        state.selectedExtensionId?.let { extId -> onOpenWorkDetail(extId, workId, title) }
                    }
                },
                onWorkLongClick = { workId ->
                    if (state.isSelectionMode) {
                        viewModel.toggleWorkSelection(workId)
                    } else {
                        viewModel.enterSelectionMode(workId)
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = state.isSelectionMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            DiscoverBatchDownloadBar(
                selectedCount = state.selectedWorkIds.size,
                allSelected = state.works.isNotEmpty() && state.selectedWorkIds.size >= state.works.size,
                onToggleSelectAll = {
                    if (state.selectedWorkIds.size >= state.works.size) {
                        viewModel.clearSelection()
                    } else {
                        viewModel.selectAllLoadedWorks()
                    }
                },
                onClose = viewModel::exitSelectionMode,
                onDownload = {
                    val count = viewModel.enqueueSelectedWorks()
                    if (count > 0) {
                        coroutineScope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = currentResources.getQuantityString(
                                    R.plurals.discover_batch_queued_count,
                                    count,
                                    count,
                                ),
                                actionLabel = currentResources.getString(R.string.discover_work_view_transfers),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                onOpenTransfers()
                            }
                        }
                    }
                },
            )
        }

        DiscoverFilterSheet(
            visible = state.isFilterSheetVisible,
            specs = state.activeFilterSpecs,
            groups = state.activeFilterGroups,
            currentValues = state.activeFilterValues,
            dynamicOptions = state.dynamicFilterOptions,
            onRequestDynamicOptions = viewModel::loadDynamicFilterOptions,
            onDismiss = viewModel::dismissFilterSheet,
            onApply = viewModel::applyFilters,
            initialFieldKey = state.filterSheetInitialFieldKey,
        )

        DiscoverOpenUrlDialog(
            visible = showUrlDialog,
            isResolving = isResolvingUrl,
            errorMessage = urlResolveError,
            onDismiss = { showUrlDialog = false },
            onSubmitUrl = { rawUrl ->
                coroutineScope.launch {
                    isResolvingUrl = true
                    urlResolveError = null
                    val match = viewModel.resolveUrl(rawUrl)
                    isResolvingUrl = false
                    if (match != null) {
                        showUrlDialog = false
                        dispatchResolvedUrl(match)
                    } else {
                        urlResolveError = currentResources.getString(R.string.discover_url_unrecognized)
                    }
                }
            },
        )
    }
}

@Composable
private fun DiscoverAccountAction(
    extensionId: String?,
    supportsAuth: Boolean,
    authStatus: com.dollchestra.aperire.domain.extension.ExtensionAuthStatus?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onOpenLogin: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenExtensionDetail: (String) -> Unit,
    onOpenManagement: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val isLoggedIn = authStatus?.isLoggedIn == true
    val colors = MaterialTheme.colorScheme
    val hasPrimaryItems = extensionId != null
    Box {
        Box {
            ExpressiveToggleIconButton(
                icon = if (supportsAuth) AperireIcons.AccountCircle else AperireIcons.MoreVert,
                contentDescription = stringResource(R.string.discover_account),
                tooltip = stringResource(R.string.discover_account),
                onClick = onToggle,
            )
            if (isLoggedIn) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
        }

        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = onDismiss,
            ) {
                val groupCount = if (hasPrimaryItems) 2 else 1
                val primaryCount = when {
                    extensionId == null -> 1
                    supportsAuth && isLoggedIn -> 3
                    supportsAuth -> 2
                    else -> 1
                }
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(index = 0, count = groupCount),
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (extensionId != null) {
                        if (supportsAuth) {
                            if (isLoggedIn) {
                                val userLabel = authStatus.displayName?.takeIf { it.isNotBlank() }?.let {
                                    stringResource(R.string.discover_account_signed_in_as, it)
                                } ?: stringResource(R.string.discover_account_signed_in)
                                SelectableDropdownMenuItem(
                                    text = { Text(userLabel) },
                                    selected = true,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        onOpenExtensionDetail(extensionId)
                                    },
                                    shapes = MenuDefaults.itemShape(
                                        index = 0,
                                        count = primaryCount
                                    ),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = AperireIcons.Person,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    selectedLeadingIcon = {
                                        Icon(
                                            AperireIcons.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                        )
                                    },
                                )
                            } else {
                                SelectableDropdownMenuItem(
                                    text = { Text(stringResource(R.string.discover_account_sign_in)) },
                                    selected = false,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        onOpenLogin(extensionId)
                                    },
                                    shapes = MenuDefaults.itemShape(
                                        index = 0,
                                        count = primaryCount
                                    ),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = AperireIcons.Login,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                )
                            }
                        }
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.discover_open_extension_detail)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onOpenExtensionDetail(extensionId)
                            },
                            shapes = MenuDefaults.itemShape(
                                index = if (supportsAuth) 1 else 0,
                                count = primaryCount
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = AperireIcons.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                        if (supportsAuth && isLoggedIn) {
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(R.string.discover_account_sign_out)) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onSignOut()
                                },
                                shapes = MenuDefaults.itemShape(
                                    index = 2,
                                    count = primaryCount
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = AperireIcons.Logout,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                colors = MenuDefaults.selectableItemColors(
                                    textColor = MaterialTheme.colorScheme.error,
                                    leadingIconColor = MaterialTheme.colorScheme.error,
                                    trailingContentColor = MaterialTheme.colorScheme.error,
                                ),
                            )
                        }
                    } else {
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.discover_manage_extensions)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onOpenManagement()
                            },
                            shapes = MenuDefaults.itemShape(
                                index = 0,
                                count = primaryCount
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = AperireIcons.Extension,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                    }
                }
                if (hasPrimaryItems) {
                    Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShape(index = 1, count = 2),
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.discover_manage_extensions)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onOpenManagement()
                            },
                            shapes = MenuDefaults.itemShape(index = 0, count = 1),
                            leadingIcon = {
                                Icon(
                                    imageVector = AperireIcons.Extension,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverTopBarTitle(
    extensionsCount: Int,
    selectedName: String?,
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    extensions: List<InstalledExtensionRecord>,
    selectedId: String?,
    onSelectExtension: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val label = selectedName ?: stringResource(R.string.discover_title)
    if (extensionsCount <= 1) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(PillShape)
                .clickable(onClick = onToggleMenu)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = AperireIcons.ArrowDropDown,
                contentDescription = stringResource(R.string.discover_source_switch),
                modifier = Modifier.size(22.dp),
            )
        }
        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = menuExpanded,
                onDismissRequest = onDismissMenu,
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    extensions.forEachIndexed { index, record ->
                        SelectableDropdownMenuItem(
                            text = { Text(record.manifest.name) },
                            selected = record.manifest.id == selectedId,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onSelectExtension(record.manifest.id)
                            },
                            shapes = MenuDefaults.itemShape(
                                index = index,
                                count = extensions.size
                            ),
                            leadingIcon = {
                                ExtensionAvatar(
                                    name = record.manifest.name,
                                    iconDataUri = record.iconDataUri,
                                    size = 24.dp,
                                    cornerRadius = 6.dp,
                                )
                            },
                            selectedLeadingIcon = {
                                Icon(
                                    AperireIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverControlHeader(
    state: DiscoverUiState,
    onSelectFeed: (String) -> Unit,
    onSelectCollection: (String) -> Unit,
    onSelectBarFilter: (key: String, value: String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isSearchMode) return

    val feeds = state.capabilities?.feeds.orEmpty()
    val collections = state.capabilities?.auth?.collections.orEmpty()
    val tabItems = remember(feeds, collections) {
        feeds.map { DiscoverTabItem.Feed(it) } + collections.map { DiscoverTabItem.Collection(it) }
    }
    val selectedTabItem = remember(tabItems, state.activeFeedId, state.activeCollectionId) {
        if (state.activeCollectionId != null) {
            tabItems.filterIsInstance<DiscoverTabItem.Collection>()
                .firstOrNull { it.spec.id == state.activeCollectionId }
        } else {
            tabItems.filterIsInstance<DiscoverTabItem.Feed>()
                .firstOrNull { it.spec.id == state.activeFeedId }
        }
    }
    val specs = state.activeFilterSpecs
    val barSelects = remember(specs) {
        specs.filterIsInstance<FilterFieldSpec.Select>().filter { it.showsInBar() }
    }
    val hasSheetFilters = state.hasSheetFilters
    val showBatchChip = state.activeCollectionId != null && state.works.isNotEmpty()
    val hasFilterControls = barSelects.isNotEmpty() || hasSheetFilters || showBatchChip

    if (tabItems.size <= 1 && !hasFilterControls) return

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (tabItems.size > 1) {
            ButtonGroup(
                items = tabItems,
                selectedItem = selectedTabItem,
                onItemSelected = { chosen ->
                    when (chosen) {
                        is DiscoverTabItem.Feed -> onSelectFeed(chosen.spec.id)
                        is DiscoverTabItem.Collection -> onSelectCollection(chosen.spec.id)
                    }
                },
                variant = ButtonGroupVariant.Scrollable,
                itemLabel = { it.label },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (hasFilterControls) {
            DiscoverFilterChipsRow(
                state = state,
                barSelects = barSelects,
                hasSheetFilters = hasSheetFilters,
                showBatchChip = showBatchChip,
                onSelectBarFilter = onSelectBarFilter,
                onOpenFilterSheet = onOpenFilterSheet,
                onToggleSelectionMode = onToggleSelectionMode,
            )
        }
    }
}

private fun dispatchMatchedTarget(
    match: ResolvedUrlMatch,
    onOpenWorkDetail: (extensionId: String, workId: String, title: String) -> Unit,
    onOpenOnlineChapter: (extensionId: String, workId: String, chapterId: String) -> Unit,
    onOpenAuthor: (extensionId: String, authorId: String) -> Unit,
) {
    when (match.target.type) {
        MatchedTargetType.Work -> {
            match.target.workId?.takeIf { it.isNotBlank() }?.let { workId ->
                onOpenWorkDetail(match.extensionId, workId, "")
            }
        }
        MatchedTargetType.Episode -> {
            val workId = match.target.workId
            val chapterId = match.target.chapterId
            if (!workId.isNullOrBlank() && !chapterId.isNullOrBlank()) {
                onOpenOnlineChapter(match.extensionId, workId, chapterId)
            }
        }
        MatchedTargetType.Author -> {
            match.target.authorId?.takeIf { it.isNotBlank() }?.let { authorId ->
                onOpenAuthor(match.extensionId, authorId)
            }
        }
    }
}

@Composable
private fun DiscoverTopBarActions(
    state: DiscoverUiState,
    showAccountMenu: Boolean,
    onOpenUrlDialog: () -> Unit,
    onToggleAccountMenu: () -> Unit,
    onDismissAccountMenu: () -> Unit,
    onOpenExtensionLogin: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenExtensionDetail: (String) -> Unit,
    onOpenExtensionManagement: () -> Unit,
) {
    ExpressiveToggleIconButton(
        icon = AperireIcons.Link,
        contentDescription = stringResource(R.string.discover_open_url),
        tooltip = stringResource(R.string.discover_open_url),
        onClick = onOpenUrlDialog,
    )
    DiscoverAccountAction(
        extensionId = state.selectedExtensionId,
        supportsAuth = state.capabilities?.auth != null,
        authStatus = state.authStatus,
        expanded = showAccountMenu,
        onToggle = onToggleAccountMenu,
        onDismiss = onDismissAccountMenu,
        onOpenLogin = onOpenExtensionLogin,
        onSignOut = onSignOut,
        onOpenExtensionDetail = onOpenExtensionDetail,
        onOpenManagement = onOpenExtensionManagement,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscoverMainContent(
    state: DiscoverUiState,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onSelectFeed: (String) -> Unit,
    onSelectCollection: (String) -> Unit,
    onSelectBarFilter: (key: String, value: String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onOpenExtensionLogin: (String) -> Unit,
    onOpenExtensionManagement: () -> Unit,
    onRefresh: () -> Unit,
    onPullToRefresh: () -> Unit,
    onResetFilters: () -> Unit,
    onLoadNextPage: () -> Unit,
    onWorkClick: (workId: String, title: String) -> Unit,
    onWorkLongClick: (workId: String) -> Unit,
) {
    val context = LocalContext.current
    val currentOnLoadNextPage by rememberUpdatedState(onLoadNextPage)
    val pullRefreshState = rememberPullToRefreshState()
    if (state.extensions.isEmpty() && !state.isLoading) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            AperireEmptyState(
                title = stringResource(R.string.discover_empty_extensions_title),
                description = stringResource(R.string.discover_empty_extensions_desc),
                icon = AperireIcons.Extension,
                decoration = AperireEmptyStateDecoration.Catalog,
                action = {
                    FilledTonalButton(
                        onClick = onOpenExtensionManagement,
                        shape = PillShape,
                    ) {
                        Text(text = stringResource(R.string.discover_empty_extensions_action))
                    }
                },
            )
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onPullToRefresh,
        state = pullRefreshState,
        enabled = state.canPullToRefresh,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullRefreshState,
                isRefreshing = state.isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier
                .fillMaxSize()
                .aperireTopEdgeFade(
                    scrollOffsetPxProvider = { listState.headerFeatherScrollOffsetPx() },
                ),
        ) {
            if (!state.isSearchMode) {
                item(key = "discover_controls") {
                    DiscoverControlHeader(
                        state = state,
                        onSelectFeed = onSelectFeed,
                        onSelectCollection = onSelectCollection,
                        onSelectBarFilter = onSelectBarFilter,
                        onOpenFilterSheet = onOpenFilterSheet,
                        onToggleSelectionMode = onToggleSelectionMode,
                        modifier = Modifier.padding(bottom = AperireListSpacing.BlockGap),
                    )
                }
            }

            val listError = state.error
            val selectedExtensionId = state.selectedExtensionId
            when {
                state.isCollectionSignInRequired && !state.isLoading -> {
                    item(key = "discover_collection_auth") {
                        DiscoverCollectionSignInEmpty(
                            selectedExtensionId = selectedExtensionId,
                            onOpenExtensionLogin = onOpenExtensionLogin,
                        )
                    }
                }

                state.isLoading -> {
                    item(key = "discover_loading") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 72.dp),
                        ) {
                            ContainedLoadingIndicator()
                        }
                    }
                }

                listError != null -> {
                    item(key = "discover_error") {
                        DiscoverErrorEmpty(
                            error = listError,
                            description = resolveDiscoverErrorMessage(context, listError),
                            selectedExtensionId = selectedExtensionId,
                            onOpenExtensionLogin = onOpenExtensionLogin,
                            onRefresh = onRefresh,
                        )
                    }
                }

                state.works.isEmpty() -> {
                    item(key = "discover_empty") {
                        DiscoverNoResultsEmpty(
                            isSearchMode = state.isSearchMode,
                            hasActiveFilters = state.activeFilterCount > 0,
                            onResetFilters = onResetFilters,
                        )
                    }
                }

                else -> {
                    val canAutoLoadNext = state.hasNextPage &&
                        !state.isLoading &&
                        !state.isRefreshing &&
                        !state.isLoadingMore &&
                        state.loadMoreError == null
                    segmentedGroup(
                        keyPrefix = "discover_works",
                        bottomSpacing = AperireListSpacing.BlockGap,
                    ) {
                        state.works.forEachIndexed { index, work ->
                            item(key = work.workId) {
                                if (canAutoLoadNext && index >= state.works.lastIndex - 3) {
                                    LaunchedEffect(state.page, state.works.size) {
                                        currentOnLoadNextPage()
                                    }
                                }
                                RemoteWorkSegmentedRow(
                                    work = work,
                                    libraryStatus = state.libraryStatusFor(work.workId),
                                    selectionMode = state.isSelectionMode,
                                    selected = work.workId in state.selectedWorkIds,
                                    onClick = { onWorkClick(work.workId, work.title) },
                                    onLongClick = { onWorkLongClick(work.workId) },
                                )
                            }
                        }
                    }

                    item(key = "discover_footer") {
                        DiscoverListFooter(
                            isLoadingMore = state.isLoadingMore,
                            hasNextPage = state.hasNextPage,
                            loadMoreError = state.loadMoreError,
                            onLoadMore = onLoadNextPage,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverCollectionSignInEmpty(
    selectedExtensionId: String?,
    onOpenExtensionLogin: (String) -> Unit,
) {
    AperireEmptyState(
        title = stringResource(R.string.discover_collection_sign_in_title),
        description = stringResource(R.string.discover_collection_sign_in_desc),
        icon = AperireIcons.AccountCircle,
        decoration = AperireEmptyStateDecoration.Interrupted,
        action = selectedExtensionId?.let { extId ->
            {
                Button(
                    onClick = { onOpenExtensionLogin(extId) },
                    shape = PillShape,
                ) {
                    Text(stringResource(R.string.discover_account_sign_in))
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DiscoverErrorEmpty(
    error: Throwable,
    description: String,
    selectedExtensionId: String?,
    onOpenExtensionLogin: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val needsAuth = error is ExtensionAuthRequiredException
    AperireEmptyState(
        title = stringResource(
            if (needsAuth) R.string.discover_collection_sign_in_title
            else R.string.discover_error_title
        ),
        description = description,
        icon = if (needsAuth) AperireIcons.AccountCircle else AperireIcons.ErrorOutline,
        decoration = AperireEmptyStateDecoration.Interrupted,
        tone = if (needsAuth) AperireEmptyStateTone.Neutral else AperireEmptyStateTone.Error,
        action = {
            if (needsAuth && selectedExtensionId != null) {
                Button(
                    onClick = { onOpenExtensionLogin(selectedExtensionId) },
                    shape = PillShape,
                ) {
                    Text(stringResource(R.string.discover_account_sign_in))
                }
            } else {
                Button(
                    onClick = onRefresh,
                    shape = PillShape,
                ) {
                    Text(stringResource(R.string.discover_retry))
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DiscoverNoResultsEmpty(
    isSearchMode: Boolean,
    hasActiveFilters: Boolean,
    onResetFilters: () -> Unit,
) {
    AperireEmptyState(
        title = stringResource(R.string.discover_empty_results_title),
        description = stringResource(R.string.discover_empty_results_desc),
        icon = if (isSearchMode) AperireIcons.SearchOff else AperireIcons.Explore,
        decoration = AperireEmptyStateDecoration.Catalog,
        compact = true,
        action = if (hasActiveFilters) {
            {
                FilledTonalButton(
                    onClick = onResetFilters,
                    shape = PillShape,
                ) {
                    Text(stringResource(R.string.discover_filters_reset))
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DiscoverFilterChipsRow(
    state: DiscoverUiState,
    barSelects: List<FilterFieldSpec.Select>,
    hasSheetFilters: Boolean,
    showBatchChip: Boolean,
    onSelectBarFilter: (key: String, value: String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onToggleSelectionMode: () -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(barSelects, key = { it.key }) { selectSpec ->
            val currentVal = state.activeFilterValues.select[selectSpec.key] ?: selectSpec.defaultValue
            if (selectSpec.role == FilterRole.Sort) {
                DiscoverSortMenuChip(
                    spec = selectSpec,
                    currentValue = currentVal,
                    onSelect = { chosen -> onSelectBarFilter(selectSpec.key, chosen) },
                )
            } else {
                val isNonDefault = currentVal != selectSpec.defaultValue
                val currentOption = selectSpec.options.firstOrNull { it.value == currentVal }
                val defaultOption = selectSpec.options.firstOrNull { it.value == selectSpec.defaultValue }
                val nonDefaultOptions = remember(selectSpec) {
                    selectSpec.options.filter { it.value != selectSpec.defaultValue }
                }
                AperireMenuFilterChip(
                    placeholderLabel = defaultOption?.label ?: selectSpec.label,
                    selectedValue = if (isNonDefault) currentOption else null,
                    options = nonDefaultOptions,
                    optionLabel = { it.label },
                    allOptionLabel = defaultOption?.label ?: stringResource(R.string.discover_filters_all),
                    onSelect = { chosen ->
                        onSelectBarFilter(selectSpec.key, chosen?.value ?: selectSpec.defaultValue)
                    },
                    tone = AperireChipTone.Primary,
                )
            }
        }

        if (hasSheetFilters) {
            item(key = "discover_all_filters_button") {
                val activeCount = state.activeFilterCount
                AperireFilterChip(
                    label = if (activeCount > 0) {
                        stringResource(R.string.discover_filters_active_count, activeCount)
                    } else {
                        stringResource(R.string.discover_filters)
                    },
                    selected = activeCount > 0,
                    onClick = onOpenFilterSheet,
                    leadingIcon = AperireIcons.FilterAlt,
                    showSelectedCheck = false,
                    tone = AperireChipTone.Primary,
                )
            }
        }

        if (showBatchChip) {
            item(key = "discover_batch_select_chip") {
                AperireFilterChip(
                    label = stringResource(
                        if (state.isSelectionMode) R.string.discover_work_done_selection
                        else R.string.discover_batch_select
                    ),
                    selected = state.isSelectionMode,
                    onClick = onToggleSelectionMode,
                    leadingIcon = if (state.isSelectionMode) AperireIcons.Check else AperireIcons.Checklist,
                    showSelectedCheck = false,
                    tone = AperireChipTone.Primary,
                )
            }
        }
    }
}

@Composable
private fun DiscoverBatchDownloadBar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onClose: () -> Unit,
    onDownload: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerHighest,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = stringResource(R.string.discover_work_done_selection),
                    modifier = Modifier.size(20.dp),
                )
            }
            AperireTickerText(
                text = pluralStringResource(
                    R.plurals.discover_batch_selected_works,
                    selectedCount,
                    selectedCount,
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                label = "discover_batch_selected_ticker",
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleSelectAll, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (allSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
                    contentDescription = stringResource(
                        if (allSelected) R.string.discover_work_clear_selection
                        else R.string.discover_work_select_all
                    ),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Button(
                onClick = onDownload,
                enabled = selectedCount > 0,
                shape = PillShape,
            ) {
                Icon(
                    imageVector = AperireIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                AperireTickerText(
                    text = stringResource(R.string.discover_batch_download, selectedCount),
                    fontWeight = FontWeight.SemiBold,
                    label = "discover_batch_download_count_ticker",
                )
            }
        }
    }
}

@Composable
private fun DiscoverListFooter(
    isLoadingMore: Boolean,
    hasNextPage: Boolean,
    loadMoreError: Throwable?,
    onLoadMore: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        when {
            isLoadingMore -> {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(24.dp),
                )
            }
            loadMoreError != null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = resolveDiscoverErrorMessage(context, loadMoreError),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onLoadMore, shape = PillShape) {
                        Text(stringResource(R.string.discover_retry))
                    }
                }
            }
            hasNextPage -> {
                TextButton(onClick = onLoadMore, shape = PillShape) {
                    Text(stringResource(R.string.discover_load_more))
                }
            }
            else -> {
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}
