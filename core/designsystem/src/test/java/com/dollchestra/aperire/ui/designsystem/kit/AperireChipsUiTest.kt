package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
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

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun aperireChipShapes_matchMaterialExpressiveDefaultsUnderAperireTheme() {
        lateinit var officialFilterShapes: ChipShapes
        lateinit var officialInputShapes: ChipShapes
        lateinit var aperireFilterShapes: ChipShapes
        lateinit var aperireInputShapes: ChipShapes

        composeRule.setContent {
            MaterialExpressiveTheme {
                officialFilterShapes = FilterChipDefaults.shapes()
                officialInputShapes = InputChipDefaults.shapes()
            }
            AperireTheme {
                aperireFilterShapes = aperireFilterChipShapes()
                aperireInputShapes = aperireInputChipShapes()
            }
        }
        composeRule.waitForIdle()

        assertEquals(RoundedCornerShape(12.dp), aperireFilterShapes.shape)
        assertEquals(RoundedCornerShape(8.dp), aperireFilterShapes.pressedShape)
        assertEquals(CircleShape, aperireFilterShapes.selectedShape)
        assertEquals(officialFilterShapes, aperireFilterShapes)

        assertEquals(RoundedCornerShape(12.dp), aperireInputShapes.shape)
        assertEquals(RoundedCornerShape(8.dp), aperireInputShapes.pressedShape)
        assertEquals(CircleShape, aperireInputShapes.selectedShape)
        assertEquals(officialInputShapes, aperireInputShapes)
    }

    @Test
    fun aperireChips_renderAndToggleSelectionUnderAperireTheme() {
        var filterSelected by mutableStateOf(false)
        var inputSelected by mutableStateOf(false)
        var compactSelected by mutableStateOf(false)
        var suggestionClicked = false

        composeRule.setContent {
            AperireTheme {
                Column {
                    AperireFilterChip(
                        label = "Filter",
                        selected = filterSelected,
                        onClick = { filterSelected = !filterSelected },
                    )
                    AperireInputChip(
                        label = "Input",
                        selected = inputSelected,
                        onClick = { inputSelected = !inputSelected },
                    )
                    AperireSuggestionChip(
                        label = "Suggest",
                        onClick = { suggestionClicked = true },
                    )
                    AperireCompactFilterChip(
                        label = "Compact",
                        selected = compactSelected,
                        onClick = { compactSelected = !compactSelected },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Input")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Suggest")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Compact")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter").assertIsSelected()
        composeRule.onNodeWithText("Input").assertIsSelected()
        assertTrue(suggestionClicked)
        assertTrue(compactSelected)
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
