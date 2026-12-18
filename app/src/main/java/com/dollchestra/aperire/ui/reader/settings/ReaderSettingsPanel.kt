package com.dollchestra.aperire.ui.reader.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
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
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.SwitchTransition
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedControlsIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedPageThemeIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedTypographyIcon
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.SliderPeekController
import com.dollchestra.aperire.ui.designsystem.kit.fadeDuringSliderPeek
import com.dollchestra.aperire.ui.designsystem.kit.rememberDockScrollToTopController

enum class ReaderSettingsCategory(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector
) {
    Typography(R.string.reader_settings_cat_typography, AperireIcons.FormatSize),
    PageTheme(R.string.reader_settings_cat_page_theme, AperireIcons.AutoStories),
    Controls(R.string.reader_settings_cat_controls, AperireIcons.TouchApp)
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
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val peekController = remember { SliderPeekController() }

    DisposableEffect(viewModel) {
        onDispose {
            peekController.clear()
            viewModel.flushPendingChangesNow()
        }
    }

    val isSideSheet = currentAperireAdaptiveLayout().isExpanded

    AperireModalBottomSheet(
        onDismissRequest = {
            peekController.clear()
            viewModel.flushPendingChangesNow()
            onDismiss()
        },
        fixedHeightFraction = 0.72f,
        peekController = peekController,
        sideSheetEdge = AdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.SideSheetWidth,
        immersiveSystemBars = true,
    ) {
        ReaderSettingsPanel(
            selectedCategory = state.selectedCategory,
            onCategorySelected = { state.selectedCategory = it },
            viewModel = viewModel,
            isRtlReading = isRtlReading,
            isVerticalWriting = isVerticalWriting,
            onNavigateToCustomCss = {
                viewModel.flushPendingChangesNow()
                onNavigateToCustomCss()
            },
            onNavigateToFontSettings = {
                viewModel.flushPendingChangesNow()
                onNavigateToFontSettings()
            },
            bottomDockMargin = if (isSideSheet) 0.dp else DockMetrics.BottomMargin,
            listStateForCategory = state::listStateFor,
            modifier = Modifier.weight(1f)
        )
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
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    showBottomDock: Boolean = true,
    bottomDockMargin: Dp = DockMetrics.BottomMargin,
    scrollToTopController: DockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
    listStateForCategory: ((ReaderSettingsCategory) -> LazyListState)? = null,
    contentPadding: PaddingValues = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = if (showBottomDock) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                DockMetrics.Height + bottomDockMargin + 16.dp
        } else {
            16.dp
        }
    )
) {
    val typographyScrollController = rememberDockScrollToTopController()
    val pageThemeScrollController = rememberDockScrollToTopController()
    val controlsScrollController = rememberDockScrollToTopController()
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
        DirectionalSwitchContent(
            targetState = selectedCategory,
            orderedItems = ReaderSettingsCategory.entries,
            transition = SwitchTransition.SharedAxis(clip = false),
            animateSize = false,
            label = "reader_settings_category_switch",
            modifier = Modifier.fillMaxSize()
        ) { category ->
            when (category) {
                ReaderSettingsCategory.Typography -> {
                    ReaderTypographySettings(
                        viewModel = viewModel,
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
                    .navigationBarsPadding()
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
    FloatingDockSurface(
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
                ExpressiveDockTabItem(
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
