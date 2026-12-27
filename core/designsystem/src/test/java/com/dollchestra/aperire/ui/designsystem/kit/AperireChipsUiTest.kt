package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireChipsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compactFilterChip_togglesSelectionState() {
        var selected by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireCompactFilterChip(
                    label = "Compact",
                    selected = selected,
                    onClick = { selected = !selected },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Compact")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(selected)
        composeRule.onNodeWithText("Compact").assertIsSelected()
    }

    @Test
    fun aperireMenuFilterChipOpensMenuAndSelectsOption() {
        var selected by mutableStateOf<String?>(null)

        composeRule.setContent {
            AperireTheme {
                AperireMenuFilterChip(
                    placeholderLabel = "Filter",
                    selectedValue = selected,
                    options = listOf("Spec 2021", "Spec 2025"),
                    optionLabel = { it },
                    onSelect = { selected = it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Spec 2025")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("Spec 2025", selected)
        composeRule.onNodeWithText("Spec 2025").assertIsDisplayed()
    }

    @Test
    fun menuToggleGuard_swallowsTheTapThatDismissedTheMenu() {
        val guard = AperireMenuToggleGuard()

        // 菜单已展开，用户按下锚点：这次点击只能关闭菜单，不能再打开。
        guard.onPointerDown(expanded = true, downEventTimeMillis = 1_000L)
        assertTrue(guard.consumeShouldSuppress())
        // 状态已消费，后续点击恢复为普通开关。
        assertFalse(guard.consumeShouldSuppress())
        guard.onPointerDown(expanded = false, downEventTimeMillis = 1_500L)
        assertFalse(guard.consumeShouldSuppress())
    }

    @Test
    fun menuToggleGuard_ignoresTheTapThatAlreadyDismissedViaOutsideTouch() {
        val guard = AperireMenuToggleGuard()

        // 系统先把 ACTION_OUTSIDE 发给弹窗（关闭菜单），锚点随后才收到 DOWN。
        guard.onOutsideDismiss()
        guard.onPointerDown(expanded = false, downEventTimeMillis = SystemClock.uptimeMillis())
        assertTrue(guard.consumeShouldSuppress())

        // 之后的独立点击应正常展开。
        guard.onPointerDown(expanded = false, downEventTimeMillis = SystemClock.uptimeMillis() + 1_000L)
        assertFalse(guard.consumeShouldSuppress())
    }

    @Test
    fun menuToggleGuard_doesNotSuppressTapWhenMenuClosedBySelection() {
        val guard = AperireMenuToggleGuard()

        // 选中菜单项关闭菜单，没有外部点击，也没有按在锚点上。
        guard.onPointerDown(expanded = false, downEventTimeMillis = 1_000L)
        assertFalse(guard.consumeShouldSuppress())
    }

}
