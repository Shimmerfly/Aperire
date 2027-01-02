
package com.dollchestra.aperire.ui.reader.settings

import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuActionGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuGroupDivider
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.AperireScrollableMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.aperirePopoverTouchAnchor
import com.dollchestra.aperire.ui.designsystem.kit.rememberPopoverTouchAnchorState
import com.dollchestra.aperire.ui.reader.LocalBookThemeSeed
import com.dollchestra.aperire.ui.reader.newCustomPreset
import com.dollchestra.aperire.ui.reader.rememberBuiltInReaderThemes
import com.dollchestra.aperire.ui.reader.resolveColors
import com.dollchestra.aperire.ui.reader.chrome.StatusBarSlotPreview
import com.dollchestra.aperire.ui.reader.chrome.rememberStatusBarFontFamily

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.designsystem.kit.AperireCompactFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireCheckableMenuItem
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.reader.BatteryVariant
import com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode
import com.dollchestra.aperire.domain.reader.ChapterPagesVariant
import com.dollchestra.aperire.domain.reader.DarkImageMode
import com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingTimerVariant
import com.dollchestra.aperire.domain.reader.ScreenOrientation
import com.dollchestra.aperire.domain.reader.TimeRemainingVariant
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarLayoutPreset
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.ui.designsystem.kit.AperireColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.AperireSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.listSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.HoverStateLayerShape
import com.dollchestra.aperire.ui.designsystem.theme.LocalAppearanceSettings
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.materialkolor.ktx.ContrastThreshold
import com.materialkolor.ktx.contrastRatio
import com.materialkolor.ktx.hasEnoughContrast
import java.util.Locale
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private val StatusBarSlotMenuMaxHeight = 260.dp
private val ThemeNameEditorLabelGap = 6.dp
private val ThemeNameEditorFieldHeight = 40.dp
private val ThemeNameEditorFieldShape = RoundedCornerShape(12.dp)
private val ThemeNameEditorStartPadding = 14.dp
private val ThemeNameEditorEndPadding = 6.dp
private val ThemeNameEditorClearButtonSize = 30.dp
private val ThemeNameEditorClearIconSize = 16.dp
private val ThemeNameEditorActionGap = 10.dp
private val ThemeNameSplitButtonWidth = 44.dp
private val ThemeNameSplitButtonHeight = 40.dp
private val ThemeNameSplitButtonGap = 3.dp
private val ThemeNameSplitButtonIconSize = 20.dp
private const val THEME_NAME_DISABLED_ALPHA = 0.38f
private val ThemeNameConfirmButtonShape = RoundedCornerShape(
    topStart = 20.dp,
    bottomStart = 20.dp,
    topEnd = 4.dp,
    bottomEnd = 4.dp,
)
private val ThemeNameDeleteButtonShape = RoundedCornerShape(
    topStart = 4.dp,
    bottomStart = 4.dp,
    topEnd = 20.dp,
    bottomEnd = 20.dp,
)

private object PageThemeSliderDefaults {
    val EyeCareWarmthRange = ReadingSettings.MIN_EYE_CARE_WARMTH..ReadingSettings.MAX_EYE_CARE_WARMTH
    const val EyeCareWarmthStep = 0.05f

    val VerticalMarginRange = ReadingSettings.MIN_PAGE_PADDING_VERTICAL_DP..ReadingSettings.MAX_PAGE_PADDING_VERTICAL_DP
    val VerticalWritingVerticalMarginRange =
        ReadingSettings.MIN_PAGE_PADDING_VERTICAL_DP..ReadingSettings.MAX_VERTICAL_WRITING_PADDING_VERTICAL_DP
    val HorizontalMarginRange = ReadingSettings.MIN_PAGE_PADDING_HORIZONTAL_DP..ReadingSettings.MAX_PAGE_PADDING_HORIZONTAL_DP
    const val MarginStep = 2f

    val StandardPageCharsRange = ReadingSettings.MIN_STANDARD_PAGE_CHAR_COUNT.toFloat()..ReadingSettings.MAX_STANDARD_PAGE_CHAR_COUNT.toFloat()
    const val StandardPageCharsStep = 50f

    val StatusBarFontSizeRange = ReadingSettings.MIN_STATUS_BAR_FONT_SIZE_SP..ReadingSettings.MAX_STATUS_BAR_FONT_SIZE_SP
    const val StatusBarFontSizeStep = 1f
}

private val AllStatusBarComponents = StatusBarComponent.entries

private val AllSideEdgeComponents = listOf(
    SideEdgeComponent.EdgeBrightness,
    SideEdgeComponent.ChapterEdgeRail,
    SideEdgeComponent.JumpTrail
)

private sealed interface ActiveMockupSlot {
    data class StatusBar(val slot: StatusBarSlot) : ActiveMockupSlot
    data class SideEdge(val slot: SideEdgeSlot) : ActiveMockupSlot
}

private val HeaderSlots = listOf(
    StatusBarSlot.HeaderLeft to Alignment.CenterStart,
    StatusBarSlot.HeaderCenter to Alignment.Center,
    StatusBarSlot.HeaderRight to Alignment.CenterEnd
)

private val FooterSlots = listOf(
    StatusBarSlot.FooterLeft to Alignment.CenterStart,
    StatusBarSlot.FooterCenter to Alignment.Center,
    StatusBarSlot.FooterRight to Alignment.CenterEnd
)

@Composable
fun ReaderPageThemeSettings(
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel(),
    isVerticalWriting: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: AperireDockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val settingsState = viewModel.settings.collectAsState()

    PageThemeSettingsContent(
        settingsProvider = { settingsState.value },
        onAction = viewModel::onPageThemeAction,
        isVerticalWriting = isVerticalWriting,
        contentPadding = contentPadding,
        modifier = modifier,
        listState = listState,
        scrollToTopController = scrollToTopController,
        onScrollRemainingPx = onScrollRemainingPx,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageThemeSettingsContent(
    settingsProvider: () -> ReadingSettings,
    onAction: (PageThemeAction) -> Unit,
    modifier: Modifier = Modifier,
    isVerticalWriting: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: AperireDockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    AperireDockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        onRemainingDistancePx = onScrollRemainingPx,
    )

    val resources = LocalResources.current
    val builtInThemes = rememberBuiltInReaderThemes()
    val defaultBuiltInTheme = remember(builtInThemes) {
        builtInThemes.firstOrNull { it.id.equals(ReadingSettings.DEFAULT_THEME_ID, ignoreCase = true) }
            ?: builtInThemes.first()
    }

    val effectiveIsVertical = isVerticalWriting ?: rememberSetting(settingsProvider) {
        it.writingMode == WritingMode.VerticalRtl
    }
    var activeSlotForPicker by remember { mutableStateOf<ActiveMockupSlot?>(null) }
    var isThemeDetailsExpanded by rememberSaveable { mutableStateOf(false) }
    var linkSymmetricMargins by rememberSaveable(effectiveIsVertical) {
        val initial = settingsProvider().pageMarginsFor(effectiveIsVertical)
        mutableStateOf(
            initial.topDp == initial.bottomDp &&
                initial.leftDp == initial.rightDp
        )
    }
    val modes = remember { DarkModePreference.entries }

    val isStandardPagesProgress = rememberSetting(settingsProvider) {
        it.progressVariant == ProgressVariant.StandardPages
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.Top,
        modifier = modifier.fillMaxSize()
    ) {
        listSections(settings = true) {
            // --- 1. 阅读器主题与外观 ---
            section(
                keyPrefix = "reader_theme",
                titleRes = R.string.reader_settings_reader_theme
            ) {
                block(key = "preset_carousel") {
                    val customThemes = rememberSetting(settingsProvider) { it.customThemes }
                    val selectedThemeId = rememberSetting(settingsProvider) { it.selectedThemeId }
                    val themeMode = rememberSetting(settingsProvider) { it.themeMode }
                    val isSystemDark = isSystemInDarkTheme()
                    val isDarkPreview = when (themeMode) {
                        DarkModePreference.System -> isSystemDark
                        DarkModePreference.Light -> false
                        DarkModePreference.Dark -> true
                    }
                    val allThemes = remember(builtInThemes, customThemes) { customThemes + builtInThemes }
                    val currentTheme = remember(allThemes, selectedThemeId, defaultBuiltInTheme) {
                        allThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) } ?: defaultBuiltInTheme
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 18.dp, horizontal = 16.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(HoverStateLayerShape)
                                    .clickable {
                                        val newIndex = customThemes.size + 1
                                        val defaultName = resources.getString(
                                            R.string.reader_settings_theme_custom_preset_default_name,
                                            newIndex
                                        )
                                        val newTheme = currentTheme.newCustomPreset(defaultName)
                                        isThemeDetailsExpanded = true
                                        onAction(PageThemeAction.AddCustomTheme(newTheme))
                                    }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                ) {
                                    Icon(
                                        imageVector = AperireIcons.Add,
                                        contentDescription = stringResource(R.string.reader_settings_theme_add_preset),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.reader_settings_theme_add_preset),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            allThemes.forEach { theme ->
                                ThemePresetCircleItem(
                                    theme = theme,
                                    isDark = isDarkPreview,
                                    isSelected = theme.id.equals(selectedThemeId, ignoreCase = true),
                                    onClick = { onAction(PageThemeAction.SelectTheme(theme.id)) }
                                )
                            }
                        }
                    }
                }

                listGroup(key = "theme_and_display") {
                    item(key = "theme_colors") {
                        val currentTheme = rememberSetting(settingsProvider) {
                            resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                        }
                        ThemeNameSettingsRow(
                            theme = currentTheme,
                            isDetailsExpanded = isThemeDetailsExpanded,
                            onToggleDetails = { isThemeDetailsExpanded = !isThemeDetailsExpanded },
                            onRename = { newName ->
                                onAction(PageThemeAction.RenameCustomTheme(currentTheme.id, newName))
                            },
                            onDelete = {
                                onAction(
                                    PageThemeAction.DeleteCustomTheme(
                                        themeId = currentTheme.id,
                                        fallbackThemeId = defaultBuiltInTheme.id,
                                    )
                                )
                            },
                        )
                    }
                    conditionalItems(visible = isThemeDetailsExpanded, key = "theme_color_details") {
                        item(key = "lightBg") {
                            val currentTheme = rememberSetting(settingsProvider) {
                                resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                            }
                            ColorSettingSegmentedItem(
                                title = stringResource(R.string.reader_settings_color_light_bg),
                                themeId = currentTheme.id,
                                hexColor = currentTheme.lightBgHex,
                                onHexColorChange = {
                                    if (!currentTheme.isBuiltIn) {
                                        onAction(
                                            PageThemeAction.UpdateThemeColors(
                                                themeId = currentTheme.id,
                                                lightBg = it,
                                                lightText = currentTheme.lightTextHex,
                                                darkBg = currentTheme.darkBgHex,
                                                darkText = currentTheme.darkTextHex
                                            )
                                        )
                                    }
                                },
                                enabled = !currentTheme.isBuiltIn
                            )
                        }

                        item(key = "lightText") {
                            val currentTheme = rememberSetting(settingsProvider) {
                                resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                            }
                            ColorSettingSegmentedItem(
                                title = stringResource(R.string.reader_settings_color_light_text),
                                themeId = currentTheme.id,
                                hexColor = currentTheme.lightTextHex,
                                onHexColorChange = {
                                    if (!currentTheme.isBuiltIn) {
                                        onAction(
                                            PageThemeAction.UpdateThemeColors(
                                                themeId = currentTheme.id,
                                                lightBg = currentTheme.lightBgHex,
                                                lightText = it,
                                                darkBg = currentTheme.darkBgHex,
                                                darkText = currentTheme.darkTextHex
                                            )
                                        )
                                    }
                                },
                                enabled = !currentTheme.isBuiltIn
                            )
                        }

                        item(key = "darkBg") {
                            val currentTheme = rememberSetting(settingsProvider) {
                                resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                            }
                            ColorSettingSegmentedItem(
                                title = stringResource(R.string.reader_settings_color_dark_bg),
                                themeId = currentTheme.id,
                                hexColor = currentTheme.darkBgHex,
                                onHexColorChange = {
                                    if (!currentTheme.isBuiltIn) {
                                        onAction(
                                            PageThemeAction.UpdateThemeColors(
                                                themeId = currentTheme.id,
                                                lightBg = currentTheme.lightBgHex,
                                                lightText = currentTheme.lightTextHex,
                                                darkBg = it,
                                                darkText = currentTheme.darkTextHex
                                            )
                                        )
                                    }
                                },
                                enabled = !currentTheme.isBuiltIn
                            )
                        }

                        item(key = "darkText") {
                            val currentTheme = rememberSetting(settingsProvider) {
                                resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                            }
                            ColorSettingSegmentedItem(
                                title = stringResource(R.string.reader_settings_color_dark_text),
                                themeId = currentTheme.id,
                                hexColor = currentTheme.darkTextHex,
                                onHexColorChange = {
                                    if (!currentTheme.isBuiltIn) {
                                        onAction(
                                            PageThemeAction.UpdateThemeColors(
                                                themeId = currentTheme.id,
                                                lightBg = currentTheme.lightBgHex,
                                                lightText = currentTheme.lightTextHex,
                                                darkBg = currentTheme.darkBgHex,
                                                darkText = it
                                            )
                                        )
                                    }
                                },
                                enabled = !currentTheme.isBuiltIn
                            )
                        }

                        item(key = "contrastCheck") {
                            val currentTheme = rememberSetting(settingsProvider) {
                                resolveCurrentTheme(it, builtInThemes, defaultBuiltInTheme)
                            }
                            ThemeContrastCheckRow(theme = currentTheme)
                        }
                    }

                    item(key = "themeMode") {
                        val themeMode = rememberSetting(settingsProvider) { it.themeMode }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_theme_mode),
                            selectedValue = themeMode,
                            options = modes,
                            onSelectOption = { onAction(PageThemeAction.SelectThemeMode(it)) },
                            labelProvider = { stringResource(it.labelRes) },
                            itemLeadingContent = { mode ->
                                Icon(
                                    imageVector = mode.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        )
                    }

                    item(key = "darkImageMode") {
                        val darkImageMode = rememberSetting(settingsProvider) { it.darkImageMode }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_dark_image_mode),
                            selectedValue = darkImageMode,
                            options = DarkImageMode.entries,
                            onSelectOption = { onAction(PageThemeAction.SelectDarkImageMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    DarkImageMode.Original -> stringResource(R.string.reader_settings_dark_image_original)
                                    DarkImageMode.Dimmed -> stringResource(R.string.reader_settings_dark_image_dimmed)
                                    DarkImageMode.DeepDimmed -> stringResource(R.string.reader_settings_dark_image_deep_dimmed)
                                    DarkImageMode.Invert -> stringResource(R.string.reader_settings_dark_image_invert)
                                }
                            }
                        )
                    }

                    item(key = "eyeCareWarmth") {
                        val eyeCareWarmth = rememberSetting(settingsProvider) { it.eyeCareWarmth }
                        val warmthPercent = (eyeCareWarmth * 100f).roundToInt()
                        val badgeText = if (warmthPercent == 0) {
                            stringResource(R.string.reader_settings_eye_care_warmth_off)
                        } else {
                            stringResource(R.string.reader_settings_eye_care_warmth_val, warmthPercent)
                        }
                        AperireSliderItem(
                            title = stringResource(R.string.reader_settings_eye_care_warmth),
                            valueBadgeText = badgeText,
                            value = eyeCareWarmth,
                            onValueChange = { onAction(PageThemeAction.SetEyeCareWarmth(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitThemeChanges) },
                            valueRange = PageThemeSliderDefaults.EyeCareWarmthRange,
                            step = PageThemeSliderDefaults.EyeCareWarmthStep,
                            defaultValue = ReadingSettings.DEFAULT_EYE_CARE_WARMTH,
                            minLabel = stringResource(R.string.reader_settings_eye_care_warmth_off),
                            maxLabel = stringResource(R.string.reader_settings_eye_care_warmth_max),
                        )
                    }
                }
            }

            // --- 2. 页面布局 ---
            section(
                keyPrefix = "page_layout",
                titleRes = R.string.reader_settings_section_page_layout
            ) {
                listGroup(key = "layout") {
                    item(key = "writingMode") {
                        val writingMode = rememberSetting(settingsProvider) { it.writingMode }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_writing_mode),
                            selectedValue = writingMode,
                            options = WritingMode.entries,
                            onSelectOption = { onAction(PageThemeAction.SelectWritingMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    WritingMode.Auto -> stringResource(R.string.reader_settings_writing_mode_auto)
                                    WritingMode.Horizontal -> stringResource(R.string.reader_settings_writing_mode_horizontal)
                                    WritingMode.VerticalRtl -> stringResource(R.string.reader_settings_writing_mode_vertical_rtl)
                                }
                            }
                        )
                    }

                    item(key = "pagedColumnMode") {
                        val pageMode = rememberSetting(settingsProvider) { it.pageMode }
                        val writingMode = rememberSetting(settingsProvider) { it.writingMode }
                        val pagedColumnMode = rememberSetting(settingsProvider) { it.pagedColumnMode }
                        val isColumnsEnabled = pageMode == PageMode.Paged && writingMode != WritingMode.VerticalRtl
                        val disabledSubtitle = when {
                            pageMode != PageMode.Paged -> stringResource(R.string.reader_settings_paged_columns_disabled_scroll)
                            writingMode == WritingMode.VerticalRtl -> stringResource(R.string.reader_settings_paged_columns_disabled_vertical)
                            else -> null
                        }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_paged_columns),
                            subtitle = disabledSubtitle,
                            selectedValue = pagedColumnMode,
                            options = PagedColumnMode.entries,
                            enabled = isColumnsEnabled,
                            onSelectOption = { onAction(PageThemeAction.SelectPagedColumnMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    PagedColumnMode.Auto -> stringResource(R.string.reader_settings_paged_columns_auto)
                                    PagedColumnMode.Single -> stringResource(R.string.reader_settings_paged_columns_single)
                                    PagedColumnMode.Double -> stringResource(R.string.reader_settings_paged_columns_double)
                                }
                            }
                        )
                    }

                    item(key = "screenOrientation") {
                        val screenOrientation = rememberSetting(settingsProvider) { it.screenOrientation }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_screen_orientation),
                            selectedValue = screenOrientation,
                            options = ScreenOrientation.entries,
                            onSelectOption = { onAction(PageThemeAction.SelectScreenOrientation(it)) },
                            labelProvider = { orientation ->
                                when (orientation) {
                                    ScreenOrientation.System -> stringResource(R.string.reader_settings_screen_orientation_system)
                                    ScreenOrientation.Portrait -> stringResource(R.string.reader_settings_screen_orientation_portrait)
                                    ScreenOrientation.Landscape -> stringResource(R.string.reader_settings_screen_orientation_landscape)
                                }
                            }
                        )
                    }
                }
            }

            // --- 3. 页面边距 ---
            val verticalMarginRange = if (effectiveIsVertical) {
                PageThemeSliderDefaults.VerticalWritingVerticalMarginRange
            } else {
                PageThemeSliderDefaults.VerticalMarginRange
            }
            val verticalMarginMaxLabelRes = if (effectiveIsVertical) {
                R.string.reader_settings_margin_vertical_max_vertical_writing
            } else {
                R.string.reader_settings_margin_vertical_max
            }
            val defaultMargins = ReadingSettings.DEFAULT.pageMarginsFor(effectiveIsVertical)

            section(
                keyPrefix = "page_margins",
                titleRes = if (effectiveIsVertical) {
                    R.string.reader_settings_section_page_margins_vertical
                } else {
                    R.string.reader_settings_section_page_margins
                }
            ) {
                listGroup(key = "sliders") {
                    item(key = "symmetricMargins") {
                            AperireSwitchItem(
                                title = stringResource(R.string.reader_settings_margin_symmetric),
                                subtitle = stringResource(R.string.reader_settings_margin_symmetric_desc),
                                checked = linkSymmetricMargins,
                                onCheckedChange = { enabled ->
                                    linkSymmetricMargins = enabled
                                    if (enabled) {
                                        val current = settingsProvider().pageMarginsFor(effectiveIsVertical)
                                        if (current.topDp != current.bottomDp ||
                                            current.leftDp != current.rightDp
                                        ) {
                                            onAction(
                                                PageThemeAction.SyncSymmetricMargins(
                                                    vertical = current.topDp,
                                                    horizontal = current.leftDp,
                                                    isVertical = effectiveIsVertical
                                                )
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        animatedItems(
                            targetState = linkSymmetricMargins,
                            transition = AperireSwitchTransition.Crossfade(),
                        ) { symmetric ->
                            if (symmetric) {
                                item(key = "marginVertical") {
                                    val marginVertical = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).topDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_vertical),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginVertical.toInt()),
                                        value = marginVertical,
                                        onValueChange = { onAction(PageThemeAction.SetVerticalMarginsDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = verticalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.topDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                                        maxLabel = stringResource(verticalMarginMaxLabelRes)
                                    )
                                }

                                item(key = "marginHorizontal") {
                                    val marginHorizontal = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).leftDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_horizontal),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginHorizontal.toInt()),
                                        value = marginHorizontal,
                                        onValueChange = { onAction(PageThemeAction.SetHorizontalMarginsDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = PageThemeSliderDefaults.HorizontalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.leftDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                                        maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                                    )
                                }
                            } else {
                                item(key = "marginTop") {
                                    val marginTop = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).topDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_top),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginTop.toInt()),
                                        value = marginTop,
                                        onValueChange = { onAction(PageThemeAction.SetMarginTopDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = verticalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.topDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                                        maxLabel = stringResource(verticalMarginMaxLabelRes)
                                    )
                                }

                                item(key = "marginBottom") {
                                    val marginBottom = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).bottomDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_bottom),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginBottom.toInt()),
                                        value = marginBottom,
                                        onValueChange = { onAction(PageThemeAction.SetMarginBottomDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = verticalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.bottomDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_vertical_min),
                                        maxLabel = stringResource(verticalMarginMaxLabelRes)
                                    )
                                }

                                item(key = "marginLeft") {
                                    val marginLeft = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).leftDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_left),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginLeft.toInt()),
                                        value = marginLeft,
                                        onValueChange = { onAction(PageThemeAction.SetMarginLeftDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = PageThemeSliderDefaults.HorizontalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.leftDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                                        maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                                    )
                                }

                                item(key = "marginRight") {
                                    val marginRight = rememberSetting(settingsProvider) {
                                        it.pageMarginsFor(effectiveIsVertical).rightDp
                                    }
                                    AperireSliderItem(
                                        title = stringResource(R.string.reader_settings_margin_right),
                                        valueBadgeText = stringResource(R.string.reader_settings_margin_val, marginRight.toInt()),
                                        value = marginRight,
                                        onValueChange = { onAction(PageThemeAction.SetMarginRightDp(it, effectiveIsVertical)) },
                                        onValueChangeFinished = { onAction(PageThemeAction.CommitPageMarginsChanges) },
                                        valueRange = PageThemeSliderDefaults.HorizontalMarginRange,
                                        step = PageThemeSliderDefaults.MarginStep,
                                        defaultValue = defaultMargins.rightDp,
                                        minLabel = stringResource(R.string.reader_settings_margin_horizontal_min),
                                        maxLabel = stringResource(R.string.reader_settings_margin_horizontal_max)
                                    )
                                }
                            }
                        }
                }
            }

            // --- 4. 阅读状态栏与画布槽位 ---
            section(
                keyPrefix = "status_bar",
                header = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.status_bar_editor_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.status_bar_editor_shelf_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onAction(PageThemeAction.ResetStatusBarSettings) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = AperireIcons.RestartAlt,
                                contentDescription = stringResource(R.string.status_bar_editor_reset),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            ) {
                block(key = "presets") {
                    val matchedPreset = rememberSetting(settingsProvider) { it.matchedStatusBarPreset() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusBarLayoutPreset.entries.forEach { preset ->
                            AperireCompactFilterChip(
                                label = preset.displayName(),
                                selected = matchedPreset == preset,
                                onClick = { onAction(PageThemeAction.ApplyStatusBarPreset(preset)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                block(key = "mockup") {
                    ViewportMockupCanvas(
                        settingsProvider = settingsProvider,
                        activeSlotForPicker = activeSlotForPicker,
                        onStatusBarSlotClick = { slot -> activeSlotForPicker = ActiveMockupSlot.StatusBar(slot) },
                        onSideEdgeSlotClick = { slot -> activeSlotForPicker = ActiveMockupSlot.SideEdge(slot) },
                        onDismissPicker = { activeSlotForPicker = null },
                        onToggleStatusBarComponent = { slot, comp ->
                            onAction(PageThemeAction.ToggleStatusBarSlotComponent(slot, comp))
                        },
                        onClearStatusBarSlot = { slot ->
                            onAction(PageThemeAction.ClearStatusBarSlot(slot))
                            activeSlotForPicker = null
                        },
                        onToggleSideEdgeComponent = { slot, comp ->
                            onAction(PageThemeAction.ToggleSideEdgeSlotComponent(slot, comp))
                        },
                        onClearSideEdgeSlot = { slot ->
                            onAction(PageThemeAction.ClearSideEdgeSlot(slot))
                            activeSlotForPicker = null
                        }
                    )
                }

                listGroup(key = "variants") {
                    item(key = "chapterPagesVariant") {
                        val chapterPagesVariant = rememberSetting(settingsProvider) { it.chapterPagesVariant }
                        AperireDropdownItem(
                            title = stringResource(R.string.status_bar_variant_chapter_pages),
                            selectedValue = chapterPagesVariant,
                            options = ChapterPagesVariant.entries,
                            onSelectOption = { onAction(PageThemeAction.SetChapterPagesVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    ChapterPagesVariant.CurrentAndTotal -> stringResource(R.string.status_bar_chapter_pages_current_total)
                                    ChapterPagesVariant.Remaining -> stringResource(R.string.status_bar_chapter_pages_remaining)
                                }
                            }
                        )
                    }

                    item(key = "batteryVariant") {
                        val batteryVariant = rememberSetting(settingsProvider) { it.batteryVariant }
                        AperireDropdownItem(
                            title = stringResource(R.string.status_bar_variant_battery),
                            selectedValue = batteryVariant,
                            options = BatteryVariant.entries,
                            onSelectOption = { onAction(PageThemeAction.SetBatteryVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    BatteryVariant.IconOnly -> stringResource(R.string.status_bar_battery_icon_only)
                                    BatteryVariant.PercentageOnly -> stringResource(R.string.status_bar_battery_percentage_only)
                                    BatteryVariant.IconAndPercentage -> stringResource(R.string.status_bar_battery_icon_and_percentage)
                                }
                            }
                        )
                    }

                    item(key = "progressVariant") {
                        val progressVariant = rememberSetting(settingsProvider) { it.progressVariant }
                        AperireDropdownItem(
                            title = stringResource(R.string.status_bar_variant_progress),
                            selectedValue = progressVariant,
                            options = ProgressVariant.entries,
                            onSelectOption = { onAction(PageThemeAction.SetProgressVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    ProgressVariant.TotalPercentage -> stringResource(R.string.status_bar_progress_total_percentage)
                                    ProgressVariant.TotalChapters -> stringResource(R.string.status_bar_progress_total_chapters)
                                    ProgressVariant.StandardPages -> stringResource(R.string.status_bar_progress_standard_pages)
                                }
                            }
                        )
                    }

                    conditionalItem(key = "standardPageChars", visible = isStandardPagesProgress) {
                        val standardPageCharCount = rememberSetting(settingsProvider) { it.standardPageCharCount }
                        AperireSliderItem(
                            title = stringResource(R.string.status_bar_standard_page_chars),
                            valueBadgeText = pluralStringResource(
                                R.plurals.status_bar_standard_page_chars_val,
                                standardPageCharCount,
                                standardPageCharCount
                            ),
                            value = standardPageCharCount.toFloat(),
                            onValueChange = { onAction(PageThemeAction.SetStandardPageCharCount(it.toInt())) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitStatusBarChanges) },
                            valueRange = PageThemeSliderDefaults.StandardPageCharsRange,
                            step = PageThemeSliderDefaults.StandardPageCharsStep,
                            defaultValue = ReadingSettings.DEFAULT.standardPageCharCount.toFloat(),
                            minLabel = stringResource(R.string.status_bar_standard_page_chars_min),
                            maxLabel = stringResource(R.string.status_bar_standard_page_chars_max)
                        )
                    }

                    item(key = "timeRemainingVariant") {
                        val timeRemainingVariant = rememberSetting(settingsProvider) { it.timeRemainingVariant }
                        AperireDropdownItem(
                            title = stringResource(R.string.status_bar_variant_time_remaining),
                            selectedValue = timeRemainingVariant,
                            options = TimeRemainingVariant.entries,
                            onSelectOption = { onAction(PageThemeAction.SetTimeRemainingVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    TimeRemainingVariant.Chapter -> stringResource(R.string.status_bar_time_remaining_chapter)
                                    TimeRemainingVariant.Book -> stringResource(R.string.status_bar_time_remaining_book)
                                }
                            }
                        )
                    }

                    item(key = "readingTimerVariant") {
                        val readingTimerVariant = rememberSetting(settingsProvider) { it.readingTimerVariant }
                        AperireDropdownItem(
                            title = stringResource(R.string.status_bar_variant_reading_timer),
                            selectedValue = readingTimerVariant,
                            options = ReadingTimerVariant.entries,
                            onSelectOption = { onAction(PageThemeAction.SetReadingTimerVariant(it)) },
                            labelProvider = { variant ->
                                when (variant) {
                                    ReadingTimerVariant.Session -> stringResource(R.string.status_bar_reading_timer_session)
                                    ReadingTimerVariant.Today -> stringResource(R.string.status_bar_reading_timer_today)
                                }
                            }
                        )
                    }
                }

                listGroup(key = "typography") {
                    item(key = "fontSize") {
                        val statusBarFontSizeSp = rememberSetting(settingsProvider) { it.statusBarFontSizeSp }
                        AperireSliderItem(
                            title = stringResource(R.string.status_bar_font_size),
                            valueBadgeText = stringResource(R.string.status_bar_font_size_val, statusBarFontSizeSp.roundToInt()),
                            value = statusBarFontSizeSp,
                            onValueChange = { onAction(PageThemeAction.SetStatusBarFontSize(it)) },
                            onValueChangeFinished = { onAction(PageThemeAction.CommitStatusBarChanges) },
                            valueRange = PageThemeSliderDefaults.StatusBarFontSizeRange,
                            step = PageThemeSliderDefaults.StatusBarFontSizeStep,
                            defaultValue = ReadingSettings.DEFAULT.statusBarFontSizeSp,
                            minLabel = stringResource(R.string.status_bar_font_size_min),
                            maxLabel = stringResource(R.string.status_bar_font_size_max)
                        )
                    }

                    item(key = "followBookFont") {
                        val followBookFont = rememberSetting(settingsProvider) { it.statusBarFollowBookFont }
                        AperireSwitchItem(
                            title = stringResource(R.string.status_bar_follow_book_font),
                            subtitle = stringResource(R.string.status_bar_follow_book_font_desc),
                            checked = followBookFont,
                            onCheckedChange = { onAction(PageThemeAction.SetStatusBarFollowBookFont(it)) }
                        )
                    }

                    item(key = "dimmed") {
                        val statusBarDimmed = rememberSetting(settingsProvider) { it.statusBarDimmed }
                        AperireSwitchItem(
                            title = stringResource(R.string.status_bar_dimmed),
                            subtitle = stringResource(R.string.status_bar_dimmed_desc),
                            checked = statusBarDimmed,
                            onCheckedChange = { onAction(PageThemeAction.SetStatusBarDimmed(it)) }
                        )
                    }
                }

                listGroup(key = "side_edges") {
                    item(key = "jumpTrailDisplayMode") {
                        val jumpTrailMode = rememberSetting(settingsProvider) { it.jumpTrailDisplayMode }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_jump_trail),
                            subtitle = stringResource(R.string.reader_settings_jump_trail_desc),
                            selectedValue = jumpTrailMode,
                            options = JumpTrailDisplayMode.entries,
                            onSelectOption = { onAction(PageThemeAction.SelectJumpTrailDisplayMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    JumpTrailDisplayMode.AutoHide -> stringResource(R.string.reader_settings_jump_trail_auto_hide)
                                    JumpTrailDisplayMode.Always -> stringResource(R.string.reader_settings_jump_trail_always)
                                }
                            }
                        )
                    }

                    item(key = "chapterEdgeRailMode") {
                        val chapterEdgeRailMode = rememberSetting(settingsProvider) { it.chapterEdgeRailMode }
                        AperireDropdownItem(
                            title = stringResource(R.string.reader_settings_chapter_edge_rail),
                            subtitle = stringResource(R.string.reader_settings_chapter_edge_rail_desc),
                            selectedValue = chapterEdgeRailMode,
                            options = ChapterEdgeRailMode.entries,
                            onSelectOption = { onAction(PageThemeAction.SelectChapterEdgeRailMode(it)) },
                            labelProvider = { mode ->
                                when (mode) {
                                    ChapterEdgeRailMode.OnDrag -> stringResource(R.string.reader_settings_chapter_edge_rail_on_drag)
                                    ChapterEdgeRailMode.Always -> stringResource(R.string.reader_settings_chapter_edge_rail_always)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun resolveCurrentTheme(
    settings: ReadingSettings,
    builtInThemes: List<ReaderThemeItem>,
    defaultBuiltInTheme: ReaderThemeItem
): ReaderThemeItem =
    settings.customThemes.find { it.id.equals(settings.selectedThemeId, ignoreCase = true) }
        ?: builtInThemes.find { it.id.equals(settings.selectedThemeId, ignoreCase = true) }
        ?: defaultBuiltInTheme

// endregion

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThemeNameSettingsRow(
    theme: ReaderThemeItem,
    isDetailsExpanded: Boolean,
    onToggleDetails: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    initialEditing: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val isBuiltIn = theme.isBuiltIn
    var isEditingName by remember(theme.id) { mutableStateOf(initialEditing && !isBuiltIn) }
    var isDeleted by remember(theme.id) { mutableStateOf(false) }
    val nameState = remember(theme.id) { TextFieldState(theme.name) }
    val focusRequester = remember(theme.id) { FocusRequester() }

    LaunchedEffect(theme.name) {
        if (nameState.text.toString() != theme.name) {
            nameState.setTextAndPlaceCursorAtEnd(theme.name)
        }
    }
    LaunchedEffect(isEditingName) {
        if (isEditingName && !isBuiltIn) {
            focusRequester.requestFocus()
        }
    }

    val latestTheme by rememberUpdatedState(theme)
    val latestOnRename by rememberUpdatedState(onRename)
    val commitThemeRename = {
        if (isEditingName && !isDeleted && !latestTheme.isBuiltIn) {
            val trimmed = nameState.text.toString().trim()
            if (trimmed.isNotBlank() && trimmed != latestTheme.name) {
                latestOnRename(trimmed)
            } else if (trimmed.isBlank()) {
                nameState.setTextAndPlaceCursorAtEnd(latestTheme.name)
            }
        }
    }
    DisposableEffect(theme.id) {
        onDispose { commitThemeRename() }
    }

    val isEditingCustom = !isBuiltIn && isEditingName
    AperireListItem(
        onClick = if (!isEditingCustom) onToggleDetails else null,
        content = {
            if (isEditingCustom) {
                ThemeNameInlineEditor(
                    state = nameState,
                    focusRequester = focusRequester,
                    onClear = {
                        nameState.clearText()
                        focusRequester.requestFocus()
                    },
                    onConfirm = {
                        commitThemeRename()
                        isEditingName = false
                        focusManager.clearFocus()
                    },
                    onDelete = {
                        isDeleted = true
                        isEditingName = false
                        focusManager.clearFocus()
                        onDelete()
                    },
                    onFocusLost = {
                        commitThemeRename()
                        isEditingName = false
                    },
                )
            } else {
                Text(
                    text = theme.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = if (isEditingCustom) {
            null
        } else {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!isBuiltIn) {
                        IconButton(
                            onClick = { isEditingName = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Edit,
                                contentDescription = stringResource(R.string.reader_settings_theme_edit_name),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    AperireExpandChevron(
                        expanded = isDetailsExpanded,
                        size = 22.dp,
                    )
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun ThemeNameInlineEditor(
    state: TextFieldState,
    focusRequester: FocusRequester,
    onClear: () -> Unit,
    onConfirm: () -> Unit,
    onDelete: () -> Unit,
    onFocusLost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    var hasFocusedOnce by remember(state) { mutableStateOf(false) }
    val canConfirm = state.text.isNotBlank()

    Column(
        verticalArrangement = Arrangement.spacedBy(ThemeNameEditorLabelGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.reader_settings_theme_name_label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThemeNameEditorActionGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = ThemeNameEditorFieldShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .weight(1f)
                    .height(ThemeNameEditorFieldHeight),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = ThemeNameEditorStartPadding,
                            end = ThemeNameEditorEndPadding,
                        ),
                ) {
                    BasicTextField(
                        state = state,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { onConfirm() },
                        decorator = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (state.text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.reader_settings_theme_name_label),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasFocusedOnce = true
                                } else if (hasFocusedOnce) {
                                    onFocusLost()
                                }
                            },
                    )
                    if (state.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.click()
                                onClear()
                            },
                            modifier = Modifier.size(ThemeNameEditorClearButtonSize),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(DesignSystemR.string.action_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(ThemeNameEditorClearIconSize),
                            )
                        }
                    }
                }
            }

            ThemeNameSplitActions(
                confirmEnabled = canConfirm,
                onConfirm = {
                    haptics.click()
                    onConfirm()
                },
                onDelete = {
                    haptics.click()
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun ThemeNameSplitActions(
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val confirmContainerColor = if (confirmEnabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = THEME_NAME_DISABLED_ALPHA)
    }
    val confirmContentColor = if (confirmEnabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = THEME_NAME_DISABLED_ALPHA)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(ThemeNameSplitButtonGap),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = ThemeNameSplitButtonWidth, height = ThemeNameSplitButtonHeight)
                .clip(ThemeNameConfirmButtonShape)
                .background(confirmContainerColor)
                .clickable(
                    enabled = confirmEnabled,
                    role = Role.Button,
                    onClick = onConfirm,
                ),
        ) {
            Icon(
                imageVector = AperireIcons.Check,
                contentDescription = stringResource(R.string.reader_settings_theme_confirm_name),
                tint = confirmContentColor,
                modifier = Modifier.size(ThemeNameSplitButtonIconSize),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = ThemeNameSplitButtonWidth, height = ThemeNameSplitButtonHeight)
                .clip(ThemeNameDeleteButtonShape)
                .background(MaterialTheme.colorScheme.errorContainer)
                .clickable(
                    role = Role.Button,
                    onClick = onDelete,
                ),
        ) {
            Icon(
                imageVector = AperireIcons.Delete,
                contentDescription = stringResource(R.string.reader_settings_theme_delete_preset),
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(ThemeNameSplitButtonIconSize),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColorSettingSegmentedItem(
    title: String,
    themeId: String,
    hexColor: String,
    onHexColorChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val color = remember(themeId, hexColor) { parseHexColor(hexColor) }
    var isPickerOpen by remember(themeId) { mutableStateOf(false) }
    val textState = remember(themeId) { TextFieldState(hexColor) }
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnHexColorChange by rememberUpdatedState(onHexColorChange)

    LaunchedEffect(hexColor) {
        if (textState.text.toString() != hexColor) {
            textState.setTextAndPlaceCursorAtEnd(hexColor)
        }
    }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.collect { current ->
            if (latestEnabled && isValidHexColor(current)) {
                val parsedHex = parseHexColor(current.removePrefix("#")).toHex()
                if (parsedHex != hexColor) {
                    latestOnHexColorChange(parsedHex)
                }
            }
        }
    }

    val textInput = textState.text.toString()
    val isHexValid = remember(textInput) {
        isValidHexColor(textInput)
    }

    AperireListItem(
        onClick = { if (enabled) isPickerOpen = true },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
                    },
                    border = if (enabled && !isHexValid && textInput.isNotEmpty()) {
                        BorderStroke(width = 1.25.dp, color = MaterialTheme.colorScheme.error)
                    } else {
                        null
                    },
                    modifier = Modifier
                        .width(86.dp)
                        .height(34.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        BasicTextField(
                            state = textState,
                            readOnly = !enabled,
                            inputTransformation = InputTransformation {
                                val normalized = asCharSequence().toString().take(7).uppercase()
                                if (normalized != asCharSequence().toString()) {
                                    replace(0, length, normalized)
                                }
                            },
                            textStyle = TextStyle(
                                fontFamily = RoundedUiFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                }
                            ),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            cursorBrush = if (enabled) SolidColor(MaterialTheme.colorScheme.primary) else SolidColor(Color.Transparent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    if (!focusState.isFocused && !isValidHexColor(textState.text.toString())) {
                                        textState.setTextAndPlaceCursorAtEnd(hexColor)
                                    }
                                }
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = color,
                    border = BorderStroke(
                        1.5.dp,
                        if (enabled) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled) { isPickerOpen = true }
                ) {}
            }
        },
        modifier = modifier.fillMaxWidth()
    )

    if (isPickerOpen) {
        AperireColorPickerDialog(
            title = title,
            initialColorHex = hexColor,
            onConfirm = { newHex ->
                onHexColorChange(newHex)
                isPickerOpen = false
            },
            onDismiss = { isPickerOpen = false }
        )
    }
}

@Composable
private fun ThemeContrastCheckRow(
    theme: ReaderThemeItem,
    modifier: Modifier = Modifier,
) {
    val lightBg = remember(theme.lightBgHex) { parseHexColor(theme.lightBgHex) }
    val lightText = remember(theme.lightTextHex) { parseHexColor(theme.lightTextHex) }
    val darkBg = remember(theme.darkBgHex) { parseHexColor(theme.darkBgHex) }
    val darkText = remember(theme.darkTextHex) { parseHexColor(theme.darkTextHex) }

    val lightRatio = remember(lightBg, lightText) { lightText.contrastRatio(lightBg) }
    val lightPass = remember(lightBg, lightText) {
        lightText.hasEnoughContrast(lightBg, ContrastThreshold.WcagAaNormalText)
    }
    val darkRatio = remember(darkBg, darkText) { darkText.contrastRatio(darkBg) }
    val darkPass = remember(darkBg, darkText) {
        darkText.hasEnoughContrast(darkBg, ContrastThreshold.WcagAaNormalText)
    }

    AperireListItem(
        onClick = null,
        content = {
            Text(
                text = stringResource(R.string.reader_settings_theme_contrast_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContrastBadge(
                    label = stringResource(
                        R.string.reader_settings_theme_contrast_light_badge,
                        String.format(Locale.US, "%.1f", lightRatio),
                    ),
                    passed = lightPass,
                )
                ContrastBadge(
                    label = stringResource(
                        R.string.reader_settings_theme_contrast_dark_badge,
                        String.format(Locale.US, "%.1f", darkRatio),
                    ),
                    passed = darkPass,
                )
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun ContrastBadge(
    label: String,
    passed: Boolean,
) {
    val containerColor = if (passed) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (passed) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

// endregion

// region 3. 画布槽位与拾色器组件

@Composable
private fun ViewportMockupCanvas(
    settingsProvider: () -> ReadingSettings,
    activeSlotForPicker: ActiveMockupSlot?,
    onStatusBarSlotClick: (StatusBarSlot) -> Unit,
    onSideEdgeSlotClick: (SideEdgeSlot) -> Unit,
    onDismissPicker: () -> Unit,
    onToggleStatusBarComponent: (StatusBarSlot, StatusBarComponent) -> Unit,
    onClearStatusBarSlot: (StatusBarSlot) -> Unit,
    onToggleSideEdgeComponent: (SideEdgeSlot, SideEdgeComponent) -> Unit,
    onClearSideEdgeSlot: (SideEdgeSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = rememberSetting(settingsProvider) { it }
    val context = LocalContext.current
    val appearanceSettings = LocalAppearanceSettings.current
    val bookThemeSeed = LocalBookThemeSeed.current
    val isSystemDark = isSystemInDarkTheme()
    val previewColors = remember(
        settings.selectedThemeId,
        settings.customThemes,
        settings.themeMode,
        isSystemDark,
        context,
        appearanceSettings,
        bookThemeSeed,
    ) {
        settings.resolveColors(
            context = context,
            appearanceSettings = appearanceSettings,
            isSystemInDark = isSystemDark,
            bookThemeSeed = bookThemeSeed,
        )
    }
    val previewFontFamily = rememberStatusBarFontFamily(settings)
    val previewContentAlpha = if (settings.statusBarDimmed) 0.55f else 0.88f
    val previewContentColor = previewColors.onBackground.copy(alpha = previewContentAlpha)
    val previewSkeletonColor = previewColors.onBackground.copy(alpha = 0.10f)
    val activeStatusBarSlot = (activeSlotForPicker as? ActiveMockupSlot.StatusBar)?.slot
    val activeSideEdgeSlot = (activeSlotForPicker as? ActiveMockupSlot.SideEdge)?.slot

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = previewColors.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.20f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusBarSlotRow(
                slots = HeaderSlots,
                settings = settings,
                previewForeground = previewColors.onBackground,
                previewContentColor = previewContentColor,
                previewFontFamily = previewFontFamily,
                activeSlotForPicker = activeStatusBarSlot,
                onSlotClick = onStatusBarSlotClick,
                onDismissPicker = onDismissPicker,
                onTogglePickerComponent = onToggleStatusBarComponent,
                onClearSlot = onClearStatusBarSlot
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SideEdgeSlotTargetBox(
                    slot = SideEdgeSlot.Left,
                    components = settings.leftEdgeComponents,
                    oppositeComponents = settings.rightEdgeComponents,
                    settings = settings,
                    previewForeground = previewColors.onBackground,
                    isPickerActive = activeSideEdgeSlot == SideEdgeSlot.Left,
                    onClick = { onSideEdgeSlotClick(SideEdgeSlot.Left) },
                    onDismissPicker = onDismissPicker,
                    onToggleComponent = { comp -> onToggleSideEdgeComponent(SideEdgeSlot.Left, comp) },
                    onClearSlot = { onClearSideEdgeSlot(SideEdgeSlot.Left) }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = previewSkeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(8.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = previewSkeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .height(8.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = previewSkeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.96f)
                            .height(8.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = previewSkeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(8.dp)
                    ) {}
                }

                SideEdgeSlotTargetBox(
                    slot = SideEdgeSlot.Right,
                    components = settings.rightEdgeComponents,
                    oppositeComponents = settings.leftEdgeComponents,
                    settings = settings,
                    previewForeground = previewColors.onBackground,
                    isPickerActive = activeSideEdgeSlot == SideEdgeSlot.Right,
                    onClick = { onSideEdgeSlotClick(SideEdgeSlot.Right) },
                    onDismissPicker = onDismissPicker,
                    onToggleComponent = { comp -> onToggleSideEdgeComponent(SideEdgeSlot.Right, comp) },
                    onClearSlot = { onClearSideEdgeSlot(SideEdgeSlot.Right) }
                )
            }

            StatusBarSlotRow(
                slots = FooterSlots,
                settings = settings,
                previewForeground = previewColors.onBackground,
                previewContentColor = previewContentColor,
                previewFontFamily = previewFontFamily,
                activeSlotForPicker = activeStatusBarSlot,
                onSlotClick = onStatusBarSlotClick,
                onDismissPicker = onDismissPicker,
                onTogglePickerComponent = onToggleStatusBarComponent,
                onClearSlot = onClearStatusBarSlot
            )
        }
    }
}

@Composable
private fun SideEdgeSlotTargetBox(
    slot: SideEdgeSlot,
    components: List<SideEdgeComponent>,
    oppositeComponents: List<SideEdgeComponent>,
    settings: ReadingSettings,
    previewForeground: Color,
    isPickerActive: Boolean,
    onClick: () -> Unit,
    onDismissPicker: () -> Unit,
    onToggleComponent: (SideEdgeComponent) -> Unit,
    onClearSlot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasContent = components.isNotEmpty()
    val borderColor = when {
        isPickerActive -> MaterialTheme.colorScheme.primary
        hasContent -> previewForeground.copy(alpha = 0.24f)
        else -> previewForeground.copy(alpha = 0.14f)
    }
    val containerColor = when {
        isPickerActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        hasContent -> previewForeground.copy(alpha = 0.06f)
        else -> Color.Transparent
    }

    val touchAnchor = rememberPopoverTouchAnchorState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(40.dp)
            .fillMaxHeight()
            .aperirePopoverTouchAnchor(touchAnchor)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = containerColor,
            border = BorderStroke(if (isPickerActive) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                if (hasContent) {
                    SideEdgeSlotPreview(
                        components = components,
                        settings = settings,
                        previewForeground = previewForeground
                    )
                } else {
                    Text(
                        text = stringResource(R.string.status_bar_editor_empty_slot),
                        style = MaterialTheme.typography.labelSmall,
                        color = previewForeground.copy(alpha = 0.35f)
                    )
                }
            }
        }

        SideEdgeSlotPickerMenu(
            expanded = isPickerActive,
            slot = slot,
            currentComponents = components,
            oppositeComponents = oppositeComponents,
            onDismiss = onDismissPicker,
            onToggleComponent = onToggleComponent,
            onClearSlot = onClearSlot,
            anchorOffset = touchAnchor.offset,
        )
    }
}

@Composable
private fun SideEdgeSlotPreview(
    components: List<SideEdgeComponent>,
    settings: ReadingSettings,
    previewForeground: Color
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        components.forEach { component ->
            when (component) {
                SideEdgeComponent.JumpTrail -> SideEdgeJumpTrailMiniPreview(
                    alphaScale = if (settings.jumpTrailDisplayMode == JumpTrailDisplayMode.Always) 1f else 0.65f,
                    foreground = previewForeground
                )
                SideEdgeComponent.EdgeBrightness -> SideEdgeBrightnessMiniPreview(
                    foreground = previewForeground
                )
                SideEdgeComponent.ChapterEdgeRail -> SideEdgeTrackMiniPreview(
                    fillFromBottom = false,
                    trackHeight = 38.dp,
                    fillFraction = 0.45f,
                    alphaScale = if (settings.chapterEdgeRailMode == ChapterEdgeRailMode.Always) 1f else 0.55f,
                    foreground = previewForeground
                )
            }
        }
    }
}

@Composable
private fun SideEdgeJumpTrailMiniPreview(
    alphaScale: Float,
    foreground: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(8.dp)
                .clip(PillShape)
                .background(foreground.copy(alpha = 0.78f * alphaScale))
        )
        Box(
            modifier = Modifier
                .size(3.5.dp)
                .clip(CircleShape)
                .background(foreground.copy(alpha = 0.58f * alphaScale))
        )
        Box(
            modifier = Modifier
                .size(3.dp)
                .clip(CircleShape)
                .background(foreground.copy(alpha = 0.44f * alphaScale))
        )
        Box(
            modifier = Modifier
                .size(2.5.dp)
                .clip(CircleShape)
                .background(foreground.copy(alpha = 0.32f * alphaScale))
        )
    }
}

@Composable
private fun SideEdgeBrightnessMiniPreview(
    foreground: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = AperireIcons.SettingsBrightness,
            contentDescription = null,
            tint = foreground.copy(alpha = 0.78f),
            modifier = Modifier.size(11.dp)
        )
        SideEdgeTrackMiniPreview(
            fillFromBottom = true,
            trackHeight = 28.dp,
            fillFraction = 0.58f,
            alphaScale = 0.85f,
            foreground = foreground
        )
    }
}

@Composable
private fun SideEdgeTrackMiniPreview(
    fillFromBottom: Boolean,
    trackHeight: Dp,
    fillFraction: Float,
    alphaScale: Float,
    foreground: Color
) {
    val thumbSize = 5.5.dp
    val clamped = fillFraction.coerceIn(0f, 1f)
    val fillHeight = (trackHeight * clamped).coerceAtLeast(3.dp)
    val thumbOffsetFromAnchor = (fillHeight - thumbSize / 2f).coerceIn(0.dp, trackHeight - thumbSize)

    Box(
        contentAlignment = if (fillFromBottom) Alignment.BottomCenter else Alignment.TopCenter,
        modifier = Modifier
            .width(10.dp)
            .height(trackHeight)
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .clip(PillShape)
                .background(foreground.copy(alpha = 0.18f * alphaScale))
        )
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(fillHeight)
                .clip(PillShape)
                .background(foreground.copy(alpha = 0.62f * alphaScale))
        )
        Box(
            modifier = Modifier
                .padding(
                    top = if (fillFromBottom) 0.dp else thumbOffsetFromAnchor,
                    bottom = if (fillFromBottom) thumbOffsetFromAnchor else 0.dp
                )
                .size(thumbSize)
                .clip(CircleShape)
                .background(foreground.copy(alpha = 0.88f * alphaScale))
        )
    }
}

@Composable
private fun SideEdgeSlotPickerMenu(
    expanded: Boolean,
    slot: SideEdgeSlot,
    currentComponents: List<SideEdgeComponent>,
    oppositeComponents: List<SideEdgeComponent>,
    onDismiss: () -> Unit,
    onToggleComponent: (SideEdgeComponent) -> Unit,
    onClearSlot: () -> Unit,
    anchorOffset: IntOffset? = null,
) {
    val oppositeBadgeLabel = when (slot.opposite) {
        SideEdgeSlot.Left -> stringResource(R.string.status_bar_side_badge_left)
        SideEdgeSlot.Right -> stringResource(R.string.status_bar_side_badge_right)
    }

    SlotMultiChoiceMenu(
        expanded = expanded,
        items = AllSideEdgeComponents,
        currentItems = currentComponents,
        onToggleItem = onToggleComponent,
        onClearSlot = onClearSlot,
        onDismiss = onDismiss,
        alignment = when (slot) {
            SideEdgeSlot.Left -> PopoverAlignment.Start
            SideEdgeSlot.Right -> PopoverAlignment.End
        },
        anchorOffset = anchorOffset,
        title = slot.displayName(),
        itemLabel = { it.displayName() },
        itemIcon = { it.icon() },
        width = 248.dp,
        badgeLabel = { component ->
            if (component in oppositeComponents) oppositeBadgeLabel else null
        },
    )
}

@Composable
private fun StatusBarSlotRow(
    slots: List<Pair<StatusBarSlot, Alignment>>,
    settings: ReadingSettings,
    previewForeground: Color,
    previewContentColor: Color,
    previewFontFamily: FontFamily,
    activeSlotForPicker: StatusBarSlot?,
    onSlotClick: (StatusBarSlot) -> Unit,
    onDismissPicker: () -> Unit,
    onTogglePickerComponent: (StatusBarSlot, StatusBarComponent) -> Unit,
    onClearSlot: (StatusBarSlot) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        slots.forEach { (slot, alignment) ->
            SlotTargetBox(
                slot = slot,
                components = settings.getSlotComponents(slot),
                slotAlignment = alignment,
                settings = settings,
                previewForeground = previewForeground,
                previewContentColor = previewContentColor,
                previewFontFamily = previewFontFamily,
                isPickerActive = (activeSlotForPicker == slot),
                onClick = { onSlotClick(slot) },
                onDismissPicker = onDismissPicker,
                onTogglePickerComponent = { comp -> onTogglePickerComponent(slot, comp) },
                onClearSlot = { onClearSlot(slot) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SlotTargetBox(
    slot: StatusBarSlot,
    components: List<StatusBarComponent>,
    slotAlignment: Alignment,
    settings: ReadingSettings,
    previewForeground: Color,
    previewContentColor: Color,
    previewFontFamily: FontFamily,
    isPickerActive: Boolean,
    onClick: () -> Unit,
    onDismissPicker: () -> Unit,
    onTogglePickerComponent: (StatusBarComponent) -> Unit,
    onClearSlot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasContent = components.isNotEmpty()
    val borderColor = when {
        isPickerActive -> MaterialTheme.colorScheme.primary
        hasContent -> previewForeground.copy(alpha = 0.24f)
        else -> previewForeground.copy(alpha = 0.14f)
    }
    val containerColor = when {
        isPickerActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        hasContent -> previewForeground.copy(alpha = 0.06f)
        else -> Color.Transparent
    }

    val touchAnchor = rememberPopoverTouchAnchorState()

    Box(
        contentAlignment = slotAlignment,
        modifier = modifier
            .height(36.dp)
            .aperirePopoverTouchAnchor(touchAnchor)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = containerColor,
            border = BorderStroke(if (isPickerActive) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
        ) {
            Box(
                contentAlignment = slotAlignment,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 7.dp)
            ) {
                if (hasContent) {
                    StatusBarSlotPreview(
                        components = components,
                        settings = settings,
                        slotAlignment = slotAlignment,
                        contentColor = previewContentColor,
                        fontFamily = previewFontFamily
                    )
                } else {
                    Text(
                        text = stringResource(R.string.status_bar_editor_empty_slot),
                        style = MaterialTheme.typography.labelSmall,
                        color = previewForeground.copy(alpha = 0.35f)
                    )
                }
            }
        }

        SlotPickerMenu(
            expanded = isPickerActive,
            slot = slot,
            currentComponents = components,
            onDismiss = onDismissPicker,
            onToggleComponent = onTogglePickerComponent,
            onClearSlot = onClearSlot,
            anchorOffset = touchAnchor.offset,
        )
    }
}

@Composable
private fun SlotPickerMenu(
    expanded: Boolean,
    slot: StatusBarSlot,
    currentComponents: List<StatusBarComponent>,
    onDismiss: () -> Unit,
    onToggleComponent: (StatusBarComponent) -> Unit,
    onClearSlot: () -> Unit,
    anchorOffset: IntOffset? = null,
) {
    SlotMultiChoiceMenu(
        expanded = expanded,
        items = AllStatusBarComponents,
        currentItems = currentComponents,
        onToggleItem = onToggleComponent,
        onClearSlot = onClearSlot,
        onDismiss = onDismiss,
        alignment = when (slot) {
            StatusBarSlot.HeaderLeft, StatusBarSlot.FooterLeft -> PopoverAlignment.Start
            StatusBarSlot.HeaderCenter, StatusBarSlot.FooterCenter -> PopoverAlignment.Center
            StatusBarSlot.HeaderRight, StatusBarSlot.FooterRight -> PopoverAlignment.End
        },
        anchorOffset = anchorOffset,
        anchorVerticalToBounds = true,
        title = stringResource(
            R.string.status_bar_slot_picker_title,
            slot.displayName(),
            currentComponents.size,
            ReadingSettings.MAX_COMPONENTS_PER_STATUS_BAR_SLOT,
        ),
        itemLabel = { it.displayName() },
        itemIcon = { it.icon() },
        width = 236.dp,
        maxSelectableCount = ReadingSettings.MAX_COMPONENTS_PER_STATUS_BAR_SLOT,
    )
}

@Composable
private fun <T> SlotMultiChoiceMenu(
    expanded: Boolean,
    items: List<T>,
    currentItems: List<T>,
    onToggleItem: (T) -> Unit,
    onClearSlot: () -> Unit,
    onDismiss: () -> Unit,
    alignment: PopoverAlignment,
    title: String,
    itemLabel: @Composable (T) -> String,
    itemIcon: (T) -> ImageVector,
    width: Dp,
    anchorOffset: IntOffset? = null,
    anchorVerticalToBounds: Boolean = false,
    maxSelectableCount: Int = Int.MAX_VALUE,
    badgeLabel: (@Composable (T) -> String?)? = null,
) {
    val isFull = currentItems.size >= maxSelectableCount
    val groupCount = if (currentItems.isNotEmpty()) 2 else 1
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        alignment = alignment,
        anchorOffset = anchorOffset,
        anchorVerticalToBounds = anchorVerticalToBounds,
        gap = if (anchorOffset != null && !anchorVerticalToBounds) {
            AperireMenuDefaults.TouchAnchorSpacing
        } else {
            AperireMenuDefaults.AnchorSpacing
        },
        width = width,
    ) {
        AperireScrollableMenuGroup(
            maxHeight = StatusBarSlotMenuMaxHeight,
            shapes = MenuDefaults.groupShape(index = 0, count = groupCount),
            title = title,
        ) {
            items.forEachIndexed { index, component ->
                val isSelected = component in currentItems
                AperireCheckableMenuItem(
                    text = { Text(itemLabel(component)) },
                    checked = isSelected,
                    onCheckedChange = { onToggleItem(component) },
                    enabled = isSelected || !isFull,
                    shapes = MenuDefaults.itemShape(index = index, count = items.size),
                    leadingIcon = { Icon(imageVector = itemIcon(component), contentDescription = null) },
                    trailingContent = if (badgeLabel != null && badgeLabel(component) != null) {
                        {
                            val label = badgeLabel(component).orEmpty()
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }
        if (currentItems.isNotEmpty()) {
            AperireMenuGroupDivider()
            AperireMenuActionGroup(
                actions = listOf(
                    AperireMenuAction(
                        label = stringResource(R.string.status_bar_editor_clear_slot),
                        onClick = onClearSlot,
                        icon = AperireIcons.Delete,
                        destructive = true,
                    ),
                ),
                groupIndex = 1,
                groupCount = groupCount,
            )
        }
    }
}

// endregion

// region 5. 状态栏微组件、底层工具与预览

@Composable
private fun StatusBarLayoutPreset.displayName(): String = when (this) {
    StatusBarLayoutPreset.Standard -> stringResource(R.string.status_bar_preset_standard)
    StatusBarLayoutPreset.Book -> stringResource(R.string.status_bar_preset_book)
    StatusBarLayoutPreset.Minimal -> stringResource(R.string.status_bar_preset_minimal)
    StatusBarLayoutPreset.Clean -> stringResource(R.string.status_bar_preset_clean)
}

@Composable
private fun StatusBarSlot.displayName(): String = when (this) {
    StatusBarSlot.HeaderLeft -> stringResource(R.string.status_bar_slot_header_left)
    StatusBarSlot.HeaderCenter -> stringResource(R.string.status_bar_slot_header_center)
    StatusBarSlot.HeaderRight -> stringResource(R.string.status_bar_slot_header_right)
    StatusBarSlot.FooterLeft -> stringResource(R.string.status_bar_slot_footer_left)
    StatusBarSlot.FooterCenter -> stringResource(R.string.status_bar_slot_footer_center)
    StatusBarSlot.FooterRight -> stringResource(R.string.status_bar_slot_footer_right)
}

@Composable
private fun StatusBarComponent.displayName(): String = when (this) {
    StatusBarComponent.BookTitle -> stringResource(R.string.status_bar_component_book_title)
    StatusBarComponent.ChapterTitle -> stringResource(R.string.status_bar_component_chapter_title)
    StatusBarComponent.ChapterPages -> stringResource(R.string.status_bar_component_chapter_pages)
    StatusBarComponent.ReadingProgress -> stringResource(R.string.status_bar_component_reading_progress)
    StatusBarComponent.TimeRemaining -> stringResource(R.string.status_bar_component_time_remaining)
    StatusBarComponent.ReadingTimer -> stringResource(R.string.status_bar_component_reading_timer)
    StatusBarComponent.Time -> stringResource(R.string.status_bar_component_time)
    StatusBarComponent.Battery -> stringResource(R.string.status_bar_component_battery)
}

private fun StatusBarComponent.icon(): ImageVector = when (this) {
    StatusBarComponent.BookTitle -> AperireIcons.Book
    StatusBarComponent.ChapterTitle -> AperireIcons.MenuBook
    StatusBarComponent.ChapterPages -> AperireIcons.Pin
    StatusBarComponent.ReadingProgress -> AperireIcons.Percent
    StatusBarComponent.TimeRemaining -> AperireIcons.HourglassBottom
    StatusBarComponent.ReadingTimer -> AperireIcons.Timer
    StatusBarComponent.Time -> AperireIcons.Schedule
    StatusBarComponent.Battery -> AperireIcons.BatteryFull
}

@Composable
private fun SideEdgeSlot.displayName(): String = when (this) {
    SideEdgeSlot.Left -> stringResource(R.string.status_bar_slot_side_left)
    SideEdgeSlot.Right -> stringResource(R.string.status_bar_slot_side_right)
}

@Composable
private fun SideEdgeComponent.displayName(): String = when (this) {
    SideEdgeComponent.EdgeBrightness -> stringResource(R.string.status_bar_side_component_brightness)
    SideEdgeComponent.ChapterEdgeRail -> stringResource(R.string.status_bar_side_component_chapter_rail)
    SideEdgeComponent.JumpTrail -> stringResource(R.string.status_bar_side_component_jump_trail)
}

private fun SideEdgeComponent.icon(): ImageVector = when (this) {
    SideEdgeComponent.EdgeBrightness -> AperireIcons.SettingsBrightness
    SideEdgeComponent.ChapterEdgeRail -> AperireIcons.DockToRight
    SideEdgeComponent.JumpTrail -> AperireIcons.History
}

@Composable
private fun ThemePresetCircleItem(
    theme: ReaderThemeItem,
    isDark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgHex = if (isDark) theme.darkBgHex else theme.lightBgHex
    val textHex = if (isDark) theme.darkTextHex else theme.lightTextHex
    val previewBg = remember(theme.id, bgHex) { parseHexColor(bgHex) }
    val previewText = remember(theme.id, textHex) { parseHexColor(textHex) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(HoverStateLayerShape)
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(previewBg)
                .border(
                    width = if (isSelected) 3.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        ) {
            Text(
                text = stringResource(R.string.theme_sample_char),
                color = previewText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = theme.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun isValidHexColor(text: String): Boolean {
    val clean = text.trim().removePrefix("#")
    return clean.length == 6 && clean.toLongOrNull(16) != null
}

@Preview(name = "Theme Name Editor Preview", showBackground = true)
@Composable
private fun ThemeNameSettingsRowEditingPreview() {
    AperireTheme {
        ThemeNameSettingsRow(
            theme = ReaderThemeItem(
                id = "custom_wheat",
                name = "麦黄",
                lightBgHex = "#F5EEDB",
                lightTextHex = "#3B2F1E",
                darkBgHex = "#1E1B16",
                darkTextHex = "#D8CEBC",
                isBuiltIn = false,
            ),
            isDetailsExpanded = false,
            onToggleDetails = {},
            onRename = {},
            onDelete = {},
            initialEditing = true,
        )
    }
}

@Preview(name = "Page Theme Settings Preview", showBackground = true)
@Composable
private fun PageThemeSettingsContentPreview() {
    AperireTheme {
        PageThemeSettingsContent(
            settingsProvider = { ReadingSettings() },
            onAction = {}
        )
    }
}

// endregion
