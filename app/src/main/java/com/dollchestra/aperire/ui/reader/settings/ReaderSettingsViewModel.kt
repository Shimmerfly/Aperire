package com.dollchestra.aperire.ui.reader.settings

import android.app.Application
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.parser.OpenTypeParser
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.reader.BatteryVariant
import com.dollchestra.aperire.domain.reader.ChapterPagesVariant
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.DarkImageMode
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.KeyShortcutBinding
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.PagedColumnTurnStep
import com.dollchestra.aperire.domain.reader.PunctuationTrimMode
import com.dollchestra.aperire.domain.reader.ScreenOrientation
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReadingTimerVariant
import com.dollchestra.aperire.domain.reader.TimeRemainingVariant
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderShortcutAction
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode
import com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.TextAlignMode
import com.dollchestra.aperire.domain.reader.StatusBarLayoutPreset
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.reader.evictReaderFontFamilyCache
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLongArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// region 1. 动作契约

sealed interface TypographyAction {
    data class ToggleOverrideBookFont(val enabled: Boolean) : TypographyAction
    data class SetFontSizeSp(val sizeSp: Float) : TypographyAction
    data class SetFontWeight(val weight: Int) : TypographyAction
    data class ToggleOverrideBookLayout(val enabled: Boolean) : TypographyAction
    data class SetLineHeightMultiplier(val multiplier: Float) : TypographyAction
    data class SetParagraphSpacingDp(val spacingDp: Float) : TypographyAction
    data class SetLetterSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetWordSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetIndentChars(val chars: Float) : TypographyAction
    data class SetTextAlign(val align: TextAlignMode) : TypographyAction
    data class ToggleHyphenation(val enabled: Boolean) : TypographyAction
    data class ToggleAutoSpaceCjkLatin(val enabled: Boolean) : TypographyAction
    data class SetPunctuationTrim(val mode: PunctuationTrimMode) : TypographyAction
    data class ToggleStripLeadingParagraphSpaces(val enabled: Boolean) : TypographyAction
    data class SetChineseConversion(val mode: ChineseConversionMode) : TypographyAction
    data class ToggleCollapseBlankLines(val enabled: Boolean) : TypographyAction
    data class ToggleDisabledCssFilter(val filter: BookCssStyleFilter) : TypographyAction
    data object ResetTypographySettings : TypographyAction
    data object CommitTypographyChanges : TypographyAction
}

sealed interface ControlsAction {
    data class SelectPageMode(val mode: PageMode) : ControlsAction
    data class SelectDampedPullSensitivity(val sensitivity: DampedPullSensitivity) : ControlsAction
    data class SelectPageTurnAnimation(val animation: PageTurnAnimation) : ControlsAction
    data class SelectChapterTurnMode(val mode: ChapterTurnMode) : ControlsAction
    data class SelectPagedColumnTurnStep(val step: PagedColumnTurnStep) : ControlsAction
    data class SetScrollStepFraction(val fraction: Float) : ControlsAction
    data class ToggleScrollGuideLine(val enabled: Boolean) : ControlsAction
    data class ToggleEdgeFadeMask(val enabled: Boolean) : ControlsAction
    data class ToggleTapSidesToTurn(val enabled: Boolean) : ControlsAction
    data class ToggleSwapTapZones(val enabled: Boolean) : ControlsAction
    data class ToggleOneHandedMode(val enabled: Boolean) : ControlsAction
    data class ToggleTapInstantTurn(val enabled: Boolean) : ControlsAction
    data class SelectTapZoneLayout(val layout: TapZoneLayout) : ControlsAction
    data class SaveCustomTapGrid(
        val x1: Float,
        val x2: Float,
        val y1: Float,
        val y2: Float,
        val actions: List<ReaderTapAction>
    ) : ControlsAction
    data class SelectDoubleTapAction(val action: DoubleTapAction) : ControlsAction
    data class ToggleVolumeKeyTurn(val enabled: Boolean) : ControlsAction
    data class ToggleReverseVolumeKeys(val enabled: Boolean) : ControlsAction
    data class ToggleMouseWheelTurn(val enabled: Boolean) : ControlsAction
    data class ToggleReverseMouseWheel(val enabled: Boolean) : ControlsAction
    data class UpdateKeyboardShortcutOverrides(
        val overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>
    ) : ControlsAction
    data class ToggleHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleBoundaryHapticFeedback(val enabled: Boolean) : ControlsAction
    data class TogglePullToSwitchBook(val enabled: Boolean) : ControlsAction
    data class ToggleKeepScreenOn(val enabled: Boolean) : ControlsAction
    data class ToggleShowSystemStatusBar(val enabled: Boolean) : ControlsAction
    data object CommitControlsChanges : ControlsAction
}

sealed interface PageThemeAction {
    data class AddCustomTheme(val theme: ReaderThemeItem) : PageThemeAction
    data class SelectTheme(val themeId: String) : PageThemeAction
    data class RenameCustomTheme(val themeId: String, val newName: String) : PageThemeAction
    data class DeleteCustomTheme(val themeId: String, val fallbackThemeId: String) : PageThemeAction
    data class UpdateThemeColors(
        val themeId: String,
        val lightBg: String,
        val lightText: String,
        val darkBg: String,
        val darkText: String
    ) : PageThemeAction
    data class SelectThemeMode(val mode: DarkModePreference) : PageThemeAction
    data class SelectDarkImageMode(val mode: DarkImageMode) : PageThemeAction
    data class SetEyeCareWarmth(val warmth: Float) : PageThemeAction
    data object CommitThemeChanges : PageThemeAction
    data class SelectWritingMode(val writingMode: WritingMode) : PageThemeAction
    data class SelectPagedColumnMode(val columnMode: PagedColumnMode) : PageThemeAction
    data class SelectScreenOrientation(val orientation: ScreenOrientation) : PageThemeAction
    data class SetMarginTopDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SetMarginBottomDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SetMarginLeftDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SetMarginRightDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SetVerticalMarginsDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SetHorizontalMarginsDp(val margin: Float, val isVertical: Boolean = false) : PageThemeAction
    data class SyncSymmetricMargins(val vertical: Float, val horizontal: Float, val isVertical: Boolean = false) : PageThemeAction
    data object CommitPageMarginsChanges : PageThemeAction
    data class ToggleStatusBarSlotComponent(val slot: StatusBarSlot, val component: StatusBarComponent) : PageThemeAction
    data class ClearStatusBarSlot(val slot: StatusBarSlot) : PageThemeAction
    data class ToggleSideEdgeSlotComponent(val slot: SideEdgeSlot, val component: SideEdgeComponent) : PageThemeAction
    data class ClearSideEdgeSlot(val slot: SideEdgeSlot) : PageThemeAction
    data class ApplyStatusBarPreset(val preset: StatusBarLayoutPreset) : PageThemeAction
    data object ResetStatusBarSettings : PageThemeAction
    data class SetChapterPagesVariant(val variant: ChapterPagesVariant) : PageThemeAction
    data class SetBatteryVariant(val variant: BatteryVariant) : PageThemeAction
    data class SetProgressVariant(val variant: ProgressVariant) : PageThemeAction
    data class SetTimeRemainingVariant(val variant: TimeRemainingVariant) : PageThemeAction
    data class SetReadingTimerVariant(val variant: ReadingTimerVariant) : PageThemeAction
    data class SetStandardPageCharCount(val count: Int) : PageThemeAction
    data class SetStatusBarFontSize(val fontSize: Float) : PageThemeAction
    data class SetStatusBarFollowBookFont(val follow: Boolean) : PageThemeAction
    data class SetStatusBarDimmed(val dimmed: Boolean) : PageThemeAction
    data class SelectJumpTrailDisplayMode(val mode: JumpTrailDisplayMode) : PageThemeAction
    data class SelectChapterEdgeRailMode(val mode: ChapterEdgeRailMode) : PageThemeAction
    data object CommitStatusBarChanges : PageThemeAction
}

sealed interface CssSaveResult {
    data object Saved : CssSaveResult
    data object Reset : CssSaveResult
    data object Error : CssSaveResult
}

sealed interface FontImportEvent {
    data class Success(val fontName: String) : FontImportEvent
    data object Failed : FontImportEvent
}

// endregion

// region 2. 防抖持久化执行器

private enum class SliderCommitGroup {
    Typography,
    Controls,
    Theme,
    Margins,
    StatusBar
}

private class SliderDebounceCoordinator(
    private val scope: CoroutineScope,
    private val flushScope: CoroutineScope,
    private val onFlushGroup: suspend (SliderCommitGroup) -> Unit
) {
    private val groupCount = SliderCommitGroup.entries.size
    private val epochs = AtomicLongArray(groupCount)
    private val committedEpochs = AtomicLongArray(groupCount)
    private var debounceJob: Job? = null
    private val mutex = Mutex()

    fun hasPending(group: SliderCommitGroup): Boolean {
        val idx = group.ordinal
        return epochs.get(idx) > committedEpochs.get(idx)
    }

    fun schedule(group: SliderCommitGroup) {
        epochs.incrementAndGet(group.ordinal)
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(SLIDER_DEBOUNCE_MS)
            flushAllInternal()
        }
    }

    suspend fun flushGroupInternal(group: SliderCommitGroup) {
        val idx = group.ordinal
        val targetEpoch = epochs.get(idx)
        if (targetEpoch <= committedEpochs.get(idx)) return

        withContext(NonCancellable) {
            mutex.withLock {
                if (targetEpoch <= committedEpochs.get(idx)) return@withLock
                onFlushGroup(group)
                val prev = committedEpochs.get(idx)
                if (targetEpoch > prev) {
                    committedEpochs.set(idx, targetEpoch)
                }
            }
        }
    }

    suspend fun flushAllInternal() {
        val targets = LongArray(groupCount) { idx -> epochs.get(idx) }
        val hasAnyPending = (0 until groupCount).any { idx -> targets[idx] > committedEpochs.get(idx) }
        if (!hasAnyPending) return

        withContext(NonCancellable) {
            mutex.withLock {
                for (group in SliderCommitGroup.entries) {
                    val idx = group.ordinal
                    val targetEpoch = targets[idx]
                    if (targetEpoch > committedEpochs.get(idx)) {
                        onFlushGroup(group)
                        val prev = committedEpochs.get(idx)
                        if (targetEpoch > prev) {
                            committedEpochs.set(idx, targetEpoch)
                        }
                    }
                }
            }
        }
    }

    fun commit(group: SliderCommitGroup): Job {
        if (!hasPendingOtherThan(group)) {
            debounceJob?.cancel()
            debounceJob = null
        }
        return flushScope.launch(NonCancellable) {
            flushGroupInternal(group)
        }
    }

    fun commitAll(): Job {
        cancel()
        return flushScope.launch(NonCancellable) {
            flushAllInternal()
        }
    }

    fun cancel() {
        debounceJob?.cancel()
        debounceJob = null
    }

    fun discard(group: SliderCommitGroup) {
        val idx = group.ordinal
        committedEpochs.set(idx, epochs.get(idx))
        if (!hasAnyPending()) {
            cancel()
        }
    }

    private fun hasAnyPending(): Boolean =
        SliderCommitGroup.entries.any { hasPending(it) }

    private fun hasPendingOtherThan(excluded: SliderCommitGroup): Boolean =
        SliderCommitGroup.entries.any { it != excluded && hasPending(it) }

    private companion object {
        const val SLIDER_DEBOUNCE_MS = 300L
    }
}

// endregion

// region 3. ViewModel 核心状态流与构造

class ReaderSettingsViewModel internal constructor(
    application: Application,
    private val settingsStore: ReadingSettingsStore,
    private val flushScope: CoroutineScope,
    private val ownsFlushScope: Boolean = false
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        settingsStore = AppDataRegistry.readingSettingsStore(application),
        flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ownsFlushScope = true
    )

    private val _settings = MutableStateFlow(settingsStore.settingsState.value)
    val settings: StateFlow<ReadingSettings> = _settings.asStateFlow()

    private val pendingFallbackFontOps = AtomicInteger(0)
    private val fallbackFontMutex = Mutex()

    private val sliderCoordinator = SliderDebounceCoordinator(
        scope = viewModelScope,
        flushScope = flushScope,
        onFlushGroup = ::flushSliderGroup
    )

    val hasPendingTypographyCommit: Boolean get() = sliderCoordinator.hasPending(SliderCommitGroup.Typography)
    val hasPendingControlsCommit: Boolean get() = sliderCoordinator.hasPending(SliderCommitGroup.Controls)
    val hasPendingThemeCommit: Boolean get() = sliderCoordinator.hasPending(SliderCommitGroup.Theme)
    val hasPendingMarginsCommit: Boolean get() = sliderCoordinator.hasPending(SliderCommitGroup.Margins)
    val hasPendingStatusBarCommit: Boolean get() = sliderCoordinator.hasPending(SliderCommitGroup.StatusBar)

    init {
        viewModelScope.launch {
            settingsStore.settingsState.collect { diskSettings ->
                val current = _settings.value
                var merged = diskSettings

                if (hasPendingTypographyCommit) {
                    merged = merged.copy(
                        fontSizeSp = current.fontSizeSp,
                        fontWeight = current.fontWeight,
                        lineHeightMultiplier = current.lineHeightMultiplier,
                        paragraphSpacingDp = current.paragraphSpacingDp,
                        letterSpacingSp = current.letterSpacingSp,
                        wordSpacingSp = current.wordSpacingSp,
                        indentChars = current.indentChars
                    )
                }

                if (hasPendingControlsCommit) {
                    merged = merged.copy(
                        scrollStepFraction = current.scrollStepFraction
                    )
                }

                if (hasPendingThemeCommit) {
                    merged = merged.copy(
                        eyeCareWarmth = current.eyeCareWarmth
                    )
                }

                if (hasPendingMarginsCommit) {
                    merged = merged.copy(
                        pagePaddingTopDp = current.pagePaddingTopDp,
                        pagePaddingBottomDp = current.pagePaddingBottomDp,
                        pagePaddingLeftDp = current.pagePaddingLeftDp,
                        pagePaddingRightDp = current.pagePaddingRightDp,
                        verticalPagePaddingTopDp = current.verticalPagePaddingTopDp,
                        verticalPagePaddingBottomDp = current.verticalPagePaddingBottomDp,
                        verticalPagePaddingLeftDp = current.verticalPagePaddingLeftDp,
                        verticalPagePaddingRightDp = current.verticalPagePaddingRightDp
                    )
                }

                if (hasPendingStatusBarCommit) {
                    merged = merged.copy(
                        statusBarFontSizeSp = current.statusBarFontSizeSp,
                        standardPageCharCount = current.standardPageCharCount
                    )
                }

                if (pendingFallbackFontOps.get() > 0) {
                    merged = merged.copy(
                        fontPreset = current.fontPreset,
                        fallbackFontPresets = current.fallbackFontPresets
                    )
                }

                _settings.value = merged
            }
        }
    }

    private suspend fun flushSliderGroup(group: SliderCommitGroup) {
        val current = _settings.value
        when (group) {
            SliderCommitGroup.Typography -> settingsStore.updateTypographySliderSettings(
                fontSizeSp = current.fontSizeSp,
                fontWeight = current.fontWeight,
                lineHeightMultiplier = current.lineHeightMultiplier,
                paragraphSpacingDp = current.paragraphSpacingDp,
                letterSpacingSp = current.letterSpacingSp,
                wordSpacingSp = current.wordSpacingSp,
                indentChars = current.indentChars
            )
            SliderCommitGroup.Controls -> settingsStore.updateScrollStepFraction(current.scrollStepFraction)
            SliderCommitGroup.Theme -> settingsStore.updateEyeCareWarmth(current.eyeCareWarmth)
            SliderCommitGroup.Margins -> settingsStore.updateAllPageMargins(
                top = current.pagePaddingTopDp,
                bottom = current.pagePaddingBottomDp,
                left = current.pagePaddingLeftDp,
                right = current.pagePaddingRightDp,
                verticalTop = current.verticalPagePaddingTopDp,
                verticalBottom = current.verticalPagePaddingBottomDp,
                verticalLeft = current.verticalPagePaddingLeftDp,
                verticalRight = current.verticalPagePaddingRightDp
            )
            SliderCommitGroup.StatusBar -> settingsStore.updateStatusBarSliderSettings(
                fontSizeSp = current.statusBarFontSizeSp,
                standardPageCharCount = current.standardPageCharCount
            )
        }
    }

    // endregion

    // region 4. 领域动作调度 (Typography / Controls / PageTheme)

    private inline fun updateAndPersist(
        crossinline transform: ReadingSettings.() -> ReadingSettings,
        crossinline persist: suspend ReadingSettingsStore.() -> Unit
    ) {
        _settings.update { it.transform() }
        viewModelScope.launch { settingsStore.persist() }
    }

    private inline fun updateSlider(
        group: SliderCommitGroup,
        crossinline transform: ReadingSettings.() -> ReadingSettings
    ) {
        _settings.update { it.transform() }
        sliderCoordinator.schedule(group)
    }

    fun onTypographyAction(action: TypographyAction) {
        when (action) {
            is TypographyAction.SetFontSizeSp -> updateSlider(SliderCommitGroup.Typography) { copy(fontSizeSp = action.sizeSp) }
            is TypographyAction.SetFontWeight -> updateSlider(SliderCommitGroup.Typography) { copy(fontWeight = action.weight) }
            is TypographyAction.SetLineHeightMultiplier -> updateSlider(SliderCommitGroup.Typography) { copy(lineHeightMultiplier = action.multiplier) }
            is TypographyAction.SetParagraphSpacingDp -> updateSlider(SliderCommitGroup.Typography) { copy(paragraphSpacingDp = action.spacingDp) }
            is TypographyAction.SetLetterSpacingSp -> updateSlider(SliderCommitGroup.Typography) { copy(letterSpacingSp = action.spacingSp) }
            is TypographyAction.SetWordSpacingSp -> updateSlider(SliderCommitGroup.Typography) { copy(wordSpacingSp = action.spacingSp) }
            is TypographyAction.SetIndentChars -> updateSlider(SliderCommitGroup.Typography) { copy(indentChars = action.chars) }
            TypographyAction.CommitTypographyChanges -> commitPendingTypography()

            is TypographyAction.ToggleOverrideBookFont -> updateAndPersist(
                transform = { copy(overrideBookFont = action.enabled) },
                persist = { updateOverrideBookFont(action.enabled) }
            )
            is TypographyAction.ToggleOverrideBookLayout -> updateAndPersist(
                transform = { copy(overrideBookLayout = action.enabled) },
                persist = { updateOverrideBookLayout(action.enabled) }
            )
            is TypographyAction.SetTextAlign -> updateAndPersist(
                transform = { copy(textAlign = action.align) },
                persist = { updateTextAlign(action.align) }
            )
            is TypographyAction.ToggleHyphenation -> updateAndPersist(
                transform = { copy(isHyphenationEnabled = action.enabled) },
                persist = { updateHyphenationEnabled(action.enabled) }
            )
            is TypographyAction.ToggleAutoSpaceCjkLatin -> updateAndPersist(
                transform = { copy(autoSpaceCjkLatin = action.enabled) },
                persist = { updateAutoSpaceCjkLatin(action.enabled) }
            )
            is TypographyAction.SetPunctuationTrim -> updateAndPersist(
                transform = { copy(punctuationTrim = action.mode) },
                persist = { updatePunctuationTrim(action.mode) }
            )
            is TypographyAction.ToggleStripLeadingParagraphSpaces -> updateAndPersist(
                transform = { copy(stripLeadingParagraphSpaces = action.enabled) },
                persist = { updateStripLeadingParagraphSpaces(action.enabled) }
            )
            is TypographyAction.SetChineseConversion -> updateAndPersist(
                transform = { copy(chineseConversion = action.mode) },
                persist = { updateChineseConversion(action.mode) }
            )
            is TypographyAction.ToggleCollapseBlankLines -> updateAndPersist(
                transform = { copy(collapseBlankLines = action.enabled) },
                persist = { updateCollapseBlankLines(action.enabled) }
            )
            is TypographyAction.ToggleDisabledCssFilter -> {
                var updated = emptySet<BookCssStyleFilter>()
                _settings.update { current ->
                    updated = if (action.filter in current.disabledCssFilters) {
                        current.disabledCssFilters - action.filter
                    } else {
                        current.disabledCssFilters + action.filter
                    }
                    current.copy(disabledCssFilters = updated)
                }
                viewModelScope.launch { settingsStore.updateDisabledCssFilters(updated) }
            }
            TypographyAction.ResetTypographySettings -> {
                sliderCoordinator.discard(SliderCommitGroup.Typography)
                updateAndPersist(
                    transform = { withResetTypography() },
                    persist = { resetTypographySettings() }
                )
            }
        }
    }

    fun commitPendingTypography(): Job = sliderCoordinator.commit(SliderCommitGroup.Typography)

    fun onControlsAction(action: ControlsAction) {
        when (action) {
            is ControlsAction.SelectPageMode -> updateAndPersist(
                transform = { copy(pageMode = action.mode) },
                persist = { updatePageMode(action.mode) }
            )
            is ControlsAction.SelectDampedPullSensitivity -> updateAndPersist(
                transform = { copy(dampedPullSensitivity = action.sensitivity) },
                persist = { updateDampedPullSensitivity(action.sensitivity) }
            )
            is ControlsAction.SelectPageTurnAnimation -> updateAndPersist(
                transform = { copy(pageTurnAnimation = action.animation) },
                persist = { updatePageTurnAnimation(action.animation) }
            )
            is ControlsAction.SelectChapterTurnMode -> updateAndPersist(
                transform = { copy(chapterTurnMode = action.mode) },
                persist = { updateChapterTurnMode(action.mode) }
            )
            is ControlsAction.SelectPagedColumnTurnStep -> updateAndPersist(
                transform = { copy(pagedColumnTurnStep = action.step) },
                persist = { updatePagedColumnTurnStep(action.step) }
            )
            is ControlsAction.SetScrollStepFraction -> updateSlider(SliderCommitGroup.Controls) { copy(scrollStepFraction = action.fraction) }
            is ControlsAction.ToggleScrollGuideLine -> updateAndPersist(
                transform = { copy(scrollGuideLine = action.enabled) },
                persist = { updateScrollGuideLine(action.enabled) }
            )
            is ControlsAction.ToggleEdgeFadeMask -> updateAndPersist(
                transform = { copy(edgeFadeMask = action.enabled) },
                persist = { updateEdgeFadeMask(action.enabled) }
            )
            is ControlsAction.ToggleTapSidesToTurn -> updateAndPersist(
                transform = { copy(tapSidesToTurn = action.enabled) },
                persist = { updateTapSidesToTurn(action.enabled) }
            )
            is ControlsAction.ToggleSwapTapZones -> updateAndPersist(
                transform = { copy(swapTapZones = action.enabled) },
                persist = { updateSwapTapZones(action.enabled) }
            )
            is ControlsAction.ToggleOneHandedMode -> updateAndPersist(
                transform = { copy(oneHandedMode = action.enabled) },
                persist = { updateOneHandedMode(action.enabled) }
            )
            is ControlsAction.ToggleTapInstantTurn -> updateAndPersist(
                transform = { copy(tapInstantTurn = action.enabled) },
                persist = { updateTapInstantTurn(action.enabled) }
            )
            is ControlsAction.SelectTapZoneLayout -> updateAndPersist(
                transform = { copy(tapZoneLayout = action.layout) },
                persist = { updateTapZoneLayout(action.layout) }
            )
            is ControlsAction.SaveCustomTapGrid -> updateAndPersist(
                transform = {
                    copy(
                        customTapGridX1 = action.x1,
                        customTapGridX2 = action.x2,
                        customTapGridY1 = action.y1,
                        customTapGridY2 = action.y2,
                        customTapGridActions = action.actions
                    )
                },
                persist = {
                    updateCustomTapGrid(
                        x1 = action.x1,
                        x2 = action.x2,
                        y1 = action.y1,
                        y2 = action.y2,
                        actions = action.actions
                    )
                }
            )
            is ControlsAction.SelectDoubleTapAction -> updateAndPersist(
                transform = { copy(doubleTapAction = action.action) },
                persist = { updateDoubleTapAction(action.action) }
            )
            is ControlsAction.ToggleVolumeKeyTurn -> updateAndPersist(
                transform = { copy(volumeKeyTurn = action.enabled) },
                persist = { updateVolumeKeyTurn(action.enabled) }
            )
            is ControlsAction.ToggleReverseVolumeKeys -> updateAndPersist(
                transform = { copy(reverseVolumeKeys = action.enabled) },
                persist = { updateReverseVolumeKeys(action.enabled) }
            )
            is ControlsAction.ToggleMouseWheelTurn -> updateAndPersist(
                transform = { copy(mouseWheelTurn = action.enabled) },
                persist = { updateMouseWheelTurn(action.enabled) }
            )
            is ControlsAction.ToggleReverseMouseWheel -> updateAndPersist(
                transform = { copy(reverseMouseWheel = action.enabled) },
                persist = { updateReverseMouseWheel(action.enabled) }
            )
            is ControlsAction.UpdateKeyboardShortcutOverrides -> updateAndPersist(
                transform = { copy(keyboardShortcutOverrides = action.overrides) },
                persist = { updateKeyboardShortcutOverrides(action.overrides) }
            )
            is ControlsAction.ToggleHapticFeedback -> updateAndPersist(
                transform = { copy(hapticFeedback = action.enabled) },
                persist = { updateHapticFeedback(action.enabled) }
            )
            is ControlsAction.ToggleBoundaryHapticFeedback -> updateAndPersist(
                transform = { copy(boundaryHapticFeedback = action.enabled) },
                persist = { updateBoundaryHapticFeedback(action.enabled) }
            )
            is ControlsAction.TogglePullToSwitchBook -> updateAndPersist(
                transform = { copy(pullToSwitchBook = action.enabled) },
                persist = { updatePullToSwitchBook(action.enabled) }
            )
            is ControlsAction.ToggleKeepScreenOn -> updateAndPersist(
                transform = { copy(keepScreenOn = action.enabled) },
                persist = { updateKeepScreenOn(action.enabled) }
            )
            is ControlsAction.ToggleShowSystemStatusBar -> updateAndPersist(
                transform = { copy(showSystemStatusBar = action.enabled) },
                persist = { updateShowSystemStatusBar(action.enabled) }
            )
            ControlsAction.CommitControlsChanges -> commitPendingControls()
        }
    }

    fun commitPendingControls(): Job = sliderCoordinator.commit(SliderCommitGroup.Controls)

    fun onPageThemeAction(action: PageThemeAction) {
        when (action) {
            is PageThemeAction.AddCustomTheme -> updateAndPersist(
                transform = {
                    copy(
                        customThemes = listOf(action.theme) + customThemes.filterNot { it.id == action.theme.id },
                        selectedThemeId = action.theme.id
                    )
                },
                persist = { addCustomTheme(action.theme) }
            )
            is PageThemeAction.SelectTheme -> updateAndPersist(
                transform = { copy(selectedThemeId = action.themeId) },
                persist = { updateSelectedThemeId(action.themeId) }
            )
            is PageThemeAction.RenameCustomTheme -> {
                val trimmed = action.newName.trim()
                if (trimmed.isEmpty()) return
                updateAndPersist(
                    transform = {
                        copy(
                            customThemes = customThemes.map {
                                if (it.id == action.themeId) it.copy(name = trimmed) else it
                            }
                        )
                    },
                    persist = { renameCustomTheme(action.themeId, trimmed) }
                )
            }
            is PageThemeAction.DeleteCustomTheme -> updateAndPersist(
                transform = {
                    copy(
                        customThemes = customThemes.filterNot { it.id == action.themeId },
                        selectedThemeId = if (selectedThemeId == action.themeId) action.fallbackThemeId else selectedThemeId
                    )
                },
                persist = { deleteCustomTheme(action.themeId, action.fallbackThemeId) }
            )
            is PageThemeAction.UpdateThemeColors -> updateAndPersist(
                transform = {
                    copy(
                        customThemes = customThemes.map {
                            if (it.id == action.themeId) {
                                it.copy(
                                    lightBgHex = action.lightBg,
                                    lightTextHex = action.lightText,
                                    darkBgHex = action.darkBg,
                                    darkTextHex = action.darkText
                                )
                            } else it
                        }
                    )
                },
                persist = {
                    updateThemeColors(
                        themeId = action.themeId,
                        lightBg = action.lightBg,
                        lightText = action.lightText,
                        darkBg = action.darkBg,
                        darkText = action.darkText
                    )
                }
            )
            is PageThemeAction.SelectThemeMode -> updateAndPersist(
                transform = { copy(themeMode = action.mode) },
                persist = { updateThemeMode(action.mode) }
            )
            is PageThemeAction.SelectDarkImageMode -> updateAndPersist(
                transform = { copy(darkImageMode = action.mode) },
                persist = { updateDarkImageMode(action.mode) }
            )
            is PageThemeAction.SetEyeCareWarmth -> updateSlider(SliderCommitGroup.Theme) {
                copy(
                    eyeCareWarmth = action.warmth.coerceIn(
                        ReadingSettings.MIN_EYE_CARE_WARMTH,
                        ReadingSettings.MAX_EYE_CARE_WARMTH
                    )
                )
            }
            PageThemeAction.CommitThemeChanges -> commitPendingTheme()
            is PageThemeAction.SelectWritingMode -> updateAndPersist(
                transform = { copy(writingMode = action.writingMode) },
                persist = { updateWritingMode(action.writingMode) }
            )
            is PageThemeAction.SelectPagedColumnMode -> updateAndPersist(
                transform = { copy(pagedColumnMode = action.columnMode) },
                persist = { updatePagedColumnMode(action.columnMode) }
            )
            is PageThemeAction.SelectScreenOrientation -> updateAndPersist(
                transform = { copy(screenOrientation = action.orientation) },
                persist = { updateScreenOrientation(action.orientation) }
            )
            is PageThemeAction.SetMarginTopDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) copy(verticalPagePaddingTopDp = action.margin) else copy(pagePaddingTopDp = action.margin)
            }
            is PageThemeAction.SetMarginBottomDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) copy(verticalPagePaddingBottomDp = action.margin) else copy(pagePaddingBottomDp = action.margin)
            }
            is PageThemeAction.SetMarginLeftDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) copy(verticalPagePaddingLeftDp = action.margin) else copy(pagePaddingLeftDp = action.margin)
            }
            is PageThemeAction.SetMarginRightDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) copy(verticalPagePaddingRightDp = action.margin) else copy(pagePaddingRightDp = action.margin)
            }
            is PageThemeAction.SetVerticalMarginsDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) {
                    copy(verticalPagePaddingTopDp = action.margin, verticalPagePaddingBottomDp = action.margin)
                } else {
                    copy(pagePaddingTopDp = action.margin, pagePaddingBottomDp = action.margin)
                }
            }
            is PageThemeAction.SetHorizontalMarginsDp -> updateSlider(SliderCommitGroup.Margins) {
                if (action.isVertical) {
                    copy(verticalPagePaddingLeftDp = action.margin, verticalPagePaddingRightDp = action.margin)
                } else {
                    copy(pagePaddingLeftDp = action.margin, pagePaddingRightDp = action.margin)
                }
            }
            is PageThemeAction.SyncSymmetricMargins -> {
                sliderCoordinator.discard(SliderCommitGroup.Margins)
                updateAndPersist(
                    transform = {
                        if (action.isVertical) {
                            copy(
                                verticalPagePaddingTopDp = action.vertical,
                                verticalPagePaddingBottomDp = action.vertical,
                                verticalPagePaddingLeftDp = action.horizontal,
                                verticalPagePaddingRightDp = action.horizontal
                            )
                        } else {
                            copy(
                                pagePaddingTopDp = action.vertical,
                                pagePaddingBottomDp = action.vertical,
                                pagePaddingLeftDp = action.horizontal,
                                pagePaddingRightDp = action.horizontal
                            )
                        }
                    },
                    persist = {
                        updatePageMargins(
                            top = action.vertical,
                            bottom = action.vertical,
                            left = action.horizontal,
                            right = action.horizontal,
                            isVertical = action.isVertical
                        )
                    }
                )
            }
            PageThemeAction.CommitPageMarginsChanges -> commitPendingMargins()

            is PageThemeAction.ToggleStatusBarSlotComponent -> {
                var updated: List<StatusBarComponent>? = null
                _settings.update { state ->
                    val current = state.getSlotComponents(action.slot)
                    val next = when {
                        action.component in current -> current - action.component
                        current.size < ReadingSettings.MAX_COMPONENTS_PER_STATUS_BAR_SLOT -> current + action.component
                        else -> return@update state
                    }
                    updated = next
                    state.withSlotComponents(action.slot, next)
                }
                updated?.let { next ->
                    viewModelScope.launch { settingsStore.updateStatusBarSlot(action.slot, next) }
                }
            }
            is PageThemeAction.ClearStatusBarSlot -> updateAndPersist(
                transform = { withSlotComponents(action.slot, emptyList()) },
                persist = { updateStatusBarSlot(action.slot, emptyList()) }
            )
            is PageThemeAction.ToggleSideEdgeSlotComponent -> {
                var updatedPair: Pair<List<SideEdgeComponent>, List<SideEdgeComponent>>? = null
                _settings.update { state ->
                    val next = state.toggleSideEdgeComponent(action.slot, action.component)
                    updatedPair = next.leftEdgeComponents to next.rightEdgeComponents
                    next
                }
                updatedPair?.let { (left, right) ->
                    viewModelScope.launch { settingsStore.updateSideEdgeSlots(left, right) }
                }
            }
            is PageThemeAction.ClearSideEdgeSlot -> {
                var updatedPair: Pair<List<SideEdgeComponent>, List<SideEdgeComponent>>? = null
                _settings.update { state ->
                    val next = state.clearSideEdgeSlot(action.slot)
                    updatedPair = next.leftEdgeComponents to next.rightEdgeComponents
                    next
                }
                updatedPair?.let { (left, right) ->
                    viewModelScope.launch { settingsStore.updateSideEdgeSlots(left, right) }
                }
            }
            is PageThemeAction.ApplyStatusBarPreset -> updateAndPersist(
                transform = { withStatusBarPreset(action.preset) },
                persist = { applyStatusBarPreset(action.preset) }
            )
            PageThemeAction.ResetStatusBarSettings -> {
                sliderCoordinator.discard(SliderCommitGroup.StatusBar)
                updateAndPersist(
                    transform = { withResetStatusBar() },
                    persist = { resetStatusBarSettings() }
                )
            }
            is PageThemeAction.SetChapterPagesVariant -> updateAndPersist(
                transform = { copy(chapterPagesVariant = action.variant) },
                persist = { updateChapterPagesVariant(action.variant) }
            )
            is PageThemeAction.SetBatteryVariant -> updateAndPersist(
                transform = { copy(batteryVariant = action.variant) },
                persist = { updateBatteryVariant(action.variant) }
            )
            is PageThemeAction.SetProgressVariant -> updateAndPersist(
                transform = { copy(progressVariant = action.variant) },
                persist = { updateProgressVariant(action.variant) }
            )
            is PageThemeAction.SetTimeRemainingVariant -> updateAndPersist(
                transform = { copy(timeRemainingVariant = action.variant) },
                persist = { updateTimeRemainingVariant(action.variant) }
            )
            is PageThemeAction.SetReadingTimerVariant -> updateAndPersist(
                transform = { copy(readingTimerVariant = action.variant) },
                persist = { updateReadingTimerVariant(action.variant) }
            )
            is PageThemeAction.SetStandardPageCharCount -> updateSlider(SliderCommitGroup.StatusBar) { copy(standardPageCharCount = action.count) }
            is PageThemeAction.SetStatusBarFontSize -> updateSlider(SliderCommitGroup.StatusBar) { copy(statusBarFontSizeSp = action.fontSize) }
            is PageThemeAction.SetStatusBarFollowBookFont -> updateAndPersist(
                transform = { copy(statusBarFollowBookFont = action.follow) },
                persist = { updateStatusBarFollowBookFont(action.follow) }
            )
            is PageThemeAction.SetStatusBarDimmed -> updateAndPersist(
                transform = { copy(statusBarDimmed = action.dimmed) },
                persist = { updateStatusBarDimmed(action.dimmed) }
            )
            is PageThemeAction.SelectJumpTrailDisplayMode -> updateAndPersist(
                transform = { copy(jumpTrailDisplayMode = action.mode) },
                persist = { updateJumpTrailDisplayMode(action.mode) }
            )
            is PageThemeAction.SelectChapterEdgeRailMode -> updateAndPersist(
                transform = { copy(chapterEdgeRailMode = action.mode) },
                persist = { updateChapterEdgeRailMode(action.mode) }
            )
            PageThemeAction.CommitStatusBarChanges -> commitPendingStatusBar()
        }
    }

    fun commitPendingTheme(): Job = sliderCoordinator.commit(SliderCommitGroup.Theme)

    fun commitPendingMargins(): Job = sliderCoordinator.commit(SliderCommitGroup.Margins)

    fun commitPendingStatusBar(): Job = sliderCoordinator.commit(SliderCommitGroup.StatusBar)

    suspend fun flushPendingChanges() = withContext(NonCancellable) {
        sliderCoordinator.cancel()
        sliderCoordinator.flushAllInternal()
    }

    fun flushPendingChangesNow(): Job = sliderCoordinator.commitAll()

    // endregion

    // region 5. 独立业务方法与生命周期管理

    fun setFontPreset(preset: String) {
        val trimmed = preset.trim()
        if (trimmed.isEmpty()) return
        _settings.update {
            it.copy(
                fontPreset = trimmed,
                fallbackFontPresets = it.fallbackFontPresets.filterNot { id -> id == trimmed }
            )
        }
        launchFallbackFontOp {
            settingsStore.updateFontPreset(trimmed)
        }
    }

    fun addFallbackFont(presetId: String) {
        val trimmed = presetId.trim()
        if (trimmed.isEmpty()) return
        var updatedList: List<String>? = null
        _settings.update { current ->
            if (trimmed == current.fontPreset || trimmed in current.fallbackFontPresets) return@update current
            if (current.fallbackFontPresets.size >= ReadingSettings.MAX_FALLBACK_FONTS) return@update current
            val next = current.fallbackFontPresets + trimmed
            updatedList = next
            current.copy(fallbackFontPresets = next)
        }
        updatedList?.let { next ->
            launchFallbackFontOp {
                settingsStore.updateFallbackFontPresets(next)
            }
        }
    }

    fun removeFallbackFont(presetId: String) {
        var updatedList: List<String>? = null
        _settings.update { current ->
            if (presetId !in current.fallbackFontPresets) return@update current
            val next = current.fallbackFontPresets.filterNot { it == presetId }
            updatedList = next
            current.copy(fallbackFontPresets = next)
        }
        updatedList?.let { next ->
            launchFallbackFontOp {
                settingsStore.updateFallbackFontPresets(next)
            }
        }
    }

    fun moveFallbackFont(fromIndex: Int, toIndex: Int) {
        var updatedList: List<String>? = null
        _settings.update { current ->
            val list = current.fallbackFontPresets
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update current
            val next = list.toMutableList().apply {
                val moved = removeAt(fromIndex)
                add(toIndex, moved)
            }
            updatedList = next
            current.copy(fallbackFontPresets = next)
        }
        updatedList?.let { next ->
            launchFallbackFontOp {
                settingsStore.updateFallbackFontPresets(next)
            }
        }
    }

    /** Reorders the unified stack `[fontPreset, *fallbackFontPresets]`; index 0 becomes the primary font. */
    fun moveFontInStack(fromStackIndex: Int, toStackIndex: Int) {
        var updatedStack: Pair<String, List<String>>? = null
        _settings.update { current ->
            val stack = buildList(1 + current.fallbackFontPresets.size) {
                add(current.fontPreset)
                addAll(current.fallbackFontPresets)
            }
            if (fromStackIndex !in stack.indices || toStackIndex !in stack.indices || fromStackIndex == toStackIndex) {
                return@update current
            }
            val reordered = stack.toMutableList().apply {
                val moved = removeAt(fromStackIndex)
                add(toStackIndex, moved)
            }
            val nextPrimary = reordered.first()
            val nextFallbacks = reordered.drop(1)
            updatedStack = nextPrimary to nextFallbacks
            current.copy(
                fontPreset = nextPrimary,
                fallbackFontPresets = nextFallbacks,
            )
        }
        updatedStack?.let { (nextPrimary, nextFallbacks) ->
            launchFallbackFontOp {
                settingsStore.updateFontStack(nextPrimary, nextFallbacks)
            }
        }
    }

    fun replaceFallbackFont(index: Int, presetId: String) {
        val trimmed = presetId.trim()
        if (trimmed.isEmpty()) return
        var updatedList: List<String>? = null
        _settings.update { current ->
            val list = current.fallbackFontPresets
            if (index !in list.indices) return@update current
            if (trimmed == current.fontPreset || trimmed in list) return@update current
            val next = list.toMutableList().apply { set(index, trimmed) }
            updatedList = next
            current.copy(fallbackFontPresets = next)
        }
        updatedList?.let { next ->
            launchFallbackFontOp {
                settingsStore.updateFallbackFontPresets(next)
            }
        }
    }

    private fun launchFallbackFontOp(block: suspend () -> Unit) {
        pendingFallbackFontOps.incrementAndGet()
        viewModelScope.launch {
            try {
                fallbackFontMutex.withLock {
                    block()
                }
            } finally {
                pendingFallbackFontOps.decrementAndGet()
            }
        }
    }

    fun setCustomFontSpecimenText(text: String) {
        updateAndPersist(
            transform = { copy(customFontSpecimenText = text) },
            persist = { updateCustomFontSpecimenText(text) }
        )
    }

    private val cssMutex = Mutex()
    private val fontMutex = Mutex()
    private val _cssSaveEvent = MutableSharedFlow<CssSaveResult>(extraBufferCapacity = 1)
    val cssSaveEvent: SharedFlow<CssSaveResult> = _cssSaveEvent.asSharedFlow()

    private val _fontImportEvent = MutableSharedFlow<FontImportEvent>(extraBufferCapacity = 1)
    val fontImportEvent: SharedFlow<FontImportEvent> = _fontImportEvent.asSharedFlow()

    suspend fun loadCustomCss(): String = withContext(Dispatchers.IO) {
        ReaderResourceStorage.readCustomCss(getApplication())
    }

    fun saveCustomCss(cssText: String) {
        viewModelScope.launch(NonCancellable) {
            val success = cssMutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        ReaderResourceStorage.writeCustomCss(getApplication(), cssText)
                        settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                }
            }
            if (success) {
                _cssSaveEvent.emit(CssSaveResult.Saved)
            } else {
                _cssSaveEvent.emit(CssSaveResult.Error)
            }
        }
    }

    fun resetCustomCss() {
        viewModelScope.launch(NonCancellable) {
            val success = cssMutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        ReaderResourceStorage.deleteCustomCss(getApplication())
                        settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                }
            }
            if (success) {
                _cssSaveEvent.emit(CssSaveResult.Reset)
            } else {
                _cssSaveEvent.emit(CssSaveResult.Error)
            }
        }
    }

    fun importCustomFont(
        uri: Uri,
        appendAsFallback: Boolean = false,
        replaceFallbackIndex: Int? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            fontMutex.withLock {
                val context = getApplication<Application>()
                val contentResolver = context.contentResolver
                val uuid = java.util.UUID.randomUUID().toString().replace("-", "").take(12)

                var displayName: String? = null
                val queryCursor = runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                }.getOrNull()
                queryCursor?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    }
                }
                val ext = displayName?.substringAfterLast('.', "")?.lowercase().takeIf { it in listOf("ttf", "otf", "woff", "woff2") } ?: "ttf"
                val fileName = "font_$uuid.$ext"

                val targetFile = ReaderResourceStorage.importFontFromUri(context, uri, fileName)
                if (targetFile == null) {
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

                val probeTypeface = runCatching {
                    Typeface.createFromFile(targetFile)
                }.getOrNull()
                if (probeTypeface == null) {
                    ReaderResourceStorage.deleteFontFile(context, fileName)
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

                val metadata = OpenTypeParser.parse(targetFile)
                val fallbackFontName = context.getString(com.dollchestra.aperire.R.string.reader_font_settings_custom_font_fallback)
                val fontName = metadata.familyName ?: metadata.fullName ?: displayName?.substringBeforeLast('.') ?: fallbackFontName

                val currentFonts = settings.value.customFonts
                val isDuplicate = currentFonts.any {
                    it.name.equals(fontName, ignoreCase = true) ||
                        (it.fileSize == targetFile.length() && it.classification == metadata.classification)
                }
                if (isDuplicate) {
                    ReaderResourceStorage.deleteFontFile(context, fileName)
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

                val fontId = "custom_$uuid"
                val item = CustomFontItem(
                    id = fontId,
                    name = fontName,
                    fileName = fileName,
                    fileSize = targetFile.length(),
                    classification = metadata.classification,
                    isVariable = metadata.isVariable,
                    minWeight = metadata.minWeight,
                    maxWeight = metadata.maxWeight,
                    nativeWeight = metadata.nativeWeight
                )

                val updatedFonts = currentFonts + item
                when {
                    replaceFallbackIndex != null -> {
                        settingsStore.updateCustomFonts(updatedFonts, fontPreset = null)
                        replaceFallbackFont(replaceFallbackIndex, fontId)
                    }
                    appendAsFallback -> {
                        settingsStore.updateCustomFonts(updatedFonts, fontPreset = null)
                        addFallbackFont(fontId)
                    }
                    else -> {
                        settingsStore.updateCustomFonts(updatedFonts, fontPreset = fontId)
                    }
                }
                _fontImportEvent.emit(FontImportEvent.Success(fontName))
            }
        }
    }

    fun deleteCustomFont(fontId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            fontMutex.withLock {
                val context = getApplication<Application>()
                val currentFonts = settings.value.customFonts
                val target = currentFonts.find { it.id == fontId }
                if (target != null) {
                    ReaderResourceStorage.deleteFontFile(context, target.fileName)
                    evictReaderFontFamilyCache(target.fileName)
                    val updatedFonts = currentFonts.filterNot { it.id == fontId }
                    val fallbackPreset = if (settings.value.fontPreset == fontId) "system" else null
                    settingsStore.updateCustomFonts(updatedFonts, fontPreset = fallbackPreset)
                }
            }
        }
    }

    override fun onCleared() {
        sliderCoordinator.cancel()
        flushScope.launch(NonCancellable) {
            try {
                sliderCoordinator.flushAllInternal()
            } finally {
                if (ownsFlushScope) {
                    flushScope.cancel()
                }
            }
        }
    }

    // endregion
}
