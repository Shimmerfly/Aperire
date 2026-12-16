package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireFabUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun iconOnlyFabUsesUnifiedSizeAndInvokesClick() {
        var clicks = 0

        composeRule.setContent {
            AperireTheme {
                AperireFab(
                    icon = AperireIcons.MyLocation,
                    contentDescription = "Locate current",
                    onClick = { clicks++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Locate current")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(AperireFabDefaults.IconOnlySize)
            .assertHeightIsEqualTo(AperireFabDefaults.ContainerHeight)
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForIdle()
        assertEquals(1, clicks)
    }

    @Test
    fun extendedFabDisplaysTextWithoutDuplicateIconDescription() {
        var clicks = 0

        composeRule.setContent {
            AperireTheme {
                AperireFab(
                    icon = AperireIcons.Add,
                    text = "New category",
                    contentDescription = "New category",
                    onClick = { clicks++ },
                )
            }
        }

        composeRule.onNodeWithText("New category")
            .assertIsDisplayed()
            .assertHeightIsEqualTo(AperireFabDefaults.ContainerHeight)
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithContentDescription("New category").assertDoesNotExist()

        composeRule.waitForIdle()
        assertEquals(1, clicks)
    }

    @Test
    fun animatedFabMountsAndUnmountsWithVisibilityState() {
        var visible by mutableStateOf(false)
        var clicks = 0

        composeRule.setContent {
            AperireTheme {
                AnimatedAperireFab(
                    visible = visible,
                    icon = AperireIcons.MyLocation,
                    contentDescription = "Locate",
                    onClick = { clicks++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Locate").assertDoesNotExist()

        visible = true
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Locate")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, clicks)

        visible = false
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Locate").assertDoesNotExist()
    }
}
