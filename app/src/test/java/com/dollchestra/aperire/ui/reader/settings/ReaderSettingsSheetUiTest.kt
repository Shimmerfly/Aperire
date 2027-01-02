package com.dollchestra.aperire.ui.reader.settings

import android.app.Application
import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ReaderSettingsSheetUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val verticalSettingsList = hasScrollToNodeAction() and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
        SemanticsMatcher("visible pager page") { !it.boundsInRoot.isEmpty }

    private lateinit var application: Application
    private lateinit var settingsStore: ReadingSettingsStore
    private lateinit var flushScope: CoroutineScope
    private lateinit var viewModel: ReaderSettingsViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext<Context>() as Application
        settingsStore = ReadingSettingsStore(application)
        runBlocking {
            settingsStore.updateSettings(ReadingSettings.DEFAULT)
        }
        flushScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        viewModel = ReaderSettingsViewModel(
            application = application,
            settingsStore = settingsStore,
            flushScope = flushScope,
            ownsFlushScope = false,
        )
    }

    @After
    fun tearDown() {
        flushScope.cancel()
    }

    @Test
    fun settingsSheet_preservesCategoryAndScrollWithinSession_andResetsAfterExitingReader() {
        var inReaderSession by mutableStateOf(true)
        var sheetVisible by mutableStateOf(true)
        var capturedState: ReaderSettingsSheetState? = null

        composeRule.setContent {
            AperireTheme {
                if (inReaderSession) {
                    val sheetState = rememberReaderSettingsSheetState()
                    capturedState = sheetState
                    if (sheetVisible) {
                        ReaderSettingsSheet(
                            onDismiss = { sheetVisible = false },
                            state = sheetState,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val firstSessionState = requireNotNull(capturedState)
        assertEquals(ReaderSettingsCategory.Typography, firstSessionState.selectedCategory)
        assertEquals(0, firstSessionState.typographyListState.firstVisibleItemIndex)

        // 切换到「页面与主题」并向下滚动
        val pageThemeTabLabel = application.getString(R.string.reader_settings_cat_page_theme)
        val controlsTabLabel = application.getString(R.string.reader_settings_cat_controls)
        val pageMarginsSectionTitle = application.getString(R.string.reader_settings_section_page_margins)

        composeRule.onNodeWithText(pageThemeTabLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(ReaderSettingsCategory.PageTheme, firstSessionState.selectedCategory)

        composeRule.onNode(verticalSettingsList).performScrollToNode(hasText(pageMarginsSectionTitle))
        composeRule.waitForIdle()
        val scrolledPageThemeIndex = firstSessionState.pageThemeListState.firstVisibleItemIndex
        val scrolledPageThemeOffset = firstSessionState.pageThemeListState.firstVisibleItemScrollOffset
        assertTrue(scrolledPageThemeIndex > 0)

        // 阅读器内关闭设置并重开：应恢复到「页面与主题」及原滚动位置
        sheetVisible = false
        composeRule.waitForIdle()
        sheetVisible = true
        composeRule.waitForIdle()

        assertEquals(ReaderSettingsCategory.PageTheme, firstSessionState.selectedCategory)
        assertEquals(scrolledPageThemeIndex, firstSessionState.pageThemeListState.firstVisibleItemIndex)
        assertEquals(scrolledPageThemeOffset, firstSessionState.pageThemeListState.firstVisibleItemScrollOffset)

        // 切至「操作」再切回「页面与主题」：原分类滚动位置仍保持
        composeRule.onNodeWithText(controlsTabLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(ReaderSettingsCategory.Controls, firstSessionState.selectedCategory)

        composeRule.onNodeWithText(pageThemeTabLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(scrolledPageThemeIndex, firstSessionState.pageThemeListState.firstVisibleItemIndex)
        assertEquals(scrolledPageThemeOffset, firstSessionState.pageThemeListState.firstVisibleItemScrollOffset)

        // 退出阅读器后重新进入：状态重置为默认「排版」顶部
        inReaderSession = false
        composeRule.waitForIdle()
        inReaderSession = true
        sheetVisible = true
        composeRule.waitForIdle()

        val secondSessionState = requireNotNull(capturedState)
        assertEquals(ReaderSettingsCategory.Typography, secondSessionState.selectedCategory)
        assertEquals(0, secondSessionState.typographyListState.firstVisibleItemIndex)
        assertEquals(0, secondSessionState.typographyListState.firstVisibleItemScrollOffset)
        assertEquals(0, secondSessionState.pageThemeListState.firstVisibleItemIndex)
        assertEquals(0, secondSessionState.controlsListState.firstVisibleItemIndex)
    }

    @Test
    fun settingsSheet_drillsIntoSubPageWithinSameDialog_andReturnsViaPredictiveBack() {
        var sheetVisible by mutableStateOf(true)
        var dismissCount = 0

        composeRule.setContent {
            AperireTheme {
                val sheetState = rememberReaderSettingsSheetState()
                if (sheetVisible) {
                    ReaderSettingsSheet(
                        onDismiss = {
                            dismissCount += 1
                            sheetVisible = false
                        },
                        state = sheetState,
                        viewModel = viewModel,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val initialDialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val disableCssTitle = application.getString(R.string.reader_settings_disable_css_title)
        val backDesc = application.getString(DesignSystemR.string.action_back)
        val confirmLabel = application.getString(DesignSystemR.string.action_confirm)

        composeRule.onNode(verticalSettingsList).performScrollToNode(hasText(disableCssTitle))
        composeRule.onNodeWithText(disableCssTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // 同抽屉内钻：不创建第二个弹窗，顶部显示返回按钮且不渲染独立 Sheet 底部确认按钮
        assertEquals(initialDialog, ShadowDialog.getLatestDialog())
        composeRule.onNodeWithContentDescription(backDesc).assertIsDisplayed()
        composeRule.onNodeWithText(confirmLabel).assertDoesNotExist()

        // 预测式返回退回主设置页而不关闭整个抽屉
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            initialDialog.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backStarted(NavigationEvent(progress = 0f, swipeEdge = NavigationEvent.EDGE_LEFT))
            dialogInput.backProgressed(NavigationEvent(progress = 0.5f, swipeEdge = NavigationEvent.EDGE_LEFT))
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()

        assertEquals(0, dismissCount)
        assertTrue(sheetVisible)
        composeRule.onNodeWithContentDescription(backDesc).assertDoesNotExist()
    }
}
