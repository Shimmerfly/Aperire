package com.dollchestra.aperire.ui.reader.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedControlsIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedPageThemeIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedTypographyIcon
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.AperireSliderPeekController
import com.dollchestra.aperire.ui.designsystem.kit.fadeDuringSliderPeek
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireDockScrollToTopController

enum class ReaderSettingsCategory(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Typography(R.string.reader_settings_cat_typography, AperireIcons.FormatSize),
    PageTheme(R.string.reader_settings_cat_page_theme, AperireIcons.AutoStories),
    Controls(R.string.reader_settings_cat_controls, AperireIcons.TouchApp)
}

enum class ReaderSettingsSubPage {
    DisabledCssFilters,
    CustomTapGrid,
    KeyboardShortcuts,
}

private sealed interface ReaderSettingsSheetPage {
    data object Main : ReaderSettingsSheetPage
    data class SubPage(val subPage: ReaderSettingsSubPage) : ReaderSettingsSheetPage
}

@Stable
class ReaderSettingsSheetState internal constructor(
    private val selectedCategoryState: MutableState<ReaderSettingsCategory>,
    val typographyListState: LazyListState,
    val pageThemeListState: LazyListState,
    val controlsListState: LazyListState,
) {
    constructor(
        initialCategory: ReaderSettingsCategory = ReaderSettingsCategory.Typography,
        typographyListState: LazyListState = LazyListState(),
        pageThemeListState: LazyListState = LazyListState(),
        controlsListState: LazyListState = LazyListState(),
    ) : this(
        selectedCategoryState = mutableStateOf(initialCategory),
        typographyListState = typographyListState,
        pageThemeListState = pageThemeListState,
        controlsListState = controlsListState,
    )

    var selectedCategory: ReaderSettingsCategory by selectedCategoryState

    fun listStateFor(category: ReaderSettingsCategory): LazyListState = when (category) {
        ReaderSettingsCategory.Typography -> typographyListState
        ReaderSettingsCategory.PageTheme -> pageThemeListState
        ReaderSettingsCategory.Controls -> controlsListState
    }
}

@Composable
fun rememberReaderSettingsSheetState(
    initialCategory: ReaderSettingsCategory = ReaderSettingsCategory.Typography,
): ReaderSettingsSheetState {
    val selectedCategoryState = rememberSaveable { mutableStateOf(initialCategory) }
    val typographyListState = rememberLazyListState()
    val pageThemeListState = rememberLazyListState()
    val controlsListState = rememberLazyListState()
    return remember(selectedCategoryState, typographyListState, pageThemeListState, controlsListState) {
        ReaderSettingsSheetState(
            selectedCategoryState = selectedCategoryState,
            typographyListState = typographyListState,
            pageThemeListState = pageThemeListState,
            controlsListState = controlsListState,
        )
    }
}

@Suppress("ViewModelForwarding", "ModifierMissing")
@Composable
fun ReaderSettingsSheet(
    onDismiss: () -> Unit,
    state: ReaderSettingsSheetState = rememberReaderSettingsSheetState(),
    isRtlReading: Boolean? = null,
    isVerticalWriting: Boolean? = null,
    onOpenSubPage: (ReaderSettingsSubPage) -> Unit = {},
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val peekController = remember { AperireSliderPeekController() }
    var activeSubPage by remember { mutableStateOf<ReaderSettingsSubPage?>(null) }

    DisposableEffect(viewModel) {
        onDispose {
            peekController.clear()
            viewModel.flushPendingChangesNow()
        }
    }

    val isSideSheet = currentAperireAdaptiveLayout().isExpanded
    val backStack = remember(activeSubPage) {
        if (activeSubPage == null) {
            listOf(ReaderSettingsSheetPage.Main)
        } else {
            listOf(ReaderSettingsSheetPage.Main, ReaderSettingsSheetPage.SubPage(activeSubPage!!))
        }
    }

    AperireModalBottomSheet(
        onDismissRequest = {
            peekController.clear()
            viewModel.flushPendingChangesNow()
            onDismiss()
        },
        fixedHeightFraction = 0.72f,
        peekController = peekController,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.SideSheetWidth,
    ) {
        AperireSheetDrillDownHost(
            backStack = backStack,
            onPop = { activeSubPage = null },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
                ReaderSettingsSheetPage.Main -> {
                    ReaderSettingsPanel(
                        selectedCategory = state.selectedCategory,
                        onCategorySelected = { state.selectedCategory = it },
                        viewModel = viewModel,
                        isRtlReading = isRtlReading,
                        isVerticalWriting = isVerticalWriting,
                        onOpenSubPage = { subPage ->
                            peekController.clear()
                            activeSubPage = subPage
                        },
                        onNavigateToCustomCss = {
                            viewModel.flushPendingChangesNow()
                            onNavigateToCustomCss()
                        },
                        onNavigateToFontSettings = {
                            viewModel.flushPendingChangesNow()
                            onNavigateToFontSettings()
                        },
                        bottomDockMargin = if (isSideSheet) 0.dp else AperireDockMetrics.BottomMargin,
                        listStateForCategory = state::listStateFor,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                is ReaderSettingsSheetPage.SubPage -> {
                    ReaderSettingsSubPageDrillDownBody(
                        subPage = page.subPage,
                        viewModel = viewModel,
                        isRtlReading = isRtlReading,
                        onBack = { activeSubPage = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Suppress("ViewModelForwarding")
@Composable
fun ReaderSettingsSubPageSheet(
    subPage: ReaderSettingsSubPage,
    viewModel: ReaderSettingsViewModel,
    onDismiss: () -> Unit,
    isRtlReading: Boolean? = null,
) {
    val settings by viewModel.settings.collectAsState()
    when (subPage) {
        ReaderSettingsSubPage.DisabledCssFilters -> {
            DisabledCssFiltersSheet(
                disabledFilters = settings.disabledCssFilters,
                onDismiss = onDismiss,
                onToggleFilter = { filter ->
                    viewModel.onTypographyAction(TypographyAction.ToggleDisabledCssFilter(filter))
                },
            )
        }
        ReaderSettingsSubPage.CustomTapGrid -> {
            val initialSettings = remember(subPage) { viewModel.settings.value }
            CustomTapGridEditorSheet(
                initialSettings = initialSettings,
                onSave = { x1, x2, y1, y2, actions ->
                    viewModel.onControlsAction(ControlsAction.SaveCustomTapGrid(x1, x2, y1, y2, actions))
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
        ReaderSettingsSubPage.KeyboardShortcuts -> {
            val effectiveRtl = isRtlReading ?: (settings.writingMode == WritingMode.VerticalRtl)
            ReaderKeyboardShortcutsSheet(
                overrides = settings.keyboardShortcutOverrides,
                isRtlProgression = effectiveRtl,
                onOverridesChange = { updated ->
                    viewModel.onControlsAction(ControlsAction.UpdateKeyboardShortcutOverrides(updated))
                },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun ReaderSettingsSubPageDrillDownBody(
    subPage: ReaderSettingsSubPage,
    viewModel: ReaderSettingsViewModel,
    isRtlReading: Boolean?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsState()
    when (subPage) {
        ReaderSettingsSubPage.DisabledCssFilters -> {
            DisabledCssFiltersContent(
                disabledFilters = settings.disabledCssFilters,
                onToggleFilter = { filter ->
                    viewModel.onTypographyAction(TypographyAction.ToggleDisabledCssFilter(filter))
                },
                onBack = onBack,
                onConfirm = null,
                modifier = modifier,
            )
        }
        ReaderSettingsSubPage.CustomTapGrid -> {
            val initialSettings = remember(subPage) { viewModel.settings.value }
            CustomTapGridEditorContent(
                initialSettings = initialSettings,
                onSave = { x1, x2, y1, y2, actions ->
                    viewModel.onControlsAction(ControlsAction.SaveCustomTapGrid(x1, x2, y1, y2, actions))
                    onBack()
                },
                onBack = onBack,
                modifier = modifier,
            )
        }
        ReaderSettingsSubPage.KeyboardShortcuts -> {
            val effectiveRtl = isRtlReading ?: (settings.writingMode == WritingMode.VerticalRtl)
            ReaderKeyboardShortcutsContent(
                overrides = settings.keyboardShortcutOverrides,
                isRtlProgression = effectiveRtl,
                onOverridesChange = { updated ->
                    viewModel.onControlsAction(ControlsAction.UpdateKeyboardShortcutOverrides(updated))
                },
                onBack = onBack,
                modifier = modifier,
            )
        }
    }
}

@Suppress("ViewModelForwarding")
@Composable
fun ReaderSettingsPanel(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel(),
    isRtlReading: Boolean? = null,
    isVerticalWriting: Boolean? = null,
    onOpenSubPage: (ReaderSettingsSubPage) -> Unit = {},
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    bottomDockMargin: Dp = AperireDockMetrics.BottomMargin,
    scrollToTopController: AperireDockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
    listStateForCategory: ((ReaderSettingsCategory) -> LazyListState)? = null,
    contentPadding: PaddingValues = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = if (showBottomDock) {
            AperireDockMetrics.Height + bottomDockMargin + 16.dp
        } else {
            16.dp
        }
    )
) {
    val typographyScrollController = rememberAperireDockScrollToTopController()
    val pageThemeScrollController = rememberAperireDockScrollToTopController()
    val controlsScrollController = rememberAperireDockScrollToTopController()
    val currentCategory by rememberUpdatedState(selectedCategory)
    val dispatchScrollToTop = {
        when (currentCategory) {
            ReaderSettingsCategory.Typography -> typographyScrollController.scrollToTop()
            ReaderSettingsCategory.PageTheme -> pageThemeScrollController.scrollToTop()
            ReaderSettingsCategory.Controls -> controlsScrollController.scrollToTop()
        }
    }
    LaunchedEffect(scrollToTopController) {
        scrollToTopController?.events?.collect {
            dispatchScrollToTop()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AperireDirectionalSwitchContent(
            targetState = selectedCategory,
            orderedItems = ReaderSettingsCategory.entries,
            transition = AperireSwitchTransition.SharedAxis(clip = false),
            animateSize = false,
            label = "reader_settings_category_switch",
            modifier = Modifier.fillMaxSize()
        ) { category ->
            when (category) {
                ReaderSettingsCategory.Typography -> {
                    ReaderTypographySettings(
                        viewModel = viewModel,
                        onOpenDisableCssFilters = { onOpenSubPage(ReaderSettingsSubPage.DisabledCssFilters) },
                        onNavigateToCustomCss = onNavigateToCustomCss,
                        onNavigateToFontSettings = onNavigateToFontSettings,
                        contentPadding = contentPadding,
                        listState = listStateForCategory?.invoke(category) ?: rememberLazyListState(),
                        scrollToTopController = typographyScrollController,
                        onScrollRemainingPx = onScrollRemainingPx,
                    )
                }
                ReaderSettingsCategory.PageTheme -> {
                    ReaderPageThemeSettings(
                        viewModel = viewModel,
                        isVerticalWriting = isVerticalWriting,
                        contentPadding = contentPadding,
                        listState = listStateForCategory?.invoke(category) ?: rememberLazyListState(),
                        scrollToTopController = pageThemeScrollController,
                        onScrollRemainingPx = onScrollRemainingPx,
                    )
                }
                ReaderSettingsCategory.Controls -> {
                    ReaderControlsSettings(
                        viewModel = viewModel,
                        isRtlReading = isRtlReading,
                        onOpenCustomTapGrid = { onOpenSubPage(ReaderSettingsSubPage.CustomTapGrid) },
                        onOpenKeyboardShortcuts = { onOpenSubPage(ReaderSettingsSubPage.KeyboardShortcuts) },
                        contentPadding = contentPadding,
                        listState = listStateForCategory?.invoke(category) ?: rememberLazyListState(),
                        scrollToTopController = controlsScrollController,
                        onScrollRemainingPx = onScrollRemainingPx,
                    )
                }
            }
        }

        if (showBottomDock) {
            ReaderSettingsDock(
                selectedCategory = selectedCategory,
                onCategorySelected = { category ->
                    if (category == selectedCategory) {
                        dispatchScrollToTop()
                    } else {
                        onCategorySelected(category)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomDockMargin)
            )
        }
    }
}

@Composable
internal fun ReaderSettingsDock(
    selectedCategory: ReaderSettingsCategory,
    onCategorySelected: (ReaderSettingsCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    AperireDockSurface(
        modifier = modifier.fadeDuringSliderPeek(shadowBleed = AperireShadowLevel.Floating),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            ReaderSettingsCategory.entries.forEach { category ->
                val isSelected = category == selectedCategory
                val categoryTitle = stringResource(category.titleRes)
                AperireDockTabItem(
                    title = categoryTitle,
                    isSelected = isSelected,
                    onClick = { onCategorySelected(category) }
                ) { tintProvider, reselectTick ->
                    when (category) {
                        ReaderSettingsCategory.Typography -> AnimatedTypographyIcon(
                            isSelected = isSelected,
                            tintProvider = tintProvider,
                            contentDescription = categoryTitle,
                            pulseTick = reselectTick,
                        )
                        ReaderSettingsCategory.PageTheme -> AnimatedPageThemeIcon(
                            isSelected = isSelected,
                            tintProvider = tintProvider,
                            contentDescription = categoryTitle,
                            pulseTick = reselectTick,
                        )
                        ReaderSettingsCategory.Controls -> AnimatedControlsIcon(
                            isSelected = isSelected,
                            tintProvider = tintProvider,
                            contentDescription = categoryTitle,
                            pulseTick = reselectTick,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 订阅 [ReadingSettings] 的单个派生切片，将高频滑块拖动的重组隔离在当前条目内。
 */
@Composable
internal fun <T> rememberSetting(
    settingsProvider: () -> ReadingSettings,
    selector: (ReadingSettings) -> T
): T {
    val currentProvider by rememberUpdatedState(settingsProvider)
    val currentSelector by rememberUpdatedState(selector)
    val state = remember { derivedStateOf { currentSelector(currentProvider()) } }
    return state.value
}
