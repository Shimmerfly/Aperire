package com.dollchestra.aperire.ui.reader.chrome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BatteryVariant
import com.dollchestra.aperire.domain.reader.ChapterPagesVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingTimerSnapshot
import com.dollchestra.aperire.domain.reader.ReadingTimerVariant
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.TimeRemainingVariant
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReaderUiState
import com.dollchestra.aperire.ui.reader.engine.LocalReaderContentInsets
import com.dollchestra.aperire.ui.reader.engine.LocalReaderPageDecorOverlay
import com.dollchestra.aperire.ui.reader.engine.ReaderContentInsets
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// region 1. 入口与对外契约

private val STATUS_BAR_CORNER_SAFETY_PADDING = 10.dp
private val STATUS_BAR_SLOT_GAP = 10.dp
private val STATUS_BAR_ITEM_GAP = 8.dp
private val STATUS_BAR_FLEX_TITLE_MIN_WIDTH = 24.dp
private const val STATUS_BAR_LINE_HEIGHT_MULTIPLIER = 1.25f
private const val STATUS_BAR_MIN_VERTICAL_BREATHING_DP = 4f
private const val LOW_BATTERY_THRESHOLD = 15
private const val TABULAR_NUMBERS_FEATURE = "tnum"
private const val MINUTE_MS = 60_000L
private const val TIMER_BOUNDARY_BUFFER_MS = 50L
private const val MINUTES_PER_HOUR = 60

private val TimeFormatter24 = DateTimeFormatter.ofPattern("HH:mm")
private val TimeFormatter12 = DateTimeFormatter.ofPattern("h:mm a")

private const val SLOT_ID_LEFT = "slot_left"
private const val SLOT_ID_CENTER = "slot_center"
private const val SLOT_ID_RIGHT = "slot_right"

data class ReaderStatusBarMetrics(
    val bookTitle: String = "",
    val chapterTitle: String,
    val chapterNumber: Int,
    val totalChapters: Int,
    val currentPage: Int,
    val totalPages: Int,
    val progressPercent: Float,
    val currentStandardPage: Int,
    val totalStandardPages: Int,
    val chapterRemainingMinutes: Int? = null,
    val bookRemainingMinutes: Int? = null
) {
    companion object {
        fun from(
            uiState: ReaderUiState,
            standardPageCharCount: Int = ReadingSettings.DEFAULT.standardPageCharCount,
            readingWordsPerMinute: Float = ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE
        ): ReaderStatusBarMetrics {
            val totalChapters = uiState.chapters.size.coerceAtLeast(1)
            val bookTitle = uiState.book?.title.orEmpty()
            val currentChapter = uiState.chapters.getOrNull(uiState.currentChapterIndex)
            val currentChapterTitle = uiState.currentDisplayChapterTitle
            val currentProgressPercent = uiState.currentProgressPercent
            val chapterNumber = (uiState.currentChapterIndex + 1).coerceIn(1, totalChapters)
            val totalWords = uiState.book?.wordCount?.takeIf { it > 0L } ?: uiState.totalBytes.takeIf { it > 1L } ?: 0L
            val (currentStandardPage, totalStandardPages) = ReaderSeekMath.calculateStandardPages(
                totalWords = totalWords,
                progressPercent = currentProgressPercent,
                charsPerPage = standardPageCharCount
            )
            val remaining = ReaderStatusBarMath.estimateRemainingMinutes(
                bookWordCount = uiState.book?.wordCount ?: 0L,
                totalBytes = uiState.totalBytes,
                chapterByteOffsets = uiState.chapterByteOffsets,
                currentChapterIndex = uiState.currentChapterIndex,
                currentChapterCharCount = currentChapter?.charCount ?: 0L,
                currentChapterProgress = uiState.currentChapterProgress,
                currentProgressPercent = currentProgressPercent,
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                wordsPerMinute = readingWordsPerMinute
            )

            return ReaderStatusBarMetrics(
                bookTitle = bookTitle,
                chapterTitle = currentChapterTitle,
                chapterNumber = chapterNumber,
                totalChapters = totalChapters,
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                progressPercent = currentProgressPercent,
                currentStandardPage = currentStandardPage,
                totalStandardPages = totalStandardPages,
                chapterRemainingMinutes = remaining.chapterMinutes,
                bookRemainingMinutes = remaining.bookMinutes
            )
        }
    }
}

@Composable
internal fun rememberStatusBarFontFamily(settings: ReadingSettings): FontFamily {
    val context = LocalContext.current
    return remember(
        context,
        settings.statusBarFollowBookFont,
        settings.fontPreset,
        settings.fallbackFontPresets,
        settings.customFonts
    ) {
        if (settings.statusBarFollowBookFont) {
            resolveReaderFontFamily(
                context = context,
                fontPreset = settings.fontPreset,
                customFonts = settings.customFonts,
                fallbackFontPresets = settings.fallbackFontPresets
            )
        } else {
            RoundedUiFont
        }
    }
}

@Composable
fun ReaderStatusBarOverlay(
    visible: Boolean,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    modifier: Modifier = Modifier,
    isVerticalWriting: Boolean = false,
    renderDecorInContent: Boolean = false,
    readingTimerSnapshot: ReadingTimerSnapshot = ReadingTimerSnapshot(),
    content: @Composable BoxScope.() -> Unit
) {
    val readingColors = LocalReadingColors.current
    val fontFamily = rememberStatusBarFontFamily(settings)
    val needsTime = remember(settings) { settings.hasStatusBarComponent(StatusBarComponent.Time) }
    val needsBattery = remember(settings) { settings.hasStatusBarComponent(StatusBarComponent.Battery) }
    val needsReadingTimer = remember(settings) { settings.hasStatusBarComponent(StatusBarComponent.ReadingTimer) }
    val systemStateHolder = rememberSystemBarStateHolder(
        visible = visible,
        needsTime = needsTime,
        needsBattery = needsBattery,
        needsTimer = needsReadingTimer,
        readingTimerSnapshot = readingTimerSnapshot
    )

    val alpha = if (settings.statusBarDimmed) 0.55f else 0.88f
    val contentColor = readingColors.onBackground.copy(alpha = alpha)
    val lowBatteryColor = MaterialTheme.colorScheme.error.copy(alpha = alpha.coerceAtLeast(0.75f))

    ReaderStatusBarFrame(
        visible = visible,
        metrics = metrics,
        settings = settings,
        systemStateHolder = systemStateHolder,
        contentColor = contentColor,
        lowBatteryColor = lowBatteryColor,
        fontFamily = fontFamily,
        isVerticalWriting = isVerticalWriting,
        renderDecorInContent = renderDecorInContent,
        modifier = modifier,
        content = content
    )
}

@Composable
private fun rememberSystemBarStateHolder(
    visible: Boolean,
    needsTime: Boolean,
    needsBattery: Boolean,
    needsTimer: Boolean,
    readingTimerSnapshot: ReadingTimerSnapshot
): SystemBarStateHolder {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val active = visible && isLifecycleStarted

    val holder = remember(context) {
        SystemBarStateHolder(initialTime = if (needsTime) getFormattedTime(context) else "")
    }

    DisposableEffect(active, needsTime, context) {
        if (!active || !needsTime) return@DisposableEffect onDispose {}

        holder.time = getFormattedTime(context)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> holder.time = getFormattedTime(context)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        context.registerReceiver(receiver, filter)
        onDispose { context.unregisterReceiver(receiver) }
    }

    DisposableEffect(active, needsBattery, context) {
        if (!active || !needsBattery) return@DisposableEffect onDispose {}

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                    val state = parseBatteryState(intent)
                    holder.batteryLevel = state.level
                    holder.isCharging = state.isCharging
                }
            }
        }
        val stickyIntent = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val initialState = parseBatteryState(stickyIntent)
        holder.batteryLevel = initialState.level
        holder.isCharging = initialState.isCharging
        onDispose { context.unregisterReceiver(receiver) }
    }

    LaunchedEffect(active, needsTimer, readingTimerSnapshot) {
        if (!active || !needsTimer) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val sessionMs = readingTimerSnapshot.resolveSessionDurationMs(nowMs)
            val todayMs = readingTimerSnapshot.resolveTodayDurationMs(nowMs, zone)
            holder.sessionElapsedMinutes = ReaderStatusBarMath.durationMsToElapsedMinutes(sessionMs)
            holder.todayElapsedMinutes = ReaderStatusBarMath.durationMsToElapsedMinutes(todayMs)

            if (readingTimerSnapshot.activeSessionStartedAtMs == null) break

            val nextSessionBoundaryMs = MINUTE_MS - (sessionMs % MINUTE_MS)
            val nextTodayBoundaryMs = MINUTE_MS - (todayMs % MINUTE_MS)
            val delayMs = minOf(nextSessionBoundaryMs, nextTodayBoundaryMs)
                .coerceIn(1_000L, MINUTE_MS) + TIMER_BOUNDARY_BUFFER_MS
            delay(delayMs)
        }
    }

    return holder
}

@Composable
fun StatusBarSlotPreview(
    components: List<StatusBarComponent>,
    settings: ReadingSettings,
    slotAlignment: Alignment,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface.copy(
        alpha = if (settings.statusBarDimmed) 0.6f else 0.95f
    ),
    lowBatteryColor: Color = MaterialTheme.colorScheme.error.copy(alpha = contentColor.alpha),
    fontFamily: FontFamily = rememberStatusBarFontFamily(settings)
) {
    if (components.isEmpty()) return

    val context = LocalContext.current
    val sampleBook = stringResource(R.string.status_bar_sample_book)
    val sampleChapter = stringResource(R.string.status_bar_sample_chapter)
    val (sampleCurrentPage, sampleTotalPages) = ReaderSeekMath.calculateStandardPages(
        totalWords = 360_000L,
        progressPercent = 0.275f,
        charsPerPage = settings.standardPageCharCount
    )

    val previewMetrics = remember(sampleBook, sampleChapter, sampleCurrentPage, sampleTotalPages) {
        ReaderStatusBarMetrics(
            bookTitle = sampleBook,
            chapterTitle = sampleChapter,
            chapterNumber = 15,
            totalChapters = 120,
            currentPage = 3,
            totalPages = 12,
            progressPercent = 0.352f,
            currentStandardPage = sampleCurrentPage,
            totalStandardPages = sampleTotalPages,
            chapterRemainingMinutes = 8,
            bookRemainingMinutes = 255
        )
    }

    val previewSystemHolder = remember(context) {
        SystemBarStateHolder(
            initialTime = getFormattedTime(context),
            initialBatteryLevel = 85,
            initialIsCharging = false,
            initialSessionMinutes = 24,
            initialTodayMinutes = 45
        )
    }

    StatusBarSlotGroup(
        components = components,
        slotAlignment = slotAlignment,
        metrics = previewMetrics,
        systemState = previewSystemHolder,
        settings = settings,
        contentColor = contentColor,
        lowBatteryColor = lowBatteryColor,
        fontSize = settings.statusBarFontSizeSp.sp,
        fontFamily = fontFamily,
        modifier = modifier
    )
}

// endregion

// region 2. 状态流与三槽自适应布局

@Composable
internal fun ReaderStatusBarContent(
    visible: Boolean,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    time: String,
    batteryLevel: Int,
    isCharging: Boolean,
    contentColor: Color,
    modifier: Modifier = Modifier,
    sessionElapsedMinutes: Int = 0,
    todayElapsedMinutes: Int = 0,
    lowBatteryColor: Color = MaterialTheme.colorScheme.error.copy(alpha = contentColor.alpha),
    fontFamily: FontFamily = RoundedUiFont,
    isVerticalWriting: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val holder = remember {
        SystemBarStateHolder(
            initialTime = time,
            initialBatteryLevel = batteryLevel,
            initialIsCharging = isCharging,
            initialSessionMinutes = sessionElapsedMinutes,
            initialTodayMinutes = todayElapsedMinutes
        )
    }
    SideEffect {
        holder.time = time
        holder.batteryLevel = batteryLevel
        holder.isCharging = isCharging
        holder.sessionElapsedMinutes = sessionElapsedMinutes
        holder.todayElapsedMinutes = todayElapsedMinutes
    }
    ReaderStatusBarFrame(
        visible = visible,
        metrics = metrics,
        settings = settings,
        systemStateHolder = holder,
        contentColor = contentColor,
        lowBatteryColor = lowBatteryColor,
        fontFamily = fontFamily,
        isVerticalWriting = isVerticalWriting,
        modifier = modifier,
        content = content
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderStatusBarFrame(
    visible: Boolean,
    metrics: ReaderStatusBarMetrics,
    settings: ReadingSettings,
    systemStateHolder: SystemBarStateHolder,
    contentColor: Color,
    lowBatteryColor: Color,
    fontFamily: FontFamily,
    isVerticalWriting: Boolean,
    modifier: Modifier = Modifier,
    renderDecorInContent: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val fontSize = settings.statusBarFontSizeSp.sp
    val compactBarHeight = (settings.statusBarFontSizeSp * STATUS_BAR_LINE_HEIGHT_MULTIPLIER + STATUS_BAR_MIN_VERTICAL_BREATHING_DP).dp
    val statusBarAlphaState = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "reader_status_bar_alpha"
    )
    val frameInsets = if (settings.showSystemStatusBar) {
        WindowInsets.displayCutout.union(
            WindowInsets.statusBarsIgnoringVisibility.only(WindowInsetsSides.Top)
        )
    } else {
        WindowInsets.displayCutout
    }
    val layoutDirection = LocalLayoutDirection.current
    val framePadding = frameInsets.asPaddingValues()
    val frameLeft = framePadding.calculateLeftPadding(layoutDirection)
    val frameTop = framePadding.calculateTopPadding()
    val frameRight = framePadding.calculateRightPadding(layoutDirection)
    val frameBottom = framePadding.calculateBottomPadding()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val safeWidthDp = (maxWidth - frameLeft - frameRight).coerceAtLeast(1.dp)
        val safeHeightDp = (maxHeight - frameTop - frameBottom).coerceAtLeast(1.dp)
        val margins = settings.resolveEffectivePageMargins(
            isVertical = isVerticalWriting,
            viewportWidthDp = safeWidthDp.value,
            viewportHeightDp = safeHeightDp.value
        )
        val effectiveTop = if (settings.hasHeaderContent) maxOf(margins.topDp.dp, compactBarHeight) else margins.topDp.dp
        val effectiveBottom = if (settings.hasFooterContent) maxOf(margins.bottomDp.dp, compactBarHeight) else margins.bottomDp.dp

        val decorOverlay: @Composable BoxScope.() -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(frameInsets),
            ) {
                val bandBaseModifier = Modifier
                    .fillMaxWidth()
                    .height(compactBarHeight)
                    .padding(
                        start = margins.leftDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING,
                        end = margins.rightDp.dp + STATUS_BAR_CORNER_SAFETY_PADDING
                    )
                    .graphicsLayer { alpha = statusBarAlphaState.value }

                if (settings.hasHeaderContent) {
                    StatusBarThreeSlotRow(
                        leftComponents = settings.headerLeftComponents,
                        centerComponents = settings.headerCenterComponents,
                        rightComponents = settings.headerRightComponents,
                        metrics = metrics,
                        systemState = systemStateHolder,
                        settings = settings,
                        contentColor = contentColor,
                        lowBatteryColor = lowBatteryColor,
                        fontSize = fontSize,
                        fontFamily = fontFamily,
                        modifier = Modifier.align(Alignment.TopCenter).then(bandBaseModifier)
                    )
                }

                if (settings.hasFooterContent) {
                    StatusBarThreeSlotRow(
                        leftComponents = settings.footerLeftComponents,
                        centerComponents = settings.footerCenterComponents,
                        rightComponents = settings.footerRightComponents,
                        metrics = metrics,
                        systemState = systemStateHolder,
                        settings = settings,
                        contentColor = contentColor,
                        lowBatteryColor = lowBatteryColor,
                        fontSize = fontSize,
                        fontFamily = fontFamily,
                        modifier = Modifier.align(Alignment.BottomCenter).then(bandBaseModifier)
                    )
                }
            }
        }

        val contentInsets = if (renderDecorInContent) {
            ReaderContentInsets(
                left = frameLeft + margins.leftDp.dp,
                top = frameTop + effectiveTop,
                right = frameRight + margins.rightDp.dp,
                bottom = frameBottom + effectiveBottom,
            )
        } else {
            ReaderContentInsets(
                left = if (isVerticalWriting) 0.dp else margins.leftDp.dp,
                top = 0.dp,
                right = if (isVerticalWriting) 0.dp else margins.rightDp.dp,
                bottom = 0.dp,
            )
        }
        val contentHostModifier = if (renderDecorInContent) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(frameInsets)
                .padding(
                    start = if (isVerticalWriting) margins.leftDp.dp else 0.dp,
                    end = if (isVerticalWriting) margins.rightDp.dp else 0.dp,
                    top = effectiveTop,
                    bottom = effectiveBottom,
                )
        }
        Box(modifier = contentHostModifier) {
            CompositionLocalProvider(
                LocalReaderContentInsets provides contentInsets,
                LocalReaderPageDecorOverlay provides if (renderDecorInContent) decorOverlay else null,
            ) {
                content()
            }
        }
        if (!renderDecorInContent) {
            decorOverlay()
        }
    }
}

@Composable
private fun StatusBarThreeSlotRow(
    leftComponents: List<StatusBarComponent>,
    centerComponents: List<StatusBarComponent>,
    rightComponents: List<StatusBarComponent>,
    metrics: ReaderStatusBarMetrics,
    systemState: SystemBarStateHolder,
    settings: ReadingSettings,
    contentColor: Color,
    lowBatteryColor: Color,
    fontSize: TextUnit,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier
) {
    val leftHasFlex = leftComponents.any { it.isFlexibleTitle }
    val centerHasFlex = centerComponents.any { it.isFlexibleTitle }
    val rightHasFlex = rightComponents.any { it.isFlexibleTitle }
    val measurePolicy = remember(leftHasFlex, centerHasFlex, rightHasFlex) {
        MeasurePolicy { measurables, constraints ->
            val totalWidth = constraints.maxWidth
            val maxHeight = constraints.maxHeight
            val gapPx = STATUS_BAR_SLOT_GAP.roundToPx()

            val leftMeasurable = measurables.firstOrNull { it.layoutId == SLOT_ID_LEFT }
            val centerMeasurable = measurables.firstOrNull { it.layoutId == SLOT_ID_CENTER }
            val rightMeasurable = measurables.firstOrNull { it.layoutId == SLOT_ID_RIGHT }

            val intrinsicHeight = if (constraints.hasBoundedHeight) maxHeight else Constraints.Infinity
            val leftSpec = leftMeasurable.toWidthSpec(intrinsicHeight, leftHasFlex)
            val centerSpec = centerMeasurable.toWidthSpec(intrinsicHeight, centerHasFlex)
            val rightSpec = rightMeasurable.toWidthSpec(intrinsicHeight, rightHasFlex)

            val plan = computeThreeSlotLayout(
                totalWidth = totalWidth,
                gap = gapPx,
                left = leftSpec,
                center = centerSpec,
                right = rightSpec
            )

            val leftPlaceable = leftMeasurable?.measure(
                Constraints(minWidth = 0, maxWidth = plan.leftWidth, minHeight = 0, maxHeight = maxHeight)
            )
            val centerPlaceable = centerMeasurable?.measure(
                Constraints(minWidth = 0, maxWidth = plan.centerWidth, minHeight = 0, maxHeight = maxHeight)
            )
            val rightPlaceable = rightMeasurable?.measure(
                Constraints(minWidth = 0, maxWidth = plan.rightWidth, minHeight = 0, maxHeight = maxHeight)
            )

            val layoutHeight = if (constraints.hasFixedHeight) {
                constraints.maxHeight
            } else {
                maxOf(
                    constraints.minHeight,
                    leftPlaceable?.height ?: 0,
                    centerPlaceable?.height ?: 0,
                    rightPlaceable?.height ?: 0
                ).coerceAtMost(maxHeight)
            }

            layout(totalWidth, layoutHeight) {
                leftPlaceable?.placeRelative(
                    x = plan.leftX,
                    y = (layoutHeight - leftPlaceable.height) / 2
                )
                centerPlaceable?.placeRelative(
                    x = plan.centerX + (plan.centerWidth - centerPlaceable.width) / 2,
                    y = (layoutHeight - centerPlaceable.height) / 2
                )
                rightPlaceable?.placeRelative(
                    x = plan.rightX + (plan.rightWidth - rightPlaceable.width),
                    y = (layoutHeight - rightPlaceable.height) / 2
                )
            }
        }
    }

    Layout(
        modifier = modifier,
        measurePolicy = measurePolicy,
        content = {
            if (leftComponents.isNotEmpty()) {
                StatusBarSlotGroup(
                    components = leftComponents,
                    slotAlignment = Alignment.CenterStart,
                    metrics = metrics,
                    systemState = systemState,
                    settings = settings,
                    contentColor = contentColor,
                    lowBatteryColor = lowBatteryColor,
                    fontSize = fontSize,
                    fontFamily = fontFamily,
                    modifier = Modifier.layoutId(SLOT_ID_LEFT)
                )
            }
            if (centerComponents.isNotEmpty()) {
                StatusBarSlotGroup(
                    components = centerComponents,
                    slotAlignment = Alignment.Center,
                    metrics = metrics,
                    systemState = systemState,
                    settings = settings,
                    contentColor = contentColor,
                    lowBatteryColor = lowBatteryColor,
                    fontSize = fontSize,
                    fontFamily = fontFamily,
                    modifier = Modifier.layoutId(SLOT_ID_CENTER)
                )
            }
            if (rightComponents.isNotEmpty()) {
                StatusBarSlotGroup(
                    components = rightComponents,
                    slotAlignment = Alignment.CenterEnd,
                    metrics = metrics,
                    systemState = systemState,
                    settings = settings,
                    contentColor = contentColor,
                    lowBatteryColor = lowBatteryColor,
                    fontSize = fontSize,
                    fontFamily = fontFamily,
                    modifier = Modifier.layoutId(SLOT_ID_RIGHT)
                )
            }
        }
    )
}

private fun Measurable?.toWidthSpec(height: Int, hasFlexible: Boolean): SlotWidthSpec {
    if (this == null) return SlotWidthSpec.EMPTY
    val natural = maxIntrinsicWidth(height).coerceAtLeast(0)
    val min = if (hasFlexible) {
        minIntrinsicWidth(height).coerceIn(0, natural)
    } else {
        natural
    }
    return SlotWidthSpec(
        present = true,
        naturalWidth = natural,
        minWidth = min,
        hasFlexible = hasFlexible
    )
}

@Composable
private fun StatusBarSlotGroup(
    components: List<StatusBarComponent>,
    slotAlignment: Alignment,
    metrics: ReaderStatusBarMetrics,
    systemState: SystemBarStateHolder,
    settings: ReadingSettings,
    contentColor: Color,
    lowBatteryColor: Color,
    fontSize: TextUnit,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier
) {
    val visibleComponents = remember(
        components,
        metrics.bookTitle,
        metrics.chapterTitle,
        metrics.totalPages,
        metrics.chapterRemainingMinutes,
        metrics.bookRemainingMinutes,
        settings.timeRemainingVariant
    ) {
        components.filter { component ->
            when (component) {
                StatusBarComponent.BookTitle -> metrics.bookTitle.isNotBlank()
                StatusBarComponent.ChapterTitle -> metrics.chapterTitle.isNotBlank()
                StatusBarComponent.ChapterPages -> metrics.totalPages > 0
                StatusBarComponent.TimeRemaining -> when (settings.timeRemainingVariant) {
                    TimeRemainingVariant.Chapter -> metrics.chapterRemainingMinutes != null
                    TimeRemainingVariant.Book -> metrics.bookRemainingMinutes != null
                }
                else -> true
            }
        }
    }
    if (visibleComponents.isEmpty()) return

    val textAlign = when (slotAlignment) {
        Alignment.Center -> TextAlign.Center
        Alignment.CenterEnd -> TextAlign.End
        else -> TextAlign.Start
    }
    val flexibleItemMask = remember(visibleComponents) {
        buildList {
            visibleComponents.forEachIndexed { index, component ->
                if (index > 0 && shouldShowDotSeparator(visibleComponents[index - 1], component)) {
                    add(false)
                }
                add(component.isFlexibleTitle)
            }
        }
    }
    val measurePolicy = remember(slotAlignment, flexibleItemMask) {
        StatusBarSlotGroupMeasurePolicy(slotAlignment, flexibleItemMask)
    }
    val baseStyle = remember(fontFamily, fontSize) {
        statusBarTextStyle(fontFamily = fontFamily, fontSize = fontSize, tabular = false)
    }
    val tabularStyle = remember(fontFamily, fontSize) {
        statusBarTextStyle(fontFamily = fontFamily, fontSize = fontSize, tabular = true)
    }

    Layout(
        modifier = modifier,
        measurePolicy = measurePolicy,
        content = {
            visibleComponents.forEachIndexed { index, component ->
                if (index > 0 && shouldShowDotSeparator(visibleComponents[index - 1], component)) {
                    Text(
                        text = "·",
                        color = contentColor.copy(alpha = contentColor.alpha * 0.7f),
                        style = baseStyle,
                        maxLines = 1
                    )
                }
                RenderSlotComponent(
                    component = component,
                    metrics = metrics,
                    systemState = systemState,
                    settings = settings,
                    contentColor = contentColor,
                    lowBatteryColor = lowBatteryColor,
                    baseStyle = baseStyle,
                    tabularStyle = tabularStyle,
                    textAlign = textAlign
                )
            }
        }
    )
}

/**
 * 槽内多原子组件布局策略：固定短组件（页码、时间、电量、进度）与分隔符优先按自然宽完整保留，
 * 剩余空间全部分配给弹性标题（书名、章节名）做单行省略，确保短信息永不被长标题吞掉。
 */
private class StatusBarSlotGroupMeasurePolicy(
    private val slotAlignment: Alignment,
    private val flexibleItemMask: List<Boolean>
) : MeasurePolicy {

    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints
    ): MeasureResult {
        if (measurables.isEmpty()) return layout(0, 0) {}

        val itemGapPx = STATUS_BAR_ITEM_GAP.roundToPx()
        val totalGaps = itemGapPx * (measurables.size - 1)
        val hasBoundedWidth = constraints.hasBoundedWidth
        val maxWidth = if (hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val childHeightConstraint = constraints.maxHeight

        val fixedIndices = mutableListOf<Int>()
        val flexIndices = mutableListOf<Int>()
        measurables.indices.forEach { index ->
            if (flexibleItemMask.getOrElse(index) { false }) flexIndices.add(index) else fixedIndices.add(index)
        }

        val placeables = arrayOfNulls<Placeable>(measurables.size)
        var usedFixedWidth = 0

        fixedIndices.forEach { idx ->
            val remainingForFixed = if (hasBoundedWidth) {
                (maxWidth - totalGaps - usedFixedWidth).coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
            val p = measurables[idx].measure(
                Constraints(minWidth = 0, maxWidth = remainingForFixed, minHeight = 0, maxHeight = childHeightConstraint)
            )
            placeables[idx] = p
            usedFixedWidth += p.width
        }

        if (flexIndices.isNotEmpty()) {
            val flexBudget = if (hasBoundedWidth) {
                (maxWidth - totalGaps - usedFixedWidth).coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
            if (flexIndices.size == 1 || !hasBoundedWidth) {
                flexIndices.forEach { idx ->
                    placeables[idx] = measurables[idx].measure(
                        Constraints(minWidth = 0, maxWidth = flexBudget, minHeight = 0, maxHeight = childHeightConstraint)
                    )
                }
            } else {
                val naturals = flexIndices.map { measurables[it].maxIntrinsicWidth(childHeightConstraint).coerceAtLeast(0) }
                val allocated = distributeWidthProportionally(flexBudget, naturals)
                flexIndices.forEachIndexed { order, idx ->
                    placeables[idx] = measurables[idx].measure(
                        Constraints(minWidth = 0, maxWidth = allocated[order], minHeight = 0, maxHeight = childHeightConstraint)
                    )
                }
            }
        }

        val resolvedPlaceables = placeables.map { it!! }
        val contentWidth = resolvedPlaceables.sumOf { it.width } + totalGaps
        val layoutWidth = contentWidth.coerceIn(constraints.minWidth, maxWidth)
        val layoutHeight = resolvedPlaceables.maxOf { it.height }
            .coerceIn(constraints.minHeight, childHeightConstraint)

        val startX = when (slotAlignment) {
            Alignment.Center -> ((layoutWidth - contentWidth) / 2).coerceAtLeast(0)
            Alignment.CenterEnd -> (layoutWidth - contentWidth).coerceAtLeast(0)
            else -> 0
        }

        return layout(layoutWidth, layoutHeight) {
            var cursorX = startX
            resolvedPlaceables.forEach { placeable ->
                placeable.placeRelative(
                    x = cursorX,
                    y = (layoutHeight - placeable.height) / 2
                )
                cursorX += placeable.width + itemGapPx
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int {
        if (measurables.isEmpty()) return 0
        val itemGapPx = STATUS_BAR_ITEM_GAP.roundToPx()
        val flexMinPx = STATUS_BAR_FLEX_TITLE_MIN_WIDTH.roundToPx()
        val totalGaps = itemGapPx * (measurables.size - 1)
        val content = measurables.withIndex().sumOf { (index, measurable) ->
            val natural = measurable.maxIntrinsicWidth(height).coerceAtLeast(0)
            if (flexibleItemMask.getOrElse(index) { false }) minOf(natural, flexMinPx) else natural
        }
        return content + totalGaps
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int {
        if (measurables.isEmpty()) return 0
        val itemGapPx = STATUS_BAR_ITEM_GAP.roundToPx()
        val totalGaps = itemGapPx * (measurables.size - 1)
        return measurables.sumOf { it.maxIntrinsicWidth(height).coerceAtLeast(0) } + totalGaps
    }
}

internal fun shouldShowDotSeparator(
    previous: StatusBarComponent,
    next: StatusBarComponent
): Boolean {
    if (previous == StatusBarComponent.Battery || next == StatusBarComponent.Battery) return false
    val isTitleAndPagePair =
        (previous.isFlexibleTitle && next.isPageOrProgressMetric) ||
            (next.isFlexibleTitle && previous.isPageOrProgressMetric)
    return !isTitleAndPagePair
}

private val StatusBarComponent.isPageOrProgressMetric: Boolean
    get() = this == StatusBarComponent.ChapterPages || this == StatusBarComponent.ReadingProgress

private fun statusBarTextStyle(
    fontFamily: FontFamily,
    fontSize: TextUnit,
    tabular: Boolean
): TextStyle = TextStyle(
    fontFamily = fontFamily,
    fontSize = fontSize,
    lineHeight = fontSize * STATUS_BAR_LINE_HEIGHT_MULTIPLIER,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = if (tabular) TABULAR_NUMBERS_FEATURE else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

// endregion

// region 3. 插槽渲染与矢量图标

@Composable
private fun RenderSlotComponent(
    component: StatusBarComponent,
    metrics: ReaderStatusBarMetrics,
    systemState: SystemBarStateHolder,
    settings: ReadingSettings,
    contentColor: Color,
    lowBatteryColor: Color,
    baseStyle: TextStyle,
    tabularStyle: TextStyle,
    textAlign: TextAlign
) {
    if (component == StatusBarComponent.Battery) {
        BatterySlotComponent(
            batteryLevel = systemState.batteryLevel,
            isCharging = systemState.isCharging,
            variant = settings.batteryVariant,
            contentColor = contentColor,
            lowBatteryColor = lowBatteryColor,
            tabularStyle = tabularStyle
        )
        return
    }
    if (component.isFlexibleTitle) {
        val titleText = if (component == StatusBarComponent.BookTitle) metrics.bookTitle else metrics.chapterTitle
        Text(
            text = titleText,
            color = contentColor,
            style = baseStyle,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        return
    }

    val metricText = when (component) {
        StatusBarComponent.ChapterPages -> when (settings.chapterPagesVariant) {
            ChapterPagesVariant.CurrentAndTotal -> stringResource(
                R.string.status_bar_chapter_pages_current_total_val,
                metrics.currentPage,
                metrics.totalPages
            )
            ChapterPagesVariant.Remaining -> {
                val remaining = (metrics.totalPages - metrics.currentPage).coerceAtLeast(0)
                pluralStringResource(R.plurals.status_bar_chapter_pages_remaining_val, remaining, remaining)
            }
        }
        StatusBarComponent.ReadingProgress -> when (settings.progressVariant) {
            ProgressVariant.TotalPercentage -> String.format(Locale.US, "%.1f%%", (metrics.progressPercent * 100).coerceIn(0f, 100f))
            ProgressVariant.TotalChapters -> stringResource(
                R.string.status_bar_progress_chapters_val,
                metrics.chapterNumber,
                metrics.totalChapters
            )
            ProgressVariant.StandardPages -> stringResource(
                R.string.status_bar_progress_standard_pages_val,
                metrics.currentStandardPage,
                metrics.totalStandardPages
            )
        }
        StatusBarComponent.TimeRemaining -> {
            val remainingMinutes = when (settings.timeRemainingVariant) {
                TimeRemainingVariant.Chapter -> metrics.chapterRemainingMinutes
                TimeRemainingVariant.Book -> metrics.bookRemainingMinutes
            } ?: return
            formatMinutesLabel(
                totalMinutes = remainingMinutes,
                underMinRes = R.string.status_bar_time_remaining_under_min,
                minutesRes = R.string.status_bar_time_remaining_minutes_val,
                hoursRes = R.string.status_bar_time_remaining_hours_val,
                hoursMinutesRes = R.string.status_bar_time_remaining_hours_minutes_val
            )
        }
        StatusBarComponent.ReadingTimer -> when (settings.readingTimerVariant) {
            ReadingTimerVariant.Session -> formatMinutesLabel(
                totalMinutes = systemState.sessionElapsedMinutes,
                underMinRes = R.string.status_bar_timer_session_under_min,
                minutesRes = R.string.status_bar_timer_session_minutes_val,
                hoursRes = R.string.status_bar_timer_session_hours_val,
                hoursMinutesRes = R.string.status_bar_timer_session_hours_minutes_val
            )
            ReadingTimerVariant.Today -> formatMinutesLabel(
                totalMinutes = systemState.todayElapsedMinutes,
                underMinRes = R.string.status_bar_timer_today_under_min,
                minutesRes = R.string.status_bar_timer_today_minutes_val,
                hoursRes = R.string.status_bar_timer_today_hours_val,
                hoursMinutesRes = R.string.status_bar_timer_today_hours_minutes_val
            )
        }
        StatusBarComponent.Time -> systemState.time
        StatusBarComponent.BookTitle,
        StatusBarComponent.ChapterTitle,
        StatusBarComponent.Battery -> return
    }
    Text(
        text = metricText,
        color = contentColor,
        style = tabularStyle,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false
    )
}

@Composable
private fun BatterySlotComponent(
    batteryLevel: Int,
    isCharging: Boolean,
    variant: BatteryVariant,
    contentColor: Color,
    lowBatteryColor: Color,
    tabularStyle: TextStyle
) {
    val isLowBattery = batteryLevel <= LOW_BATTERY_THRESHOLD && !isCharging
    val batteryColor = if (isLowBattery) lowBatteryColor else contentColor
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (variant != BatteryVariant.PercentageOnly) {
            MicroBatteryIcon(
                level = batteryLevel,
                isCharging = isCharging,
                color = batteryColor
            )
        }
        if (variant != BatteryVariant.IconOnly) {
            Text(
                text = stringResource(R.string.status_bar_battery_percentage_val, batteryLevel),
                color = batteryColor,
                style = tabularStyle,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun formatMinutesLabel(
    totalMinutes: Int,
    @StringRes underMinRes: Int,
    @StringRes minutesRes: Int,
    @StringRes hoursRes: Int,
    @StringRes hoursMinutesRes: Int
): String {
    if (totalMinutes <= 0) return stringResource(underMinRes)
    val hours = totalMinutes / MINUTES_PER_HOUR
    val minutes = totalMinutes % MINUTES_PER_HOUR
    return when {
        hours == 0 -> stringResource(minutesRes, minutes)
        minutes == 0 -> stringResource(hoursRes, hours)
        else -> stringResource(hoursMinutesRes, hours, minutes)
    }
}

@Composable
private fun MicroBatteryIcon(
    level: Int,
    color: Color,
    modifier: Modifier = Modifier,
    isCharging: Boolean = false
) {
    Spacer(
        modifier = modifier
            .size(width = 18.dp, height = 9.dp)
            .drawWithCache {
                val stroke = Stroke(width = 1.dp.toPx())
                val bodyCornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                val bodyWidth = size.width - 2.5.dp.toPx()
                val bodyHeight = size.height
                val bodySize = Size(bodyWidth, bodyHeight)

                val capWidth = 1.5.dp.toPx()
                val capHeight = bodyHeight * 0.45f
                val capTopLeft = Offset(bodyWidth + 0.5.dp.toPx(), (bodyHeight - capHeight) / 2f)
                val capSize = Size(capWidth, capHeight)
                val capCornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())

                val fillPadding = 1.5.dp.toPx()
                val fillTopLeft = Offset(fillPadding, fillPadding)
                val maxFillWidth = (bodyWidth - fillPadding * 2f).coerceAtLeast(0f)
                val fillHeight = (bodyHeight - fillPadding * 2f).coerceAtLeast(0f)
                val fillCornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())

                val cx = bodyWidth / 2f
                val cy = bodyHeight / 2f
                val boltHalfH = bodyHeight * 0.40f
                val boltHalfW = bodyHeight * 0.24f
                val boltPath = Path().apply {
                    moveTo(cx + boltHalfW * 0.30f, cy - boltHalfH)
                    lineTo(cx - boltHalfW, cy + boltHalfH * 0.12f)
                    lineTo(cx - boltHalfW * 0.05f, cy + boltHalfH * 0.12f)
                    lineTo(cx - boltHalfW * 0.30f, cy + boltHalfH)
                    lineTo(cx + boltHalfW, cy - boltHalfH * 0.12f)
                    lineTo(cx + boltHalfW * 0.05f, cy - boltHalfH * 0.12f)
                    close()
                }

                onDrawBehind {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset.Zero,
                        size = bodySize,
                        cornerRadius = bodyCornerRadius,
                        style = stroke
                    )
                    drawRoundRect(
                        color = color,
                        topLeft = capTopLeft,
                        size = capSize,
                        cornerRadius = capCornerRadius
                    )

                    val fillWidth = (maxFillWidth * (level / 100f)).coerceIn(0f, maxFillWidth)
                    if (fillWidth > 0f && fillHeight > 0f) {
                        // 充电态降低底色填充透明度，确保居中闪电符号在 9dp 高度下保持锐利对比。
                        val fillColor = if (isCharging) color.copy(alpha = color.alpha * 0.30f) else color
                        drawRoundRect(
                            color = fillColor,
                            topLeft = fillTopLeft,
                            size = Size(fillWidth, fillHeight),
                            cornerRadius = fillCornerRadius
                        )
                    }

                    if (isCharging) {
                        drawPath(path = boltPath, color = color)
                    }
                }
            }
    )
}

// endregion

// region 4. 三槽几何求解器与系统广播解析

internal data class SlotWidthSpec(
    val present: Boolean,
    val naturalWidth: Int,
    val minWidth: Int,
    val hasFlexible: Boolean
) {
    companion object {
        val EMPTY = SlotWidthSpec(present = false, naturalWidth = 0, minWidth = 0, hasFlexible = false)
    }
}

internal data class ThreeSlotLayoutResult(
    val leftWidth: Int,
    val centerWidth: Int,
    val rightWidth: Int,
    val leftX: Int,
    val centerX: Int,
    val rightX: Int
)

/**
 * 三槽横排几何求解器：
 * 1. 中槽非空时优先严格锚定整行几何中心（即使左右不对称）；
 * 2. 空间受限时先保留所有固定短组件，再按需收缩弹性标题槽，避免重叠与短信息被截断。
 */
internal fun computeThreeSlotLayout(
    totalWidth: Int,
    gap: Int,
    left: SlotWidthSpec,
    center: SlotWidthSpec,
    right: SlotWidthSpec
): ThreeSlotLayoutResult {
    if (totalWidth <= 0) return ThreeSlotLayoutResult(0, 0, 0, 0, 0, 0)

    if (!center.present) {
        if (!left.present && !right.present) {
            return ThreeSlotLayoutResult(0, 0, 0, 0, 0, 0)
        }
        if (left.present && !right.present) {
            val lw = left.naturalWidth.coerceIn(0, totalWidth)
            return ThreeSlotLayoutResult(lw, 0, 0, 0, 0, totalWidth)
        }
        if (!left.present && right.present) {
            val rw = right.naturalWidth.coerceIn(0, totalWidth)
            return ThreeSlotLayoutResult(0, 0, rw, 0, 0, totalWidth - rw)
        }

        val avail = (totalWidth - gap).coerceAtLeast(0)
        val (lw, rw) = if (left.naturalWidth + right.naturalWidth <= avail) {
            left.naturalWidth to right.naturalWidth
        } else {
            allocateCompetingWidths(avail, listOf(left, right)).let { it[0] to it[1] }
        }
        return ThreeSlotLayoutResult(
            leftWidth = lw,
            centerWidth = 0,
            rightWidth = rw,
            leftX = 0,
            centerX = 0,
            rightX = (totalWidth - rw).coerceAtLeast(lw + gap)
        )
    }

    val idealCenterW = center.naturalWidth.coerceIn(0, totalWidth)
    val centeredX = (totalWidth - idealCenterW) / 2
    if (!left.present && !right.present) {
        return ThreeSlotLayoutResult(0, idealCenterW, 0, 0, centeredX, totalWidth)
    }

    val leftSideLimit = (centeredX - gap).coerceAtLeast(0)
    val rightSideLimit = (totalWidth - (centeredX + idealCenterW) - gap).coerceAtLeast(0)

    val leftMinRequired = if (!left.present) 0 else if (left.hasFlexible) left.minWidth else left.naturalWidth
    val rightMinRequired = if (!right.present) 0 else if (right.hasFlexible) right.minWidth else right.naturalWidth

    if (leftMinRequired <= leftSideLimit && rightMinRequired <= rightSideLimit) {
        val lw = if (left.present) left.naturalWidth.coerceAtMost(leftSideLimit) else 0
        val rw = if (right.present) right.naturalWidth.coerceAtMost(rightSideLimit) else 0
        return ThreeSlotLayoutResult(
            leftWidth = lw,
            centerWidth = idealCenterW,
            rightWidth = rw,
            leftX = 0,
            centerX = centeredX,
            rightX = totalWidth - rw
        )
    }

    val activeSlots = mutableListOf<SlotWidthSpec>()
    if (left.present) activeSlots.add(left)
    activeSlots.add(center)
    if (right.present) activeSlots.add(right)

    val gapCount = activeSlots.size - 1
    val avail = (totalWidth - gap * gapCount).coerceAtLeast(0)
    val allocated = allocateCompetingWidths(avail, activeSlots)

    var cursor = 0
    val lw = if (left.present) allocated[cursor++] else 0
    val cw = allocated[cursor++]
    val rw = if (right.present) allocated[cursor] else 0

    val rightX = totalWidth - rw
    val minCenterX = if (left.present) lw + gap else 0
    val maxCenterX = if (right.present) rightX - gap - cw else totalWidth - cw
    val idealX = (totalWidth - cw) / 2
    val centerX = idealX.coerceIn(minCenterX, maxOf(minCenterX, maxCenterX))

    return ThreeSlotLayoutResult(
        leftWidth = lw,
        centerWidth = cw,
        rightWidth = rw,
        leftX = 0,
        centerX = centerX,
        rightX = rightX
    )
}

private fun allocateCompetingWidths(
    available: Int,
    specs: List<SlotWidthSpec>
): List<Int> {
    if (available <= 0 || specs.isEmpty()) return List(specs.size) { 0 }

    val widths = IntArray(specs.size)
    val baseNeeds = specs.map { spec ->
        if (spec.hasFlexible) spec.minWidth.coerceAtMost(spec.naturalWidth) else spec.naturalWidth
    }
    val totalBaseNeed = baseNeeds.sum()

    if (totalBaseNeed >= available) {
        return distributeWidthProportionally(available, baseNeeds)
    }

    for (i in specs.indices) {
        widths[i] = baseNeeds[i]
    }
    var remaining = available - totalBaseNeed

    val extraNeeds = specs.mapIndexed { index, spec ->
        (spec.naturalWidth - widths[index]).coerceAtLeast(0)
    }
    if (remaining > 0 && extraNeeds.any { it > 0 }) {
        val extras = distributeWidthProportionally(remaining, extraNeeds)
        for (i in specs.indices) {
            widths[i] += extras[i]
        }
    }
    return widths.toList()
}

private fun distributeWidthProportionally(budget: Int, needs: List<Int>): List<Int> {
    if (budget <= 0 || needs.isEmpty()) return List(needs.size) { 0 }
    val totalNeed = needs.sum()
    if (totalNeed <= 0) return List(needs.size) { 0 }
    if (totalNeed <= budget) return needs

    val result = IntArray(needs.size)
    var assigned = 0
    needs.forEachIndexed { index, need ->
        val share = ((budget.toLong() * need.toLong()) / totalNeed.toLong()).toInt().coerceAtMost(need)
        result[index] = share
        assigned += share
    }
    var leftover = (budget - assigned).coerceAtLeast(0)
    var index = 0
    while (leftover > 0 && index < needs.size) {
        if (result[index] < needs[index]) {
            result[index]++
            leftover--
        }
        index++
    }
    return result.toList()
}

@Stable
private class SystemBarStateHolder(
    initialTime: String = "",
    initialBatteryLevel: Int = 100,
    initialIsCharging: Boolean = false,
    initialSessionMinutes: Int = 0,
    initialTodayMinutes: Int = 0
) {
    var time by mutableStateOf(initialTime)
    var batteryLevel by mutableIntStateOf(initialBatteryLevel)
    var isCharging by mutableStateOf(initialIsCharging)
    var sessionElapsedMinutes by mutableIntStateOf(initialSessionMinutes)
    var todayElapsedMinutes by mutableIntStateOf(initialTodayMinutes)
}

internal data class BatteryState(
    val level: Int,
    val isCharging: Boolean
)

internal fun parseBatteryState(intent: Intent?): BatteryState {
    if (intent == null) return BatteryState(level = 100, isCharging = false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val batteryLevel = if (level >= 0 && scale > 0) {
        (level * 100f / scale).roundToInt().coerceIn(0, 100)
    } else {
        100
    }
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryState(level = batteryLevel, isCharging = isCharging)
}

private fun getFormattedTime(context: Context): String {
    val formatter = if (DateFormat.is24HourFormat(context)) TimeFormatter24 else TimeFormatter12
    return LocalTime.now().format(formatter)
}

@Preview(showBackground = true)
@Composable
private fun ReaderStatusBarOverlayPreview() {
    AperireTheme {
        ReaderStatusBarContent(
            visible = true,
            metrics = ReaderStatusBarMetrics(
                bookTitle = "三体",
                chapterTitle = "第一章 初始之地与漫长的序幕",
                chapterNumber = 1,
                totalChapters = 20,
                currentPage = 3,
                totalPages = 12,
                progressPercent = 0.15f,
                currentStandardPage = 45,
                totalStandardPages = 300
            ),
            settings = ReadingSettings(),
            time = "14:30",
            batteryLevel = 85,
            isCharging = true,
            contentColor = Color.DarkGray
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "正文阅读版芯区域")
            }
        }
    }
}

// endregion
