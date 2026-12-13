package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.AnimationConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.WeeklyActivityBar
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireBrandFlowerEmblem
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.components.rememberDayOfWeekNames
import kotlinx.coroutines.isActive
import java.time.DayOfWeek
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.PI
import kotlin.math.sin

private const val HERO_SPIN_DURATION_MS = 144_000f
private const val HERO_BREATH_CYCLE_MS = 14_000f
private const val HERO_INITIAL_SPIN_DEG = -12f
private const val HERO_BREATH_BASE_SCALE = 1.0075f
private const val HERO_BREATH_AMPLITUDE = 0.0225f
private const val MAX_AMBIENT_FRAME_DELTA_MS = 50f
private const val TWO_PI = (2.0 * PI).toFloat()
private const val DAYS_PER_WEEK = 7
private val HERO_CARD_MIN_HEIGHT = 214.dp

/**
 * 历史页顶部阅读概览卡。
 * 背景花朵采用单调累加相位驱动，非栈顶活跃时原地定格并停止帧回调，避免转场起止瞬间的角度回跳；
 * 装饰层通过 matchParentSize 脱离卡片高度测量，旋转、呼吸与视差仅在 Draw 阶段读取 State。
 */
@Composable
fun HistoryStatsHeroCard(
    summary: ReadingStatisticsSummary,
    scrollParallaxPx: () -> Float,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
    onPrewarmStats: (() -> Unit)? = null,
    isAmbientActive: Boolean = true,
) {
    val isInspection = LocalInspectionMode.current
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val coralPair = accents[ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]
    val isDark = colorScheme.surface.luminance() < 0.5f

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.972f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "bloom_hero_card_scale"
    )

    val shouldRunAmbient = isAmbientActive && !isInspection
    val spinDegState = remember { mutableFloatStateOf(HERO_INITIAL_SPIN_DEG) }
    val breathPhaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldRunAmbient) {
        if (!shouldRunAmbient) return@LaunchedEffect
        var lastFrameNanos = AnimationConstants.UnspecifiedTime
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != AnimationConstants.UnspecifiedTime) {
                    val dtMs = ((frameNanos - lastFrameNanos) / 1_000_000f)
                        .coerceIn(0f, MAX_AMBIENT_FRAME_DELTA_MS)
                    spinDegState.floatValue =
                        (spinDegState.floatValue + dtMs * 360f / HERO_SPIN_DURATION_MS) % 360f
                    breathPhaseState.floatValue =
                        (breathPhaseState.floatValue + dtMs * TWO_PI / HERO_BREATH_CYCLE_MS) % TWO_PI
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    val topRightMist = lerp(coralPair.container, colorScheme.primaryContainer, 0.45f)
        .copy(alpha = if (isDark) 0.34f else 0.52f)
    val bottomLeftMist = amberPair.container
        .copy(alpha = if (isDark) 0.16f else 0.28f)

    Surface(
        shape = ExpressiveShapes.extraLarge,
        color = colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        border = BorderStroke(
            width = 0.75.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .aperireDropShadow(
                shape = ExpressiveShapes.extraLarge,
                level = AperireShadowLevel.Subtle
            )
            .onPressDownPrewarm(onPrewarmStats, guardScroll = true)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onOpenStats
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val flowerGlowOrigin = Offset(size.width * 0.88f, size.height * 0.16f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(topRightMist, Color.Transparent),
                            center = flowerGlowOrigin,
                            radius = size.maxDimension * 0.72f
                        ),
                        radius = size.maxDimension * 0.72f,
                        center = flowerGlowOrigin
                    )
                    val warmOrigin = Offset(size.width * 0.12f, size.height * 0.92f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(bottomLeftMist, Color.Transparent),
                            center = warmOrigin,
                            radius = size.maxDimension * 0.52f
                        ),
                        radius = size.maxDimension * 0.52f,
                        center = warmOrigin
                    )
                }
        ) {
            Box(modifier = Modifier.matchParentSize()) {
                Image(
                    painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(
                        colorScheme.primary.copy(alpha = if (isDark) 0.045f else 0.038f)
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 34.dp, y = 44.dp)
                        .requiredSize(148.dp)
                        .graphicsLayer {
                            rotationZ = -spinDegState.floatValue * 0.4f - scrollParallaxPx() * 0.015f
                        }
                )

                AperireBrandFlowerEmblem(
                    isDark = isDark,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 54.dp, y = (-42).dp)
                        .requiredSize(214.dp)
                        .graphicsLayer {
                            val dampedScroll = scrollParallaxPx().coerceAtLeast(0f)
                            rotationZ = spinDegState.floatValue + dampedScroll * 0.032f
                            translationY = -dampedScroll * 0.12f
                            val scale = HERO_BREATH_BASE_SCALE +
                                HERO_BREATH_AMPLITUDE * sin(breathPhaseState.floatValue)
                            scaleX = scale
                            scaleY = scale
                        }
                )
            }

            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HERO_CARD_MIN_HEIGHT)
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                HeroEditorialHeader(
                    todayDurationMs = summary.todayDurationMs,
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .padding(bottom = 16.dp)
                )

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        StreakEditorialLabel(streakDays = summary.currentStreakDays)

                        WeeklyBloomRhythmStrip(
                            bars = summary.weeklyActivityBars,
                            isDark = isDark,
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.history_hero_view_garden),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = AperireIcons.ArrowForward,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroEditorialHeader(
    todayDurationMs: Long,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val todayDurationText = formatReadingDuration(todayDurationMs)
    val baseDisplayStyle = MaterialTheme.typography.displayLarge
    val baseTitleStyle = MaterialTheme.typography.titleMedium
    val numberStyle = remember(baseDisplayStyle) {
        baseDisplayStyle.copy(
            fontSize = 52.sp,
            lineHeight = 56.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.5).sp,
        )
    }
    val unitStyle = remember(baseTitleStyle) {
        baseTitleStyle.copy(
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )
    }

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.history_hero_today_label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(6.dp))

        AperireTickerText(
            text = todayDurationText,
            numericAnchor = todayDurationMs.toDouble(),
            style = unitStyle,
            color = colorScheme.onSurfaceVariant,
            numberStyle = numberStyle,
            numberColor = colorScheme.onSurface,
            numberFontWeight = FontWeight.Bold,
            alignByBaseline = true,
            label = "history_hero_today_duration_ticker",
        )
    }
}

@Composable
private fun StreakEditorialLabel(
    streakDays: Int,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isActive = streakDays > 0
    val contentColor = if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val iconColor = if (isActive) colorScheme.primary else colorScheme.outline

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        Icon(
            imageVector = AperireIcons.LocalFlorist,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(12.dp)
        )
        AperireTickerText(
            text = stringResource(R.string.history_hero_streak_days, streakDays),
            numericAnchor = streakDays.toDouble(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            label = "history_hero_streak_ticker",
        )
    }
}

@Composable
private fun WeeklyBloomRhythmStrip(
    bars: List<WeeklyActivityBar>,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val narrowDays = rememberDayOfWeekNames(JavaTextStyle.NARROW, firstDayOfWeek = DayOfWeek.MONDAY)
    val trackColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.06f)

    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = modifier
    ) {
        for (i in 0 until DAYS_PER_WEEK) {
            val bar = bars.getOrNull(i)
            val ratio = bar?.normalizedRatio ?: 0f
            val isToday = bar?.isToday == true
            val ratioState = animateFloatAsState(
                targetValue = ratio,
                animationSpec = MotionTokens.BouncyInteractiveFloat,
                label = "week_strip_bar_$i"
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 6.dp, height = 24.dp)
                        .drawBehind {
                            val currentRatio = ratioState.value.coerceIn(0f, 1f)
                            val radius = CornerRadius(size.width / 2f, size.width / 2f)
                            drawRoundRect(
                                color = trackColor,
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = radius
                            )
                            val minDotHeight = 5.dp.toPx()
                            val barColor = when {
                                isToday && currentRatio > 0.01f -> colorScheme.primary
                                isToday -> colorScheme.primary.copy(alpha = 0.35f)
                                currentRatio > 0.01f -> colorScheme.primary.copy(alpha = 0.34f + 0.42f * currentRatio)
                                else -> null
                            }
                            if (barColor != null) {
                                val barH = (minDotHeight + (size.height - minDotHeight) * currentRatio)
                                    .coerceAtMost(size.height)
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(0f, size.height - barH),
                                    size = Size(size.width, barH),
                                    cornerRadius = radius
                                )
                            }
                        }
                )
                Text(
                    text = narrowDays.getOrElse(i) { "" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) {
                        colorScheme.primary
                    } else {
                        colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    }
                )
            }
        }
    }
}
