package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口与状态容器

@Composable
fun AperireColorPickerDialog(
    title: String,
    initialColorHex: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberSaveable(initialColorHex, saver = ColorPickerState.Saver) {
        ColorPickerState.fromHex(initialColorHex)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = ExpressiveShapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = modifier
                .fillMaxWidth(0.92f)
                .widthIn(min = 280.dp, max = 460.dp)
                .padding(vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(modifier = Modifier.height(16.dp))

                ColorPickerContent(state = state)

                Spacer(modifier = Modifier.height(24.dp))

                ColorPickerActionRow(
                    state = state,
                    onConfirm = { onConfirm(state.currentHex) },
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@Stable
private class ColorPickerState(
    hue: Float,
    saturation: Float,
    value: Float,
    hexDraft: String? = null,
) {
    var hue by mutableFloatStateOf(hue)
        private set
    var saturation by mutableFloatStateOf(saturation)
        private set
    var value by mutableFloatStateOf(value)
        private set
    var hexDraft by mutableStateOf(hexDraft)
        private set

    val hueColor: Color
        get() = hsvToColor(hue, 1f, 1f)

    val currentColor: Color
        get() = hsvToColor(hue, saturation, value)

    val currentHex: String
        get() = currentColor.toHex()

    val displayedHexDigits: String
        get() = hexDraft ?: currentHex.removePrefix("#")

    val isHexError: Boolean
        get() = hexDraft != null

    fun updateHue(newHue: Float) {
        hue = newHue
        if (hexDraft != null) hexDraft = null
    }

    fun updateSaturation(newSaturation: Float) {
        saturation = newSaturation
        if (hexDraft != null) hexDraft = null
    }

    fun updateValue(newValue: Float) {
        value = newValue
        if (hexDraft != null) hexDraft = null
    }

    fun updateSaturationAndValue(newSaturation: Float, newValue: Float) {
        saturation = newSaturation
        value = newValue
        if (hexDraft != null) hexDraft = null
    }

    fun updateHexInput(rawInput: String) {
        val hexBody = sanitizeHexDigits(rawInput)
        val parsed = if (hexBody.length == 6) parseOptionalHexColor(hexBody) else null
        if (parsed != null) {
            val hsv = colorToHsv(parsed)
            hue = hsv[0]
            saturation = hsv[1]
            value = hsv[2]
            hexDraft = null
        } else {
            hexDraft = hexBody
        }
    }

    companion object {
        fun fromHex(hex: String): ColorPickerState {
            val hsv = colorToHsv(parseHexColor(hex))
            return ColorPickerState(hsv[0], hsv[1], hsv[2])
        }

        val Saver = listSaver<ColorPickerState, Any?>(
            save = { listOf(it.hue, it.saturation, it.value, it.hexDraft) },
            restore = {
                ColorPickerState(
                    hue = it[0] as Float,
                    saturation = it[1] as Float,
                    value = it[2] as Float,
                    hexDraft = it[3] as String?,
                )
            },
        )
    }
}

// endregion

// region 2. 阶段隔离的拾色面板与通道滑块

@Composable
private fun ColorPickerContent(
    state: ColorPickerState,
    modifier: Modifier = Modifier,
) {
    val channelSliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(ExpressiveShapes.medium)
                .drawBehind { drawRect(state.currentColor) },
        )

        SaturationValuePanel(state = state)

        HueSliderRow(state = state)

        HsvChannelSliderRow(
            label = stringResource(R.string.color_picker_saturation),
            valueProvider = { state.saturation },
            onValueChange = state::updateSaturation,
            colors = channelSliderColors,
        )

        HsvChannelSliderRow(
            label = stringResource(R.string.color_picker_brightness),
            valueProvider = { state.value },
            onValueChange = state::updateValue,
            colors = channelSliderColors,
        )

        HexInputField(state = state)
    }
}

@Composable
private fun ColorPickerActionRow(
    state: ColorPickerState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onDismiss, shape = PillShape) {
            Text(
                text = stringResource(R.string.action_cancel),
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onConfirm,
            enabled = !state.isHexError,
            shape = PillShape,
        ) {
            Text(
                text = stringResource(R.string.action_confirm),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SaturationValuePanel(state: ColorPickerState) {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(175.dp)
            .clip(ExpressiveShapes.large)
            .clearAndSetSemantics {}
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (size.width <= 0 || size.height <= 0) return@awaitEachGesture
                    state.updateSaturationAndValue(
                        newSaturation = (down.position.x / size.width).coerceIn(0f, 1f),
                        newValue = (1f - (down.position.y / size.height)).coerceIn(0f, 1f),
                    )
                    drag(down.id) { change ->
                        change.consume()
                        if (size.width <= 0 || size.height <= 0) return@drag
                        state.updateSaturationAndValue(
                            newSaturation = (change.position.x / size.width).coerceIn(0f, 1f),
                            newValue = (1f - (change.position.y / size.height)).coerceIn(0f, 1f),
                        )
                    }
                }
            }
            .drawWithCache {
                val satBrush = Brush.horizontalGradient(listOf(Color.White, state.hueColor))
                val outerStroke = Stroke(width = 3.dp.toPx())
                val innerStroke = Stroke(width = 2.dp.toPx())
                val outerRadius = 11.dp.toPx()
                val innerRadius = 10.dp.toPx()

                onDrawBehind {
                    drawRect(brush = satBrush)
                    drawRect(brush = ValueOverlayBrush)

                    val centerOffset = Offset(
                        x = state.saturation * size.width,
                        y = (1f - state.value) * size.height,
                    )
                    drawCircle(
                        color = CursorShadowColor,
                        radius = outerRadius,
                        center = centerOffset,
                        style = outerStroke,
                    )
                    drawCircle(
                        color = Color.White,
                        radius = innerRadius,
                        center = centerOffset,
                        style = innerStroke,
                    )
                }
            },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HueSliderRow(state: ColorPickerState) {
    val hue = state.hue
    val sliderState = rememberSliderState(value = hue, trackRange = 0f..360f)
    SideEffect {
        if (sliderState.value != hue) {
            sliderState.value = hue
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val thumbColors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary)

    SliderRowLayout(
        label = stringResource(R.string.color_picker_hue),
        badgeText = "${hue.roundToInt()}°",
        numericAnchor = hue.toDouble(),
    ) {
        Slider(
            state = sliderState,
            onValueChange = { newValue ->
                sliderState.value = newValue
                state.updateHue(newValue)
            },
            interactionSource = interactionSource,
            track = {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(CircleShape)
                        .drawBehind { drawRect(RainbowBrush) },
                )
            },
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    colors = thumbColors,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HsvChannelSliderRow(
    label: String,
    valueProvider: () -> Float,
    onValueChange: (Float) -> Unit,
    colors: SliderColors,
) {
    val channelValue = valueProvider()
    val sliderState = rememberSliderState(value = channelValue, trackRange = 0f..1f)
    SideEffect {
        if (sliderState.value != channelValue) {
            sliderState.value = channelValue
        }
    }
    SliderRowLayout(
        label = label,
        badgeText = "${(channelValue * 100).roundToInt()}%",
        numericAnchor = channelValue.toDouble(),
    ) {
        Slider(
            state = sliderState,
            onValueChange = { newValue ->
                sliderState.value = newValue
                onValueChange(newValue)
            },
            colors = colors,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SliderRowLayout(
    label: String,
    badgeText: String,
    numericAnchor: Double,
    slider: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                AperireTickerText(
                    text = badgeText,
                    numericAnchor = numericAnchor,
                    tabularFigures = true,
                    motion = AperireTickerMotion.Snappy,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    horizontalArrangement = Arrangement.Center,
                    label = "color_picker_slider_ticker",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        slider()
    }
}

@Composable
private fun HexInputField(state: ColorPickerState) {
    OutlinedTextField(
        value = state.displayedHexDigits,
        onValueChange = state::updateHexInput,
        label = { Text("#RRGGBB") },
        prefix = {
            Text(
                text = "#",
                style = TextStyle(
                    fontFamily = RoundedUiFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        },
        isError = state.isHexError,
        singleLine = true,
        textStyle = TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        shape = ExpressiveShapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.25f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

// endregion

// region 3. 色彩模型转换与渐变画笔

private val ValueOverlayBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))

private val RainbowBrush = Brush.horizontalGradient(
    listOf(
        Color(0xFFFF0000),
        Color(0xFFFFFF00),
        Color(0xFF00FF00),
        Color(0xFF00FFFF),
        Color(0xFF0000FF),
        Color(0xFFFF00FF),
        Color(0xFFFF0000),
    ),
)

private val CursorShadowColor = Color.Black.copy(alpha = 0.5f)

private fun sanitizeHexDigits(raw: String): String =
    raw.filter { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }
        .take(6)
        .uppercase(Locale.US)

internal fun colorToHsv(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue

    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min

    val v = max
    val s = if (max == 0f) 0f else delta / max
    val h = when {
        delta == 0f -> 0f
        max == r -> ((g - b) / delta).let { if (it < 0f) it + 6f else it } * 60f
        max == g -> (((b - r) / delta) + 2f) * 60f
        else -> (((r - g) / delta) + 4f) * 60f
    }

    return floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
}

internal fun hsvToColor(hue: Float, saturation: Float, value: Float): Color {
    val h = (hue % 360f).let { if (it < 0f) it + 360f else it }
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)

    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c

    val r1: Float
    val g1: Float
    val b1: Float
    when {
        h < 60f -> { r1 = c; g1 = x; b1 = 0f }
        h < 120f -> { r1 = x; g1 = c; b1 = 0f }
        h < 180f -> { r1 = 0f; g1 = c; b1 = x }
        h < 240f -> { r1 = 0f; g1 = x; b1 = c }
        h < 300f -> { r1 = x; g1 = 0f; b1 = c }
        else -> { r1 = c; g1 = 0f; b1 = x }
    }

    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

// endregion

@Composable
private fun ColorPickerPreviewHost(hue: Float, saturation: Float, value: Float) {
    val state = remember { ColorPickerState(hue, saturation, value) }
    Surface(
        shape = ExpressiveShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.padding(16.dp),
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            ColorPickerContent(state = state)
        }
    }
}

@Preview(name = "Color Picker Content - Normal", showBackground = true, widthDp = 360)
@Composable
private fun ColorPickerContentPreview() {
    AperireTheme {
        ColorPickerPreviewHost(hue = 210f, saturation = 0.8f, value = 0.9f)
    }
}

@Preview(name = "Color Picker Content - Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ColorPickerContentDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        ColorPickerPreviewHost(hue = 340f, saturation = 0.7f, value = 0.95f)
    }
}
