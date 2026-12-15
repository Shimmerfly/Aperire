package com.dollchestra.aperire.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferTopBarIndicatorState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.delay

private val RING_SIZE = 32.dp
private val IDLE_ICON_SIZE = 24.dp
private val CENTER_ICON_SIZE = 15.dp
private val RING_STROKE_WIDTH = 2.6.dp
private val RING_WAVELENGTH = 12.dp
private val RING_WAVE_SPEED = 4.dp
private const val RING_WAVE_AMPLITUDE = 0.4f
private const val COMPLETION_HOLD_DURATION_MS = 2000L
private const val ENTER_FADE_MS = 200
private const val EXIT_FADE_MS = 160
private const val ICON_SWAP_DURATION_MS = 180
private const val ARROW_BOB_PERIOD_MS = 1500
private const val ARROW_BOB_DISTANCE_DP = 1.0f
private const val COMPLETION_PULSE_SCALE = 1.14f

private class IndicatorStateRef(var value: TransferTopBarIndicatorState)

/**
 * 独立订阅全局传输队列快照的 TopAppBar 入口，将高频字节进度刷新隔离在图标内部，避免触发父级页面整树重组。
 */
@Composable
fun TransferTopBarAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alwaysVisible: Boolean = false,
) {
    val context = LocalContext.current
    val transferManager = remember(context) {
        AppDataRegistry.transferManager(context.applicationContext)
    }
    val snapshot by transferManager.snapshot.collectAsStateWithLifecycle()
    TransferTopBarIcon(
        snapshot = snapshot,
        onClick = onClick,
        alwaysVisible = alwaysVisible,
        onDismissCompletion = transferManager::acknowledgeCompletion,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TransferTopBarIcon(
    snapshot: TransferSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alwaysVisible: Boolean = false,
    onDismissCompletion: (Long) -> Unit = {},
) {
    val rawState = snapshot.indicatorState
    val isActiveIndicator = rawState != TransferTopBarIndicatorState.Hidden
    val isVisible = alwaysVisible || isActiveIndicator
    val lastActiveRef = remember { IndicatorStateRef(TransferTopBarIndicatorState.Downloading) }
    if (isActiveIndicator) {
        lastActiveRef.value = rawState
    }

    val latestOnDismissCompletion by rememberUpdatedState(onDismissCompletion)
    val completionPulse = remember { Animatable(1f) }
    LaunchedEffect(rawState, snapshot.batchCompletionToken) {
        if (rawState == TransferTopBarIndicatorState.Completed) {
            val token = snapshot.batchCompletionToken
            try {
                completionPulse.snapTo(1f)
                completionPulse.animateTo(
                    targetValue = COMPLETION_PULSE_SCALE,
                    animationSpec = MotionTokens.snappyToggle()
                )
                completionPulse.animateTo(
                    targetValue = 1f,
                    animationSpec = MotionTokens.bouncyInteractive()
                )
                delay(COMPLETION_HOLD_DURATION_MS)
            } finally {
                latestOnDismissCompletion(token)
            }
        } else if (completionPulse.value != 1f) {
            completionPulse.animateTo(
                targetValue = 1f,
                animationSpec = MotionTokens.smoothPlacement()
            )
        }
    }

    val displayState = when {
        isActiveIndicator -> rawState
        alwaysVisible -> TransferTopBarIndicatorState.Hidden
        else -> lastActiveRef.value
    }

    val contentDescription = when (displayState) {
        TransferTopBarIndicatorState.Downloading -> stringResource(R.string.transfers_indicator_downloading_cd)
        TransferTopBarIndicatorState.Uploading -> stringResource(R.string.transfers_indicator_uploading_cd)
        TransferTopBarIndicatorState.Importing -> stringResource(R.string.transfers_indicator_importing_cd)
        TransferTopBarIndicatorState.Bidirectional -> stringResource(R.string.transfers_indicator_transferring_cd)
        TransferTopBarIndicatorState.Paused -> stringResource(R.string.transfers_indicator_paused_cd)
        TransferTopBarIndicatorState.Completed -> stringResource(R.string.transfers_indicator_completed_cd)
        TransferTopBarIndicatorState.CompletedWithErrors -> stringResource(R.string.transfers_indicator_failed_cd)
        TransferTopBarIndicatorState.Hidden -> stringResource(R.string.transfers_title)
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = expandHorizontally(
            animationSpec = MotionTokens.bouncyInteractive(),
            expandFrom = Alignment.End
        ) + scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            initialScale = 0.72f
        ) + fadeIn(
            animationSpec = tween(durationMillis = ENTER_FADE_MS)
        ),
        exit = shrinkHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            shrinkTowards = Alignment.End
        ) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.72f
        ) + fadeOut(
            animationSpec = tween(durationMillis = EXIT_FADE_MS)
        ),
        modifier = modifier
    ) {
        val ringState = if (isActiveIndicator) rawState else lastActiveRef.value
        val isRingRunning = ringState == TransferTopBarIndicatorState.Downloading ||
            ringState == TransferTopBarIndicatorState.Uploading ||
            ringState == TransferTopBarIndicatorState.Importing ||
            ringState == TransferTopBarIndicatorState.Bidirectional
        val showProgressRing = isActiveIndicator || !alwaysVisible
        val ringColor by animateColorAsState(
            targetValue = when (ringState) {
                TransferTopBarIndicatorState.Downloading,
                TransferTopBarIndicatorState.Uploading,
                TransferTopBarIndicatorState.Importing,
                TransferTopBarIndicatorState.Bidirectional,
                TransferTopBarIndicatorState.Completed -> MaterialTheme.colorScheme.primary
                TransferTopBarIndicatorState.Paused -> MaterialTheme.colorScheme.secondary
                TransferTopBarIndicatorState.CompletedWithErrors -> MaterialTheme.colorScheme.error
                TransferTopBarIndicatorState.Hidden -> MaterialTheme.colorScheme.primary
            },
            animationSpec = tween(durationMillis = ICON_SWAP_DURATION_MS),
            label = "transfer_ring_color"
        )
        val density = LocalDensity.current

        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = {
                PlainTooltip {
                    Text(contentDescription)
                }
            },
            state = rememberTooltipState()
        ) {
            IconButton(
                onClick = {
                    if (rawState == TransferTopBarIndicatorState.Completed) {
                        onDismissCompletion(snapshot.batchCompletionToken)
                    }
                    onClick()
                },
                modifier = Modifier.graphicsLayer {
                    val scale = completionPulse.value
                    scaleX = scale
                    scaleY = scale
                }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(RING_SIZE)
                ) {
                    AnimatedVisibility(
                        visible = showProgressRing,
                        enter = scaleIn(
                            animationSpec = MotionTokens.bouncyInteractive(),
                            initialScale = 0.72f
                        ) + fadeIn(animationSpec = tween(durationMillis = ENTER_FADE_MS)),
                        exit = scaleOut(
                            animationSpec = MotionTokens.smoothPlacement(),
                            targetScale = 0.72f
                        ) + fadeOut(animationSpec = tween(durationMillis = EXIT_FADE_MS)),
                    ) {
                        val targetProgress = when (ringState) {
                            TransferTopBarIndicatorState.Completed -> 1f
                            TransferTopBarIndicatorState.Downloading,
                            TransferTopBarIndicatorState.Uploading,
                            TransferTopBarIndicatorState.Importing,
                            TransferTopBarIndicatorState.Bidirectional,
                            TransferTopBarIndicatorState.Paused,
                            TransferTopBarIndicatorState.CompletedWithErrors -> snapshot.overallProgress ?: 0f
                            TransferTopBarIndicatorState.Hidden -> 0f
                        }
                        val animatedProgressState = animateFloatAsState(
                            targetValue = targetProgress.coerceIn(0f, 1f),
                            animationSpec = MotionTokens.SmoothPlacementFloat,
                            label = "transfer_ring_progress"
                        )
                        val trackColor by animateColorAsState(
                            targetValue = when (ringState) {
                                TransferTopBarIndicatorState.CompletedWithErrors -> MaterialTheme.colorScheme.errorContainer
                                TransferTopBarIndicatorState.Completed -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            animationSpec = tween(durationMillis = ICON_SWAP_DURATION_MS),
                            label = "transfer_track_color"
                        )
                        val strokePx = with(density) { RING_STROKE_WIDTH.toPx() }
                        val ringStroke = remember(strokePx) {
                            Stroke(width = strokePx, cap = StrokeCap.Round)
                        }
                        val isIndeterminate = isRingRunning && snapshot.overallProgress == null
                        val waveAmplitudeState = animateFloatAsState(
                            targetValue = if (isRingRunning) RING_WAVE_AMPLITUDE else 0f,
                            animationSpec = MotionTokens.SmoothPlacementFloat,
                            label = "transfer_wave_amplitude"
                        )

                        if (isIndeterminate) {
                            CircularWavyProgressIndicator(
                                color = ringColor,
                                trackColor = trackColor,
                                stroke = ringStroke,
                                trackStroke = ringStroke,
                                wavelength = RING_WAVELENGTH,
                                waveSpeed = RING_WAVE_SPEED,
                                amplitude = RING_WAVE_AMPLITUDE,
                                modifier = Modifier.size(RING_SIZE)
                            )
                        } else {
                            CircularWavyProgressIndicator(
                                progress = { animatedProgressState.value },
                                color = ringColor,
                                trackColor = trackColor,
                                stroke = ringStroke,
                                trackStroke = ringStroke,
                                wavelength = RING_WAVELENGTH,
                                waveSpeed = RING_WAVE_SPEED,
                                amplitude = { progress ->
                                    if (progress <= 0.01f || progress >= 0.99f) 0f else waveAmplitudeState.value
                                },
                                modifier = Modifier.size(RING_SIZE)
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = displayState,
                        transitionSpec = {
                            (scaleIn(
                                animationSpec = MotionTokens.snappyToggle(),
                                initialScale = 0.6f
                            ) + fadeIn(animationSpec = tween(ICON_SWAP_DURATION_MS)))
                                .togetherWith(
                                    scaleOut(
                                        animationSpec = tween(120),
                                        targetScale = 0.6f
                                    ) + fadeOut(animationSpec = tween(120))
                                )
                        },
                        label = "transfer_center_icon"
                    ) { state ->
                        when (state) {
                            TransferTopBarIndicatorState.Downloading -> BobbingArrowIcon(
                                icon = AperireIcons.Download,
                                directionSign = 1f,
                                contentDescription = contentDescription,
                                tint = ringColor,
                            )
                            TransferTopBarIndicatorState.Uploading -> BobbingArrowIcon(
                                icon = AperireIcons.Upload,
                                directionSign = -1f,
                                contentDescription = contentDescription,
                                tint = ringColor,
                            )
                            TransferTopBarIndicatorState.Importing -> Icon(
                                imageVector = AperireIcons.LibraryAdd,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                            TransferTopBarIndicatorState.Bidirectional -> Icon(
                                imageVector = AperireIcons.SwapVert,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                            TransferTopBarIndicatorState.Paused -> Icon(
                                imageVector = AperireIcons.Pause,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                            TransferTopBarIndicatorState.Completed -> Icon(
                                imageVector = AperireIcons.Check,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                            TransferTopBarIndicatorState.CompletedWithErrors -> Icon(
                                imageVector = AperireIcons.PriorityHigh,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                            TransferTopBarIndicatorState.Hidden -> Icon(
                                imageVector = AperireIcons.SwapVert,
                                contentDescription = contentDescription,
                                tint = LocalContentColor.current,
                                modifier = Modifier.size(IDLE_ICON_SIZE)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BobbingArrowIcon(
    icon: ImageVector,
    directionSign: Float,
    contentDescription: String,
    tint: Color,
) {
    val density = LocalDensity.current
    val infiniteTransition = rememberInfiniteTransition(label = "transfer_arrow_bob")
    val bobOffsetDpState = infiniteTransition.animateFloat(
        initialValue = -ARROW_BOB_DISTANCE_DP * 0.4f * directionSign,
        targetValue = ARROW_BOB_DISTANCE_DP * directionSign,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = ARROW_BOB_PERIOD_MS,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "transfer_arrow_y"
    )
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier
            .size(CENTER_ICON_SIZE)
            .graphicsLayer {
                translationY = with(density) { bobOffsetDpState.value.dp.toPx() }
            }
    )
}
