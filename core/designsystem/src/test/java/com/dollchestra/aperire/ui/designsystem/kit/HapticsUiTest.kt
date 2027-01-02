package com.dollchestra.aperire.ui.designsystem.kit

import android.content.Context
import android.os.Build
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.HapticEffect
import com.dollchestra.aperire.ui.designsystem.theme.LocalHapticFeedbackEnabled
import com.dollchestra.aperire.ui.designsystem.theme.resolveHapticConstant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class HapticsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun checkboxAndRowShareOneToggleAndOneFeedbackPerTap() {
        var checked by mutableStateOf(false)
        val feedback = mutableListOf<Int>()
        composeRule.setContent {
            AperireTheme {
                val context = LocalContext.current
                val view = remember { FeedbackView(context, feedback::add) }
                CompositionLocalProvider(LocalView provides view) {
                    AperireCheckboxItem(checked, { checked = it }) { Text("Field") }
                }
            }
        }
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        val field = composeRule.onNodeWithText("Field")
        field.assertIsOff().performTouchInput { click(Offset(28.dp.toPx(), centerY)) }
        field.assertIsOn().performClick()
        field.assertIsOff()
        assertEquals(
            listOf(HapticEffect.ToggleOn, HapticEffect.ToggleOff).map { resolveHapticConstant(it, Build.VERSION.SDK_INT) },
            feedback,
        )
    }

    @Test
    fun changingFeedbackPreferenceKeepsActionsAndUsesCurrentSelection() {
        var enabled by mutableStateOf(false)
        var selected by mutableStateOf(false)
        var clicks = 0
        val feedback = mutableListOf<Int>()
        composeRule.setContent {
            AperireTheme {
                val context = LocalContext.current
                val view = remember { FeedbackView(context, feedback::add) }
                CompositionLocalProvider(LocalView provides view, LocalHapticFeedbackEnabled provides enabled) {
                    Column {
                        AperireIconButton(onClick = { clicks++ }) { Text("Go") }
                        AperireFilterChip(label = "Filter", selected = selected, onClick = { selected = !selected })
                    }
                }
            }
        }
        val button = composeRule.onNodeWithText("Go")
        val filter = composeRule.onNodeWithText("Filter")
        button.performClick()
        filter.performClick()
        assertEquals(emptyList<Int>(), feedback)
        composeRule.runOnIdle { enabled = true }
        button.performClick()
        filter.performClick()
        assertEquals(2, clicks)
        assertEquals(false, selected)
        assertEquals(
            listOf(HapticEffect.Click, HapticEffect.ToggleOff).map { resolveHapticConstant(it, Build.VERSION.SDK_INT) },
            feedback,
        )
    }

    private class FeedbackView(context: Context, private val record: (Int) -> Unit) : FrameLayout(context) {
        override fun performHapticFeedback(feedbackConstant: Int): Boolean {
            record(feedbackConstant)
            return true
        }
    }
}
