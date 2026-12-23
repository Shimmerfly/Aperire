package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroupScope
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DefaultSeedColorPresets
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FourZoneColors
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.getSystemDynamicSwatch
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.previewColorsForStyle
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.runWithReveal
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.dollchestra.aperire.ui.navigation.findActivity
import java.util.Locale

// region 1. 入口与配置契约

private object AppearanceDefaults {
    val SwatchShape = RoundedCornerShape(percent = 26)
    val MockupFrameShape = RoundedCornerShape(32.dp)
    val MockupCardShape = RoundedCornerShape(18.dp)
    val MockupSubCardShape = RoundedCornerShape(14.dp)
    val MockupCoverShape = RoundedCornerShape(6.dp)
    val MockupMiniCoverShape = RoundedCornerShape(4.dp)

    val HeroTopPadding = 4.dp
    val HeroBottomPadding = 14.dp
    val ThemeModeBottomSpacer = 8.dp
    val SwatchSize = 68.dp
    val SwatchDiscSize = 48.dp
    val SwatchCoreSize = 20.dp
    val SwatchSelectedBorderWidth = 2.5.dp
    val DropdownSwatchSize = 32.dp
    val DropdownSwatchDiscSize = 24.dp
    val DropdownSwatchCoreSize = 9.dp
    val TertiaryPreviewSize = 28.dp
    val MockupWidth = 234.dp
    val MockupHeight = 394.dp
    val MockupDockCircleSize = 34.dp
    val MockupDockPillHeight = 36.dp
    val ExcerptLineFractions = floatArrayOf(0.92f, 0.78f, 0.55f)
    // 放大裁剪自适应图标 108dp 画布外围遮罩留白区，以匹配桌面实际显示比例
    const val APP_ICON_ADAPTIVE_CROP_SCALE = 108f / 72f
    val IconSwatchInset = 3.dp
    val IconSwatchUnselectedInset = 1.dp
    const val MOCKUP_PROGRESS_RATIO = 0.68f
    const val MOCKUP_SKELETON_ALPHA = 0.5f
    const val MOCKUP_DOCK_SURFACE_ALPHA = 0.94f
}

sealed interface AppearanceAction {
    data class SelectSeedColor(val hex: String) : AppearanceAction
    data class SelectTertiarySeedColor(val hex: String?) : AppearanceAction
    data class SelectDarkMode(val mode: DarkModePreference) : AppearanceAction
    data class ToggleAmoledDark(val enabled: Boolean) : AppearanceAction
    data class SelectPaletteStyle(val style: PaletteStylePreference) : AppearanceAction
    data class SelectSpecVersion(val spec: ColorSpecVersion) : AppearanceAction
    data class SelectContrastLevel(val level: ContrastLevelPreference) : AppearanceAction
    data class SelectLanguage(val language: AppLanguage) : AppearanceAction
    data class SelectAppIcon(val icon: AppIcon) : AppearanceAction
    data object ResetToDefaults : AppearanceAction
    data object NavigateToPalettePreview : AppearanceAction
    data object NavigateBack : AppearanceAction
}

@Composable
fun AppearanceSettingsScreen(
    viewModel: AppearanceSettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToPalettePreview: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentLanguage by viewModel.currentLanguage.collectAsStateWithLifecycle()
    val currentAppIcon by viewModel.currentAppIcon.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val systemInDark = isSystemInDarkTheme()
    val themeRevealController = LocalThemeRevealController.current

    AppearanceSettingsContent(
        settings = settings,
        currentLanguage = currentLanguage,
        currentAppIcon = currentAppIcon,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                AppearanceAction.NavigateBack -> onBack()
                AppearanceAction.NavigateToPalettePreview -> onNavigateToPalettePreview()
                is AppearanceAction.SelectSeedColor -> viewModel.setSeedColor(action.hex)
                is AppearanceAction.SelectTertiarySeedColor -> viewModel.setTertiarySeedColor(action.hex)
                is AppearanceAction.SelectDarkMode -> {
                    val shouldReveal = settings.hasSurfaceDifference(
                        settings.copy(darkMode = action.mode),
                        systemInDark,
                    )
                    themeRevealController.runWithReveal(shouldReveal) {
                        viewModel.setDarkMode(action.mode)
                    }
                }
                is AppearanceAction.ToggleAmoledDark -> {
                    val shouldReveal = settings.hasSurfaceDifference(
                        settings.copy(amoledDark = action.enabled),
                        systemInDark,
                    )
                    themeRevealController.runWithReveal(shouldReveal) {
                        viewModel.setAmoledDark(action.enabled)
                    }
                }
                is AppearanceAction.SelectPaletteStyle -> viewModel.setPaletteStyle(action.style)
                is AppearanceAction.SelectSpecVersion -> viewModel.setSpecVersion(action.spec)
                is AppearanceAction.SelectContrastLevel -> viewModel.setContrastLevel(action.level)
                is AppearanceAction.SelectLanguage -> {
                    if (viewModel.setLanguage(action.language)) {
                        context.findActivity()?.recreate()
                    }
                }
                is AppearanceAction.SelectAppIcon -> viewModel.setAppIcon(action.icon)
                AppearanceAction.ResetToDefaults -> {
                    val shouldReveal = settings.hasSurfaceDifference(AppearanceSettings.DEFAULT, systemInDark)
                    themeRevealController.runWithReveal(shouldReveal) {
                        viewModel.resetToDefaults()
                    }
                }
            }
        },
    )
}

// endregion

// region 2. 状态流与主内容

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsContent(
    settings: AppearanceSettings,
    onAction: (AppearanceAction) -> Unit,
    modifier: Modifier = Modifier,
    currentLanguage: AppLanguage = AppLanguage.System,
    currentAppIcon: AppIcon = AppIcon.Default,
) {
    val context = LocalContext.current
    var showCustomColorDialog by remember { mutableStateOf(false) }
    var showTertiaryColorDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val normalizedSettings = remember(settings) { settings.normalized() }
    val currentSeedColor = remember(normalizedSettings.seedColorHex, context) {
        resolveSeedColor(context, normalizedSettings.seedColorHex)
    }
    val currentTertiarySeedColor = remember(normalizedSettings.tertiarySeedColorHex) {
        parseOptionalHexColor(normalizedSettings.tertiarySeedColorHex)
    }
    val effectiveSpec = normalizedSettings.specVersion
    val effectiveStyle = normalizedSettings.paletteStyle
    val isCmfStyle = effectiveStyle == PaletteStylePreference.Cmf
    val cmfTertiaryDisplayColor = remember(
        isCmfStyle,
        currentTertiarySeedColor,
        currentSeedColor,
        effectiveStyle,
        effectiveSpec,
        normalizedSettings.contrastLevel,
    ) {
        if (!isCmfStyle) {
            null
        } else {
            currentTertiarySeedColor ?: previewColorsForStyle(
                seed = currentSeedColor,
                style = effectiveStyle,
                specVersion = effectiveSpec,
                contrastLevel = normalizedSettings.contrastLevel,
            ).tertiary
        }
    }

    val isAmoledAvailable = normalizedSettings.darkMode != DarkModePreference.Light
    val hasCustomAppearance = normalizedSettings != AppearanceSettings.DEFAULT

    AperireScaffold(
        title = stringResource(R.string.appearance_title),
        collapsingTitle = true,
        onBack = { onAction(AppearanceAction.NavigateBack) },
        actions = {
            IconButton(
                onClick = { showResetDialog = true },
                enabled = hasCustomAppearance,
            ) {
                Icon(
                    imageVector = AperireIcons.RestartAlt,
                    contentDescription = stringResource(R.string.appearance_reset),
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
            item(key = "phone_mockup_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AppearanceDefaults.HeroTopPadding,
                            bottom = AppearanceDefaults.HeroBottomPadding,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AperirePhoneMockupHero()
                }
            }

            item(key = "seed_color_row") {
                Box(modifier = Modifier.padding(bottom = AperireListSpacing.BlockGap)) {
                    SeedColorFourZoneRow(
                        selectedHex = normalizedSettings.seedColorHex,
                        paletteStyle = effectiveStyle,
                        specVersion = effectiveSpec,
                        contrastLevel = normalizedSettings.contrastLevel,
                        tertiarySeedColor = currentTertiarySeedColor,
                        onColorSelected = { onAction(AppearanceAction.SelectSeedColor(it)) },
                        onOpenCustomDialog = { showCustomColorDialog = true },
                    )
                }
            }

            item(key = "theme_mode_selector") {
                SectionHeader(title = stringResource(R.string.appearance_theme_mode))

                ButtonGroup(
                    items = DarkModePreference.entries,
                    selectedItem = normalizedSettings.darkMode,
                    onItemSelected = { onAction(AppearanceAction.SelectDarkMode(it)) },
                    itemIcon = { it.icon },
                    itemLabel = { stringResource(it.labelRes) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(AppearanceDefaults.ThemeModeBottomSpacer))
            }

            segmentedGroup(
                keyPrefix = "appearance_amoled",
                bottomSpacing = AperireListSpacing.BlockGap,
            ) {
                item(key = "amoled_black") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.appearance_amoled_black),
                        subtitle = stringResource(R.string.appearance_amoled_black_desc),
                        checked = normalizedSettings.amoledDark && isAmoledAvailable,
                        enabled = isAmoledAvailable,
                        onCheckedChange = { onAction(AppearanceAction.ToggleAmoledDark(it)) },
                    )
                }
            }

            segmentedGroup(
                keyPrefix = "appearance_language",
                bottomSpacing = AperireListSpacing.BlockGap,
            ) {
                item(key = "appLanguage") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.appearance_language_title),
                        selectedValue = currentLanguage,
                        options = AppLanguage.entries,
                        onOptionSelected = { onAction(AppearanceAction.SelectLanguage(it)) },
                        icon = AperireIcons.Language,
                        labelProvider = { stringResource(it.labelRes) },
                    )
                }
            }

            item(key = "app_icon_header") {
                SectionHeader(title = stringResource(R.string.appearance_app_icon))
            }

            item(key = "app_icon_selector") {
                AppIconSelectorSection(
                    selectedIcon = currentAppIcon,
                    onSelectIcon = { onAction(AppearanceAction.SelectAppIcon(it)) },
                )
            }

            item(key = "color_system_header") {
                SectionHeader(title = stringResource(R.string.appearance_color_system_title))
            }

            colorStyleSegmentedGroup(
                keyPrefix = "appearance_color_system",
                bottomSpacing = 0.dp,
                seedColor = currentSeedColor,
                selectedSpec = effectiveSpec,
                selectedStyle = effectiveStyle,
                selectedContrast = normalizedSettings.contrastLevel,
                tertiarySeedColor = currentTertiarySeedColor,
                onSpecSelected = { onAction(AppearanceAction.SelectSpecVersion(it)) },
                onStyleSelected = { onAction(AppearanceAction.SelectPaletteStyle(it)) },
                onContrastSelected = { onAction(AppearanceAction.SelectContrastLevel(it)) },
                extraItemsAfterStyle = {
                    expandableItem(
                        key = "cmfTertiarySeed",
                        visible = cmfTertiaryDisplayColor != null,
                    ) {
                        CmfTertiarySeedItem(
                            tertiarySeedHex = normalizedSettings.tertiarySeedColorHex,
                            displayColor = cmfTertiaryDisplayColor ?: currentSeedColor,
                            onPickColor = { showTertiaryColorDialog = true },
                            onClearColor = { onAction(AppearanceAction.SelectTertiarySeedColor(null)) },
                        )
                    }
                },
                extraItemsAtEnd = {
                    item(key = "palette_preview_entry") {
                        SegmentedNavigationItem(
                            title = stringResource(R.string.appearance_palette_preview_entry),
                            subtitle = stringResource(R.string.appearance_palette_preview_entry_desc),
                            icon = AperireIcons.Gradient,
                            onClick = { onAction(AppearanceAction.NavigateToPalettePreview) },
                        )
                    }
                },
            )
        }
    }

    if (showCustomColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_seed_color_dialog_title),
            initialColorHex = currentSeedColor.toHex(),
            onConfirm = { hex ->
                onAction(AppearanceAction.SelectSeedColor(hex))
                showCustomColorDialog = false
            },
            onDismiss = { showCustomColorDialog = false },
        )
    }

    if (showTertiaryColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_cmf_tertiary_seed_dialog_title),
            initialColorHex = (cmfTertiaryDisplayColor ?: currentSeedColor).toHex(),
            onConfirm = { hex ->
                onAction(AppearanceAction.SelectTertiarySeedColor(hex))
                showTertiaryColorDialog = false
            },
            onDismiss = { showTertiaryColorDialog = false },
        )
    }

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.appearance_reset),
            message = stringResource(R.string.appearance_reset_message),
            icon = AperireIcons.RestartAlt,
            confirmText = stringResource(R.string.appearance_reset_confirm),
            dismissText = stringResource(DesignSystemR.string.action_cancel),
            onConfirm = {
                onAction(AppearanceAction.ResetToDefaults)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false },
        )
    }
}

internal fun LazyListScope.colorStyleSegmentedGroup(
    keyPrefix: String,
    bottomSpacing: Dp,
    seedColor: Color,
    selectedSpec: ColorSpecVersion,
    selectedStyle: PaletteStylePreference,
    selectedContrast: ContrastLevelPreference,
    tertiarySeedColor: Color?,
    onSpecSelected: (ColorSpecVersion) -> Unit,
    onStyleSelected: (PaletteStylePreference) -> Unit,
    onContrastSelected: (ContrastLevelPreference) -> Unit,
    extraItemsAfterStyle: (SegmentedGroupScope.() -> Unit)? = null,
    extraItemsAtEnd: (SegmentedGroupScope.() -> Unit)? = null,
) {
    segmentedGroup(
        keyPrefix = keyPrefix,
        bottomSpacing = bottomSpacing,
    ) {
        item(key = "colorSpecVersion") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_color_spec),
                selectedValue = selectedSpec,
                options = ColorSpecVersion.entries,
                onOptionSelected = onSpecSelected,
                icon = AperireIcons.Tune,
                labelProvider = { stringResource(it.labelRes) },
            )
        }

        item(key = "paletteStyle") {
            val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_palette_style),
                selectedValue = selectedStyle,
                options = supportedStyles,
                onOptionSelected = onStyleSelected,
                icon = AperireIcons.Palette,
                labelProvider = { stringResource(it.labelRes) },
                pillLeadingContent = {
                    StyleFourZoneSwatch(
                        seedColor = seedColor,
                        style = selectedStyle,
                        specVersion = selectedSpec,
                        contrastLevel = selectedContrast,
                        tertiarySeedColor = tertiarySeedColor,
                        size = AppearanceDefaults.DropdownSwatchSize,
                        discSize = AppearanceDefaults.DropdownSwatchDiscSize,
                        coreSize = AppearanceDefaults.DropdownSwatchCoreSize,
                    )
                },
                itemLeadingContent = { style ->
                    StyleFourZoneSwatch(
                        seedColor = seedColor,
                        style = style,
                        specVersion = selectedSpec,
                        contrastLevel = selectedContrast,
                        tertiarySeedColor = tertiarySeedColor,
                    )
                },
            )
        }

        extraItemsAfterStyle?.invoke(this)

        item(key = "contrastLevel") {
            SegmentedDropdownItem(
                title = stringResource(R.string.appearance_contrast_level),
                selectedValue = selectedContrast,
                options = ContrastLevelPreference.entries,
                onOptionSelected = onContrastSelected,
                icon = AperireIcons.Contrast,
                labelProvider = { stringResource(it.labelRes) },
            )
        }

        extraItemsAtEnd?.invoke(this)
    }
}

@Composable
private fun CmfTertiarySeedItem(
    tertiarySeedHex: String?,
    displayColor: Color,
    onPickColor: () -> Unit,
    onClearColor: () -> Unit,
) {
    val hasCustomTertiary = !tertiarySeedHex.isNullOrBlank()
    ExpressiveSegmentedListItem(
        onClick = onPickColor,
        leadingContent = {
            Icon(
                imageVector = AperireIcons.Colorize,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
        content = {
            Text(
                text = stringResource(R.string.appearance_cmf_tertiary_seed),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            Text(
                text = if (hasCustomTertiary) {
                    tertiarySeedHex.uppercase(Locale.US)
                } else {
                    stringResource(R.string.appearance_cmf_tertiary_seed_auto)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (hasCustomTertiary) {
                    IconButton(onClick = onClearColor) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(AppearanceDefaults.TertiaryPreviewSize)
                        .clip(ExpressiveShapes.extraSmall)
                        .background(displayColor)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = ExpressiveShapes.extraSmall,
                        ),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

// endregion

// region 3. 图标与色彩选择组件

@Composable
private fun AppIconSelectorSection(
    selectedIcon: AppIcon,
    onSelectIcon: (AppIcon) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = AperireListSpacing.BlockGap),
        horizontalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon.entries.forEach { icon ->
            val isSelected = icon == selectedIcon
            SquareSwatchContainer(
                isSelected = isSelected,
                onClick = { onSelectIcon(icon) },
                containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.surface
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                contentDescription = stringResource(icon.labelRes),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isSelected) AppearanceDefaults.IconSwatchInset else AppearanceDefaults.IconSwatchUnselectedInset)
                        .clip(AppearanceDefaults.SwatchShape),
                ) {
                    Image(
                        painter = painterResource(icon.backgroundRes),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Image(
                        painter = painterResource(icon.foregroundRes),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = AppearanceDefaults.APP_ICON_ADAPTIVE_CROP_SCALE
                                scaleY = AppearanceDefaults.APP_ICON_ADAPTIVE_CROP_SCALE
                            },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SeedColorFourZoneRow(
    selectedHex: String,
    paletteStyle: PaletteStylePreference,
    specVersion: ColorSpecVersion,
    contrastLevel: ContrastLevelPreference,
    tertiarySeedColor: Color?,
    onColorSelected: (String) -> Unit,
    onOpenCustomDialog: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val systemSwatch = remember(context) { getSystemDynamicSwatch(context) }
    val effectiveTertiary = if (paletteStyle == PaletteStylePreference.Cmf) tertiarySeedColor else null

    val presetSwatches = remember(paletteStyle, specVersion, contrastLevel, effectiveTertiary) {
        DefaultSeedColorPresets.map { preset ->
            previewColorsForStyle(
                seed = preset.color,
                style = paletteStyle,
                specVersion = specVersion,
                contrastLevel = contrastLevel,
                tertiarySeedColor = effectiveTertiary,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val isSystemSelected = selectedHex == SYSTEM_DYNAMIC_COLOR_HEX
        FourZoneSquareSwatch(
            colors = systemSwatch,
            isSelected = isSystemSelected,
            contentDescription = stringResource(R.string.appearance_seed_color_system_dynamic),
            onClick = { onColorSelected(SYSTEM_DYNAMIC_COLOR_HEX) },
        )

        var matchedPreset = isSystemSelected
        DefaultSeedColorPresets.forEachIndexed { index, preset ->
            val isSelected = preset.hex.equals(selectedHex, ignoreCase = true)
            if (isSelected) matchedPreset = true
            FourZoneSquareSwatch(
                colors = presetSwatches[index],
                isSelected = isSelected,
                contentDescription = stringResource(preset.nameRes),
                onClick = { onColorSelected(preset.hex) },
            )
        }

        if (!matchedPreset) {
            val customFourZone = remember(selectedHex, paletteStyle, specVersion, contrastLevel, effectiveTertiary) {
                previewColorsForStyle(
                    seed = parseHexColor(selectedHex),
                    style = paletteStyle,
                    specVersion = specVersion,
                    contrastLevel = contrastLevel,
                    tertiarySeedColor = effectiveTertiary,
                )
            }
            FourZoneSquareSwatch(
                colors = customFourZone,
                isSelected = true,
                contentDescription = stringResource(R.string.appearance_seed_color_custom),
                onClick = onOpenCustomDialog,
            )
        } else {
            SquareSwatchContainer(
                isSelected = false,
                onClick = onOpenCustomDialog,
                role = Role.Button,
                contentDescription = stringResource(R.string.appearance_seed_color_custom),
            ) {
                Icon(
                    imageVector = AperireIcons.Colorize,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun SquareSwatchContainer(
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = AppearanceDefaults.SwatchSize,
    onClick: (() -> Unit)? = null,
    role: Role = Role.RadioButton,
    shape: Shape = AppearanceDefaults.SwatchShape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactiveModifier = when {
        onClick == null -> Modifier
        role == Role.RadioButton -> Modifier.selectable(
            selected = isSelected,
            role = Role.RadioButton,
            onClick = onClick,
        )
        else -> Modifier.clickable(role = role, onClick = onClick)
    }
    val descriptionModifier = if (onClick != null && contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
            .then(interactiveModifier)
            .then(
                if (isSelected) {
                    Modifier.border(
                        AppearanceDefaults.SwatchSelectedBorderWidth,
                        MaterialTheme.colorScheme.onSurface,
                        shape,
                    )
                } else {
                    Modifier
                }
            )
            .then(descriptionModifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun FourZoneSquareSwatch(
    colors: FourZoneColors,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = AppearanceDefaults.SwatchSize,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    discSize: Dp = AppearanceDefaults.SwatchDiscSize,
    coreSize: Dp = AppearanceDefaults.SwatchCoreSize,
) {
    val selectedCoreColor = MaterialTheme.colorScheme.onSurface
    SquareSwatchContainer(
        isSelected = isSelected,
        modifier = modifier,
        size = size,
        onClick = onClick,
        containerColor = colors.container,
        contentDescription = contentDescription,
    ) {
        Canvas(modifier = Modifier.size(discSize)) {
            drawArc(color = colors.primary, startAngle = 180f, sweepAngle = 180f, useCenter = true)
            drawArc(color = colors.secondary, startAngle = 90f, sweepAngle = 90f, useCenter = true)
            drawArc(color = colors.tertiary, startAngle = 0f, sweepAngle = 90f, useCenter = true)
            val coreDiameterPx = if (isSelected) (coreSize + 4.dp).toPx() else coreSize.toPx()
            drawCircle(
                color = if (isSelected) selectedCoreColor else colors.container,
                radius = coreDiameterPx * 0.5f,
            )
        }

        if (isSelected) {
            Icon(
                imageVector = AperireIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(coreSize * 0.7f),
            )
        }
    }
}

// endregion

// region 4. 微缩模拟器与底层渲染

@Composable
private fun AperirePhoneMockupHero() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = AppearanceDefaults.MockupFrameShape,
        color = scheme.canvasContainer,
        modifier = Modifier
            .width(AppearanceDefaults.MockupWidth)
            .height(AppearanceDefaults.MockupHeight)
            .border(1.5.dp, scheme.outlineVariant, AppearanceDefaults.MockupFrameShape)
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                // 主推书籍卡片：封面 + Canvas 绘制标题/副标题/进度条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceDefaults.MockupCardShape)
                        .background(scheme.surfaceBright)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(46.dp)
                            .clip(AppearanceDefaults.MockupCoverShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AperireIcons.MenuBook,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp),
                    ) {
                        val titleH = 6.dp.toPx()
                        val subH = 4.dp.toPx()
                        val gap = 5.dp.toPx()
                        drawPillBar(0f, 78.dp.toPx().coerceAtMost(size.width), titleH, scheme.onSurface)
                        drawPillBar(titleH + gap, 52.dp.toPx().coerceAtMost(size.width), subH, scheme.onSurfaceVariant)
                        val trackTop = titleH + subH + gap * 2f
                        drawPillBar(trackTop, size.width, subH, scheme.surfaceContainerHighest)
                        drawPillBar(trackTop, size.width * AppearanceDefaults.MOCKUP_PROGRESS_RATIO, subH, scheme.primary)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MockupMiniBookItem(accentColor = scheme.secondaryContainer, modifier = Modifier.weight(1f))
                    MockupMiniBookItem(accentColor = scheme.tertiaryContainer, modifier = Modifier.weight(1f))
                }

                // 摘录卡片骨架线条单次 Canvas 绘制
                val skeletonColor = scheme.onSurfaceVariant.copy(alpha = AppearanceDefaults.MOCKUP_SKELETON_ALPHA)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceDefaults.MockupSubCardShape)
                        .background(scheme.surfaceBright)
                        .padding(10.dp)
                        .height(22.dp),
                ) {
                    val lineH = 4.dp.toPx()
                    val step = lineH + 5.dp.toPx()
                    AppearanceDefaults.ExcerptLineFractions.forEachIndexed { idx, fraction ->
                        drawPillBar(idx * step, size.width * fraction, lineH, skeletonColor)
                    }
                }
            }

            // 底部浮动 Dock
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MockupDockCircle(
                    icon = AperireIcons.Search,
                    containerColor = scheme.surfaceContainerHighest.copy(alpha = AppearanceDefaults.MOCKUP_DOCK_SURFACE_ALPHA),
                    iconTint = scheme.primary,
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(AppearanceDefaults.MockupDockPillHeight)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHigh)
                        .border(1.dp, scheme.outlineVariant, CircleShape),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AperireIcons.MenuBook, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(14.dp))
                    Icon(AperireIcons.History, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Icon(AperireIcons.Settings, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }

                MockupDockCircle(
                    icon = AperireIcons.AutoStories,
                    containerColor = scheme.primaryContainer,
                    iconTint = scheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun MockupDockCircle(
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AppearanceDefaults.MockupDockCircleSize)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun MockupMiniBookItem(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .height(64.dp)
            .clip(AppearanceDefaults.MockupSubCardShape)
            .background(scheme.surfaceBright)
            .padding(8.dp),
    ) {
        val coverW = 22.dp.toPx()
        val coverH = 34.dp.toPx()
        val coverTop = (size.height - coverH) * 0.5f
        val coverRadius = 4.dp.toPx()
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(0f, coverTop),
            size = Size(coverW, coverH),
            cornerRadius = CornerRadius(coverRadius, coverRadius),
        )
        val textX = coverW + 6.dp.toPx()
        val bar1H = 5.dp.toPx()
        val bar2H = 3.dp.toPx()
        val gap = 4.dp.toPx()
        val textTop = (size.height - (bar1H + gap + bar2H)) * 0.5f
        drawPillBar(textTop, 36.dp.toPx().coerceAtMost(size.width - textX), bar1H, scheme.onSurface, left = textX)
        drawPillBar(textTop + bar1H + gap, 24.dp.toPx().coerceAtMost(size.width - textX), bar2H, scheme.onSurfaceVariant, left = textX)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPillBar(
    top: Float,
    width: Float,
    height: Float,
    color: Color,
    left: Float = 0f,
) {
    if (width <= 0f) return
    val radius = height * 0.5f
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius),
    )
}

@Preview(name = "Appearance Settings Preview", showBackground = true)
@Composable
private fun AppearanceSettingsContentPreview() {
    AperireTheme {
        AppearanceSettingsContent(
            settings = AppearanceSettings(),
            onAction = {},
        )
    }
}

@Preview(name = "App Icon Selector Preview", showBackground = true)
@Composable
private fun AppIconSelectorPreview() {
    AperireTheme {
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.canvasContainer)
                .padding(16.dp),
        ) {
            AppIconSelectorSection(
                selectedIcon = AppIcon.Christmas,
                onSelectIcon = {},
            )
        }
    }
}

// endregion
