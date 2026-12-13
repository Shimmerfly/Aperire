package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerMotion
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

@Composable
internal fun ChromePanelBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    numericAnchor: Double? = null,
    motion: AperireTickerMotion = AperireTickerMotion.Snappy,
) {
    Surface(
        shape = PillShape,
        color = containerColor,
        modifier = modifier
    ) {
        AperireTickerText(
            text = text,
            numericAnchor = numericAnchor,
            motion = motion,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            horizontalArrangement = Arrangement.Center,
            label = "chrome_panel_badge_ticker",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun ChromePanelHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badges: @Composable RowScope.() -> Unit = {},
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            badges()
        }
        trailing?.invoke()
    }
}

@Composable
internal fun ChromePrimaryToggleButton(
    active: Boolean,
    activeIcon: ImageVector,
    inactiveIcon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    horizontalPadding: Dp = 12.dp,
    iconSize: Dp = 16.dp,
    iconLabelGap: Dp = 4.dp,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    animateIconSwap: Boolean = false,
) {
    val colorSpec = if (animateIconSwap) MotionTokens.snappyToggle<Color>() else MotionTokens.smoothPlacement()
    val containerColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
        animationSpec = colorSpec,
        label = "chrome_toggle_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary,
        animationSpec = colorSpec,
        label = "chrome_toggle_content"
    )

    Surface(
        onClick = onClick,
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.height(height)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        ) {
            if (animateIconSwap) {
                AnimatedContent(
                    targetState = active,
                    transitionSpec = {
                        fadeIn(MotionTokens.snappyToggle()).togetherWith(fadeOut(MotionTokens.snappyToggle()))
                    },
                    label = "chrome_toggle_icon"
                ) { isActive ->
                    Icon(
                        imageVector = if (isActive) activeIcon else inactiveIcon,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize)
                    )
                }
            } else {
                Icon(
                    imageVector = if (active) activeIcon else inactiveIcon,
                    contentDescription = null,
                    modifier = Modifier.size(iconSize)
                )
            }
            Spacer(modifier = Modifier.width(iconLabelGap))
            Text(
                text = label,
                style = textStyle,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun ChromeValueSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueMapper: (Float) -> Float = { it }
) {
    val sliderState = rememberSliderState(
        value = value,
        trackRange = valueRange
    )
    SideEffect {
        if (sliderState.value != value) {
            sliderState.value = value
        }
    }
    Slider(
        state = sliderState,
        onValueChange = { raw ->
            val mapped = valueMapper(raw)
            sliderState.value = mapped
            onValueChange(mapped)
        },
        onValueChangeFinished = {
            onValueChangeFinished(sliderState.value)
        },
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        modifier = modifier
    )
}

@Composable
internal fun ChromeStepperSliderRow(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    canDecrease: Boolean,
    canIncrease: Boolean,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 36.dp,
    valueMapper: (Float) -> Float = { it }
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        IconButton(
            onClick = onDecrease,
            enabled = canDecrease,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(
                imageVector = AperireIcons.Remove,
                contentDescription = decreaseContentDescription,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        ChromeValueSlider(
            value = value,
            valueRange = valueRange,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueMapper = valueMapper,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(
            onClick = onIncrease,
            enabled = canIncrease,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = increaseContentDescription,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
