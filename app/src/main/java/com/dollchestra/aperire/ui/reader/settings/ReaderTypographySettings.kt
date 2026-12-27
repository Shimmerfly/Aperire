package com.dollchestra.aperire.ui.reader.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.PunctuationTrimMode
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TextAlignMode
import com.dollchestra.aperire.ui.components.descRes
import com.dollchestra.aperire.ui.components.titleRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SettingsSectionsScope
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.DefaultReaderFontOptions
import java.util.Locale
import kotlin.math.roundToInt

// region 1. 入口与配置契约

private object TypographySliderDefaults {
    val FontSizeRange = ReadingSettings.MIN_FONT_SIZE_SP..ReadingSettings.MAX_FONT_SIZE_SP
    const val FontSizeStep = 0.5f

    val FontWeightRange = ReadingSettings.MIN_FONT_WEIGHT.toFloat()..ReadingSettings.MAX_FONT_WEIGHT.toFloat()
    const val FontWeightStep = 10f

    val LineHeightRange = ReadingSettings.MIN_LINE_HEIGHT_MULTIPLIER..ReadingSettings.MAX_LINE_HEIGHT_MULTIPLIER
    const val LineHeightStep = 0.05f

    val ParagraphSpacingRange = ReadingSettings.MIN_PARAGRAPH_SPACING_DP..ReadingSettings.MAX_PARAGRAPH_SPACING_DP
    const val ParagraphSpacingStep = 2f

    val LetterSpacingRange = ReadingSettings.MIN_LETTER_SPACING_SP..ReadingSettings.MAX_LETTER_SPACING_SP
    const val LetterSpacingStep = 0.5f

    val WordSpacingRange = ReadingSettings.MIN_WORD_SPACING_SP..ReadingSettings.MAX_WORD_SPACING_SP
    const val WordSpacingStep = 0.5f

    val IndentCharsRange = ReadingSettings.MIN_INDENT_CHARS..ReadingSettings.MAX_INDENT_CHARS
    const val IndentCharsStep = 1f
}

@Composable
fun ReaderTypographySettings(
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel(),
    onOpenDisableCssFilters: () -> Unit = {},
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    scrollToTopController: AperireDockScrollToTopController? = null,
    onScrollRemainingPx: (Float) -> Unit = {},
) {
    val settingsState = viewModel.settings.collectAsState()

    TypographySettingsContent(
        settingsProvider = { settingsState.value },
        onAction = viewModel::onTypographyAction,
        onOpenDisableCssFilters = onOpenDisableCssFilters,
        onNavigateToCustomCss = onNavigateToCustomCss,
        onNavigateToFontSettings = onNavigateToFontSettings,
        contentPadding = contentPadding,
        modifier = modifier,
        listState = listState,
        scrollToTopController = scrollToTopController,
        onScrollRemainingPx = onScrollRemainingPx,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TypographySettingsContent(
    settingsProvider: () -> ReadingSettings,
    onAction: (TypographyAction) -> Unit,
    onNavigateToCustomCss: () -> Unit,
    onNavigateToFontSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDisableCssFilters: () -> Unit = {},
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

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.Top,
        modifier = modifier.fillMaxSize()
    ) {
        settingsSections {
            fontSection(
                settingsProvider = settingsProvider,
                onAction = onAction,
                onNavigateToFontSettings = onNavigateToFontSettings
            )
            layoutSection(
                settingsProvider = settingsProvider,
                onAction = onAction
            )
            textProcessingSection(
                settingsProvider = settingsProvider,
                onAction = onAction
            )
            advancedSection(
                settingsProvider = settingsProvider,
                onOpenDisableCssSheet = onOpenDisableCssFilters,
                onNavigateToCustomCss = onNavigateToCustomCss
            )
        }
    }
}

private fun SettingsSectionsScope.fontSection(
    settingsProvider: () -> ReadingSettings,
    onAction: (TypographyAction) -> Unit,
    onNavigateToFontSettings: () -> Unit,
) {
    section(
        keyPrefix = "font",
        titleRes = R.string.reader_settings_section_font
    ) {
        segmentedGroup(key = "override") {
            item(key = "overrideBookFont") {
                val overrideBookFont = rememberSetting(settingsProvider) { it.overrideBookFont }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_override_book_font),
                    checked = overrideBookFont,
                    onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookFont(it)) }
                )
            }
        }

        segmentedGroup(key = "family_size") {
            item(key = "fontFamily") {
                val fontSelection = rememberSetting(settingsProvider) {
                    resolveFontSelection(it.fontPreset, it.fallbackFontPresets, it.customFonts)
                }
                val primaryLabel = fontSelection.primary.resolveLabel()
                val subtitle = if (fontSelection.fallbacks.isEmpty()) {
                    primaryLabel
                } else {
                    (listOf(primaryLabel) + fontSelection.fallbacks.map { it.resolveLabel() })
                        .joinToString(" → ")
                }
                AperireSegmentedNavigationItem(
                    title = stringResource(R.string.reader_settings_font_family),
                    subtitle = subtitle,
                    onClick = onNavigateToFontSettings
                )
            }

            item(key = "fontSize") {
                val fontSizeSp = rememberSetting(settingsProvider) { it.fontSizeSp }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_font_size),
                    valueBadgeText = stringResource(R.string.reader_settings_font_size_val, formatOneDecimal(fontSizeSp)),
                    value = fontSizeSp,
                    onValueChange = { onAction(TypographyAction.SetFontSizeSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.FontSizeRange,
                    step = TypographySliderDefaults.FontSizeStep,
                    defaultValue = ReadingSettings.DEFAULT.fontSizeSp,
                    minLabel = stringResource(R.string.reader_settings_font_size_min),
                    maxLabel = stringResource(R.string.reader_settings_font_size_max)
                )
            }

            item(key = "fontWeight") {
                val fontWeight = rememberSetting(settingsProvider) { it.fontWeight }
                val isStaticCustomFont = rememberSetting(settingsProvider) {
                    resolveFontSelection(it.fontPreset, it.fallbackFontPresets, it.customFonts).isStaticCustomFont
                }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_font_weight),
                    valueBadgeText = stringResource(R.string.reader_settings_font_weight_val, fontWeight),
                    value = fontWeight.toFloat(),
                    onValueChange = { onAction(TypographyAction.SetFontWeight(it.roundToInt())) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.FontWeightRange,
                    step = TypographySliderDefaults.FontWeightStep,
                    defaultValue = ReadingSettings.DEFAULT.fontWeight.toFloat(),
                    subtitle = if (isStaticCustomFont) {
                        stringResource(R.string.reader_settings_static_font_weight_hint)
                    } else {
                        null
                    },
                    minLabel = stringResource(R.string.reader_settings_weight_thin),
                    maxLabel = stringResource(R.string.reader_settings_weight_black)
                )
            }
        }
    }
}

private fun SettingsSectionsScope.layoutSection(
    settingsProvider: () -> ReadingSettings,
    onAction: (TypographyAction) -> Unit,
) {
    section(
        keyPrefix = "layout",
        titleRes = R.string.reader_settings_section_layout
    ) {
        segmentedGroup(key = "override") {
            item(key = "overrideBookLayout") {
                val overrideBookLayout = rememberSetting(settingsProvider) { it.overrideBookLayout }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_override_book_layout),
                    checked = overrideBookLayout,
                    onCheckedChange = { onAction(TypographyAction.ToggleOverrideBookLayout(it)) }
                )
            }
        }

        segmentedGroup(key = "block_spacing") {
            item(key = "lineHeight") {
                val lineHeightMultiplier = rememberSetting(settingsProvider) { it.lineHeightMultiplier }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_line_height),
                    valueBadgeText = stringResource(R.string.reader_settings_line_height_val, formatTwoDecimals(lineHeightMultiplier)),
                    value = lineHeightMultiplier,
                    onValueChange = { onAction(TypographyAction.SetLineHeightMultiplier(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.LineHeightRange,
                    step = TypographySliderDefaults.LineHeightStep,
                    defaultValue = ReadingSettings.DEFAULT.lineHeightMultiplier,
                    minLabel = stringResource(R.string.reader_settings_line_height_min),
                    maxLabel = stringResource(R.string.reader_settings_line_height_max)
                )
            }

            item(key = "paragraphSpacing") {
                val paragraphSpacingDp = rememberSetting(settingsProvider) { it.paragraphSpacingDp }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_paragraph_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_paragraph_spacing_val, paragraphSpacingDp.roundToInt()),
                    value = paragraphSpacingDp,
                    onValueChange = { onAction(TypographyAction.SetParagraphSpacingDp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.ParagraphSpacingRange,
                    step = TypographySliderDefaults.ParagraphSpacingStep,
                    defaultValue = ReadingSettings.DEFAULT.paragraphSpacingDp,
                    minLabel = stringResource(R.string.reader_settings_paragraph_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_paragraph_spacing_max)
                )
            }
        }

        segmentedGroup(key = "char_spacing") {
            item(key = "letterSpacing") {
                val letterSpacingSp = rememberSetting(settingsProvider) { it.letterSpacingSp }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_letter_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_letter_spacing_val, formatOneDecimal(letterSpacingSp)),
                    value = letterSpacingSp,
                    onValueChange = { onAction(TypographyAction.SetLetterSpacingSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.LetterSpacingRange,
                    step = TypographySliderDefaults.LetterSpacingStep,
                    defaultValue = ReadingSettings.DEFAULT.letterSpacingSp,
                    minLabel = stringResource(R.string.reader_settings_letter_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_letter_spacing_max)
                )
            }

            item(key = "wordSpacing") {
                val wordSpacingSp = rememberSetting(settingsProvider) { it.wordSpacingSp }
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_word_spacing),
                    valueBadgeText = stringResource(R.string.reader_settings_word_spacing_val, formatOneDecimal(wordSpacingSp)),
                    value = wordSpacingSp,
                    onValueChange = { onAction(TypographyAction.SetWordSpacingSp(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.WordSpacingRange,
                    step = TypographySliderDefaults.WordSpacingStep,
                    defaultValue = ReadingSettings.DEFAULT.wordSpacingSp,
                    minLabel = stringResource(R.string.reader_settings_word_spacing_min),
                    maxLabel = stringResource(R.string.reader_settings_word_spacing_max)
                )
            }

            item(key = "indentChars") {
                val indentChars = rememberSetting(settingsProvider) { it.indentChars }
                val indentCount = indentChars.roundToInt()
                AperireSegmentedSliderItem(
                    title = stringResource(R.string.reader_settings_indent_chars),
                    valueBadgeText = pluralStringResource(R.plurals.reader_settings_indent_chars_val, indentCount, indentCount),
                    value = indentChars,
                    onValueChange = { onAction(TypographyAction.SetIndentChars(it)) },
                    onValueChangeFinished = { onAction(TypographyAction.CommitTypographyChanges) },
                    valueRange = TypographySliderDefaults.IndentCharsRange,
                    step = TypographySliderDefaults.IndentCharsStep,
                    defaultValue = ReadingSettings.DEFAULT.indentChars,
                    minLabel = stringResource(R.string.reader_settings_indent_min),
                    maxLabel = stringResource(R.string.reader_settings_indent_max)
                )
            }
        }

        segmentedGroup(key = "typesetting") {
            item(key = "textAlign") {
                val textAlign = rememberSetting(settingsProvider) { it.textAlign }
                AperireSegmentedDropdownItem(
                    title = stringResource(R.string.reader_settings_text_align),
                    selectedValue = textAlign,
                    options = TextAlignMode.entries,
                    onOptionSelected = { onAction(TypographyAction.SetTextAlign(it)) },
                    labelProvider = { align ->
                        when (align) {
                            TextAlignMode.Auto -> stringResource(R.string.reader_settings_align_auto)
                            TextAlignMode.Left -> stringResource(R.string.reader_settings_align_left)
                            TextAlignMode.Justify -> stringResource(R.string.reader_settings_align_justify)
                        }
                    },
                    itemLeadingContent = { align ->
                        Icon(
                            imageVector = when (align) {
                                TextAlignMode.Auto -> AperireIcons.MenuBook
                                TextAlignMode.Left -> AperireIcons.FormatAlignLeft
                                TextAlignMode.Justify -> AperireIcons.FormatAlignJustify
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            }

            item(key = "punctuationTrim") {
                val punctuationTrim = rememberSetting(settingsProvider) { it.punctuationTrim }
                AperireSegmentedDropdownItem(
                    title = stringResource(R.string.reader_settings_punctuation_trim),
                    selectedValue = punctuationTrim,
                    options = PunctuationTrimMode.entries,
                    onOptionSelected = { onAction(TypographyAction.SetPunctuationTrim(it)) },
                    labelProvider = { mode ->
                        when (mode) {
                            PunctuationTrimMode.All -> stringResource(R.string.reader_settings_punctuation_trim_all)
                            PunctuationTrimMode.StartOnly -> stringResource(R.string.reader_settings_punctuation_trim_start)
                            PunctuationTrimMode.None -> stringResource(R.string.reader_settings_punctuation_trim_none)
                        }
                    }
                )
            }

            item(key = "autoSpaceCjkLatin") {
                val autoSpaceCjkLatin = rememberSetting(settingsProvider) { it.autoSpaceCjkLatin }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_cjk_latin_spacing),
                    subtitle = stringResource(R.string.reader_settings_cjk_latin_spacing_desc),
                    checked = autoSpaceCjkLatin,
                    onCheckedChange = { onAction(TypographyAction.ToggleAutoSpaceCjkLatin(it)) }
                )
            }

            item(key = "hyphenation") {
                val isHyphenationEnabled = rememberSetting(settingsProvider) { it.isHyphenationEnabled }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_hyphenation),
                    subtitle = stringResource(R.string.reader_settings_hyphenation_desc),
                    checked = isHyphenationEnabled,
                    onCheckedChange = { onAction(TypographyAction.ToggleHyphenation(it)) }
                )
            }
        }
    }
}

private fun SettingsSectionsScope.textProcessingSection(
    settingsProvider: () -> ReadingSettings,
    onAction: (TypographyAction) -> Unit,
) {
    section(
        keyPrefix = "text_processing",
        titleRes = R.string.reader_settings_section_text_processing
    ) {
        segmentedGroup(key = "cleanup") {
            if (ChineseScriptConverter.isSupported) {
                item(key = "chineseConversion") {
                    val chineseConversion = rememberSetting(settingsProvider) { it.chineseConversion }
                    AperireSegmentedDropdownItem(
                        title = stringResource(R.string.reader_settings_chinese_conversion),
                        selectedValue = chineseConversion,
                        options = ChineseConversionMode.entries,
                        onOptionSelected = { onAction(TypographyAction.SetChineseConversion(it)) },
                        labelProvider = { mode ->
                            when (mode) {
                                ChineseConversionMode.None ->
                                    stringResource(R.string.reader_settings_chinese_conversion_none)
                                ChineseConversionMode.ToSimplified ->
                                    stringResource(R.string.reader_settings_chinese_conversion_simplified)
                                ChineseConversionMode.ToTraditional ->
                                    stringResource(R.string.reader_settings_chinese_conversion_traditional)
                            }
                        }
                    )
                }
            }

            item(key = "stripLeadingSpaces") {
                val stripLeadingSpaces = rememberSetting(settingsProvider) { it.stripLeadingParagraphSpaces }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_strip_leading_spaces),
                    subtitle = stringResource(R.string.reader_settings_strip_leading_spaces_desc),
                    checked = stripLeadingSpaces,
                    onCheckedChange = { onAction(TypographyAction.ToggleStripLeadingParagraphSpaces(it)) }
                )
            }

            item(key = "collapseBlankLines") {
                val collapseBlankLines = rememberSetting(settingsProvider) { it.collapseBlankLines }
                AperireSegmentedSwitchItem(
                    title = stringResource(R.string.reader_settings_collapse_blank_lines),
                    subtitle = stringResource(R.string.reader_settings_collapse_blank_lines_desc),
                    checked = collapseBlankLines,
                    onCheckedChange = { onAction(TypographyAction.ToggleCollapseBlankLines(it)) }
                )
            }
        }
    }
}

private fun SettingsSectionsScope.advancedSection(
    settingsProvider: () -> ReadingSettings,
    onOpenDisableCssSheet: () -> Unit,
    onNavigateToCustomCss: () -> Unit,
) {
    section(
        keyPrefix = "advanced",
        titleRes = R.string.reader_settings_section_advanced
    ) {
        segmentedGroup(key = "css") {
            item(key = "disableCss") {
                val disabledCount = rememberSetting(settingsProvider) { it.disabledCssFilters.size }
                val cssSummaryText = when (disabledCount) {
                    0 -> stringResource(R.string.reader_settings_disable_css_summary_none)
                    BookCssStyleFilter.entries.size -> stringResource(R.string.reader_settings_disable_css_summary_all)
                    else -> pluralStringResource(R.plurals.reader_settings_disable_css_summary_count, disabledCount, disabledCount)
                }
                AperireSegmentedNavigationItem(
                    title = stringResource(R.string.reader_settings_disable_css_title),
                    subtitle = cssSummaryText,
                    onClick = onOpenDisableCssSheet
                )
            }

            item(key = "customCss") {
                AperireSegmentedNavigationItem(
                    title = stringResource(R.string.reader_settings_custom_css_title),
                    subtitle = stringResource(R.string.reader_settings_custom_css_subtitle),
                    onClick = onNavigateToCustomCss
                )
            }
        }
    }
}

// endregion

// region 2. 弹窗与派生辅助

@Composable
internal fun DisabledCssFiltersSheet(
    disabledFilters: Set<BookCssStyleFilter>,
    onDismiss: () -> Unit,
    onToggleFilter: (BookCssStyleFilter) -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        DisabledCssFiltersContent(
            disabledFilters = disabledFilters,
            onToggleFilter = onToggleFilter,
            onConfirm = onDismiss,
        )
    }
}

@Composable
internal fun DisabledCssFiltersContent(
    disabledFilters: Set<BookCssStyleFilter>,
    onToggleFilter: (BookCssStyleFilter) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onConfirm: (() -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = {
                        haptics.click()
                        onBack()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(DesignSystemR.string.action_back),
                    )
                }
            }
            Text(
                text = stringResource(R.string.reader_settings_disable_css_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = if (onConfirm == null) 16.dp else 0.dp)
        ) {
            AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = BookCssStyleFilter.entries,
                    key = { it.name }
                ) { filter ->
                    AperireSegmentedSwitchItem(
                        title = stringResource(filter.titleRes),
                        subtitle = stringResource(filter.descRes),
                        checked = filter in disabledFilters,
                        onCheckedChange = { onToggleFilter(filter) }
                    )
                }
            }
        }

        if (onConfirm != null) {
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onConfirm,
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = stringResource(DesignSystemR.string.action_confirm),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Immutable
private data class ResolvedFontLabel(
    val customName: String?,
    @get:StringRes val builtinTitleRes: Int
) {
    @Composable
    fun resolveLabel(): String = customName ?: stringResource(builtinTitleRes)
}

@Immutable
private data class ResolvedFontSelection(
    val primary: ResolvedFontLabel,
    val fallbacks: List<ResolvedFontLabel>,
    val isStaticCustomFont: Boolean
)

private fun resolveSingleFontLabel(
    fontPreset: String,
    customFonts: List<CustomFontItem>
): ResolvedFontLabel {
    val resolved = com.dollchestra.aperire.ui.reader.resolveReaderFontLabel(fontPreset, customFonts)
    return ResolvedFontLabel(
        customName = resolved.customName,
        builtinTitleRes = resolved.builtinTitleRes
    )
}

private fun resolveFontSelection(
    fontPreset: String,
    fallbackFontPresets: List<String>,
    customFonts: List<CustomFontItem>
): ResolvedFontSelection {
    val primaryCustom = customFonts.find { it.id == fontPreset }
    return ResolvedFontSelection(
        primary = resolveSingleFontLabel(fontPreset, customFonts),
        fallbacks = fallbackFontPresets.map { resolveSingleFontLabel(it, customFonts) },
        isStaticCustomFont = primaryCustom != null && !primaryCustom.isVariable
    )
}

private fun formatOneDecimal(value: Float): String = String.format(Locale.US, "%.1f", value)

private fun formatTwoDecimals(value: Float): String = String.format(Locale.US, "%.2f", value)

// endregion

// region 3. 预览

@Preview(name = "Typography Settings Content Preview", showBackground = true)
@Composable
private fun TypographySettingsContentPreview() {
    AperireTheme {
        TypographySettingsContent(
            settingsProvider = { ReadingSettings() },
            onAction = {},
            onNavigateToCustomCss = {},
            onNavigateToFontSettings = {}
        )
    }
}

// endregion
