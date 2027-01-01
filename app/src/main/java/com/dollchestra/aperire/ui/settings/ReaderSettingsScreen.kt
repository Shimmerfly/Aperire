package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.LocalEmbeddedInDetailPane
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsCategory
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsDock
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsPanel
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsSubPage
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsSubPageSheet
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.reader.settings.TypographyAction

@Suppress("ViewModelForwarding")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val settingsState = viewModel.settings.collectAsStateWithLifecycle()
    val hasCustomTypography by remember { derivedStateOf { settingsState.value.hasCustomTypography() } }
    var selectedCategory by rememberSaveable { mutableStateOf(ReaderSettingsCategory.Typography) }
    var activeSubPage by remember { mutableStateOf<ReaderSettingsSubPage?>(null) }
    var showResetTypographyDialog by remember { mutableStateOf(false) }
    val scrollToTopController = rememberAperireDockScrollToTopController()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val latestSelectedCategory by rememberUpdatedState(selectedCategory)
    val latestOnNavigateToCustomCss by rememberUpdatedState(onNavigateToCustomCss)
    val latestOnNavigateToFontSettings by rememberUpdatedState(onNavigateToFontSettings)

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.flushPendingChangesNow()
        }
    }

    val handleCategorySelected = remember(scrollToTopController, scrollBehavior) {
        { category: ReaderSettingsCategory ->
            if (category == latestSelectedCategory) {
                scrollToTopController.scrollToTop()
            } else {
                selectedCategory = category
                scrollBehavior.state.contentOffset = 0f
                scrollBehavior.state.heightOffset = 0f
            }
        }
    }
    val onScrollRemainingPx = remember(scrollBehavior) {
        { remainingPx: Float ->
            scrollBehavior.state.contentOffset = -remainingPx.coerceAtLeast(0f)
        }
    }
    val handleNavigateToCustomCss = remember(viewModel) {
        {
            viewModel.flushPendingChangesNow()
            latestOnNavigateToCustomCss()
        }
    }
    val handleNavigateToFontSettings = remember(viewModel) {
        {
            viewModel.flushPendingChangesNow()
            latestOnNavigateToFontSettings()
        }
    }

    ReaderSettingsContent(
        selectedCategory = selectedCategory,
        hasCustomTypography = hasCustomTypography,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        onSelectCategory = handleCategorySelected,
        onRequestResetTypography = { showResetTypographyDialog = true },
        modifier = modifier,
    ) { contentPadding ->
        ReaderSettingsPanel(
            selectedCategory = selectedCategory,
            onCategorySelected = handleCategorySelected,
            viewModel = viewModel,
            onOpenSubPage = { activeSubPage = it },
            onNavigateToCustomCss = handleNavigateToCustomCss,
            onNavigateToFontSettings = handleNavigateToFontSettings,
            showBottomDock = false,
            scrollToTopController = scrollToTopController,
            onScrollRemainingPx = onScrollRemainingPx,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        )
    }

    activeSubPage?.let { subPage ->
        ReaderSettingsSubPageSheet(
            subPage = subPage,
            viewModel = viewModel,
            onDismiss = { activeSubPage = null },
        )
    }

    if (showResetTypographyDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.reader_settings_reset_typography),
            message = stringResource(R.string.reader_settings_reset_typography_message),
            confirmText = stringResource(R.string.reader_settings_reset_typography_confirm),
            dismissText = stringResource(DesignSystemR.string.action_cancel),
            onConfirm = {
                viewModel.onTypographyAction(TypographyAction.ResetTypographySettings)
                showResetTypographyDialog = false
            },
            onDismiss = { showResetTypographyDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsContent(
    selectedCategory: ReaderSettingsCategory,
    hasCustomTypography: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onBack: () -> Unit,
    onSelectCategory: (ReaderSettingsCategory) -> Unit,
    onRequestResetTypography: () -> Unit,
    modifier: Modifier = Modifier,
    panelContent: @Composable (PaddingValues) -> Unit,
) {
    val isEmbeddedDetail = LocalEmbeddedInDetailPane.current

    AperireScaffold(
        title = stringResource(R.string.reader_settings_title),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            if (selectedCategory == ReaderSettingsCategory.Typography) {
                IconButton(
                    onClick = onRequestResetTypography,
                    enabled = hasCustomTypography
                ) {
                    Icon(
                        imageVector = AperireIcons.RestartAlt,
                        contentDescription = stringResource(R.string.reader_settings_reset_typography)
                    )
                }
            }
        },
        scrollBehavior = scrollBehavior,
        extendedHeader = if (isEmbeddedDetail) {
            {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                ) {
                    AperireButtonGroup(
                        items = ReaderSettingsCategory.entries,
                        selectedItem = selectedCategory,
                        onSelectItem = onSelectCategory,
                        variant = AperireButtonGroupVariant.Scrollable,
                        modifier = Modifier
                            .widthIn(max = AdaptiveBreakpoints.ReadableContentMaxWidth)
                            .fillMaxWidth(),
                        itemLabel = { stringResource(it.titleRes) },
                    )
                }
            }
        } else {
            null
        },
        bottomBar = {
            if (!isEmbeddedDetail) {
                ReaderSettingsDock(
                    selectedCategory = selectedCategory,
                    onCategorySelected = onSelectCategory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .navigationBarsPadding()
                        .padding(bottom = AperireDockMetrics.BottomMargin)
                )
            }
        },
        bottomInset = AperireBottomInset.MainFloatingBar,
        modifier = modifier,
        content = panelContent,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Reader Settings Content Preview", showBackground = true)
@Composable
private fun ReaderSettingsContentPreview() {
    AperireTheme {
        ReaderSettingsContent(
            selectedCategory = ReaderSettingsCategory.Typography,
            hasCustomTypography = true,
            scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(),
            onBack = {},
            onSelectCategory = {},
            onRequestResetTypography = {},
        ) { contentPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            )
        }
    }
}
