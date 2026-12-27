package com.dollchestra.aperire.ui.history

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.dollchestra.aperire.ui.components.rememberDayOfWeekNames
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.AperireWindFlowerEmblem
import com.dollchestra.aperire.ui.designsystem.kit.AperireBotanicalAtmosphereState
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import java.time.DayOfWeek
import java.time.format.TextStyle as JavaTextStyle

private const val HERO_PRESS_SCALE = 0.972f
private const val ECHO_FLOWER_BASE_ANGLE_DEG = 16f
private const val ECHO_FLOWER_PHASE_LAG_RAD = 2.15f
private const val ECHO_FLOWER_SWAY_DEG = 3.2f
private const val ECHO_FLOWER_TILT_DEG = 5.5f
private const val ECHO_FLOWER_DRIFT_DP = 2.2f
private const val ECHO_FLOWER_CAMERA_DISTANCE_MULT = 12f
private const val DAYS_PER_WEEK = 7
private val HERO_CARD_MIN_HEIGHT = 214.dp

/**
 * 历史页顶部阅读概览卡。
 * 主装饰花与远景花影均绑定全局 [AperireBotanicalAtmosphereState] 风场与节流时钟，在 Draw 阶段读取状态，
 * 以 4 层立体花瓣随风摇曳与滚动视差替代机械旋转，零重组开销。
 */
@Composable
fun HistoryStatsHeroCard(
    summary: ReadingStatisticsSummary,
    atmosphereState: AperireBotanicalAtmosphereState,
    scrollParallaxPx: () -> Float,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
    onPrewarmStats: (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val coralPair = accents[ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]
    val isDark = colorScheme.surface.luminance() < 0.5f
    val isInspectionMode = LocalInspectionMode.current

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) HERO_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "bloom_hero_card_scale"
    )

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
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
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
                            val scrollY = scrollParallaxPx()
                            atmosphereState.syncFrame(scrollY = scrollY, isInspectionMode = isInspectionMode)
                            val waveX = atmosphereState.sampleBreezeWave(ECHO_FLOWER_PHASE_LAG_RAD)
                            val waveY = atmosphereState.sampleCrossBreezeWave(ECHO_FLOWER_PHASE_LAG_RAD)
                            cameraDistance = ECHO_FLOWER_CAMERA_DISTANCE_MULT * density
                            rotationZ = ECHO_FLOWER_BASE_ANGLE_DEG +
                                waveX * ECHO_FLOWER_SWAY_DEG -
                                atmosphereState.scrollWindY * 1.6f
                            rotationX = -waveY * ECHO_FLOWER_TILT_DEG
                            rotationY = waveX * ECHO_FLOWER_TILT_DEG
                            translationX = waveX * ECHO_FLOWER_DRIFT_DP * density
                            translationY = waveY * (ECHO_FLOWER_DRIFT_DP * 0.65f) * density -
                                scrollY.coerceAtLeast(0f) * 0.045f
                        }
                )

                AperireWindFlowerEmblem(
                    atmosphereState = atmosphereState,
                    scrollOffsetPx = scrollParallaxPx,
                    pressFraction = {
                        ((1f - pressScaleState.value) / (1f - HERO_PRESS_SCALE)).coerceIn(0f, 1f)
                    },
                    isDark = isDark,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 54.dp, y = (-42).dp)
                        .requiredSize(214.dp),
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
