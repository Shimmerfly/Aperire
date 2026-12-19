package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.ui.components.book.BookImagePreview
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSystemBarsStateTest {

    @Test
    fun chromeModeShowsSystemBarsAcrossControlsAndModalSheetsExceptGallery() {
        assertFalse(ReaderChromeMode.Immersive.showsSystemBars)
        assertFalse(
            ReaderChromeMode.TextSelection(
                ReaderOutboundEvent.TextSelectionChanged(active = true, selectedText = "hello"),
            ).showsSystemBars,
        )
        assertTrue(ReaderChromeMode.Controls().showsSystemBars)
        assertTrue(ReaderChromeMode.Modal.Navigation(ReaderNavigationTab.Toc).showsSystemBars)
        assertTrue(ReaderChromeMode.Modal.Settings.showsSystemBars)
        assertTrue(ReaderChromeMode.Modal.Search.showsSystemBars)
        assertTrue(ReaderChromeMode.Modal.TtsSettings.showsSystemBars)
        assertTrue(ReaderChromeMode.Modal.AutoTurnSettings.showsSystemBars)
        assertFalse(ReaderChromeMode.Modal.Gallery(BookImagePreview(url = "cover")).showsSystemBars)
    }

    @Test
    fun coverChapterEnforcesLightSystemIconsInBothDarkAndLightThemeAndTogglesBars() {
        val lightThemeCover = ReaderSystemBarsState(
            isDarkReadingTheme = false,
            isCoverChapter = true,
            isSystemBarsVisible = false,
        )
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            lightThemeCover.policy,
        )

        val darkThemeCover = lightThemeCover.copy(isDarkReadingTheme = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            darkThemeCover.policy,
        )

        val lightThemeCoverWithControls = lightThemeCover.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = true,
            ),
            lightThemeCoverWithControls.policy,
        )

        val darkThemeCoverWithControls = darkThemeCover.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = true,
            ),
            darkThemeCoverWithControls.policy,
        )
    }

    @Test
    fun contentReadingThemeControlsLightSystemIconsWhenNotCover() {
        val lightContent = ReaderSystemBarsState(
            isDarkReadingTheme = false,
            isCoverChapter = false,
            isSystemBarsVisible = false,
        )
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = false,
            ),
            lightContent.policy,
        )

        val lightContentWithControls = lightContent.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = false,
            ),
            lightContentWithControls.policy,
        )

        val darkContent = lightContent.copy(isDarkReadingTheme = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            darkContent.policy,
        )

        val darkContentWithControls = darkContent.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = true,
            ),
            darkContentWithControls.policy,
        )
    }

    @Test
    fun controlsVisibilityTogglesSystemBarsDeterministically() {
        val immersive = ReaderSystemBarsState(
            isSystemBarsVisible = false,
            isDarkReadingTheme = false,
            isCoverChapter = false,
        )
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = false,
            ),
            immersive.policy,
        )

        val controlsShown = immersive.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = false,
            ),
            controlsShown.policy,
        )

        val controlsHiddenAgain = controlsShown.copy(isSystemBarsVisible = false)
        assertEquals(immersive.policy, controlsHiddenAgain.policy)
    }

    @Test
    fun parentTransitioningForcesRestoredRegardlessOfOtherFlags() {
        val base = ReaderSystemBarsState(
            isParentTransitioning = true,
            isTransitionTargetVisible = true,
            isSystemBarsVisible = true,
            isDarkReadingTheme = true,
            isCoverChapter = true,
            isResumed = false,
            hasWindowFocus = false,
            syncGeneration = 2L,
        )

        assertEquals(ReaderSystemBarPolicy.Restored, base.policy)
        assertEquals(0L, base.effectiveSyncGeneration)

        val afterResume = base.onLifecycleResumed()
        assertTrue(afterResume.isResumed)
        assertEquals(3L, afterResume.syncGeneration)
        assertEquals(ReaderSystemBarPolicy.Restored, afterResume.policy)
        assertEquals(0L, afterResume.effectiveSyncGeneration)

        val afterFocusGain = afterResume.onWindowFocusChanged(true)
        assertTrue(afterFocusGain.hasWindowFocus)
        assertEquals(4L, afterFocusGain.syncGeneration)
        assertEquals(ReaderSystemBarPolicy.Restored, afterFocusGain.policy)
        assertEquals(0L, afterFocusGain.effectiveSyncGeneration)
    }

    @Test
    fun transitionTargetNotVisibleForcesRestoredUntilTransitionReady() {
        val preEnterState = ReaderSystemBarsState(
            isParentTransitioning = false,
            isTransitionTargetVisible = false,
            isSystemBarsVisible = false,
            isDarkReadingTheme = false,
            isCoverChapter = false,
        )
        assertEquals(ReaderSystemBarPolicy.Restored, preEnterState.policy)
        assertEquals(0L, preEnterState.effectiveSyncGeneration)

        val visibleState = preEnterState.copy(isTransitionTargetVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = false,
            ),
            visibleState.policy,
        )
    }

    @Test
    fun lifecyclePauseAndResumeUpdatesResumedStateAndSyncGeneration() {
        val initial = ReaderSystemBarsState(
            isResumed = true,
            syncGeneration = 0L,
            isSystemBarsVisible = false,
        )
        assertEquals(0L, initial.effectiveSyncGeneration)

        val paused = initial.onLifecyclePaused()
        assertFalse(paused.isResumed)
        assertEquals(0L, paused.syncGeneration)
        assertEquals(0L, paused.effectiveSyncGeneration)

        val resumed = paused.onLifecycleResumed()
        assertTrue(resumed.isResumed)
        assertEquals(1L, resumed.syncGeneration)
        assertEquals(1L, resumed.effectiveSyncGeneration)
    }

    @Test
    fun windowFocusChangeUpdatesFocusStateAndSyncGenerationOnlyOnFocusGain() {
        val initial = ReaderSystemBarsState(
            hasWindowFocus = true,
            syncGeneration = 0L,
        )

        val lostFocus = initial.onWindowFocusChanged(false)
        assertFalse(lostFocus.hasWindowFocus)
        assertEquals(0L, lostFocus.syncGeneration)
        assertEquals(0L, lostFocus.effectiveSyncGeneration)

        val gainedFocus = lostFocus.onWindowFocusChanged(true)
        assertTrue(gainedFocus.hasWindowFocus)
        assertEquals(1L, gainedFocus.syncGeneration)
        assertEquals(1L, gainedFocus.effectiveSyncGeneration)
    }

    @Test
    fun lifecycleFocusAndTransitionRoundTripHasNoIrreversibleDeadlock() {
        // 进场前仍处于 PreEnter 且尚未取得焦点
        var state = ReaderSystemBarsState(
            isParentTransitioning = false,
            isTransitionTargetVisible = false,
            isSystemBarsVisible = false,
            isDarkReadingTheme = false,
            isCoverChapter = true,
            isResumed = false,
            hasWindowFocus = false,
        )
        assertEquals(ReaderSystemBarPolicy.Restored, state.policy)

        // 转场到达 Visible、ON_RESUME、窗口获得焦点 -> 收敛到封面沉浸态
        state = state
            .copy(isTransitionTargetVisible = true)
            .onLifecycleResumed()
            .onWindowFocusChanged(true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            state.policy,
        )
        assertEquals(2L, state.effectiveSyncGeneration)

        // 模态弹窗借走焦点时保持沉浸，关闭弹窗重获焦点时推进同步代数以重新对齐系统栏
        state = state.onWindowFocusChanged(false)
        assertFalse(state.hasWindowFocus)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            state.policy,
        )
        assertEquals(2L, state.effectiveSyncGeneration)

        state = state.onWindowFocusChanged(true)
        assertTrue(state.hasWindowFocus)
        assertEquals(3L, state.effectiveSyncGeneration)

        // 预测式返回或跳往书籍详情挂起 -> 立即落入 Restored
        state = state.copy(isParentTransitioning = true, isTransitionTargetVisible = false)
        assertEquals(ReaderSystemBarPolicy.Restored, state.policy)
        assertEquals(0L, state.effectiveSyncGeneration)

        // 手势取消或从书籍详情返回 -> 无任何粘滞锁，立即恢复沉浸对齐
        state = state
            .copy(isParentTransitioning = false, isTransitionTargetVisible = true, isCoverChapter = false)
            .onLifecyclePaused()
            .onLifecycleResumed()
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = false,
                navigationBarVisible = false,
                lightSystemIcons = false,
            ),
            state.policy,
        )
        assertEquals(4L, state.effectiveSyncGeneration)
    }

    @Test
    fun persistentStatusBarKeepsStatusBarVisibleWhileHidingNavigationBar() {
        val lightReading = ReaderSystemBarsState(
            isSystemBarsVisible = false,
            showSystemStatusBar = true,
            isDarkReadingTheme = false,
            isCoverChapter = false,
        )
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = false,
                lightSystemIcons = false,
            ),
            lightReading.policy,
        )

        val darkReading = lightReading.copy(isDarkReadingTheme = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = false,
                lightSystemIcons = true,
            ),
            darkReading.policy,
        )

        val controlsShown = darkReading.copy(isSystemBarsVisible = true)
        assertEquals(
            ReaderSystemBarPolicy.ImmersiveSynced(
                statusBarVisible = true,
                navigationBarVisible = true,
                lightSystemIcons = true,
            ),
            controlsShown.policy,
        )

        assertEquals(
            ReaderSystemBarPolicy.Restored,
            darkReading.copy(isParentTransitioning = true).policy,
        )
    }
}
