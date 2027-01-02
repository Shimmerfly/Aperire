package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.rememberBuiltInReaderThemes
import com.dollchestra.aperire.ui.reader.toReadingColors
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReaderChromePalette
import com.dollchestra.aperire.ui.reader.rememberReaderChromePalette
import com.dollchestra.aperire.ui.reader.resolveReaderFontDisplayName
import kotlin.math.roundToInt

private const val FONT_STEP_SP = 1f
private val APPEARANCE_CONTENT_MAX_WIDTH = 640.dp
private val APPEARANCE_CONTENT_HORIZONTAL_PADDING = 16.dp
private val SWATCH_DIAMETER = 30.dp
private val SWATCH_BORDER_ACTIVE = 2.dp
private val SWATCH_BORDER_IDLE = 1.dp

@Immutable
data class ReaderAppearancePanelState(
    val followSystemBrightness: Boolean,
    val brightness: Float,
    val eyeCareWarmth: Float,
    val selectedThemeId: String,
    val themeMode: DarkModePreference,
    val fontSizeSp: Float,
    val fontPreset: String,
    val settings: ReadingSettings,
)

@Immutable
data class ReaderAppearancePanelActions(
    val onPreviewBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    val onCommitBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    val onPreviewEyeCareWarmth: (Float) -> Unit,
    val onCommitEyeCareWarmth: (Float) -> Unit,
    val onSelectTheme: (String) -> Unit,
    val onCycleThemeMode: () -> Unit,
    val onUpdateFontSizeSp: (Float) -> Unit,
    val onCycleQuickFontPreset: () -> Unit,
    val onOpenTypographySettings: () -> Unit,
    val onSliderPeekChange: (Boolean) -> Unit = {},
)

@Composable
fun ReaderAppearancePanel(
    state: ReaderAppearancePanelState,
    actions: ReaderAppearancePanelActions,
    modifier: Modifier = Modifier,
) {
    val chromePalette = rememberReaderChromePalette()
    val readingColors = LocalReadingColors.current
    val haptics = AperireHaptics.current

    val clampedBrightness = state.brightness.coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS,
    )
    val clampedWarmth = state.eyeCareWarmth.coerceIn(
        ReadingSettings.MIN_EYE_CARE_WARMTH,
        ReadingSettings.MAX_EYE_CARE_WARMTH,
    )
    val warmthPercent = (clampedWarmth * 100f).roundToInt().coerceIn(0, 100)

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .widthIn(max = APPEARANCE_CONTENT_MAX_WIDTH)
                .fillMaxWidth()
                .padding(horizontal = APPEARANCE_CONTENT_HORIZONTAL_PADDING),
        ) {
            BrightnessSliderRow(
                followSystem = state.followSystemBrightness,
                brightness = clampedBrightness,
                chromePalette = chromePalette,
                onPreview = { next ->
                    actions.onSliderPeekChange(true)
                    actions.onPreviewBrightness(false, next)
                },
                onCommit = { finalValue ->
                    actions.onSliderPeekChange(false)
                    actions.onCommitBrightness(false, finalValue)
                },
                onToggleAuto = {
                    haptics.toggle(!state.followSystemBrightness)
                    val nextFollow = !state.followSystemBrightness
                    actions.onPreviewBrightness(nextFollow, clampedBrightness)
                    actions.onCommitBrightness(nextFollow, clampedBrightness)
                },
            )

            WarmthSliderRow(
                warmth = clampedWarmth,
                warmthPercent = warmthPercent,
                chromePalette = chromePalette,
                onPreview = { next ->
                    actions.onSliderPeekChange(true)
                    actions.onPreviewEyeCareWarmth(next)
                },
                onCommit = { finalValue ->
                    actions.onSliderPeekChange(false)
                    actions.onCommitEyeCareWarmth(finalValue)
                },
            )

            PaperSwatchAndModeRow(
                customThemes = state.settings.customThemes,
                selectedThemeId = state.selectedThemeId,
                themeMode = state.themeMode,
                isDarkPaper = readingColors.isDark,
                chromePalette = chromePalette,
                onSelectTheme = { id ->
                    haptics.click()
                    actions.onSelectTheme(id)
                },
                onCycleThemeMode = {
                    haptics.click()
                    actions.onCycleThemeMode()
                },
            )

            QuickTypographyRow(
                fontSizeSp = state.fontSizeSp,
                fontDisplayName = resolveReaderFontDisplayName(state.fontPreset, state.settings.customFonts),
                chromePalette = chromePalette,
                onStepFontSize = { delta ->
                    haptics.click()
                    val next = (state.fontSizeSp + delta).coerceIn(
                        ReadingSettings.MIN_FONT_SIZE_SP,
                        ReadingSettings.MAX_FONT_SIZE_SP,
                    )
                    actions.onUpdateFontSizeSp(next)
                },
                onCycleFont = {
                    haptics.click()
                    actions.onCycleQuickFontPreset()
                },
                onOpenMore = {
                    haptics.click()
                    actions.onOpenTypographySettings()
                },
            )
        }
    }
}

@Composable
private fun BrightnessSliderRow(
    followSystem: Boolean,
    brightness: Float,
    chromePalette: ReaderChromePalette,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onToggleAuto: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = AperireIcons.BrightnessLow,
            contentDescription = null,
            tint = chromePalette.muted,
            modifier = Modifier.size(18.dp),
        )
        GroundedAppearanceSlider(
            value = brightness,
            valueRange = ReadingSettings.MIN_CUSTOM_BRIGHTNESS..ReadingSettings.MAX_CUSTOM_BRIGHTNESS,
            chromePalette = chromePalette,
            onValueChange = onPreview,
            onValueChangeFinished = onCommit,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = AperireIcons.BrightnessHigh,
            contentDescription = null,
            tint = chromePalette.muted,
            modifier = Modifier.size(18.dp),
        )
        Surface(
            onClick = onToggleAuto,
            shape = PillShape,
            color = if (followSystem) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                chromePalette.surfaceElevated
            },
            contentColor = if (followSystem) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                chromePalette.muted
            },
        ) {
            Text(
                text = stringResource(R.string.reader_brightness_auto),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun WarmthSliderRow(
    warmth: Float,
    warmthPercent: Int,
    chromePalette: ReaderChromePalette,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = AperireIcons.WbTwilight,
            contentDescription = null,
            tint = chromePalette.muted,
            modifier = Modifier.size(18.dp),
        )
        GroundedAppearanceSlider(
            value = warmth,
            valueRange = ReadingSettings.MIN_EYE_CARE_WARMTH..ReadingSettings.MAX_EYE_CARE_WARMTH,
            chromePalette = chromePalette,
            onValueChange = onPreview,
            onValueChangeFinished = onCommit,
            modifier = Modifier.weight(1f),
        )
        val active = warmthPercent > 0
        Surface(
            shape = PillShape,
            color = if (active) MaterialTheme.colorScheme.secondaryContainer else chromePalette.surfaceElevated,
            contentColor = if (active) MaterialTheme.colorScheme.onSecondaryContainer else chromePalette.muted,
        ) {
            Text(
                text = if (active) {
                    stringResource(R.string.reader_settings_eye_care_warmth_val, warmthPercent)
                } else {
                    stringResource(R.string.reader_appearance_warmth_off_short)
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PaperSwatchAndModeRow(
    customThemes: List<ReaderThemeItem>,
    selectedThemeId: String,
    themeMode: DarkModePreference,
    isDarkPaper: Boolean,
    chromePalette: ReaderChromePalette,
    onSelectTheme: (String) -> Unit,
    onCycleThemeMode: () -> Unit,
) {
    val modeIcon = when (themeMode) {
        DarkModePreference.System -> AperireIcons.Routine
        DarkModePreference.Light -> AperireIcons.LightMode
        DarkModePreference.Dark -> AperireIcons.DarkMode
    }
    val builtIns = rememberBuiltInReaderThemes()
    val themes = remember(customThemes, builtIns) { customThemes + builtIns }
    val current = themes.firstOrNull { it.id.equals(selectedThemeId, ignoreCase = true) }
        ?: builtIns.first { it.id == ReadingSettings.DEFAULT_THEME_ID }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        ) {
            themes.forEach { preset ->
                val colors = remember(preset, isDarkPaper) { preset.toReadingColors(isDarkPaper) }
                CompactThemeSwatch(
                    label = preset.name,
                    background = colors.background,
                    border = chromePalette.border,
                    isSelected = current.id == preset.id,
                    onClick = { onSelectTheme(preset.id) },
                ) {
                    Text(
                        text = stringResource(R.string.theme_sample_char),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                    )
                }
            }
        }

        Surface(
            onClick = onCycleThemeMode,
            shape = PillShape,
            color = chromePalette.surfaceElevated,
            contentColor = chromePalette.content,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = modeIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(themeMode.labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CompactThemeSwatch(
    label: String,
    background: Color,
    border: Color,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.widthIn(min = SWATCH_DIAMETER, max = 64.dp)
            .semantics { if (isSelected) selected = true }
            .clickable(onClick = onClick),
    ) {
        Surface(
            shape = CircleShape,
            color = background,
            border = BorderStroke(
                width = if (isSelected) SWATCH_BORDER_ACTIVE else SWATCH_BORDER_IDLE,
                color = if (isSelected) MaterialTheme.colorScheme.primary else border,
            ),
            modifier = Modifier.size(SWATCH_DIAMETER),
        ) {
            Box(contentAlignment = Alignment.Center) { content() }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickTypographyRow(
    fontSizeSp: Float,
    fontDisplayName: String,
    chromePalette: ReaderChromePalette,
    onStepFontSize: (Float) -> Unit,
    onCycleFont: () -> Unit,
    onOpenMore: () -> Unit,
) {
    val canDecrease = fontSizeSp > ReadingSettings.MIN_FONT_SIZE_SP + 0.01f
    val canIncrease = fontSizeSp < ReadingSettings.MAX_FONT_SIZE_SP - 0.01f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = PillShape,
            color = chromePalette.surfaceElevated,
            contentColor = chromePalette.content,
            modifier = Modifier
                .weight(1f)
                .height(34.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable(
                            enabled = canDecrease,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.reader_appearance_font_decrease),
                            onClick = { onStepFontSize(-FONT_STEP_SP) },
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (canDecrease) chromePalette.content else chromePalette.muted.copy(alpha = 0.4f),
                    )
                }
                Text(
                    text = fontSizeSp.roundToInt().toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = chromePalette.muted,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable(
                            enabled = canIncrease,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.reader_appearance_font_increase),
                            onClick = { onStepFontSize(FONT_STEP_SP) },
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (canIncrease) chromePalette.content else chromePalette.muted.copy(alpha = 0.4f),
                    )
                }
            }
        }

        Surface(
            onClick = onCycleFont,
            shape = PillShape,
            color = chromePalette.surfaceElevated,
            contentColor = chromePalette.content,
            modifier = Modifier.height(34.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Text(
                    text = fontDisplayName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 88.dp),
                )
            }
        }

        Surface(
            onClick = onOpenMore,
            shape = PillShape,
            color = chromePalette.surfaceElevated,
            contentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.height(34.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_appearance_more_typography),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(1.dp))
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun GroundedAppearanceSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    chromePalette: ReaderChromePalette,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderState = rememberSliderState(
        value = value,
        trackRange = valueRange,
    )
    SideEffect {
        if (sliderState.value != value) {
            sliderState.value = value
        }
    }
    Slider(
        state = sliderState,
        onValueChange = { raw ->
            sliderState.value = raw
            onValueChange(raw)
        },
        onValueChangeFinished = {
            onValueChangeFinished(sliderState.value)
        },
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = chromePalette.trackInactive,
        ),
        modifier = modifier,
    )
}
