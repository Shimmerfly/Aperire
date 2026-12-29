package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    fun segmentedExpandableItemTogglesInlineDetails() {
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "license") {
                        AperireSegmentedExpandableItem(
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                            headerContent = {
                                Text(text = "Apache 2.0", modifier = Modifier.weight(1f))
                            },
                        ) {
                            Text("License body details")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apache 2.0").assertIsDisplayed()
        composeRule.onNodeWithText("License body details").assertDoesNotExist()

        composeRule.onNodeWithText("Apache 2.0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("License body details").assertIsDisplayed()

        composeRule.onNodeWithText("Apache 2.0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("License body details").assertDoesNotExist()
    }

    @Test
    fun segmentedAccordionTogglesSelectedGroupChildren() {
        var expandedKey by mutableStateOf<String?>(null)
        val groups = listOf("Author A", "Author B")

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedAccordion(
                    items = groups,
                    key = { it },
                    isExpanded = { it == expandedKey },
                    headerContent = { group, _, shape ->
                        Surface(
                            onClick = { expandedKey = if (expandedKey == group) null else group },
                            shape = shape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(group)
                        }
                    },
                    expandedContent = { group ->
                        Text("$group child book")
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Author A").assertIsDisplayed()
        composeRule.onNodeWithText("Author A child book").assertDoesNotExist()

        composeRule.onNodeWithText("Author A").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Author A child book").assertIsDisplayed()
        composeRule.onNodeWithText("Author B child book").assertDoesNotExist()

        composeRule.onNodeWithText("Author B").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Author A child book").assertDoesNotExist()
        composeRule.onNodeWithText("Author B child book").assertIsDisplayed()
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

        composeRule.onNodeWithText("Advanced Filters").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Filter body").assertIsDisplayed()
    }
}
