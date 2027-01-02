package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireListItemsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsSwitch_exposesOneToggleAndCommitsOncePerTap() {
        var checked by mutableStateOf(false)
        var changes = 0
        composeRule.setContent {
            AperireTheme {
                AperireSwitchItem(
                    title = "Switch",
                    subtitle = "Long supporting text that can wrap without clipping the switch or its touch target",
                    icon = AperireIcons.Settings,
                    checked = checked,
                    onCheckedChange = { checked = it; changes++ },
                )
            }
        }
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        assertEquals(Role.Switch, composeRule.onNodeWithText("Switch").fetchSemanticsNode().config[SemanticsProperties.Role])
        composeRule.onNodeWithText("Switch").assertIsOff().performClick()
        composeRule.onNodeWithText("Switch").assertIsOn().performTouchInput {
            click(Offset(width - 40.dp.toPx(), centerY))
        }
        composeRule.onNodeWithText("Switch").assertIsOff()
        assertEquals(2, changes)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun settingsDropdown_movesLongValueBelowTitleAndDisablesEmptyChoices() {
        val longValue = "Follow the default reading preference"
        var value by mutableStateOf(longValue)
        composeRule.setContent {
            AperireTheme {
                Column(Modifier.width(280.dp)) {
                    AperireDropdownItem("Size", value, listOf(longValue, "Small"), { value = it })
                    AperireDropdownItem("Empty", "", emptyList(), {})
                }
            }
        }
        val title = composeRule.onNodeWithText("Size", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val label = composeRule.onNodeWithText(longValue, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Expected $label below $title", label.top >= title.bottom)
        composeRule.onNodeWithText("Empty").assertIsNotEnabled()
        composeRule.onNodeWithText("Size").performClick()
        composeRule.onNodeWithText("Small").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("Small", value)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun settingsDropdown_keepsShortTitleAndMediumValueInlineButStacksLongTitle() {
        val mediumValue = "Spec 2025 (MD3E)"
        val longTitle = "Very long setting title that fills most of the row"
        composeRule.setContent {
            AperireTheme {
                Column(Modifier.width(340.dp)) {
                    AperireDropdownItem(
                        title = "Color spec",
                        selectedValue = mediumValue,
                        options = listOf(mediumValue),
                        onSelectOption = {},
                        icon = AperireIcons.Tune,
                    )
                    AperireDropdownItem(
                        title = longTitle,
                        selectedValue = mediumValue,
                        options = listOf(mediumValue),
                        onSelectOption = {},
                        icon = AperireIcons.Tune,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val shortTitleBounds = composeRule.onNodeWithText("Color spec", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val values = composeRule.onAllNodes(androidx.compose.ui.test.hasText(mediumValue), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }
        assertEquals(2, values.size)
        val inlineValueBounds = values[0]
        assertTrue(
            "Expected short title and medium value on one row: title=$shortTitleBounds, value=$inlineValueBounds",
            inlineValueBounds.left >= shortTitleBounds.right && inlineValueBounds.top < shortTitleBounds.bottom,
        )
        val longTitleBounds = composeRule.onNodeWithText(longTitle, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val stackedValueBounds = values[1]
        assertTrue(
            "Expected value below long title: title=$longTitleBounds, value=$stackedValueBounds",
            stackedValueBounds.top >= longTitleBounds.bottom,
        )
    }

    @Test
    fun listGroupInsideElevatedSurfaceResetsAbsoluteTonalElevation() {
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
                ),
            ) {
                expectedOnSurface = MaterialTheme.colorScheme.onSurface
                lightSurface = MaterialTheme.colorScheme.surface
                lightSurfaceBright = MaterialTheme.colorScheme.surfaceBright

                Surface(tonalElevation = 1.dp) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "static_item") {
                                AperireListItem(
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
                                    shape = LocalListItemShape.current ?: RoundedCornerShape(16.dp),
                                    color = defaultListContainerColor(),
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
    fun listItemPreservesChildStateWhenTogglingBetweenStaticAndClickable() {
        var clickable by mutableStateOf(false)
        var rememberedToken = -1
        var initialToken = -1
        var clickCount = 0

        composeRule.setContent {
            AperireTheme {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "toggleable_static") {
                        AperireListItem(
                            onClick = if (clickable) {
                                { clickCount += 1 }
                            } else {
                                null
                            },
                        ) {
                            val token = remember { mutableIntStateOf(42) }
                            if (initialToken == -1) initialToken = System.identityHashCode(token)
                            rememberedToken = System.identityHashCode(token)
                            Text("Dynamic Click Row")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(initialToken, rememberedToken)

        composeRule.runOnIdle { clickable = true }
        composeRule.waitForIdle()
        assertEquals("Child subtree must stay mounted across static/clickable transition", initialToken, rememberedToken)

        composeRule.onNodeWithText("Dynamic Click Row").performClick()
        composeRule.waitForIdle()
        assertEquals(1, clickCount)
    }

    @Test
    fun dropdownItemOpensAnchoredMenuAndSelectsOption() {
        var selected by mutableStateOf("A")

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperireDropdownItem(
                        title = "Mode",
                        selectedValue = selected,
                        options = listOf("A", "B"),
                        onSelectOption = { selected = it },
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
    fun switchItem_deduplicatesSemanticsAndSupportsDirectSwitchToggle() {
        var checked by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "switch") {
                        AperireSwitchItem(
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

    @Test
    fun listItemsEnforceUnifiedHeightTiersWithoutInteractiveSlotInflation() {
        val heights = mutableMapOf<String, Dp>()

        composeRule.setContent {
            AperireTheme {
                val density = LocalDensity.current
                fun Modifier.captureHeight(key: String): Modifier = onSizeChanged { size ->
                    heights[key] = with(density) { size.height.toDp() }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    AperireNavigationItem(
                        title = "One-line plain",
                        onClick = {},
                        modifier = Modifier.captureHeight("one_line_plain"),
                    )
                    AperireNavigationItem(
                        title = "One-line with icon",
                        icon = AperireIcons.Palette,
                        onClick = {},
                        modifier = Modifier.captureHeight("one_line_icon"),
                    )
                    AperireSwitchItem(
                        title = "One-line switch",
                        checked = true,
                        onCheckedChange = {},
                        modifier = Modifier.captureHeight("one_line_switch"),
                    )
                    AperireListItem(
                        onClick = {},
                        trailingContent = {
                            IconButton(onClick = {}) {
                                Icon(AperireIcons.Close, contentDescription = null)
                            }
                        },
                        modifier = Modifier.captureHeight("one_line_icon_button"),
                    ) {
                        AperireListItemTitle("One-line icon button", enabled = true)
                    }
                    AperireNavigationItem(
                        title = "Two-line title",
                        subtitle = "Single-line subtitle",
                        icon = AperireIcons.Palette,
                        onClick = {},
                        modifier = Modifier.captureHeight("two_line"),
                    )
                    AperireNavigationItem(
                        title = "Three-line title",
                        subtitle = "First subtitle line\nSecond subtitle line",
                        onClick = {},
                        modifier = Modifier.captureHeight("three_line"),
                    )
                    AperireExpandableItem(
                        expanded = false,
                        onToggle = {},
                        headerContent = { AperireListItemTitle("Expandable header", enabled = true) },
                        modifier = Modifier.captureHeight("expandable_collapsed"),
                    ) {
                        Text("Body")
                    }
                }
            }
        }

        composeRule.waitForIdle()

        assertEquals(heights["one_line_plain"], heights["one_line_icon"])
        assertTrue(heights.getValue("one_line_plain") >= 56.dp)
        assertTrue(heights.getValue("one_line_switch") >= heights.getValue("one_line_plain"))
        assertTrue(heights.getValue("one_line_icon_button") >= heights.getValue("one_line_plain"))
        assertTrue(heights.getValue("two_line") > heights.getValue("one_line_plain"))
        assertTrue(heights.getValue("three_line") > heights.getValue("two_line"))
        assertEquals(60.dp, heights["expandable_collapsed"])
    }

    @Test
    fun checkboxItem_deduplicatesSemanticsAndSupportsLeadingAndTrailingPositions() {
        var leadingChecked by mutableStateOf(false)
        var trailingChecked by mutableStateOf(true)

        composeRule.setContent {
            AperireTheme {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "leading_cb") {
                        AperireCheckboxItem(
                            title = "Leading Option",
                            checked = leadingChecked,
                            onCheckedChange = { leadingChecked = it },
                            checkboxPosition = AperireCheckboxPosition.Leading,
                        )
                    }
                    item(key = "trailing_cb") {
                        AperireCheckboxItem(
                            title = "Trailing Option",
                            checked = trailingChecked,
                            onCheckedChange = { trailingChecked = it },
                            checkboxPosition = AperireCheckboxPosition.Trailing,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onAllNodes(isToggleable()).assertCountEquals(2)
        composeRule.onNodeWithText("Leading Option").assertIsOff()
        composeRule.onNodeWithText("Trailing Option").assertIsOn()

        composeRule.onNodeWithText("Leading Option").performClick()
        composeRule.onNodeWithText("Trailing Option").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Leading Option").assertIsOn()
        composeRule.onNodeWithText("Trailing Option").assertIsOff()
    }

    @Test
    fun triStateCheckboxItem_cyclesIndeterminateStateSemantics() {
        var state by mutableStateOf(ToggleableState.Indeterminate)

        composeRule.setContent {
            AperireTheme {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "tri") {
                        AperireTriStateCheckboxItem(
                            title = "Category A",
                            state = state,
                            onClick = {
                                state = when (state) {
                                    ToggleableState.Indeterminate -> ToggleableState.On
                                    ToggleableState.On -> ToggleableState.Off
                                    ToggleableState.Off -> ToggleableState.Indeterminate
                                }
                            },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Category A")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))

        composeRule.onNodeWithText("Category A").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Category A").assertIsOn()

        composeRule.onNodeWithText("Category A").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Category A").assertIsOff()
    }

    @Test
    fun expandableItem_composesHeaderLeadingCheckboxIndependentlyFromExpandToggle() {
        var expanded by mutableStateOf(false)
        var groupChecked by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    item(key = "expand_with_checkbox") {
                        AperireExpandableItem(
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                            headerLeadingContent = {
                                AperireCheckboxMark(
                                    checked = groupChecked,
                                    modifier = Modifier
                                        .semantics { contentDescription = "Toggle Folder" }
                                        .clickable(role = Role.Checkbox) { groupChecked = !groupChecked },
                                )
                            },
                            headerContent = { AperireListItemTitle("Folder Row", enabled = true) },
                        ) {
                            Text("Child Book")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Child Book").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Toggle Folder").performClick()
        composeRule.waitForIdle()
        assertEquals(true, groupChecked)
        composeRule.onNodeWithText("Child Book").assertDoesNotExist()

        composeRule.onNodeWithText("Folder Row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Child Book").assertIsDisplayed()
    }

    @Test
    fun listItem_inlineStyledRowAndCompactMinHeightAvoidInflation() {
        val heights = mutableMapOf<String, Dp>()

        composeRule.setContent {
            AperireTheme {
                val density = LocalDensity.current
                fun Modifier.captureHeight(key: String): Modifier = onSizeChanged { size ->
                    heights[key] = with(density) { size.height.toDp() }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    AperireListItem(
                        supportingContent = { Text("Single-line subtitle") },
                        modifier = Modifier.captureHeight("inline_styled_two_line"),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Folder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "/",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    AperireListItem(
                        minHeight = 48.dp,
                        modifier = Modifier.captureHeight("compact_one_line"),
                    ) {
                        Text(
                            text = "Books/",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    AperireListItem(
                        minHeight = 48.dp,
                        supportingContent = { Text("Compact subtitle") },
                        modifier = Modifier.captureHeight("compact_two_line"),
                    ) {
                        Text(
                            text = "Books/",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        assertEquals(72.dp, heights["inline_styled_two_line"])
        assertEquals(48.dp, heights["compact_one_line"])
        val compactTwoLine = requireNotNull(heights["compact_two_line"])
        assertTrue(compactTwoLine in 48.dp..68.dp)
    }

    @Test
    fun listItem_tallLeadingSlotReservesVerticalMargin() {
        var rowHeightPx = 0

        composeRule.setContent {
            AperireTheme {
                AperireListItem(
                    leadingContent = {
                        Box(modifier = Modifier.width(46.dp).aspectRatio(1f / 1.414f))
                    },
                    supportingContent = { Text("Meta") },
                    modifier = Modifier.onSizeChanged { rowHeightPx = it.height },
                ) {
                    Text("Book title")
                }
            }
        }

        composeRule.waitForIdle()

        with(composeRule.density) {
            val slotHeightPx = (46.dp / (1f / 1.414f)).roundToPx()
            assertTrue(rowHeightPx >= slotHeightPx + 12.dp.roundToPx())
        }
    }
}
