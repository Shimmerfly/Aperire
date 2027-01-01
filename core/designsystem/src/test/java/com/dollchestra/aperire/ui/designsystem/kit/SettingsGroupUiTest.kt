package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsGroupUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun conditionalRowFollowsToggleAndMaintainsAlignment() = verifyGroup(DarkModePreference.Light, 1f)

    @Test
    @Config(qualifiers = "w320dp-h915dp-night-xxhdpi")
    fun narrowDarkGroupAcceptsLargeText() = verifyGroup(DarkModePreference.Dark, 1.4f)

    @Test
    @Config(qualifiers = "w840dp-h915dp-night-xhdpi")
    fun widePureDarkGroupKeepsControlsAligned() = verifyGroup(DarkModePreference.Dark, 1f, amoled = true)

    private fun verifyGroup(mode: DarkModePreference, scale: Float, amoled: Boolean = false) {
        var expanded by mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                AperireTheme(appearanceSettings = AppearanceSettings(darkMode = mode, amoledDark = amoled)) {
                    AperireSettingsStyle {
                        Column(
                            Modifier.fillMaxWidth().testTag("settings")
                                .background(AperireScaffoldDefaults.containerColor).padding(16.dp),
                        ) {
                            AperireSectionHeader("Reading")
                            AperireListGroup {
                                item(key = "library") {
                                    AperireNavigationItem("Library", {}, subtitle = "Manage local books", icon = AperireIcons.MenuBook)
                                }
                                item(key = "layout") {
                                    AperireDropdownItem("Layout", "Grid", listOf("Grid", "List"), {}, icon = AperireIcons.Settings)
                                }
                                item(key = "sync") {
                                    AperireSwitchItem(
                                        "Sync", expanded, { expanded = it },
                                        subtitle = "Sync reading history", icon = AperireIcons.Sync,
                                    )
                                }
                                conditionalItem(key = "backup", visible = expanded) {
                                    AperireSwitchItem(
                                        "Backup", false, {},
                                        subtitle = "Back up only when connected to Wi-Fi", icon = AperireIcons.Cloud,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        fun bounds(label: String) = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("Library").left == bounds("Sync").left)
        assertTrue(bounds("Grid").left > bounds("Layout").right || bounds("Grid").top >= bounds("Layout").bottom)
        composeRule.onNodeWithText("Backup").assertIsDisplayed()
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Backup").assertDoesNotExist()
        composeRule.onNodeWithText("Sync").performClick()
        composeRule.onNodeWithText("Backup").assertIsDisplayed()
    }
}
