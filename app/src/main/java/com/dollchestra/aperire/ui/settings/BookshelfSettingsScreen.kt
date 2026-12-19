package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.components.descRes
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private object BookshelfSettingsDefaults {
    val StageShape = RoundedCornerShape(22.dp)
    val StagePadding = 12.dp
    val HeroModeGap = 10.dp
    val PreviewStageContentHeight = 184.dp
    val MaxGridCoverWidth = 102.dp
    const val AdaptivePreviewColumns = 3
    const val CoverAspectRatio = 0.71f
    const val ModeTransitionDurationMs = 320
    const val ModeSlideDistanceRatio = 0.22f
    const val ModeOverlapSpan = 0.55f
    const val ModeTransitionMinScale = 0.96f
    const val AlphaEpsilon = 0.005f
    val ListCardHeight = 56.dp
    val CompactListCardHeight = 41.dp
    val ListRowGap = 8.dp
    val CompactListRowGap = 6.dp
}

private val GRID_COLUMN_OPTIONS =
    listOf(0) + (BookshelfSettings.MIN_GRID_COLUMNS..BookshelfSettings.MAX_GRID_COLUMNS).toList()

private val PREVIEW_GRID_PROGRESS = floatArrayOf(0.72f, 0.34f, 0.91f, 0.18f, 0.56f, 0.45f)
private val PREVIEW_LIST_PROGRESS = floatArrayOf(0.68f, 0.42f, 0.16f, 0.84f)
private val PREVIEW_LIST_TITLE_FRACTIONS = floatArrayOf(0.68f, 0.54f, 0.62f, 0.48f)
private val PREVIEW_LIST_AUTHOR_FRACTIONS = floatArrayOf(0.42f, 0.34f, 0.38f, 0.30f)
private val PREVIEW_LIST_DESC_FRACTIONS = floatArrayOf(0.78f, 0.66f, 0.72f, 0.56f)

sealed interface BookshelfSettingsAction {
    data class SelectViewMode(val mode: BookshelfViewMode) : BookshelfSettingsAction
    data class SelectRoamCanvasMode(val mode: BookshelfRoamCanvasMode) : BookshelfSettingsAction
    data class SelectListDensity(val density: BookshelfListDensity) : BookshelfSettingsAction
    data class SelectListStyle(val style: BookshelfListStyle) : BookshelfSettingsAction
    data class SelectGridTitleDisplay(val display: BookshelfGridTitleDisplay) : BookshelfSettingsAction
    data class ToggleDirectReading(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleResumeReaderOnLaunch(val enabled: Boolean) : BookshelfSettingsAction
    data class SelectStartupCategory(val categoryKey: String?) : BookshelfSettingsAction
    data class ToggleSkeuomorphicCover(val enabled: Boolean) : BookshelfSettingsAction
    data class SetGridColumns(val columns: Int) : BookshelfSettingsAction
    data class SelectGridProgressStyle(val style: BookshelfGridProgressStyle) : BookshelfSettingsAction
    data class SelectListProgressStyle(val style: BookshelfListProgressStyle) : BookshelfSettingsAction
    data class ToggleShowImportOriginBadge(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCategoryBar(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleShowCategoryCount(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleUnwrapSingleBookGroups(val enabled: Boolean) : BookshelfSettingsAction
    data class ToggleRememberCategoryView(val enabled: Boolean) : BookshelfSettingsAction
    data object ClearCategoryViewConfigs : BookshelfSettingsAction
    data object ResetToDefaults : BookshelfSettingsAction
    data object NavigateToCategoryManagement : BookshelfSettingsAction
    data object NavigateToGroupAliasManagement : BookshelfSettingsAction
    data object NavigateBack : BookshelfSettingsAction
}

@Composable
fun BookshelfSettingsScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToCategoryManagement: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToGroupAliasManagement: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val customCategories by viewModel.customCategories.collectAsStateWithLifecycle()

    BookshelfSettingsContent(
        settings = settings,
        customCategories = customCategories,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                BookshelfSettingsAction.NavigateBack -> onBack()
                BookshelfSettingsAction.NavigateToCategoryManagement -> onNavigateToCategoryManagement()
                BookshelfSettingsAction.NavigateToGroupAliasManagement -> onNavigateToGroupAliasManagement()
                else -> dispatchBookshelfSettingChange(viewModel, action)
            }
        },
    )
}

private fun dispatchBookshelfSettingChange(
    viewModel: BookshelfSettingsViewModel,
    action: BookshelfSettingsAction,
) {
    when (action) {
        is BookshelfSettingsAction.SelectViewMode -> viewModel.setViewMode(action.mode)
        is BookshelfSettingsAction.SelectRoamCanvasMode -> viewModel.setRoamCanvasMode(action.mode)
        is BookshelfSettingsAction.SelectListDensity -> viewModel.setListDensity(action.density)
        is BookshelfSettingsAction.SelectListStyle -> viewModel.setListStyle(action.style)
        is BookshelfSettingsAction.SelectGridTitleDisplay -> viewModel.setGridTitleDisplay(action.display)
        is BookshelfSettingsAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
        is BookshelfSettingsAction.SelectGridProgressStyle -> viewModel.setGridProgressStyle(action.style)
        is BookshelfSettingsAction.SelectListProgressStyle -> viewModel.setListProgressStyle(action.style)
        is BookshelfSettingsAction.ToggleSkeuomorphicCover -> viewModel.setSkeuomorphicCover(action.enabled)
        is BookshelfSettingsAction.ToggleShowImportOriginBadge -> viewModel.setShowImportOriginBadge(action.enabled)
        else -> dispatchBookshelfOrganizationOrBehavior(viewModel, action)
    }
}

private fun dispatchBookshelfOrganizationOrBehavior(
    viewModel: BookshelfSettingsViewModel,
    action: BookshelfSettingsAction,
) {
    when (action) {
        is BookshelfSettingsAction.ToggleDirectReading -> viewModel.setDirectReading(action.enabled)
        is BookshelfSettingsAction.ToggleResumeReaderOnLaunch -> viewModel.setResumeReaderOnLaunch(action.enabled)
        is BookshelfSettingsAction.SelectStartupCategory -> viewModel.setStartupCategoryKey(action.categoryKey)
        is BookshelfSettingsAction.ToggleShowCategoryBar -> viewModel.setShowCategoryBar(action.enabled)
        is BookshelfSettingsAction.ToggleShowCategoryCount -> viewModel.setShowCategoryCount(action.enabled)
        is BookshelfSettingsAction.ToggleUnwrapSingleBookGroups -> viewModel.setUnwrapSingleBookGroups(action.enabled)
        is BookshelfSettingsAction.ToggleRememberCategoryView -> viewModel.setRememberCategoryView(action.enabled)
        BookshelfSettingsAction.ClearCategoryViewConfigs -> viewModel.clearCategoryViewConfigs()
        BookshelfSettingsAction.ResetToDefaults -> viewModel.resetToDefaults()
        else -> Unit
    }
}

// endregion

// region 2. 主内容与分组布局

@Immutable
private data class StartupCategoryOption(
    val key: String?,
    val customName: String? = null,
)

private enum class BookshelfSettingsDialog {
    ResetDefaults,
    ClearCategoryViews,
}

@Composable
fun BookshelfSettingsContent(
    settings: BookshelfSettings,
    onAction: (BookshelfSettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    customCategories: List<Category> = emptyList(),
) {
    var activeDialog by remember { mutableStateOf<BookshelfSettingsDialog?>(null) }
    val previewGridColumnsState = remember { mutableIntStateOf(settings.gridColumns) }
    LaunchedEffect(settings.gridColumns) {
        previewGridColumnsState.intValue = settings.gridColumns
    }

    val hasCustomPreferences = remember(settings) { settings.hasCustomPreferences() }
    val customCategoryCount = customCategories.size
    val savedCategoryViewCount = settings.categoryViewConfigs.size
    val startupCategoryOptions = remember(customCategories) {
        buildList(customCategories.size + 2) {
            add(StartupCategoryOption(key = null))
            add(StartupCategoryOption(key = BookshelfCategory.All.key))
            customCategories.forEach { category ->
                add(
                    StartupCategoryOption(
                        key = BookshelfCategory.Custom(category.id, category.name).key,
                        customName = category.name,
                    )
                )
            }
        }
    }
    val selectedStartupOption = remember(settings.startupCategoryKey, startupCategoryOptions) {
        val targetKey = settings.startupCategoryKey
        if (targetKey == null) {
            startupCategoryOptions.first()
        } else {
            startupCategoryOptions.firstOrNull { it.key == targetKey }
                ?: startupCategoryOptions.first { it.key == BookshelfCategory.All.key }
        }
    }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_title),
        collapsingTitle = true,
        onBack = { onAction(BookshelfSettingsAction.NavigateBack) },
        actions = {
            IconButton(
                onClick = { activeDialog = BookshelfSettingsDialog.ResetDefaults },
                enabled = hasCustomPreferences,
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = stringResource(R.string.bookshelf_settings_reset),
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            settingsSections {
                section(keyPrefix = "bookshelf_preview_layout") {
                    block(
                        key = "preview_and_grid_options",
                        contentType = "bookshelf_preview_layout",
                        fadeDuringSliderPeek = false,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BookshelfPreviewHero(
                                viewMode = settings.viewMode,
                                roamCanvasMode = settings.roamCanvasMode,
                                listDensity = settings.listDensity,
                                listStyle = settings.listStyle,
                                gridColumnsProvider = { previewGridColumnsState.intValue },
                                gridTitleDisplay = settings.gridTitleDisplay,
                                skeuomorphicCover = settings.skeuomorphicCover,
                                gridProgressStyle = settings.gridProgressStyle,
                                listProgressStyle = settings.listProgressStyle,
                                showImportOriginBadge = settings.showImportOriginBadge,
                                onSelectViewMode = { onAction(BookshelfSettingsAction.SelectViewMode(it)) },
                            )

                            SegmentedGroup(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = AperireListSpacing.BlockGap),
                            ) {
                                animatedItems(
                                    targetState = settings.viewMode,
                                    orderedStates = BookshelfViewMode.entries,
                                ) { mode ->
                                    when (mode) {
                                        BookshelfViewMode.Grid -> {
                                            item(key = "gridColumns") {
                                                GridColumnsSliderItem(
                                                    gridColumns = settings.gridColumns,
                                                    onPreviewColumnsChange = { previewGridColumnsState.intValue = it },
                                                    onColumnsCommitted = { onAction(BookshelfSettingsAction.SetGridColumns(it)) },
                                                )
                                            }
                                            item(key = "gridTitleDisplay") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_settings_grid_title),
                                                    selectedValue = settings.gridTitleDisplay,
                                                    options = BookshelfGridTitleDisplay.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectGridTitleDisplay(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { display ->
                                                        Icon(
                                                            imageVector = gridTitleDisplayIcon(display),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                            item(key = "gridProgressStyle") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
                                                    selectedValue = settings.gridProgressStyle,
                                                    options = BookshelfGridProgressStyle.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectGridProgressStyle(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { option ->
                                                        Icon(
                                                            imageVector = gridProgressStyleIcon(option),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                        }

                                        BookshelfViewMode.List -> {
                                            item(key = "listStyle") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_settings_list_style),
                                                    selectedValue = settings.listStyle,
                                                    options = BookshelfListStyle.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectListStyle(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { style ->
                                                        Icon(
                                                            imageVector = listStyleIcon(style),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                            item(key = "listDensity") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_settings_list_density),
                                                    selectedValue = settings.listDensity,
                                                    options = BookshelfListDensity.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectListDensity(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { density ->
                                                        Icon(
                                                            imageVector = listDensityIcon(density),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                            item(key = "listProgressStyle") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_settings_show_progress_indicator),
                                                    selectedValue = settings.listProgressStyle,
                                                    options = BookshelfListProgressStyle.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectListProgressStyle(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { option ->
                                                        Icon(
                                                            imageVector = listProgressStyleIcon(option),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                        }

                                        BookshelfViewMode.Roam -> {
                                            item(key = "roamCanvasMode") {
                                                SegmentedDropdownItem(
                                                    title = stringResource(R.string.bookshelf_roam_canvas),
                                                    subtitle = stringResource(settings.roamCanvasMode.descRes),
                                                    selectedValue = settings.roamCanvasMode,
                                                    options = BookshelfRoamCanvasMode.entries,
                                                    onOptionSelected = {
                                                        onAction(BookshelfSettingsAction.SelectRoamCanvasMode(it))
                                                    },
                                                    labelProvider = { stringResource(it.labelRes) },
                                                    itemLeadingContent = { mode ->
                                                        Icon(
                                                            imageVector = mode.icon,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                )
                                            }
                                            item(key = "roamOrganizationInfo") {
                                                ExpressiveSegmentedListItem(
                                                    leadingContent = {
                                                        Box(
                                                            contentAlignment = Alignment.Center,
                                                            modifier = Modifier
                                                                .size(38.dp)
                                                                .clip(CircleShape)
                                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                                        ) {
                                                            Icon(
                                                                imageVector = BookshelfViewMode.Roam.icon,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                    },
                                                    supportingContent = {
                                                        Text(
                                                            text = stringResource(R.string.bookshelf_roam_follows_organization_desc),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    },
                                                    content = {
                                                        Text(
                                                            text = stringResource(R.string.bookshelf_roam_follows_organization),
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Medium,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_cover_badges",
                    titleRes = R.string.bookshelf_settings_section_cover_badges,
                ) {
                    segmentedGroup {
                        item(key = "skeuomorphicCover") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_skeuomorphic_cover),
                                subtitle = stringResource(R.string.bookshelf_settings_skeuomorphic_cover_desc),
                                icon = AperireIcons.Book,
                                checked = settings.skeuomorphicCover,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleSkeuomorphicCover(it)) },
                            )
                        }

                        item(key = "showImportOriginBadge") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_import_origin_badge),
                                subtitle = stringResource(R.string.bookshelf_settings_show_import_origin_badge_desc),
                                icon = AperireIcons.BrandingWatermark,
                                checked = settings.showImportOriginBadge,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowImportOriginBadge(it)) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_organization",
                    titleRes = R.string.bookshelf_settings_section_organization,
                ) {
                    segmentedGroup {
                        item(key = "showCategoryBar") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_category_bar),
                                subtitle = stringResource(R.string.bookshelf_settings_show_category_bar_desc),
                                icon = AperireIcons.ViewCarousel,
                                checked = settings.showCategoryBar,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowCategoryBar(it)) },
                            )
                        }

                        item(key = "showCount") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_show_count),
                                subtitle = stringResource(R.string.bookshelf_settings_show_count_desc),
                                icon = AperireIcons.Numbers,
                                checked = settings.showCategoryCount,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleShowCategoryCount(it)) },
                            )
                        }

                        item(key = "unwrapSingleBookGroups") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_unwrap_single_book_groups),
                                subtitle = stringResource(R.string.bookshelf_settings_unwrap_single_book_groups_desc),
                                icon = AperireIcons.FolderOpen,
                                checked = settings.unwrapSingleBookGroups,
                                onCheckedChange = {
                                    onAction(BookshelfSettingsAction.ToggleUnwrapSingleBookGroups(it))
                                },
                            )
                        }

                        item(key = "rememberCategoryView") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_view_options_remember_per_category),
                                subtitle = stringResource(R.string.bookshelf_view_options_remember_per_category_desc),
                                icon = AperireIcons.Tune,
                                checked = settings.rememberCategoryView,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleRememberCategoryView(it)) },
                            )
                        }

                        expandableItem(key = "clearCategoryViews", visible = savedCategoryViewCount > 0) {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.bookshelf_settings_clear_category_views),
                                subtitle = pluralStringResource(
                                    R.plurals.bookshelf_settings_clear_category_views_desc,
                                    savedCategoryViewCount,
                                    savedCategoryViewCount,
                                ),
                                icon = AperireIcons.RestartAlt,
                                trailingIcon = null,
                                onClick = { activeDialog = BookshelfSettingsDialog.ClearCategoryViews },
                            )
                        }

                        item(key = "manageCategories") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.bookshelf_settings_manage_categories),
                                subtitle = if (customCategoryCount <= 0) {
                                    stringResource(R.string.bookshelf_settings_manage_categories_desc)
                                } else {
                                    pluralStringResource(
                                        R.plurals.bookshelf_settings_manage_categories_count,
                                        customCategoryCount,
                                        customCategoryCount,
                                    )
                                },
                                icon = AperireIcons.Category,
                                onClick = { onAction(BookshelfSettingsAction.NavigateToCategoryManagement) },
                            )
                        }

                        item(key = "manageGroupAliases") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.bookshelf_settings_group_aliases),
                                subtitle = if (settings.groupAliasRules.isEmpty()) {
                                    stringResource(R.string.bookshelf_settings_group_aliases_desc)
                                } else {
                                    pluralStringResource(
                                        R.plurals.bookshelf_settings_group_aliases_count,
                                        settings.groupAliasRules.size,
                                        settings.groupAliasRules.size,
                                    )
                                },
                                icon = AperireIcons.Merge,
                                onClick = { onAction(BookshelfSettingsAction.NavigateToGroupAliasManagement) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "bookshelf_behavior",
                    titleRes = R.string.bookshelf_settings_section_behavior,
                ) {
                    segmentedGroup {
                        item(key = "directReading") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_direct_reading),
                                subtitle = stringResource(R.string.bookshelf_settings_direct_reading_desc),
                                icon = AperireIcons.TouchApp,
                                checked = settings.directReading,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleDirectReading(it)) },
                            )
                        }

                        item(key = "resumeReaderOnLaunch") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.bookshelf_settings_resume_reader_on_launch),
                                subtitle = stringResource(R.string.bookshelf_settings_resume_reader_on_launch_desc),
                                icon = AperireIcons.AutoStories,
                                checked = settings.resumeReaderOnLaunch,
                                onCheckedChange = { onAction(BookshelfSettingsAction.ToggleResumeReaderOnLaunch(it)) },
                            )
                        }

                        item(key = "startupCategory") {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.bookshelf_settings_startup_category),
                                subtitle = stringResource(R.string.bookshelf_settings_startup_category_desc),
                                icon = AperireIcons.CollectionsBookmark,
                                selectedValue = selectedStartupOption,
                                options = startupCategoryOptions,
                                onOptionSelected = { option ->
                                    onAction(BookshelfSettingsAction.SelectStartupCategory(option.key))
                                },
                                labelProvider = { option ->
                                    when {
                                        option.key == null -> stringResource(R.string.bookshelf_settings_startup_category_last)
                                        option.key == BookshelfCategory.All.key -> stringResource(R.string.bookshelf_category_all)
                                        else -> option.customName.orEmpty()
                                    }
                                },
                                itemLeadingContent = { option ->
                                    Icon(
                                        imageVector = startupCategoryOptionIcon(option),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    BookshelfSettingsDialogHost(
        activeDialog = activeDialog,
        onConfirmReset = {
            previewGridColumnsState.intValue = BookshelfSettings.DEFAULT.gridColumns
            onAction(BookshelfSettingsAction.ResetToDefaults)
            activeDialog = null
        },
        onConfirmClearCategoryViews = {
            onAction(BookshelfSettingsAction.ClearCategoryViewConfigs)
            activeDialog = null
        },
        onDismiss = { activeDialog = null },
    )
}

@Composable
private fun BookshelfSettingsDialogHost(
    activeDialog: BookshelfSettingsDialog?,
    onConfirmReset: () -> Unit,
    onConfirmClearCategoryViews: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (activeDialog) {
        BookshelfSettingsDialog.ResetDefaults -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_reset),
                message = stringResource(R.string.bookshelf_settings_reset_message),
                icon = AperireIcons.RestartAlt,
                confirmText = stringResource(R.string.bookshelf_settings_reset_confirm),
                dismissText = stringResource(DesignSystemR.string.action_cancel),
                onConfirm = onConfirmReset,
                onDismiss = onDismiss,
            )
        }

        BookshelfSettingsDialog.ClearCategoryViews -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_clear_category_views),
                message = stringResource(R.string.bookshelf_settings_clear_category_views_message),
                icon = AperireIcons.RestartAlt,
                confirmText = stringResource(R.string.bookshelf_settings_clear_category_views_confirm),
                dismissText = stringResource(DesignSystemR.string.action_cancel),
                onConfirm = onConfirmClearCategoryViews,
                onDismiss = onDismiss,
            )
        }

        null -> Unit
    }
}

private fun gridTitleDisplayIcon(display: BookshelfGridTitleDisplay) = when (display) {
    BookshelfGridTitleDisplay.CoverOnly -> AperireIcons.Image
    BookshelfGridTitleDisplay.SingleLine -> AperireIcons.FormatAlignLeft
    BookshelfGridTitleDisplay.TwoLines -> AperireIcons.FormatAlignJustify
}

private fun gridProgressStyleIcon(style: BookshelfGridProgressStyle) = when (style) {
    BookshelfGridProgressStyle.Hidden -> AperireIcons.VisibilityOff
    BookshelfGridProgressStyle.Ring -> AperireIcons.RadioButtonUnchecked
    BookshelfGridProgressStyle.BottomBar -> AperireIcons.HorizontalRule
    BookshelfGridProgressStyle.Badge -> AperireIcons.Percent
}

private fun listProgressStyleIcon(style: BookshelfListProgressStyle) = when (style) {
    BookshelfListProgressStyle.Hidden -> AperireIcons.VisibilityOff
    BookshelfListProgressStyle.LinearBar -> AperireIcons.HorizontalRule
    BookshelfListProgressStyle.Ring -> AperireIcons.RadioButtonUnchecked
    BookshelfListProgressStyle.Badge -> AperireIcons.Percent
}

private fun startupCategoryOptionIcon(option: StartupCategoryOption) = when {
    option.key == null -> AperireIcons.History
    option.key == BookshelfCategory.All.key -> AperireIcons.LibraryBooks
    else -> AperireIcons.Category
}

private fun listDensityIcon(density: BookshelfListDensity) = when (density) {
    BookshelfListDensity.Standard -> AperireIcons.ViewAgenda
    BookshelfListDensity.Compact -> AperireIcons.DensitySmall
}

private fun listStyleIcon(style: BookshelfListStyle) = when (style) {
    BookshelfListStyle.Card -> AperireIcons.Layers
    BookshelfListStyle.Flat -> AperireIcons.ViewList
}

@Composable
private fun GridColumnsSliderItem(
    gridColumns: Int,
    onPreviewColumnsChange: (Int) -> Unit,
    onColumnsCommitted: (Int) -> Unit,
) {
    val initialIndex = remember(gridColumns) {
        GRID_COLUMN_OPTIONS.indexOf(gridColumns).coerceAtLeast(0).toFloat()
    }
    var sliderIndex by remember { mutableFloatStateOf(initialIndex) }
    LaunchedEffect(initialIndex) {
        sliderIndex = initialIndex
    }
    val selectedIndex = sliderIndex.roundToInt().coerceIn(0, GRID_COLUMN_OPTIONS.lastIndex)
    val columnsInt = GRID_COLUMN_OPTIONS[selectedIndex]
    val defaultIndex = remember {
        GRID_COLUMN_OPTIONS.indexOf(BookshelfSettings.DEFAULT.gridColumns).coerceAtLeast(0).toFloat()
    }

    SegmentedSliderItem(
        title = stringResource(R.string.bookshelf_settings_grid_columns),
        valueBadgeText = if (columnsInt <= 0) {
            stringResource(R.string.bookshelf_settings_columns_adaptive)
        } else {
            pluralStringResource(R.plurals.bookshelf_settings_columns_count_format, columnsInt, columnsInt)
        },
        value = sliderIndex,
        onValueChange = { raw ->
            val snappedIndex = raw.roundToInt().coerceIn(0, GRID_COLUMN_OPTIONS.lastIndex)
            sliderIndex = snappedIndex.toFloat()
            onPreviewColumnsChange(GRID_COLUMN_OPTIONS[snappedIndex])
        },
        onValueChangeFinished = {
            if (gridColumns != columnsInt) {
                onColumnsCommitted(columnsInt)
            }
        },
        onResetToDefault = {
            val defaultColumns = BookshelfSettings.DEFAULT.gridColumns
            sliderIndex = defaultIndex
            onPreviewColumnsChange(defaultColumns)
            if (gridColumns != defaultColumns) {
                onColumnsCommitted(defaultColumns)
            }
        },
        valueRange = 0f..GRID_COLUMN_OPTIONS.lastIndex.toFloat(),
        defaultValue = defaultIndex,
        step = 1f,
        minLabel = stringResource(R.string.bookshelf_settings_columns_adaptive),
        maxLabel = pluralStringResource(
            R.plurals.bookshelf_settings_columns_count_format,
            BookshelfSettings.MAX_GRID_COLUMNS,
            BookshelfSettings.MAX_GRID_COLUMNS,
        ),
    )
}

// endregion

// region 3. 单节点纯 GPU 实时书架预览舞台

@Immutable
private data class PreviewPalette(
    val coverContainers: List<Color>,
    val coverAccents: List<Color>,
    val listCardColor: Color,
    val paperColor: Color,
    val paperEdgeBorder: Color,
    val spineShade: Color,
    val spineHighlight: Color,
    val titlePrimary: Color,
    val titleSecondary: Color,
    val authorColor: Color,
    val descColor: Color,
    val progressColor: Color,
    val progressInverseColor: Color,
    val progressTrackColor: Color,
    val flatProgressTrackColor: Color,
    val progressBarOverlayTrack: Color,
    val badgeBg: Color,
    val badgeFg: Color,
    val pillContainer: Color,
    val pillContent: Color,
    val seriesContainer: Color,
    val seriesContent: Color,
)

private class PreviewDrawCache(density: Density) {
    val gridRingTrackStroke: Stroke
    val gridRingFillStroke: Stroke
    val listRingTrackStroke: Stroke
    val listRingFillStroke: Stroke
    val coverRingTrackStroke: Stroke
    val coverRingFillStroke: Stroke
    val paperBorderStroke: Stroke
    val phoneOutlineStroke: Stroke
    val maxBookWidthPx: Float
    val listCardHeightPx: Float
    val compactListCardHeightPx: Float
    val listRowGapPx: Float
    val compactListRowGapPx: Float
    val dp1: Float

    init {
        with(density) {
            val gridStrokeW = 1.5.dp.toPx()
            val listStrokeW = 1.6.dp.toPx()
            val coverStrokeW = 1.4.dp.toPx()
            gridRingTrackStroke = Stroke(width = gridStrokeW)
            gridRingFillStroke = Stroke(width = gridStrokeW, cap = StrokeCap.Round)
            listRingTrackStroke = Stroke(width = listStrokeW)
            listRingFillStroke = Stroke(width = listStrokeW, cap = StrokeCap.Round)
            coverRingTrackStroke = Stroke(width = coverStrokeW)
            coverRingFillStroke = Stroke(width = coverStrokeW, cap = StrokeCap.Round)
            paperBorderStroke = Stroke(width = 0.75.dp.toPx())
            phoneOutlineStroke = Stroke(width = 1.dp.toPx())
            maxBookWidthPx = BookshelfSettingsDefaults.MaxGridCoverWidth.toPx()
            listCardHeightPx = BookshelfSettingsDefaults.ListCardHeight.toPx()
            compactListCardHeightPx = BookshelfSettingsDefaults.CompactListCardHeight.toPx()
            listRowGapPx = BookshelfSettingsDefaults.ListRowGap.toPx()
            compactListRowGapPx = BookshelfSettingsDefaults.CompactListRowGap.toPx()
            dp1 = 1.dp.toPx()
        }
    }
}

@Composable
private fun rememberPreviewPalette(): PreviewPalette {
    val colors = MaterialTheme.colorScheme
    return remember(colors) {
        PreviewPalette(
            coverContainers = listOf(
                colors.primaryContainer,
                colors.secondaryContainer,
                colors.tertiaryContainer,
            ),
            coverAccents = listOf(
                colors.onPrimaryContainer,
                colors.onSecondaryContainer,
                colors.onTertiaryContainer,
            ),
            listCardColor = colors.surfaceBright,
            paperColor = colors.surfaceBright,
            paperEdgeBorder = colors.outlineVariant.copy(alpha = 0.65f),
            spineShade = colors.scrim.copy(alpha = 0.14f),
            spineHighlight = colors.surfaceBright.copy(alpha = 0.28f),
            titlePrimary = colors.onSurface.copy(alpha = 0.76f),
            titleSecondary = colors.onSurface.copy(alpha = 0.50f),
            authorColor = colors.onSurfaceVariant.copy(alpha = 0.44f),
            descColor = colors.onSurfaceVariant.copy(alpha = 0.28f),
            progressColor = colors.primary,
            progressInverseColor = colors.inversePrimary,
            progressTrackColor = colors.surfaceContainerHighest,
            flatProgressTrackColor = colors.onSurface.copy(alpha = 0.12f),
            progressBarOverlayTrack = colors.scrim.copy(alpha = 0.36f),
            badgeBg = colors.inverseSurface.copy(alpha = 0.82f),
            badgeFg = colors.inverseOnSurface,
            pillContainer = colors.primaryContainer.copy(alpha = 0.90f),
            pillContent = colors.onPrimaryContainer,
            seriesContainer = colors.secondaryContainer.copy(alpha = 0.72f),
            seriesContent = colors.onSecondaryContainer.copy(alpha = 0.55f),
        )
    }
}

@Composable
private fun BookshelfPreviewHero(
    viewMode: BookshelfViewMode,
    roamCanvasMode: BookshelfRoamCanvasMode,
    listDensity: BookshelfListDensity,
    listStyle: BookshelfListStyle,
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    gridProgressStyle: BookshelfGridProgressStyle,
    listProgressStyle: BookshelfListProgressStyle,
    showImportOriginBadge: Boolean,
    onSelectViewMode: (BookshelfViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BookshelfSettingsDefaults.HeroModeGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = BookshelfSettingsDefaults.StageShape,
            color = MaterialTheme.colorScheme.canvasContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                    shape = BookshelfSettingsDefaults.StageShape,
                )
                .clearAndSetSemantics { },
        ) {
            BookshelfPreviewCanvas(
                viewMode = viewMode,
                roamCanvasMode = roamCanvasMode,
                listDensity = listDensity,
                listStyle = listStyle,
                gridColumnsProvider = gridColumnsProvider,
                gridTitleDisplay = gridTitleDisplay,
                skeuomorphicCover = skeuomorphicCover,
                gridProgressStyle = gridProgressStyle,
                listProgressStyle = listProgressStyle,
                showImportOriginBadge = showImportOriginBadge,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(BookshelfSettingsDefaults.StagePadding)
                    .height(BookshelfSettingsDefaults.PreviewStageContentHeight),
            )
        }

        ButtonGroup(
            items = BookshelfViewMode.entries,
            selectedItem = viewMode,
            onItemSelected = onSelectViewMode,
            itemLabel = { stringResource(it.labelRes) },
            itemIcon = { it.icon },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BookshelfPreviewCanvas(
    viewMode: BookshelfViewMode,
    roamCanvasMode: BookshelfRoamCanvasMode,
    listDensity: BookshelfListDensity,
    listStyle: BookshelfListStyle,
    gridColumnsProvider: () -> Int,
    gridTitleDisplay: BookshelfGridTitleDisplay,
    skeuomorphicCover: Boolean,
    gridProgressStyle: BookshelfGridProgressStyle,
    listProgressStyle: BookshelfListProgressStyle,
    showImportOriginBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = rememberPreviewPalette()
    val modeTransitionSpec = remember {
        tween<Float>(
            durationMillis = BookshelfSettingsDefaults.ModeTransitionDurationMs,
            easing = MotionTokens.M3EmphasizedEasing,
        )
    }
    val gridVisState = animateFloatAsState(
        targetValue = if (viewMode == BookshelfViewMode.Grid) 1f else 0f,
        animationSpec = modeTransitionSpec,
        label = "preview_grid_vis",
    )
    val listVisState = animateFloatAsState(
        targetValue = if (viewMode == BookshelfViewMode.List) 1f else 0f,
        animationSpec = modeTransitionSpec,
        label = "preview_list_vis",
    )
    val roamVisState = animateFloatAsState(
        targetValue = if (viewMode == BookshelfViewMode.Roam) 1f else 0f,
        animationSpec = modeTransitionSpec,
        label = "preview_roam_vis",
    )
    val roamFiniteState = animateFloatAsState(
        targetValue = if (roamCanvasMode == BookshelfRoamCanvasMode.Finite) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_roam_finite",
    )
    val skeuomorphicState = animateFloatAsState(
        targetValue = if (skeuomorphicCover) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_skeuomorphic_progress",
    )
    val listCompactState = animateFloatAsState(
        targetValue = if (listDensity == BookshelfListDensity.Compact) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_compact",
    )
    val listCardSurfaceAlphaState = animateFloatAsState(
        targetValue = if (listStyle == BookshelfListStyle.Card) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_card_surface_alpha",
    )
    val gridRingAlphaState = animateFloatAsState(
        targetValue = if (gridProgressStyle == BookshelfGridProgressStyle.Ring) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_grid_progress_ring_alpha",
    )
    val gridBarAlphaState = animateFloatAsState(
        targetValue = if (gridProgressStyle == BookshelfGridProgressStyle.BottomBar) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_grid_progress_bar_alpha",
    )
    val gridBadgeAlphaState = animateFloatAsState(
        targetValue = if (gridProgressStyle == BookshelfGridProgressStyle.Badge) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_grid_progress_badge_alpha",
    )
    val listBarAlphaState = animateFloatAsState(
        targetValue = if (listProgressStyle == BookshelfListProgressStyle.LinearBar) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_progress_bar_alpha",
    )
    val listRingAlphaState = animateFloatAsState(
        targetValue = if (listProgressStyle == BookshelfListProgressStyle.Ring) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_progress_ring_alpha",
    )
    val listBadgeAlphaState = animateFloatAsState(
        targetValue = if (listProgressStyle == BookshelfListProgressStyle.Badge) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_list_progress_badge_alpha",
    )
    val badgeAlphaState = animateFloatAsState(
        targetValue = if (showImportOriginBadge) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_badge_alpha",
    )
    val titleLinesState = animateFloatAsState(
        targetValue = when (gridTitleDisplay) {
            BookshelfGridTitleDisplay.CoverOnly -> 0f
            BookshelfGridTitleDisplay.SingleLine -> 1f
            BookshelfGridTitleDisplay.TwoLines -> 2f
        },
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "preview_title_lines",
    )

    Spacer(
        modifier = modifier.drawWithCache {
            val cache = PreviewDrawCache(this)
            val slideDistance = size.width * BookshelfSettingsDefaults.ModeSlideDistanceRatio

            onDrawBehind {
                val resolvedColumns = resolvePreviewColumns(gridColumnsProvider())
                clipRect {
                    drawPreviewModeLayers(
                        cache = cache,
                        palette = palette,
                        slideDistance = slideDistance,
                        gridVis = gridVisState.value.coerceIn(0f, 1f),
                        listVis = listVisState.value.coerceIn(0f, 1f),
                        roamVis = roamVisState.value.coerceIn(0f, 1f),
                        roamFinite = roamFiniteState.value.coerceIn(0f, 1f),
                        resolvedColumns = resolvedColumns,
                        titleLines = titleLinesState.value.coerceIn(0f, 2f),
                        skeuomorphic = skeuomorphicState.value.coerceIn(0f, 1f),
                        listCompact = listCompactState.value.coerceIn(0f, 1f),
                        listCardSurfaceAlpha = listCardSurfaceAlphaState.value.coerceIn(0f, 1f),
                        gridRingAlpha = gridRingAlphaState.value.coerceIn(0f, 1f),
                        gridBarAlpha = gridBarAlphaState.value.coerceIn(0f, 1f),
                        gridBadgeAlpha = gridBadgeAlphaState.value.coerceIn(0f, 1f),
                        listBarAlpha = listBarAlphaState.value.coerceIn(0f, 1f),
                        listRingAlpha = listRingAlphaState.value.coerceIn(0f, 1f),
                        listBadgeAlpha = listBadgeAlphaState.value.coerceIn(0f, 1f),
                        originBadgeAlpha = badgeAlphaState.value.coerceIn(0f, 1f),
                    )
                }
            }
        },
    )
}

private fun resolvePreviewColumns(rawColumns: Int): Int = if (rawColumns <= 0) {
    BookshelfSettingsDefaults.AdaptivePreviewColumns
} else {
    rawColumns.coerceIn(
        BookshelfSettings.MIN_GRID_COLUMNS,
        BookshelfSettings.MAX_GRID_COLUMNS,
    )
}

@Suppress("LongParameterList")
private fun DrawScope.drawPreviewModeLayers(
    cache: PreviewDrawCache,
    palette: PreviewPalette,
    slideDistance: Float,
    gridVis: Float,
    listVis: Float,
    roamVis: Float,
    roamFinite: Float,
    resolvedColumns: Int,
    titleLines: Float,
    skeuomorphic: Float,
    listCompact: Float,
    listCardSurfaceAlpha: Float,
    gridRingAlpha: Float,
    gridBarAlpha: Float,
    gridBadgeAlpha: Float,
    listBarAlpha: Float,
    listRingAlpha: Float,
    listBadgeAlpha: Float,
    originBadgeAlpha: Float,
) {
    if (gridVis > BookshelfSettingsDefaults.AlphaEpsilon) {
        drawModeTransitionLayer(
            visibility = gridVis,
            offsetX = -slideDistance * (1f - gridVis),
        ) {
            drawGridPreview(
                cache = cache,
                palette = palette,
                columns = resolvedColumns,
                titleLines = titleLines,
                skeuomorphic = skeuomorphic,
                ringAlpha = gridRingAlpha,
                bottomBarAlpha = gridBarAlpha,
                progressBadgeAlpha = gridBadgeAlpha,
                originBadgeAlpha = originBadgeAlpha,
                layerAlpha = gridVis,
            )
        }
    }

    if (listVis > BookshelfSettingsDefaults.AlphaEpsilon) {
        drawModeTransitionLayer(
            visibility = listVis,
            offsetX = 0f,
        ) {
            drawListPreview(
                cache = cache,
                palette = palette,
                listCompact = listCompact,
                listCardSurfaceAlpha = listCardSurfaceAlpha,
                skeuomorphic = skeuomorphic,
                ringAlpha = listRingAlpha,
                linearBarAlpha = listBarAlpha,
                progressBadgeAlpha = listBadgeAlpha,
                originBadgeAlpha = originBadgeAlpha,
                layerAlpha = listVis,
            )
        }
    }

    if (roamVis > BookshelfSettingsDefaults.AlphaEpsilon) {
        drawModeTransitionLayer(
            visibility = roamVis,
            offsetX = slideDistance * (1f - roamVis),
        ) {
            drawRoamPreview(
                cache = cache,
                palette = palette,
                skeuomorphic = skeuomorphic,
                finiteProgress = roamFinite,
                layerAlpha = roamVis,
            )
        }
    }
}

private inline fun DrawScope.drawModeTransitionLayer(
    visibility: Float,
    offsetX: Float,
    drawContent: DrawScope.() -> Unit,
) {
    if (visibility >= 1f - BookshelfSettingsDefaults.AlphaEpsilon) {
        drawContent()
        return
    }
    val scale = lerp(BookshelfSettingsDefaults.ModeTransitionMinScale, 1f, visibility)
    withTransform({
        translate(left = offsetX)
        scale(scaleX = scale, scaleY = scale, pivot = center)
    }) {
        drawContent()
    }
}

private fun DrawScope.drawRoamPreview(
    cache: PreviewDrawCache,
    palette: PreviewPalette,
    skeuomorphic: Float,
    finiteProgress: Float,
    layerAlpha: Float,
) {
    val dp1 = cache.dp1
    val frameInsetX = lerp(0f, size.width * 0.12f, finiteProgress)
    val frameInsetY = lerp(0f, size.height * 0.08f, finiteProgress)
    val frameLeft = frameInsetX
    val frameTop = frameInsetY
    val frameWidth = (size.width - frameInsetX * 2f).coerceAtLeast(1f)
    val frameHeight = (size.height - frameInsetY * 2f).coerceAtLeast(1f)
    val frameRadius = CornerRadius(14f * dp1, 14f * dp1)

    if (finiteProgress > BookshelfSettingsDefaults.AlphaEpsilon) {
        drawRoundRect(
            color = palette.listCardColor.scaleAlpha(0.55f * finiteProgress * layerAlpha),
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameWidth, frameHeight),
            cornerRadius = frameRadius,
        )
    }

    val dotStep = 18f * dp1
    val dotColor = palette.authorColor.scaleAlpha(0.24f * layerAlpha)
    clipRect(
        left = frameLeft,
        top = frameTop,
        right = frameLeft + frameWidth,
        bottom = frameTop + frameHeight,
    ) {
        var dy = dotStep * 0.6f
        while (dy < size.height) {
            var dx = dotStep * 0.6f
            while (dx < size.width) {
                drawCircle(color = dotColor, radius = 0.9f * dp1, center = Offset(dx, dy))
                dx += dotStep
            }
            dy += dotStep
        }
    }

    val baseWidth = minOf(size.width * 0.21f, 54f * dp1) * lerp(1f, 0.78f, finiteProgress)
    // (centerXFrac, centerYFrac, scale, rotationDeg, paletteIndex)
    val slots = arrayOf(
        floatArrayOf(0.14f, 0.24f, 0.86f, -3.4f, 0f),
        floatArrayOf(0.38f, 0.19f, 1.06f, 2.2f, 1f),
        floatArrayOf(0.67f, 0.22f, 0.84f, -2.6f, 2f),
        floatArrayOf(0.89f, 0.30f, 0.96f, 3.1f, 3f),
        floatArrayOf(0.24f, 0.78f, 1.12f, 1.6f, 2f),
        floatArrayOf(0.55f, 0.72f, 0.98f, -2.1f, 0f),
        floatArrayOf(0.84f, 0.82f, 0.82f, 3.6f, 1f),
    )

    val gatherScaleX = lerp(1f, 0.66f, finiteProgress)
    val gatherScaleY = lerp(1f, 0.68f, finiteProgress)
    for (spec in slots) {
        val w = baseWidth * spec[2]
        val h = w / BookshelfSettingsDefaults.CoverAspectRatio
        val xFrac = 0.5f + (spec[0] - 0.5f) * gatherScaleX
        val yFrac = 0.5f + (spec[1] - 0.5f) * gatherScaleY
        val cx = size.width * xFrac
        val cy = size.height * yFrac
        val paletteIndex = spec[4].toInt() % palette.coverContainers.size
        withTransform({
            rotate(degrees = spec[3], pivot = Offset(cx, cy))
        }) {
            drawPreviewBookCover(
                cache = cache,
                topLeft = Offset(cx - w * 0.5f, cy - h * 0.5f),
                coverSize = Size(w, h),
                containerColor = palette.coverContainers[paletteIndex],
                accentColor = palette.coverAccents[paletteIndex],
                palette = palette,
                skeuomorphic = skeuomorphic,
                badgeAlpha = 0f,
                isCloudOrigin = false,
                compactBadge = true,
                layerAlpha = layerAlpha,
            )
        }
    }

    if (finiteProgress > BookshelfSettingsDefaults.AlphaEpsilon) {
        drawRoundRect(
            color = palette.paperEdgeBorder.scaleAlpha(0.9f * finiteProgress * layerAlpha),
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameWidth, frameHeight),
            cornerRadius = frameRadius,
            style = cache.phoneOutlineStroke,
        )
    }
}

private fun DrawScope.drawGridPreview(
    cache: PreviewDrawCache,
    palette: PreviewPalette,
    columns: Int,
    titleLines: Float,
    skeuomorphic: Float,
    ringAlpha: Float,
    bottomBarAlpha: Float,
    progressBadgeAlpha: Float,
    originBadgeAlpha: Float,
    layerAlpha: Float,
) {
    val dp1 = cache.dp1
    val isDense = columns >= 5
    val spacingPx = when {
        columns >= 5 -> 6f * dp1
        columns == 4 -> 8f * dp1
        else -> 10f * dp1
    }
    val maxRowWidthPx = cache.maxBookWidthPx * columns + spacingPx * (columns - 1)
    val rowWidthPx = minOf(size.width, maxRowWidthPx)
    val startX = (size.width - rowWidthPx) / 2f
    val bookWidthPx = ((rowWidthPx - spacingPx * (columns - 1)) / columns).coerceAtLeast(1f)
    val coverHeightPx = bookWidthPx / BookshelfSettingsDefaults.CoverAspectRatio

    val titleBlockProgress = titleLines.coerceIn(0f, 1f)
    val coverOnlyFactor = (1f - titleBlockProgress).coerceIn(0f, 1f)
    val secondLineProgress = (titleLines - 1f).coerceIn(0f, 1f)
    val titleTopGapPx = (if (isDense) 4f else 6f) * dp1
    val lineGapPx = (if (isDense) 3f else 4f) * dp1
    val titleBarHeightPx = (if (isDense) 4f else 5f) * dp1
    val authorBarHeightPx = (if (isDense) 3f else 4f) * dp1
    val ringSizePx = (if (isDense) 8f else 10f) * dp1
    val subtitleRowHeightPx = maxOf(authorBarHeightPx, ringSizePx)

    val textBlockHeightPx = titleBlockProgress * (
        titleTopGapPx + titleBarHeightPx + lineGapPx + subtitleRowHeightPx
        ) + secondLineProgress * (lineGapPx + titleBarHeightPx)
    val topY = ((size.height - (coverHeightPx + textBlockHeightPx)) / 2f).coerceAtLeast(0f)

    val textAlpha = titleBlockProgress * layerAlpha
    val secondAlpha = secondLineProgress * layerAlpha
    val gridRingAlpha = ringAlpha * textAlpha
    val coverBottomBarAlpha = bottomBarAlpha * layerAlpha
    val coverBadgeAlpha = progressBadgeAlpha * layerAlpha
    val coverRingAlpha = ringAlpha * coverOnlyFactor * layerAlpha
    val scaledOriginBadgeAlpha = originBadgeAlpha * layerAlpha
    val innerWidth = (bookWidthPx - dp1 * 2f).coerceAtLeast(0f)

    for (index in 0 until columns) {
        val bookLeft = startX + index * (bookWidthPx + spacingPx)
        val paletteIndex = index % palette.coverContainers.size
        val progress = PREVIEW_GRID_PROGRESS[index % PREVIEW_GRID_PROGRESS.size]
        drawPreviewBookCover(
            cache = cache,
            topLeft = Offset(bookLeft, topY),
            coverSize = Size(bookWidthPx, coverHeightPx),
            containerColor = palette.coverContainers[paletteIndex],
            accentColor = palette.coverAccents[paletteIndex],
            palette = palette,
            skeuomorphic = skeuomorphic,
            badgeAlpha = scaledOriginBadgeAlpha,
            isCloudOrigin = index % 2 == 0,
            compactBadge = isDense,
            layerAlpha = layerAlpha,
            progress = progress,
            coverBottomBarAlpha = coverBottomBarAlpha,
            coverBadgeAlpha = coverBadgeAlpha,
            coverRingAlpha = coverRingAlpha,
        )

        if (textAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            var cursorY = topY + coverHeightPx + titleTopGapPx * titleBlockProgress
            drawPill(
                color = palette.titlePrimary.scaleAlpha(textAlpha),
                left = bookLeft + dp1,
                top = cursorY,
                width = innerWidth * 0.86f,
                height = titleBarHeightPx,
            )
            cursorY += titleBarHeightPx + lineGapPx

            if (secondAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                drawPill(
                    color = palette.titleSecondary.scaleAlpha(secondAlpha),
                    left = bookLeft + dp1,
                    top = cursorY,
                    width = innerWidth * 0.58f,
                    height = titleBarHeightPx,
                )
                cursorY += (titleBarHeightPx + lineGapPx) * secondLineProgress
            }

            drawPill(
                color = palette.authorColor.scaleAlpha(textAlpha),
                left = bookLeft + dp1,
                top = cursorY + (subtitleRowHeightPx - authorBarHeightPx) / 2f,
                width = innerWidth * 0.52f,
                height = authorBarHeightPx,
            )

            if (gridRingAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
                drawPreviewProgressRing(
                    topLeft = Offset(
                        bookLeft + bookWidthPx - dp1 - ringSizePx,
                        cursorY + (subtitleRowHeightPx - ringSizePx) / 2f,
                    ),
                    ringSizePx = ringSizePx,
                    progress = progress,
                    trackColor = palette.progressTrackColor.scaleAlpha(gridRingAlpha),
                    fillColor = palette.progressColor.scaleAlpha(gridRingAlpha),
                    trackStroke = cache.gridRingTrackStroke,
                    fillStroke = cache.gridRingFillStroke,
                )
            }
        }
    }
}

private fun DrawScope.drawListPreview(
    cache: PreviewDrawCache,
    palette: PreviewPalette,
    listCompact: Float,
    listCardSurfaceAlpha: Float,
    skeuomorphic: Float,
    ringAlpha: Float,
    linearBarAlpha: Float,
    progressBadgeAlpha: Float,
    originBadgeAlpha: Float,
    layerAlpha: Float,
) {
    val dp1 = cache.dp1
    val cardHeightPx = lerp(cache.listCardHeightPx, cache.compactListCardHeightPx, listCompact)
    val cardGapPx = lerp(cache.listRowGapPx, cache.compactListRowGapPx, listCompact)
    val cardCornerRadius = CornerRadius(12f * dp1)
    val cardInnerPadPx = lerp(6f, 5f, listCompact) * dp1
    val flatInnerPadPx = lerp(2.5f, 2f, listCompact) * dp1
    val innerPadPx = lerp(flatInnerPadPx, cardInnerPadPx, listCardSurfaceAlpha)
    val coverGapPx = lerp(10f, 8f, listCompact) * dp1
    val visibleCount = lerp(3f, 4f, listCompact)
    val startY = ((size.height - (cardHeightPx * visibleCount + cardGapPx * (visibleCount - 1f))) / 2f)
        .coerceAtLeast(0f)

    val cardCoverHeightPx = (cardHeightPx - cardInnerPadPx * 2f).coerceAtLeast(1f)
    val coverHeightPx = lerp(cardHeightPx, cardCoverHeightPx, listCardSurfaceAlpha)
    val coverWidthPx = coverHeightPx * BookshelfSettingsDefaults.CoverAspectRatio
    val textLeftPx = innerPadPx + coverWidthPx + coverGapPx
    val textWidthPx = (size.width - textLeftPx - innerPadPx - 4f * dp1).coerceAtLeast(0f)
    val titleHeightPx = lerp(6f, 5f, listCompact) * dp1
    val authorHeightPx = lerp(4f, 3.5f, listCompact) * dp1
    val descHeightPx = 3f * dp1
    val lineGapPx = lerp(4.5f, 3.5f, listCompact) * dp1
    val progressHeightPx = 3.5f * dp1
    val verticalEdgeInsetPx = lerp(3f, 2f, listCompact) * dp1
    val progressTrackColor = androidx.compose.ui.graphics.lerp(
        palette.flatProgressTrackColor,
        palette.progressTrackColor,
        listCardSurfaceAlpha,
    )

    for (index in PREVIEW_LIST_PROGRESS.indices) {
        val rowAlpha = if (index < 3) layerAlpha else listCompact * layerAlpha
        if (rowAlpha <= BookshelfSettingsDefaults.AlphaEpsilon) continue
        val cardTop = startY + index * (cardHeightPx + cardGapPx)
        val surfaceAlpha = listCardSurfaceAlpha * rowAlpha
        if (surfaceAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            drawRoundRect(
                color = palette.listCardColor.scaleAlpha(surfaceAlpha),
                topLeft = Offset(0f, cardTop),
                size = Size(size.width, cardHeightPx),
                cornerRadius = cardCornerRadius,
            )
        }

        val paletteIndex = index % palette.coverContainers.size
        val coverTop = cardTop + (cardHeightPx - coverHeightPx) / 2f
        drawPreviewBookCover(
            cache = cache,
            topLeft = Offset(innerPadPx, coverTop),
            coverSize = Size(coverWidthPx, coverHeightPx),
            containerColor = palette.coverContainers[paletteIndex],
            accentColor = palette.coverAccents[paletteIndex],
            palette = palette,
            skeuomorphic = skeuomorphic,
            badgeAlpha = originBadgeAlpha * rowAlpha,
            isCloudOrigin = index % 2 == 0,
            compactBadge = true,
            layerAlpha = rowAlpha,
        )

        val titleY = coverTop + verticalEdgeInsetPx
        drawPill(
            color = palette.titlePrimary.scaleAlpha(rowAlpha),
            left = textLeftPx,
            top = titleY,
            width = textWidthPx * PREVIEW_LIST_TITLE_FRACTIONS[index],
            height = titleHeightPx,
        )
        val authorY = titleY + titleHeightPx + lineGapPx
        drawPill(
            color = palette.authorColor.scaleAlpha(rowAlpha),
            left = textLeftPx,
            top = authorY,
            width = textWidthPx * PREVIEW_LIST_AUTHOR_FRACTIONS[index],
            height = authorHeightPx,
        )

        val descAlpha = (1f - listCompact) * rowAlpha
        if (descAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            drawPill(
                color = palette.descColor.scaleAlpha(descAlpha),
                left = textLeftPx,
                top = authorY + authorHeightPx + lineGapPx,
                width = textWidthPx * PREVIEW_LIST_DESC_FRACTIONS[index],
                height = descHeightPx,
            )
        }

        val progress = PREVIEW_LIST_PROGRESS[index]
        val bottomAnchorY = coverTop + coverHeightPx - verticalEdgeInsetPx
        val textRightPx = textLeftPx + textWidthPx
        val hasSeries = index % 2 == 0
        val seriesH = lerp(6.5f, 5.5f, listCompact) * dp1
        val seriesTop = bottomAnchorY - seriesH

        if (hasSeries) {
            val seriesW = textWidthPx * if (index == 0) 0.34f else 0.26f
            drawPill(palette.seriesContainer.scaleAlpha(rowAlpha), textLeftPx, seriesTop, seriesW, seriesH)
            val innerH = 2.5f * dp1
            drawPill(
                color = palette.seriesContent.scaleAlpha(rowAlpha),
                left = textLeftPx + 4f * dp1,
                top = seriesTop + (seriesH - innerH) / 2f,
                width = (seriesW - 8f * dp1).coerceAtLeast(4f * dp1),
                height = innerH,
            )
        }

        val rowBarAlpha = linearBarAlpha * rowAlpha
        if (rowBarAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val seriesOffset = if (hasSeries) seriesH + lerp(3f, 2.5f, listCompact) * dp1 else 0f
            val barY = bottomAnchorY - seriesOffset - progressHeightPx
            val labelWidth = 18f * dp1
            val labelGap = 6f * dp1
            val barWidth = (textWidthPx - labelWidth - labelGap).coerceAtLeast(12f * dp1)
            val fillColor = palette.progressColor.scaleAlpha(rowBarAlpha)
            drawPill(progressTrackColor.scaleAlpha(rowBarAlpha), textLeftPx, barY, barWidth, progressHeightPx)
            drawPill(fillColor, textLeftPx, barY, barWidth * progress, progressHeightPx)
            drawPill(fillColor, textLeftPx + barWidth + labelGap, barY, labelWidth, progressHeightPx)
        }

        val rowRingAlpha = ringAlpha * rowAlpha
        if (rowRingAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val ringSizePx = 8.5f * dp1
            val textBarW = 18f * dp1
            val textBarH = 3.5f * dp1
            val gapPx = 4f * dp1
            val totalW = ringSizePx + gapPx + textBarW
            val ringLeft = textRightPx - totalW
            val rowCenterY = bottomAnchorY - maxOf(seriesH, ringSizePx) / 2f
            val ringTop = rowCenterY - ringSizePx / 2f
            val fillColor = palette.progressColor.scaleAlpha(rowRingAlpha)
            drawPreviewProgressRing(
                topLeft = Offset(ringLeft, ringTop),
                ringSizePx = ringSizePx,
                progress = progress,
                trackColor = progressTrackColor.scaleAlpha(rowRingAlpha),
                fillColor = fillColor,
                trackStroke = cache.listRingTrackStroke,
                fillStroke = cache.listRingFillStroke,
            )
            drawPill(
                color = fillColor,
                left = ringLeft + ringSizePx + gapPx,
                top = rowCenterY - textBarH / 2f,
                width = textBarW,
                height = textBarH,
            )
        }

        val rowPillAlpha = progressBadgeAlpha * rowAlpha
        if (rowPillAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
            val pillW = 24f * dp1
            val pillH = lerp(8.5f, 7.5f, listCompact) * dp1
            val pillLeft = textRightPx - pillW
            val pillTop = bottomAnchorY - pillH
            drawPill(palette.pillContainer.scaleAlpha(rowPillAlpha), pillLeft, pillTop, pillW, pillH)
            val innerH = 3f * dp1
            drawPill(
                color = palette.pillContent.scaleAlpha(rowPillAlpha),
                left = pillLeft + 5f * dp1,
                top = pillTop + (pillH - innerH) / 2f,
                width = pillW - 10f * dp1,
                height = innerH,
            )
        }
    }
}

private fun DrawScope.drawPreviewProgressRing(
    topLeft: Offset,
    ringSizePx: Float,
    progress: Float,
    trackColor: Color,
    fillColor: Color,
    trackStroke: Stroke,
    fillStroke: Stroke,
) {
    val strokeW = trackStroke.width
    val arcInset = strokeW / 2f
    val arcDim = (ringSizePx - strokeW).coerceAtLeast(1f)
    val arcSize = Size(arcDim, arcDim)
    val arcTopLeft = Offset(topLeft.x + arcInset, topLeft.y + arcInset)
    drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = trackStroke,
    )
    drawArc(
        color = fillColor,
        startAngle = -90f,
        sweepAngle = 360f * progress,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = fillStroke,
    )
}

private fun DrawScope.drawPreviewBookCover(
    cache: PreviewDrawCache,
    topLeft: Offset,
    coverSize: Size,
    containerColor: Color,
    accentColor: Color,
    palette: PreviewPalette,
    skeuomorphic: Float,
    badgeAlpha: Float,
    isCloudOrigin: Boolean,
    compactBadge: Boolean,
    layerAlpha: Float,
    progress: Float = 0f,
    coverBottomBarAlpha: Float = 0f,
    coverBadgeAlpha: Float = 0f,
    coverRingAlpha: Float = 0f,
) {
    val dp1 = cache.dp1
    val cornerRadius = CornerRadius(lerp(6f, 3f, skeuomorphic) * dp1)
    val pageThicknessPx = 2.5f * dp1 * skeuomorphic

    if (pageThicknessPx > 0.25f) {
        val blockSize = Size(
            (coverSize.width - pageThicknessPx).coerceAtLeast(0f),
            (coverSize.height - pageThicknessPx).coerceAtLeast(0f),
        )
        val blockTopLeft = Offset(topLeft.x + pageThicknessPx, topLeft.y + pageThicknessPx)
        drawRoundRect(
            color = palette.paperColor.scaleAlpha(layerAlpha),
            topLeft = blockTopLeft,
            size = blockSize,
            cornerRadius = cornerRadius,
        )
        drawRoundRect(
            color = palette.paperEdgeBorder.scaleAlpha(layerAlpha),
            topLeft = blockTopLeft,
            size = blockSize,
            cornerRadius = cornerRadius,
            style = cache.paperBorderStroke,
        )
    }

    val faceWidth = (coverSize.width - pageThicknessPx).coerceAtLeast(1f)
    val faceHeight = (coverSize.height - pageThicknessPx).coerceAtLeast(1f)
    drawRoundRect(
        color = containerColor.scaleAlpha(layerAlpha),
        topLeft = topLeft,
        size = Size(faceWidth, faceHeight),
        cornerRadius = cornerRadius,
    )

    val drawSpine = skeuomorphic > BookshelfSettingsDefaults.AlphaEpsilon
    val drawBottomBar = coverBottomBarAlpha > BookshelfSettingsDefaults.AlphaEpsilon
    if (drawSpine || drawBottomBar) {
        clipRect(
            left = topLeft.x,
            top = topLeft.y,
            right = topLeft.x + faceWidth,
            bottom = topLeft.y + faceHeight,
        ) {
            if (drawSpine) {
                val spineAlpha = skeuomorphic * layerAlpha
                val creaseX = (faceWidth * 0.10f).coerceIn(2f * dp1, 6f * dp1)
                drawRect(
                    color = palette.spineShade.scaleAlpha(spineAlpha),
                    topLeft = topLeft,
                    size = Size(creaseX, faceHeight),
                )
                drawLine(
                    color = palette.spineHighlight.scaleAlpha(spineAlpha),
                    start = Offset(topLeft.x + creaseX, topLeft.y),
                    end = Offset(topLeft.x + creaseX, topLeft.y + faceHeight),
                    strokeWidth = dp1,
                )
            }
            if (drawBottomBar) {
                val barH = (if (compactBadge) 2.5f else 3f) * dp1
                val barTop = topLeft.y + faceHeight - barH
                drawRect(
                    color = palette.progressBarOverlayTrack.scaleAlpha(coverBottomBarAlpha),
                    topLeft = Offset(topLeft.x, barTop),
                    size = Size(faceWidth, barH),
                )
                drawRect(
                    color = palette.progressColor.scaleAlpha(coverBottomBarAlpha),
                    topLeft = Offset(topLeft.x, barTop),
                    size = Size(faceWidth * progress, barH),
                )
            }
        }
    }

    val padStart = lerp(6f, 8f, skeuomorphic) * dp1
    val padTop = 7f * dp1
    val decorWidth = (faceWidth - padStart - 6f * dp1).coerceAtLeast(0f)
    if (decorWidth > 4f * dp1) {
        val line1H = 3.5f * dp1
        drawPill(
            color = accentColor.scaleAlpha(0.45f * layerAlpha),
            left = topLeft.x + padStart,
            top = topLeft.y + padTop,
            width = decorWidth * 0.70f,
            height = line1H,
        )
        drawPill(
            color = accentColor.scaleAlpha(0.25f * layerAlpha),
            left = topLeft.x + padStart,
            top = topLeft.y + padTop + line1H + 3f * dp1,
            width = decorWidth * 0.45f,
            height = 2.5f * dp1,
        )
    }

    val marginPx = (if (compactBadge) 3f else 4f) * dp1

    if (coverBadgeAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val pillW = (if (compactBadge) 16f else 21f) * dp1
        val pillH = (if (compactBadge) 8f else 10f) * dp1
        val pillLeft = topLeft.x + marginPx
        val pillTop = topLeft.y + faceHeight - marginPx - pillH
        drawPill(palette.badgeBg.scaleAlpha(coverBadgeAlpha), pillLeft, pillTop, pillW, pillH)
        val innerH = 2.5f * dp1
        val innerPad = 3.5f * dp1
        drawPill(
            color = palette.badgeFg.scaleAlpha(coverBadgeAlpha),
            left = pillLeft + innerPad,
            top = pillTop + (pillH - innerH) / 2f,
            width = (pillW - innerPad * 2f).coerceAtLeast(2f),
            height = innerH,
        )
    }

    if (coverRingAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val holderSize = (if (compactBadge) 11f else 14f) * dp1
        val ringCenter = Offset(
            topLeft.x + marginPx + holderSize / 2f,
            topLeft.y + faceHeight - marginPx - holderSize / 2f,
        )
        drawCircle(
            color = palette.badgeBg.scaleAlpha(coverRingAlpha),
            radius = holderSize / 2f,
            center = ringCenter,
        )
        val ringSize = holderSize * 0.64f
        drawPreviewProgressRing(
            topLeft = Offset(ringCenter.x - ringSize / 2f, ringCenter.y - ringSize / 2f),
            ringSizePx = ringSize,
            progress = progress,
            trackColor = palette.badgeFg.scaleAlpha(0.28f * coverRingAlpha),
            fillColor = palette.progressInverseColor.scaleAlpha(coverRingAlpha),
            trackStroke = cache.coverRingTrackStroke,
            fillStroke = cache.coverRingFillStroke,
        )
    }

    if (badgeAlpha > BookshelfSettingsDefaults.AlphaEpsilon) {
        val badgeSizePx = (if (compactBadge) 11f else 14f) * dp1
        val bottomLiftPx = (if (compactBadge) 2f else 3f) * dp1 * coverBottomBarAlpha
        val badgeCenter = Offset(
            topLeft.x + faceWidth - marginPx - badgeSizePx / 2f,
            topLeft.y + faceHeight - marginPx - bottomLiftPx - badgeSizePx / 2f,
        )
        drawCircle(
            color = palette.badgeBg.scaleAlpha(badgeAlpha),
            radius = badgeSizePx / 2f,
            center = badgeCenter,
        )
        val fgColor = palette.badgeFg.scaleAlpha(badgeAlpha)
        if (isCloudOrigin) {
            val r = badgeSizePx * 0.16f
            drawCircle(color = fgColor, radius = r, center = Offset(badgeCenter.x - r * 0.8f, badgeCenter.y + r * 0.25f))
            drawCircle(color = fgColor, radius = r * 1.15f, center = Offset(badgeCenter.x, badgeCenter.y - r * 0.25f))
            drawCircle(color = fgColor, radius = r * 0.9f, center = Offset(badgeCenter.x + r * 0.9f, badgeCenter.y + r * 0.3f))
            drawPill(fgColor, badgeCenter.x - r * 1.55f, badgeCenter.y + r * 0.1f, r * 3.1f, r * 1.1f)
        } else {
            val phoneW = badgeSizePx * 0.34f
            val phoneH = badgeSizePx * 0.50f
            drawRoundRect(
                color = fgColor,
                topLeft = Offset(badgeCenter.x - phoneW / 2f, badgeCenter.y - phoneH / 2f),
                size = Size(phoneW, phoneH),
                cornerRadius = CornerRadius(dp1),
                style = cache.phoneOutlineStroke,
            )
        }
    }
}

private fun DrawScope.drawPill(
    color: Color,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
) {
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(height / 2f),
    )
}

private fun Color.scaleAlpha(factor: Float): Color =
    copy(alpha = (alpha * factor).coerceIn(0f, 1f))

// endregion

// region 4. 预览

@Preview(name = "Bookshelf Settings Grid Light", showBackground = true)
@Composable
private fun BookshelfSettingsGridPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(showCategoryCount = true),
            customCategories = listOf(Category(id = 1L, name = "在读"), Category(id = 2L, name = "轻小说")),
            onAction = {},
        )
    }
}

@Preview(name = "Bookshelf Settings List Light", showBackground = true)
@Composable
private fun BookshelfSettingsListPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(
                viewMode = BookshelfViewMode.List,
                listDensity = BookshelfListDensity.Compact,
                skeuomorphicCover = false,
                showCategoryCount = true,
            ),
            customCategories = listOf(Category(id = 1L, name = "在读")),
            onAction = {},
        )
    }
}

@Preview(
    name = "Bookshelf Settings Grid Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun BookshelfSettingsGridDarkPreview() {
    AperireTheme {
        BookshelfSettingsContent(
            settings = BookshelfSettings(
                gridColumns = 4,
                gridTitleDisplay = BookshelfGridTitleDisplay.TwoLines,
                showCategoryCount = true,
            ),
            onAction = {},
        )
    }
}

// endregion
