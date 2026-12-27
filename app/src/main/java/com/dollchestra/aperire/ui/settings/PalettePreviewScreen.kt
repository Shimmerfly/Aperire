package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuTheme
import com.dollchestra.aperire.ui.designsystem.kit.AperireSelectableMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.ScrollableMenuGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.resolveDynamicScheme
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.dollchestra.aperire.ui.designsystem.theme.toRgbHex
import java.util.Locale

// region 1. 入口与配置契约

private val PalettePreviewMenuMaxHeight = 360.dp

private object PalettePreviewDefaults {
    const val TAG = "PalettePreviewScreen"
    const val CONTROLS_KEY_PREFIX = "palette_preview_controls"
    const val TONE_DARK_THRESHOLD = 50
    const val STACK_BORDER_ALPHA = 0.3f
    const val HEX_TEXT_ALPHA = 0.8f

    val WideLayoutBreakpoint = 600.dp
    val RolesLandscapeBreakpoint = 680.dp
    val SectionSpacing = 16.dp
    val TonalStripShape = RoundedCornerShape(6.dp)
    val PopoverWidth = 272.dp
    val TileHeight = 46.dp
    val StandardTones = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 98, 99, 100)

    val TopBarControlsEnter = fadeIn(animationSpec = MotionTokens.SnappyNoBounceFloat) +
        scaleIn(initialScale = 0.85f, animationSpec = MotionTokens.BouncyInteractiveFloat) +
        expandHorizontally(expandFrom = Alignment.End, animationSpec = MotionTokens.SmoothPlacementIntSize)
    val TopBarControlsExit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
        scaleOut(targetScale = 0.85f, animationSpec = MotionTokens.SnappyNoBounceFloat) +
        shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = MotionTokens.SmoothPlacementIntSize)
}

private enum class PreviewMenuPage(@get:StringRes val titleRes: Int) {
    Root(R.string.appearance_color_system_title),
    Spec(R.string.appearance_color_spec),
    Style(R.string.appearance_palette_style),
    Contrast(R.string.appearance_contrast_level),
}

@Immutable
private data class ToneSwatch(val tone: Int, val color: Color, val hex: String)

@Immutable
private data class TonalPaletteData(val name: String, val tones: List<ToneSwatch>)

@Immutable
private data class RoleTileSpec(
    val name: String,
    val bgColor: Color,
    val contentColor: Color,
    val hex: String = bgColor.toHex(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PalettePreviewScreen(
    settings: AppearanceSettings,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val onCopyColor = remember(context) { { hex: String -> copyColorToClipboard(context, hex) } }
    val currentSeedColor = remember(settings.seedColorHex, context) {
        resolveSeedColor(context, settings.seedColorHex)
    }

    val isAppDark = settings.isDark(isSystemInDarkTheme())
    val initialNormalized = remember(settings) { settings.normalized() }

    var previewDark by remember(isAppDark) { mutableStateOf(isAppDark) }
    var previewSettings by remember(initialNormalized) { mutableStateOf(initialNormalized) }
    var showTertiaryColorDialog by remember { mutableStateOf(false) }
    var controlsMenuExpanded by remember { mutableStateOf(false) }
    var controlsMenuPage by remember { mutableStateOf(PreviewMenuPage.Root) }

    val listState = rememberLazyListState()
    val showTopBarControlsMenu by remember(listState) {
        derivedStateOf {
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            visibleItems.isNotEmpty() && visibleItems.none { item ->
                (item.key as? String)?.startsWith(PalettePreviewDefaults.CONTROLS_KEY_PREFIX) == true &&
                    item.offset + item.size > 0
            }
        }
    }
    LaunchedEffect(showTopBarControlsMenu) {
        if (!showTopBarControlsMenu) controlsMenuExpanded = false
    }

    val isCmfStyle = previewSettings.paletteStyle == PaletteStylePreference.Cmf
    val effectiveTertiaryColor = remember(previewSettings.tertiarySeedColorHex, isCmfStyle) {
        if (isCmfStyle) parseOptionalHexColor(previewSettings.tertiarySeedColorHex) else null
    }

    val dynamicScheme = remember(
        currentSeedColor,
        previewSettings.paletteStyle,
        previewSettings.specVersion,
        previewDark,
        previewSettings.contrastLevel,
        effectiveTertiaryColor,
    ) {
        resolveDynamicScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            style = previewSettings.paletteStyle,
            specVersion = previewSettings.specVersion,
            contrastLevel = previewSettings.contrastLevel,
            tertiarySeedColor = effectiveTertiaryColor,
        )
    }

    val previewColorScheme = remember(
        currentSeedColor,
        previewSettings.paletteStyle,
        previewSettings.specVersion,
        previewDark,
        settings.amoledDark,
        previewSettings.contrastLevel,
        effectiveTertiaryColor,
    ) {
        buildAppColorScheme(
            seedColor = currentSeedColor,
            isDark = previewDark,
            isAmoled = settings.amoledDark,
            style = previewSettings.paletteStyle,
            specVersion = previewSettings.specVersion,
            contrastLevel = previewSettings.contrastLevel,
            tertiarySeedColor = effectiveTertiaryColor,
        )
    }

    val shadowColor = remember(dynamicScheme) { Color(dynamicScheme.shadow) }
    val tonalPalettes = remember(dynamicScheme) {
        listOf(
            "Primary" to dynamicScheme.primaryPalette,
            "Secondary" to dynamicScheme.secondaryPalette,
            "Tertiary" to dynamicScheme.tertiaryPalette,
            "Neutral" to dynamicScheme.neutralPalette,
            "Neutral Variant" to dynamicScheme.neutralVariantPalette,
        ).map { (name, palette) ->
            TonalPaletteData(
                name = name,
                tones = PalettePreviewDefaults.StandardTones.map { tone ->
                    val argb = palette.tone(tone)
                    ToneSwatch(tone = tone, color = Color(argb), hex = argb.toRgbHex())
                },
            )
        }
    }

    val onSelectSpec: (ColorSpecVersion) -> Unit = { newSpec ->
        previewSettings = previewSettings.copy(
            specVersion = newSpec,
            paletteStyle = newSpec.resolvePaletteStyle(previewSettings.paletteStyle),
        )
    }
    val onSelectStyle: (PaletteStylePreference) -> Unit = { newStyle ->
        previewSettings = previewSettings.copy(
            paletteStyle = newStyle,
            specVersion = newStyle.resolveSpecVersion(previewSettings.specVersion),
        )
    }
    val onSelectContrast: (ContrastLevelPreference) -> Unit = { newContrast ->
        previewSettings = previewSettings.copy(contrastLevel = newContrast)
    }

    val windowWidthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val isWide = windowWidthDp >= PalettePreviewDefaults.WideLayoutBreakpoint
    val isRolesLandscape = windowWidthDp >= PalettePreviewDefaults.RolesLandscapeBreakpoint

    AperireScaffold(
        title = stringResource(R.string.palette_preview_title),
        onBack = onBack,
        contentWidth = AperireContentWidth.FullBleed,
        modifier = modifier,
        actions = {
            AnimatedVisibility(
                visible = showTopBarControlsMenu,
                enter = PalettePreviewDefaults.TopBarControlsEnter,
                exit = PalettePreviewDefaults.TopBarControlsExit,
            ) {
                Box {
                    IconButton(
                        onClick = {
                            controlsMenuPage = PreviewMenuPage.Root
                            controlsMenuExpanded = true
                        },
                    ) {
                        Icon(
                            imageVector = AperireIcons.Tune,
                            contentDescription = stringResource(R.string.appearance_color_system_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    PalettePreviewControlsPopoverMenu(
                        expanded = controlsMenuExpanded,
                        page = controlsMenuPage,
                        onPageChange = { controlsMenuPage = it },
                        onDismissRequest = { controlsMenuExpanded = false },
                        seedColor = currentSeedColor,
                        selectedSpec = previewSettings.specVersion,
                        onSelectSpec = onSelectSpec,
                        selectedStyle = previewSettings.paletteStyle,
                        onSelectStyle = onSelectStyle,
                        selectedContrast = previewSettings.contrastLevel,
                        onSelectContrast = onSelectContrast,
                        tertiarySeedColor = effectiveTertiaryColor,
                    )
                }
            }

            IconButton(onClick = { previewDark = !previewDark }) {
                Icon(
                    imageVector = if (previewDark) AperireIcons.DarkMode else AperireIcons.LightMode,
                    contentDescription = stringResource(
                        if (previewDark) R.string.appearance_theme_mode_dark else R.string.appearance_theme_mode_light,
                    ),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            colorStyleSegmentedGroup(
                keyPrefix = PalettePreviewDefaults.CONTROLS_KEY_PREFIX,
                bottomSpacing = PalettePreviewDefaults.SectionSpacing,
                seedColor = currentSeedColor,
                selectedSpec = previewSettings.specVersion,
                selectedStyle = previewSettings.paletteStyle,
                selectedContrast = previewSettings.contrastLevel,
                tertiarySeedColor = effectiveTertiaryColor,
                onSpecSelected = onSelectSpec,
                onStyleSelected = onSelectStyle,
                onContrastSelected = onSelectContrast,
            )

            item(key = "seed_color_header") {
                SeedColorHeader(
                    seedColor = currentSeedColor,
                    isCmfStyle = isCmfStyle,
                    tertiarySeedHex = previewSettings.tertiarySeedColorHex,
                    tertiaryColor = effectiveTertiaryColor ?: previewColorScheme.tertiary,
                    onPickTertiarySeed = { showTertiaryColorDialog = true },
                    onResetTertiarySeed = { previewSettings = previewSettings.copy(tertiarySeedColorHex = null) },
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                )
            }

            item(key = "tonal_palettes") {
                PaletteSectionCard(
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                ) {
                    Text(
                        text = stringResource(R.string.palette_preview_tonal_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.palette_preview_tonal_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    TonalPalettesGrid(
                        palettes = tonalPalettes,
                        isWide = isWide,
                        onCopyColor = onCopyColor,
                    )
                }
            }

            item(key = "semantic_roles_header") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .padding(bottom = PalettePreviewDefaults.SectionSpacing),
                ) {
                    Text(
                        text = stringResource(R.string.palette_preview_roles_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.palette_preview_roles_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "semantic_roles_accent") {
                PaletteSectionCard(
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                ) {
                    SemanticTonalRolesSection(
                        scheme = previewColorScheme,
                        isLandscape = isRolesLandscape,
                        onCopyColor = onCopyColor,
                    )
                }
            }

            item(key = "semantic_roles_fixed") {
                PaletteSectionCard(
                    verticalSpacing = 10.dp,
                    modifier = Modifier.padding(bottom = PalettePreviewDefaults.SectionSpacing),
                ) {
                    PaletteGroupLabel(R.string.palette_preview_fixed_roles)
                    SemanticFixedRolesRow(
                        scheme = previewColorScheme,
                        isLandscape = isRolesLandscape,
                        onCopyColor = onCopyColor,
                    )
                }
            }

            item(key = "semantic_roles_surfaces") {
                PaletteSectionCard(verticalSpacing = 10.dp) {
                    PaletteGroupLabel(R.string.palette_preview_surfaces_containers)
                    if (isRolesLandscape) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SemanticSurfacesBlock(
                                scheme = previewColorScheme,
                                onCopyColor = onCopyColor,
                                modifier = Modifier.weight(3f),
                            )
                            SemanticInverseAndUtilitiesBlock(
                                scheme = previewColorScheme,
                                shadowColor = shadowColor,
                                onCopyColor = onCopyColor,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        SemanticSurfacesBlock(
                            scheme = previewColorScheme,
                            onCopyColor = onCopyColor,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        PaletteGroupLabel(R.string.palette_preview_inverse_utilities)
                        SemanticInverseAndUtilitiesBlock(
                            scheme = previewColorScheme,
                            shadowColor = shadowColor,
                            onCopyColor = onCopyColor,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showTertiaryColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_cmf_tertiary_seed_dialog_title),
            initialColorHex = previewSettings.tertiarySeedColorHex?.takeIf { it.isNotBlank() }
                ?: previewColorScheme.tertiary.toHex(),
            onConfirm = { hex ->
                previewSettings = previewSettings.copy(tertiarySeedColorHex = hex)
                showTertiaryColorDialog = false
            },
            onDismiss = { showTertiaryColorDialog = false },
        )
    }
}

// endregion

// region 2. 顶部控件与悬浮菜单

@Composable
private fun SeedColorHeader(
    seedColor: Color,
    isCmfStyle: Boolean,
    tertiarySeedHex: String?,
    tertiaryColor: Color,
    onPickTertiarySeed: () -> Unit,
    onResetTertiarySeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seedHex = remember(seedColor) { seedColor.toHex() }
    val hasCustomTertiary = !tertiarySeedHex.isNullOrBlank()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(seedColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = seedHex,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        if (isCmfStyle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    onClick = onPickTertiarySeed,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(tertiaryColor)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                        Text(
                            text = if (hasCustomTertiary) {
                                tertiarySeedHex.uppercase(Locale.US)
                            } else {
                                stringResource(R.string.appearance_cmf_tertiary_seed)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!hasCustomTertiary) {
                            Icon(
                                imageVector = AperireIcons.Colorize,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                if (hasCustomTertiary) {
                    IconButton(onClick = onResetTertiarySeed, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.appearance_cmf_tertiary_seed_reset),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PalettePreviewControlsPopoverMenu(
    expanded: Boolean,
    page: PreviewMenuPage,
    onPageChange: (PreviewMenuPage) -> Unit,
    onDismissRequest: () -> Unit,
    seedColor: Color,
    selectedSpec: ColorSpecVersion,
    onSelectSpec: (ColorSpecVersion) -> Unit,
    selectedStyle: PaletteStylePreference,
    onSelectStyle: (PaletteStylePreference) -> Unit,
    selectedContrast: ContrastLevelPreference,
    onSelectContrast: (ContrastLevelPreference) -> Unit,
    tertiarySeedColor: Color?,
) {
    val supportedStyles = remember(selectedSpec) { selectedSpec.supportedPaletteStyles() }
    val currentOptionCount = when (page) {
        PreviewMenuPage.Root -> 3
        PreviewMenuPage.Spec -> ColorSpecVersion.entries.size
        PreviewMenuPage.Style -> supportedStyles.size
        PreviewMenuPage.Contrast -> ContrastLevelPreference.entries.size
    }
    val currentItemCount = currentOptionCount + if (page == PreviewMenuPage.Root) 0 else 1
    AperireMenuTheme {
        AperirePopoverMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            alignment = PopoverAlignment.End,
            width = PalettePreviewDefaults.PopoverWidth,
        ) {
            ScrollableMenuGroup(
                maxHeight = PalettePreviewMenuMaxHeight,
                shapes = MenuDefaults.groupShapes(),
                header = {
                    PopoverMenuHeader(
                        page = page,
                        itemCount = currentItemCount,
                        onBackToRoot = { onPageChange(PreviewMenuPage.Root) },
                    )
                },
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        MotionTokens.horizontalSlideTransition(
                            direction = if (targetState == PreviewMenuPage.Root) -1 else 1,
                        )
                    },
                    label = "palette_preview_top_menu_page",
                ) { targetPage ->
                    val optionCount = when (targetPage) {
                        PreviewMenuPage.Root -> 3
                        PreviewMenuPage.Spec -> ColorSpecVersion.entries.size
                        PreviewMenuPage.Style -> supportedStyles.size
                        PreviewMenuPage.Contrast -> ContrastLevelPreference.entries.size
                    }
                    val headerCount = if (targetPage == PreviewMenuPage.Root) 0 else 1
                    val itemCount = headerCount + optionCount
                    Column(modifier = Modifier.fillMaxWidth()) {
                        when (targetPage) {
                            PreviewMenuPage.Root -> {
                                PreviewMenuCategoryItem(
                                    title = stringResource(R.string.appearance_color_spec),
                                    valueLabel = stringResource(selectedSpec.labelRes),
                                    leadingIcon = { Icon(AperireIcons.Tune, contentDescription = null) },
                                    index = 0,
                                    count = itemCount,
                                    onClick = { onPageChange(PreviewMenuPage.Spec) },
                                )
                                PreviewMenuCategoryItem(
                                    title = stringResource(R.string.appearance_palette_style),
                                    valueLabel = stringResource(selectedStyle.labelRes),
                                    leadingIcon = {
                                        StyleFourZoneSwatch(
                                            seedColor = seedColor,
                                            style = selectedStyle,
                                            specVersion = selectedSpec,
                                            contrastLevel = selectedContrast,
                                            tertiarySeedColor = tertiarySeedColor,
                                        )
                                    },
                                    index = 1,
                                    count = itemCount,
                                    onClick = { onPageChange(PreviewMenuPage.Style) },
                                )
                                PreviewMenuCategoryItem(
                                    title = stringResource(R.string.appearance_contrast_level),
                                    valueLabel = stringResource(selectedContrast.labelRes),
                                    leadingIcon = { Icon(AperireIcons.Contrast, contentDescription = null) },
                                    index = 2,
                                    count = itemCount,
                                    onClick = { onPageChange(PreviewMenuPage.Contrast) },
                                )
                            }
                            PreviewMenuPage.Spec -> PreviewMenuOptionList(
                                options = ColorSpecVersion.entries,
                                selectedOption = selectedSpec,
                                labelProvider = { stringResource(it.labelRes) },
                                onSelectOption = onSelectSpec,
                                indexOffset = headerCount,
                                count = itemCount,
                            )
                            PreviewMenuPage.Style -> PreviewMenuOptionList(
                                options = supportedStyles,
                                selectedOption = selectedStyle,
                                labelProvider = { stringResource(it.labelRes) },
                                leadingIcon = { style ->
                                    StyleFourZoneSwatch(
                                        seedColor = seedColor,
                                        style = style,
                                        specVersion = selectedSpec,
                                        contrastLevel = selectedContrast,
                                        tertiarySeedColor = tertiarySeedColor,
                                    )
                                },
                                onSelectOption = onSelectStyle,
                                indexOffset = headerCount,
                                count = itemCount,
                            )
                            PreviewMenuPage.Contrast -> PreviewMenuOptionList(
                                options = ContrastLevelPreference.entries,
                                selectedOption = selectedContrast,
                                labelProvider = { stringResource(it.labelRes) },
                                onSelectOption = onSelectContrast,
                                indexOffset = headerCount,
                                count = itemCount,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopoverMenuHeader(
    page: PreviewMenuPage,
    itemCount: Int,
    onBackToRoot: () -> Unit,
) {
    if (page == PreviewMenuPage.Root) {
        MenuDefaults.DropdownMenuGroupLabel(modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(page.titleRes))
        }
    } else {
        AperireSelectableMenuItem(
            text = { Text(stringResource(page.titleRes)) },
            selected = false,
            onClick = onBackToRoot,
            shapes = MenuDefaults.itemShape(index = 0, count = itemCount),
            leadingIcon = {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = stringResource(DesignSystemR.string.action_back),
                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                )
            },
        )
    }
}

@Composable
private fun PreviewMenuCategoryItem(
    title: String,
    valueLabel: String,
    leadingIcon: @Composable () -> Unit,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    AperireSelectableMenuItem(
        text = { Text(title) },
        selected = false,
        onClick = {
            onClick()
        },
        shapes = MenuDefaults.itemShape(index = index, count = count),
        leadingIcon = leadingIcon,
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

@Composable
private fun <T> PreviewMenuOptionList(
    options: List<T>,
    selectedOption: T,
    labelProvider: @Composable (T) -> String,
    onSelectOption: (T) -> Unit,
    indexOffset: Int,
    count: Int,
    leadingIcon: (@Composable (T) -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            AperireSelectableMenuItem(
                text = { Text(labelProvider(option)) },
                selected = option == selectedOption,
                onClick = {
                    onSelectOption(option)
                },
                shapes = MenuDefaults.itemShape(index = indexOffset + index, count = count),
                leadingIcon = leadingIcon?.let { { it(option) } },
                selectedLeadingIcon = leadingIcon?.let {
                    {
                        Icon(
                            AperireIcons.Check,
                            contentDescription = null,
                            modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                        )
                    }
                },
            )
        }
    }
}

// endregion

// region 3. 色阶矩阵与语义角色区块

@Composable
private fun PaletteSectionCard(
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

@Composable
private fun PaletteGroupLabel(@StringRes textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun TonalPalettesGrid(
    palettes: List<TonalPaletteData>,
    isWide: Boolean,
    onCopyColor: (String) -> Unit,
) {
    if (isWide) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            palettes.forEach { palette ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = palette.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(115.dp),
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(PalettePreviewDefaults.TonalStripShape),
                    ) {
                        palette.tones.forEach { swatch ->
                            TonalSwatchCell(
                                swatch = swatch,
                                fontSize = 11.sp,
                                onCopyColor = onCopyColor,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp),
                            )
                        }
                    }
                }
            }
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            palettes.forEach { palette ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .padding(horizontal = 2.dp),
                    ) {
                        Text(
                            text = palette.name,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(PalettePreviewDefaults.TonalStripShape),
                    ) {
                        palette.tones.forEach { swatch ->
                            TonalSwatchCell(
                                swatch = swatch,
                                fontSize = 10.sp,
                                onCopyColor = onCopyColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalSwatchCell(
    swatch: ToneSwatch,
    fontSize: TextUnit,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(swatch.color)
            .clickable { onCopyColor(swatch.hex) },
    ) {
        Text(
            text = swatch.tone.toString(),
            color = if (swatch.tone <= PalettePreviewDefaults.TONE_DARK_THRESHOLD) Color.White else Color.Black,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SemanticTonalRolesSection(
    scheme: ColorScheme,
    isLandscape: Boolean,
    onCopyColor: (String) -> Unit,
) {
    val stacks = remember(scheme) { scheme.accentRoleColumns() }
    if (isLandscape) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            stacks.forEach { tiles ->
                SemanticTileColumn(tiles = tiles, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            }
        }
    } else {
        val portraitRows = remember(stacks) { stacks.chunked(2) }
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            portraitRows.forEach { rowStacks ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowStacks.forEach { tiles ->
                        SemanticTileColumn(tiles = tiles, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SemanticFixedRolesRow(
    scheme: ColorScheme,
    isLandscape: Boolean,
    onCopyColor: (String) -> Unit,
) {
    val stacks = remember(scheme) { scheme.fixedRoleColumns() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        stacks.forEach { tiles ->
            SemanticTileColumn(tiles = tiles, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
        if (isLandscape) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SemanticSurfacesBlock(
    scheme: ColorScheme,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(scheme) { scheme.surfaceRoleRows() }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = modifier) {
        rows.forEach { rowTiles ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ExpressiveShapes.extraSmall),
            ) {
                rowTiles.forEach { spec ->
                    SemanticTile(spec = spec, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SemanticInverseAndUtilitiesBlock(
    scheme: ColorScheme,
    shadowColor: Color,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inverseTiles = remember(scheme) { scheme.inverseRoleTiles() }
    val scrimTile = remember(scheme) { RoleTileSpec("Scrim", scheme.scrim, Color.White) }
    val shadowTile = remember(shadowColor) { RoleTileSpec("Shadow", shadowColor, Color.White) }

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(ExpressiveShapes.extraSmall)
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = PalettePreviewDefaults.STACK_BORDER_ALPHA),
                ExpressiveShapes.extraSmall,
            ),
    ) {
        inverseTiles.forEach { spec ->
            SemanticTile(spec = spec, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            SemanticTile(spec = scrimTile, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
            SemanticTile(spec = shadowTile, onCopyColor = onCopyColor, modifier = Modifier.weight(1f))
        }
    }
}

// endregion

// region 4. 底层色块与角色字典映射

@Composable
private fun SemanticTileColumn(
    tiles: List<RoleTileSpec>,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(ExpressiveShapes.extraSmall)
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = PalettePreviewDefaults.STACK_BORDER_ALPHA),
                ExpressiveShapes.extraSmall,
            ),
    ) {
        tiles.forEach { spec ->
            SemanticTile(spec = spec, onCopyColor = onCopyColor, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SemanticTile(
    spec: RoleTileSpec,
    onCopyColor: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = PalettePreviewDefaults.TileHeight,
) {
    Box(
        modifier = modifier
            .height(height)
            .background(spec.bgColor)
            .clickable { onCopyColor(spec.hex) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(verticalArrangement = Arrangement.Center) {
            Text(
                text = spec.name,
                color = spec.contentColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp,
            )
            Text(
                text = spec.hex,
                color = spec.contentColor.copy(alpha = PalettePreviewDefaults.HEX_TEXT_ALPHA),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
            )
        }
    }
}

private fun ColorScheme.accentRoleColumns(): List<List<RoleTileSpec>> = listOf(
    listOf(
        RoleTileSpec("Primary", primary, onPrimary),
        RoleTileSpec("On Primary", onPrimary, primary),
        RoleTileSpec("Primary Container", primaryContainer, onPrimaryContainer),
        RoleTileSpec("On Primary Container", onPrimaryContainer, primaryContainer),
    ),
    listOf(
        RoleTileSpec("Secondary", secondary, onSecondary),
        RoleTileSpec("On Secondary", onSecondary, secondary),
        RoleTileSpec("Secondary Container", secondaryContainer, onSecondaryContainer),
        RoleTileSpec("On Secondary Container", onSecondaryContainer, secondaryContainer),
    ),
    listOf(
        RoleTileSpec("Tertiary", tertiary, onTertiary),
        RoleTileSpec("On Tertiary", onTertiary, tertiary),
        RoleTileSpec("Tertiary Container", tertiaryContainer, onTertiaryContainer),
        RoleTileSpec("On Tertiary Container", onTertiaryContainer, tertiaryContainer),
    ),
    listOf(
        RoleTileSpec("Error", error, onError),
        RoleTileSpec("On Error", onError, error),
        RoleTileSpec("Error Container", errorContainer, onErrorContainer),
        RoleTileSpec("On Error Container", onErrorContainer, errorContainer),
    ),
)

private fun ColorScheme.fixedRoleColumns(): List<List<RoleTileSpec>> = listOf(
    listOf(
        RoleTileSpec("Primary Fixed", primaryFixed, onPrimaryFixed),
        RoleTileSpec("Primary Fixed Dim", primaryFixedDim, onPrimaryFixed),
        RoleTileSpec("On Primary Fixed", onPrimaryFixed, primaryFixed),
        RoleTileSpec("On Primary Fixed Variant", onPrimaryFixedVariant, primaryFixed),
    ),
    listOf(
        RoleTileSpec("Secondary Fixed", secondaryFixed, onSecondaryFixed),
        RoleTileSpec("Secondary Fixed Dim", secondaryFixedDim, onSecondaryFixed),
        RoleTileSpec("On Secondary Fixed", onSecondaryFixed, secondaryFixed),
        RoleTileSpec("On Secondary Fixed Variant", onSecondaryFixedVariant, secondaryFixed),
    ),
    listOf(
        RoleTileSpec("Tertiary Fixed", tertiaryFixed, onTertiaryFixed),
        RoleTileSpec("Tertiary Fixed Dim", tertiaryFixedDim, onTertiaryFixed),
        RoleTileSpec("On Tertiary Fixed", onTertiaryFixed, tertiaryFixed),
        RoleTileSpec("On Tertiary Fixed Variant", onTertiaryFixedVariant, tertiaryFixed),
    ),
)

private fun ColorScheme.surfaceRoleRows(): List<List<RoleTileSpec>> = listOf(
    listOf(
        RoleTileSpec("Surface Dim", surfaceDim, onSurface),
        RoleTileSpec("Surface", surface, onSurface),
        RoleTileSpec("Surface Bright", surfaceBright, onSurface),
    ),
    listOf(
        RoleTileSpec("Lowest", surfaceContainerLowest, onSurface),
        RoleTileSpec("Low", surfaceContainerLow, onSurface),
        RoleTileSpec("Container", surfaceContainer, onSurface),
        RoleTileSpec("High", surfaceContainerHigh, onSurface),
        RoleTileSpec("Highest", surfaceContainerHighest, onSurface),
    ),
    listOf(
        RoleTileSpec("On Surface", onSurface, surface),
        RoleTileSpec("On Surface Variant", onSurfaceVariant, surface),
        RoleTileSpec("Outline", outline, surface),
        RoleTileSpec("Outline Variant", outlineVariant, onSurface),
    ),
)

private fun ColorScheme.inverseRoleTiles(): List<RoleTileSpec> = listOf(
    RoleTileSpec("Inverse Surface", inverseSurface, inverseOnSurface),
    RoleTileSpec("Inverse On Surface", inverseOnSurface, inverseSurface),
    RoleTileSpec("Inverse Primary", inversePrimary, inverseSurface),
)

private fun copyColorToClipboard(context: Context, hex: String) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(context.getString(R.string.palette_preview_clipboard_label), hex)
        clipboard?.setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(
                context,
                context.getString(R.string.palette_preview_copied, hex),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }.onFailure { e ->
        Log.w(PalettePreviewDefaults.TAG, "Failed to copy color to clipboard", e)
    }
}

@Preview(name = "Palette Preview Screen Preview", showBackground = true)
@Composable
private fun PalettePreviewScreenPreview() {
    AperireTheme {
        PalettePreviewScreen(settings = AppearanceSettings(), onBack = {})
    }
}

// endregion
