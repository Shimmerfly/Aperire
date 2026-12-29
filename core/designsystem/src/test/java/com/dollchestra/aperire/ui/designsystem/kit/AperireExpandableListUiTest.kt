package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireExpandableListUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun segmentedGroupConditionalItemsTogglesVisibilityWithHeader() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "header") {
                        AperireSegmentedListItem(
                            onClick = { expanded = !expanded },
                            trailingContent = { AperireExpandChevron(expanded = expanded) },
                            content = { Text("Expand Header") },
                        )
                    }
                    conditionalItems(visible = expanded) {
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
    fun segmentedGroupAccordionItemTogglesChildrenAlongsideSiblingRows() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    accordionItem(
                        key = "theme",
                        expanded = expanded,
                        header = {
                            AperireSegmentedListItem(
                                onClick = { expanded = !expanded },
                                trailingContent = { AperireExpandChevron(expanded = expanded) },
                                content = { Text("Theme Name") },
                            )
                        },
                    ) {
                        item(key = "lightBg") {
                            AperireSegmentedListItem(content = { Text("Light Background") })
                        }
                        item(key = "darkBg") {
                            AperireSegmentedListItem(content = { Text("Dark Background") })
                        }
                    }
                    item(key = "mode") {
                        AperireSegmentedListItem(content = { Text("Theme Mode") })
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Theme Name").assertIsDisplayed()
        composeRule.onNodeWithText("Theme Mode").assertIsDisplayed()
        composeRule.onNodeWithText("Light Background").assertDoesNotExist()

        composeRule.onNodeWithText("Theme Name").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Light Background").assertIsDisplayed()
        composeRule.onNodeWithText("Dark Background").assertIsDisplayed()
        composeRule.onNodeWithText("Theme Mode").assertIsDisplayed()

        composeRule.onNodeWithText("Theme Name").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Light Background").assertDoesNotExist()
        composeRule.onNodeWithText("Theme Mode").assertIsDisplayed()
    }

    @Test
    fun settingsSectionsConditionalItemAndExpandableBlockToggleSmoothly() {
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
                                conditionalItem(key = "sub", visible = switchOn) {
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
    fun segmentedExpandableItemTogglesInlineDetailsWithAccessibilityActions() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "license") {
                        AperireSegmentedExpandableItem(
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                            headerContent = { Text(text = "Apache 2.0") },
                        ) {
                            Text("License body details")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apache 2.0")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performSemanticsAction(SemanticsActions.Expand)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("License body details").assertIsDisplayed()

        composeRule.onNodeWithText("Apache 2.0")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
            .performSemanticsAction(SemanticsActions.Collapse)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("License body details").assertDoesNotExist()
    }

    @Test
    fun collapsibleSectionHeaderAndExpandableBlockToggleTogether() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AperireCollapsibleSectionHeader(
                        title = "Advanced Filters",
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                    )
                    AperireExpandableBlock(expanded = expanded) {
                        Text("Filter body")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Filter body").assertDoesNotExist()

        composeRule.onNodeWithText("Advanced Filters")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Filter body").assertIsDisplayed()
        composeRule.onNodeWithText("Advanced Filters")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
    }
}
