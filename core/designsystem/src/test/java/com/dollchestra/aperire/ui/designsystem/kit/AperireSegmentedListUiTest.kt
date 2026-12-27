package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireSegmentedListUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun segmentedGroupInsideElevatedSurfaceResetsAbsoluteTonalElevation() {
        var hostSlotTonalElevation = Dp.Unspecified
        var staticContentColor = Color.Unspecified
        var expectedOnSurface = Color.Unspecified
        var lightSurface = Color.Unspecified
        var lightSurfaceBright = Color.Unspecified

        composeRule.setContent {
            AperireTheme(
                appearanceSettings = AppearanceSettings(
                    darkMode = DarkModePreference.Light,
                    seedColorHex = "#2E6B47",
                )
            ) {
                expectedOnSurface = MaterialTheme.colorScheme.onSurface
                lightSurface = MaterialTheme.colorScheme.surface
                lightSurfaceBright = MaterialTheme.colorScheme.surfaceBright

                Surface(tonalElevation = 1.dp) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "static_item") {
                                AperireSegmentedListItem(
                                    content = {
                                        staticContentColor = LocalContentColor.current
                                        Text("Static row")
                                    },
                                    supportingContent = { Text("Static subtitle") },
                                )
                            }
                            item(key = "custom_surface") {
                                hostSlotTonalElevation = LocalAbsoluteTonalElevation.current
                                Surface(
                                    shape = LocalSegmentedShape.current ?: RoundedCornerShape(16.dp),
                                    color = defaultSegmentedContainerColor(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Custom surface slot",
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()

        assertEquals(lightSurface, lightSurfaceBright)
        assertEquals(0.dp, hostSlotTonalElevation)
        assertEquals(expectedOnSurface, staticContentColor)
        composeRule.onNodeWithText("Static row").assertIsDisplayed()
        composeRule.onNodeWithText("Static subtitle").assertIsDisplayed()
        composeRule.onNodeWithText("Custom surface slot").assertIsDisplayed()
    }

    @Test
    fun segmentedGroupExpandableItemsTogglesVisibilityWithHeader() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "header") {
                        AperireSegmentedListItem(
                            onClick = { expanded = !expanded },
                            trailingContent = { AperireSegmentedExpandChevron(expanded = expanded) },
                            content = { Text("Expand Header") },
                        )
                    }
                    expandableItems(expanded = expanded) {
                        item(key = "detail_1") {
                            AperireSegmentedListItem(content = { Text("Detail Row 1") })
                        }
                        item(key = "detail_2") {
                            AperireSegmentedListItem(content = { Text("Detail Row 2") })
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Expand Header").assertIsDisplayed()
        composeRule.onNodeWithText("Detail Row 1").assertDoesNotExist()

        composeRule.onNodeWithText("Expand Header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Detail Row 1").assertIsDisplayed()
        composeRule.onNodeWithText("Detail Row 2").assertIsDisplayed()

        composeRule.onNodeWithText("Expand Header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Expand Header").assertIsDisplayed()
        composeRule.onNodeWithText("Detail Row 1").assertDoesNotExist()
    }

    @Test
    fun settingsSections_expandableItemAndExpandableBlockToggleSmoothly() {
        var switchOn by mutableStateOf(false)
        var blockOpen by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    settingsSections {
                        section(keyPrefix = "demo") {
                            segmentedGroup(key = "toggles") {
                                item(key = "master") {
                                    AperireSegmentedSwitchItem(
                                        title = "Master Switch",
                                        checked = switchOn,
                                        onCheckedChange = { switchOn = it },
                                    )
                                }
                                expandableItem(key = "sub", visible = switchOn) {
                                    AperireSegmentedListItem(content = { Text("Sub Option") })
                                }
                            }
                            expandableBlock(key = "extra", expanded = blockOpen) {
                                AperireSegmentedListItem(content = { Text("Extra Block") })
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Master Switch").assertIsDisplayed()
        composeRule.onNodeWithText("Sub Option").assertDoesNotExist()
        composeRule.onNodeWithText("Extra Block").assertDoesNotExist()

        composeRule.onNodeWithText("Master Switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sub Option").assertIsDisplayed()

        composeRule.runOnIdle { blockOpen = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Extra Block").assertIsDisplayed()

        composeRule.onNodeWithText("Master Switch").performClick()
        composeRule.runOnIdle { blockOpen = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sub Option").assertDoesNotExist()
        composeRule.onNodeWithText("Extra Block").assertDoesNotExist()
    }

    @Test
    fun segmentedDropdownItemOpensAnchoredMenuAndSelectsOption() {
        var selected by mutableStateOf("A")

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperireSegmentedDropdownItem(
                        title = "Mode",
                        selectedValue = selected,
                        options = listOf("A", "B"),
                        onOptionSelected = { selected = it },
                        labelProvider = { it },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("B")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("B", selected)
    }

    @Test
    fun segmentedSwitchItem_deduplicatesSemanticsAndSupportsDirectSwitchToggle() {
        var checked by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "switch") {
                        AperireSegmentedSwitchItem(
                            title = "Direct Toggle",
                            checked = checked,
                            onCheckedChange = { checked = it },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNodeWithText("Direct Toggle").assertIsOff()

        composeRule.onNodeWithText("Direct Toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Direct Toggle").assertIsOn()

        composeRule.onNodeWithText("Direct Toggle").performTouchInput {
            click(Offset(x = width - 24f, y = centerY))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Direct Toggle").assertIsOff()
    }
}
