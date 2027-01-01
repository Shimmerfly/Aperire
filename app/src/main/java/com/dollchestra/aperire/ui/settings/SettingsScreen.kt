package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.resolveUserProfile
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.PreviewAperireFormFactors
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireUserAvatar
import com.dollchestra.aperire.ui.designsystem.kit.LocalEmbeddedInDetailPane
import com.dollchestra.aperire.ui.designsystem.kit.LocalScaffoldTopBarLeadingAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.listGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.BookshelfImportRoute
import com.dollchestra.aperire.ui.navigation.CategoryManagementRoute
import com.dollchestra.aperire.ui.navigation.CustomCssEditorRoute
import com.dollchestra.aperire.ui.navigation.DeveloperOptionsRoute
import com.dollchestra.aperire.ui.navigation.ExtensionManagementRoute
import com.dollchestra.aperire.ui.navigation.GroupAliasManagementRoute
import com.dollchestra.aperire.ui.navigation.LicensesRoute
import com.dollchestra.aperire.ui.navigation.PalettePreviewRoute
import com.dollchestra.aperire.ui.navigation.ReaderFontSettingsRoute
import com.dollchestra.aperire.ui.navigation.RegularRoute

private object SettingsDefaults {
    val AccountSectionSpacing = AperireListSpacing.SettingsGroupGap
    val AvatarSize = 44.dp
    val BadgeRowGap = 6.dp
    val BadgeRowTopPadding = 2.dp
    val BadgeContentGap = 4.dp
    val BadgePaddingHorizontal = 8.dp
    val BadgePaddingVertical = 2.dp
    val BadgeIconSize = 12.dp
}

enum class SettingsCategory(
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int,
    val icon: ImageVector
) {
    Appearance(
        titleRes = R.string.settings_category_appearance,
        descRes = R.string.settings_category_appearance_desc,
        icon = AperireIcons.Palette
    ),
    BookManagement(
        titleRes = R.string.settings_category_book_management,
        descRes = R.string.settings_category_book_management_desc,
        icon = AperireIcons.LibraryBooks
    ),
    Bookshelf(
        titleRes = R.string.settings_category_bookshelf,
        descRes = R.string.settings_category_bookshelf_desc,
        icon = AperireIcons.MenuBook
    ),
    Reader(
        titleRes = R.string.settings_category_reader,
        descRes = R.string.settings_category_reader_desc,
        icon = AperireIcons.AutoStories
    ),
    DataAndBackup(
        titleRes = R.string.settings_category_data,
        descRes = R.string.settings_category_data_desc,
        icon = AperireIcons.Storage
    ),
    About(
        titleRes = R.string.settings_category_about,
        descRes = R.string.settings_category_about_desc,
        icon = AperireIcons.Info
    )
}

enum class SettingsPaneDestination {
    Accounts,
    Appearance,
    BookManagement,
    Bookshelf,
    Reader,
    DataAndBackup,
    About,
}

private fun SettingsCategory.toPaneDestination(): SettingsPaneDestination = when (this) {
    SettingsCategory.Appearance -> SettingsPaneDestination.Appearance
    SettingsCategory.BookManagement -> SettingsPaneDestination.BookManagement
    SettingsCategory.Bookshelf -> SettingsPaneDestination.Bookshelf
    SettingsCategory.Reader -> SettingsPaneDestination.Reader
    SettingsCategory.DataAndBackup -> SettingsPaneDestination.DataAndBackup
    SettingsCategory.About -> SettingsPaneDestination.About
}

sealed interface SettingsAction {
    data class NavigateToCategory(val category: SettingsCategory) : SettingsAction
    data object OpenAccount : SettingsAction
}

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    oneDriveProfile: OneDriveAccountProfile = OneDriveAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    s3Config: S3Config = S3Config(),
    userAvatar: UserAvatar = UserAvatar.DEFAULT,
    onNavigateToCategory: (SettingsCategory) -> Unit = {},
    onAccountClick: () -> Unit = {},
    onOpenRoute: ((RegularRoute) -> Unit)? = null,
    searchQuery: String = "",
    searchGroup: SettingsSearchGroup? = null,
    isSearchActive: Boolean = false,
    onSearchMatchCountChange: (Int) -> Unit = {},
    onSearchResultNavigate: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollToTopController: AperireDockScrollToTopController? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val adaptiveLayout = currentAperireAdaptiveLayout()
    val useTwoPane = adaptiveLayout.isExpanded && onOpenRoute != null
    var selectedPane by rememberSaveable { mutableStateOf(SettingsPaneDestination.Appearance) }

    val searchIndex = remember(resources, configuration.locales) {
        buildResolvedSettingsSearchIndex(resources)
    }
    val isShowingSearchResults = isSearchActive && (searchQuery.isNotBlank() || searchGroup != null)
    val searchResults = remember(searchIndex, searchQuery, searchGroup, isShowingSearchResults) {
        if (isShowingSearchResults) {
            filterSettingsSearchItems(searchIndex, searchQuery, searchGroup)
        } else {
            emptyList()
        }
    }
    val latestOnSearchMatchCountChange by rememberUpdatedState(onSearchMatchCountChange)
    LaunchedEffect(searchResults.size, isShowingSearchResults) {
        latestOnSearchMatchCountChange(if (isShowingSearchResults) searchResults.size else 0)
    }

    LaunchedEffect(context) {
        AppWarmupCoordinator.warmupSettingsHub(context)
    }

    val handleAction = remember(useTwoPane, onNavigateToCategory, onAccountClick) {
        { action: SettingsAction ->
            if (useTwoPane) {
                selectedPane = when (action) {
                    is SettingsAction.NavigateToCategory -> action.category.toPaneDestination()
                    SettingsAction.OpenAccount -> SettingsPaneDestination.Accounts
                }
            } else {
                when (action) {
                    is SettingsAction.NavigateToCategory -> onNavigateToCategory(action.category)
                    SettingsAction.OpenAccount -> onAccountClick()
                }
            }
        }
    }

    val handleSearchTarget: (SettingsSearchTarget) -> Unit = remember(handleAction, onOpenRoute, onSearchResultNavigate) {
        { target: SettingsSearchTarget ->
            onSearchResultNavigate()
            when (target) {
                SettingsSearchTarget.OpenAccounts -> handleAction(SettingsAction.OpenAccount)
                is SettingsSearchTarget.OpenCategory -> handleAction(SettingsAction.NavigateToCategory(target.category))
                is SettingsSearchTarget.OpenRoute -> {
                    onOpenRoute?.invoke(target.route)
                }
            }
        }
    }

    if (adaptiveLayout.isExpanded && onOpenRoute != null) {
        val openSubRoute = onOpenRoute
        Row(modifier = modifier.fillMaxSize()) {
            SettingsContent(
                googleProfile = googleProfile,
                oneDriveProfile = oneDriveProfile,
                webDavConfig = webDavConfig,
                s3Config = s3Config,
                userAvatar = userAvatar,
                onAction = handleAction,
                selectedDestination = selectedPane,
                isShowingSearchResults = isShowingSearchResults,
                searchResults = searchResults,
                onSearchResultClick = handleSearchTarget,
                contentWidth = AperireContentWidth.FullBleed,
                actions = actions,
                scrollToTopController = scrollToTopController,
                modifier = Modifier
                    .width(AdaptiveBreakpoints.SettingsMasterPaneWidth)
                    .fillMaxHeight(),
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                CompositionLocalProvider(
                    LocalEmbeddedInDetailPane provides true,
                    LocalScaffoldTopBarLeadingAction provides null,
                ) {
                    Crossfade(
                        targetState = selectedPane,
                        label = "settings_two_pane_detail",
                        modifier = Modifier.fillMaxSize(),
                    ) { destination ->
                        SettingsEmbeddedDetailPane(
                            destination = destination,
                            onSelectDestination = { selectedPane = it },
                            onOpenRoute = openSubRoute,
                        )
                    }
                }
            }
        }
    } else {
        SettingsContent(
            googleProfile = googleProfile,
            oneDriveProfile = oneDriveProfile,
            webDavConfig = webDavConfig,
            s3Config = s3Config,
            userAvatar = userAvatar,
            onAction = handleAction,
            isShowingSearchResults = isShowingSearchResults,
            searchResults = searchResults,
            onSearchResultClick = handleSearchTarget,
            actions = actions,
            scrollToTopController = scrollToTopController,
            modifier = modifier,
        )
    }
}

@Composable
private fun SettingsEmbeddedDetailPane(
    destination: SettingsPaneDestination,
    onSelectDestination: (SettingsPaneDestination) -> Unit,
    onOpenRoute: (RegularRoute) -> Unit,
) {
    when (destination) {
        SettingsPaneDestination.Accounts -> {
            AccountsSettingsScreen(
                onBack = {},
                viewModel = viewModel<AccountsSettingsViewModel>(),
            )
        }
        SettingsPaneDestination.Appearance -> {
            AppearanceSettingsScreen(
                viewModel = viewModel<AppearanceSettingsViewModel>(),
                onBack = {},
                onNavigateToPalettePreview = { onOpenRoute(PalettePreviewRoute) },
            )
        }
        SettingsPaneDestination.BookManagement -> {
            BookManagementSettingsScreen(
                viewModel = viewModel<BookManagementSettingsViewModel>(),
                onBack = {},
                onNavigateToImport = { onOpenRoute(BookshelfImportRoute) },
                onNavigateToAccounts = { onSelectDestination(SettingsPaneDestination.Accounts) },
                onNavigateToExtensions = { onOpenRoute(ExtensionManagementRoute) },
            )
        }
        SettingsPaneDestination.Bookshelf -> {
            BookshelfSettingsScreen(
                viewModel = viewModel<BookshelfSettingsViewModel>(),
                onBack = {},
                onNavigateToCategoryManagement = { onOpenRoute(CategoryManagementRoute) },
                onNavigateToGroupAliasManagement = { onOpenRoute(GroupAliasManagementRoute) },
            )
        }
        SettingsPaneDestination.Reader -> {
            ReaderSettingsScreen(
                onBack = {},
                onNavigateToCustomCss = { onOpenRoute(CustomCssEditorRoute) },
                onNavigateToFontSettings = { onOpenRoute(ReaderFontSettingsRoute) },
            )
        }
        SettingsPaneDestination.DataAndBackup -> {
            StorageSettingsScreen(onBack = {})
        }
        SettingsPaneDestination.About -> {
            AboutSettingsScreen(
                onBack = {},
                onNavigateToLicenses = { onOpenRoute(LicensesRoute) },
                onNavigateToDeveloperOptions = { onOpenRoute(DeveloperOptionsRoute) },
            )
        }
    }
}

@Composable
fun SettingsContent(
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    oneDriveProfile: OneDriveAccountProfile = OneDriveAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    s3Config: S3Config = S3Config(),
    userAvatar: UserAvatar = UserAvatar.DEFAULT,
    selectedDestination: SettingsPaneDestination? = null,
    isShowingSearchResults: Boolean = false,
    searchResults: List<ResolvedSettingsSearchItem> = emptyList(),
    onSearchResultClick: (SettingsSearchTarget) -> Unit = {},
    contentWidth: AperireContentWidth = AperireContentWidth.Readable,
    actions: @Composable RowScope.() -> Unit = {},
    scrollToTopController: AperireDockScrollToTopController? = null,
) = AperireSettingsStyle {
    val listState = rememberLazyListState()
    val isTwoPaneMaster = selectedDestination != null
    AperireDockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
    )

    AperireScaffold(
        title = stringResource(R.string.settings_global_title),
        tier = AperireTopBarTier.Primary,
        actions = actions,
        featherEnabled = false,
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentWidth = contentWidth,
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxSize()
                .aperireTopEdgeFade(
                    scrollOffsetPxProvider = { listState.headerFeatherScrollOffsetPx() },
                )
        ) {
            if (isShowingSearchResults) {
                if (searchResults.isEmpty()) {
                    item(key = "settings_search_empty", contentType = "empty_state") {
                        AperireEmptyState(
                            icon = AperireIcons.SearchOff,
                            title = stringResource(R.string.settings_search_empty_title),
                            description = stringResource(R.string.settings_search_empty_desc),
                            decoration = AperireEmptyStateDecoration.Catalog,
                            compact = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp),
                        )
                    }
                } else {
                    item(key = "settings_search_header", contentType = "section_header") {
                        AperireSectionHeader(
                            title = stringResource(R.string.settings_search_section_results, searchResults.size),
                        )
                    }
                    listGroup(keyPrefix = "settings_search_results") {
                        items(
                            items = searchResults,
                            key = { it.entry.id },
                            contentType = { "settings_search_item" },
                        ) { item ->
                            val subtitleText = if (!item.description.isNullOrBlank()) {
                                stringResource(
                                    R.string.settings_search_breadcrumb,
                                    item.groupLabel,
                                    item.description,
                                )
                            } else {
                                item.groupLabel
                            }
                            AperireNavigationItem(
                                title = item.title,
                                subtitle = subtitleText,
                                icon = item.entry.icon,
                                trailingIcon = AperireIcons.KeyboardArrowRight,
                                onClick = { onSearchResultClick(item.entry.target) },
                            )
                        }
                    }
                }
            } else {
                listGroup(
                    keyPrefix = "account_section",
                    bottomSpacing = SettingsDefaults.AccountSectionSpacing,
                ) {
                    item(key = "account_card", contentType = "account_card") {
                        SettingsAccountCard(
                            googleProfile = googleProfile,
                            oneDriveProfile = oneDriveProfile,
                            webDavConfig = webDavConfig,
                            s3Config = s3Config,
                            userAvatar = userAvatar,
                            selected = selectedDestination == SettingsPaneDestination.Accounts,
                            showTrailingChevron = !isTwoPaneMaster,
                            onClick = { onAction(SettingsAction.OpenAccount) }
                        )
                    }
                }

                listGroup(
                    keyPrefix = "settings_categories",
                ) {
                    items(
                        items = SettingsCategory.entries,
                        key = { it.name },
                        contentType = { "settings_category_item" },
                    ) { category ->
                        val isSelected = selectedDestination == category.toPaneDestination()
                        AperireNavigationItem(
                            title = stringResource(category.titleRes),
                            subtitle = stringResource(category.descRes),
                            icon = category.icon,
                            selected = isSelected,
                            trailingIcon = if (isTwoPaneMaster) null else AperireIcons.KeyboardArrowRight,
                            onClick = { onAction(SettingsAction.NavigateToCategory(category)) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsAccountCard(
    googleProfile: GoogleAccountProfile,
    oneDriveProfile: OneDriveAccountProfile,
    webDavConfig: WebDavConfig,
    s3Config: S3Config,
    userAvatar: UserAvatar,
    selected: Boolean = false,
    showTrailingChevron: Boolean = true,
    onClick: () -> Unit
) {
    val userProfile = remember(googleProfile, oneDriveProfile, webDavConfig, s3Config, userAvatar) {
        resolveUserProfile(
            googleProfile = googleProfile,
            webDavConfig = webDavConfig,
            avatar = userAvatar,
            oneDriveProfile = oneDriveProfile,
            s3Config = s3Config
        )
    }

    val hasLoggedInService = googleProfile.isConfigured ||
        oneDriveProfile.isConfigured ||
        webDavConfig.isValid ||
        s3Config.isValid

    val titleText = if (hasLoggedInService && userProfile.displayName.isNotBlank()) {
        userProfile.displayName
    } else {
        stringResource(R.string.settings_account_title)
    }

    if (!hasLoggedInService && userAvatar == UserAvatar.DEFAULT) {
        AperireNavigationItem(
            title = titleText,
            subtitle = stringResource(R.string.settings_account_desc),
            icon = AperireIcons.CloudSync,
            selected = selected,
            trailingIcon = if (showTrailingChevron) AperireIcons.KeyboardArrowRight else null,
            onClick = onClick,
        )
        return
    }

    AperireListItem(
        onClick = onClick,
        selected = selected,
        leadingContent = {
            AperireUserAvatar(
                avatar = userProfile.avatar,
                size = SettingsDefaults.AvatarSize,
                isConfigured = userProfile.isConfigured
            )
        },
        content = {
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            if (hasLoggedInService) {
                ConnectedCloudServiceBadges(
                    hasGoogle = googleProfile.isConfigured,
                    hasOneDrive = oneDriveProfile.isConfigured,
                    hasWebDav = webDavConfig.isValid,
                    hasS3 = s3Config.isValid,
                )
            } else {
                Text(
                    text = stringResource(R.string.settings_account_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        },
        trailingContent = if (showTrailingChevron) {
            {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            null
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectedCloudServiceBadges(
    hasGoogle: Boolean,
    hasOneDrive: Boolean,
    hasWebDav: Boolean,
    hasS3: Boolean,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(SettingsDefaults.BadgeRowGap),
        verticalArrangement = Arrangement.spacedBy(SettingsDefaults.BadgeRowGap),
        modifier = Modifier.padding(top = SettingsDefaults.BadgeRowTopPadding)
    ) {
        var hasPrimaryBadge = false
        if (hasGoogle) {
            CloudDrawableBadge(
                labelRes = R.string.accounts_service_google_drive,
                drawableRes = R.drawable.ic_google_drive,
                isSecondary = false
            )
            hasPrimaryBadge = true
        }
        if (hasOneDrive) {
            CloudDrawableBadge(
                labelRes = R.string.accounts_service_onedrive,
                drawableRes = R.drawable.ic_onedrive,
                isSecondary = hasPrimaryBadge
            )
            hasPrimaryBadge = true
        }
        if (hasWebDav) {
            val containerColor = if (hasPrimaryBadge) {
                MaterialTheme.colorScheme.surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            val contentColor = if (hasPrimaryBadge) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }
            ServiceStatusBadge(
                text = stringResource(R.string.accounts_service_webdav),
                containerColor = containerColor,
                contentColor = contentColor,
                icon = {
                    Icon(
                        imageVector = AperireIcons.Cloud,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(SettingsDefaults.BadgeIconSize)
                    )
                }
            )
            hasPrimaryBadge = true
        }
        if (hasS3) {
            CloudDrawableBadge(
                labelRes = R.string.accounts_service_s3,
                drawableRes = R.drawable.ic_s3,
                isSecondary = hasPrimaryBadge
            )
        }
    }
}

@Composable
private fun CloudDrawableBadge(
    @StringRes labelRes: Int,
    drawableRes: Int,
    isSecondary: Boolean,
) {
    ServiceStatusBadge(
        text = stringResource(labelRes),
        containerColor = if (isSecondary) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (isSecondary) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        icon = {
            Icon(
                painter = painterResource(drawableRes),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(SettingsDefaults.BadgeIconSize)
            )
        }
    )
}

@Composable
private fun ServiceStatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: @Composable () -> Unit,
) {
    Surface(
        shape = PillShape,
        color = containerColor
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SettingsDefaults.BadgeContentGap),
            modifier = Modifier.padding(
                horizontal = SettingsDefaults.BadgePaddingHorizontal,
                vertical = SettingsDefaults.BadgePaddingVertical,
            )
        ) {
            icon()
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor
            )
        }
    }
}

@PreviewAperireFormFactors
@Composable
private fun SettingsContentPreview() {
    AperireTheme {
        SettingsContent(
            onAction = {}
        )
    }
}
