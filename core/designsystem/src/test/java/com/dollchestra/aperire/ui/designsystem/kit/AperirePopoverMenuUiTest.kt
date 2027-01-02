
package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperirePopoverMenuUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun expressiveMenuThemeRestoresStockMaterialShapes() {
        var extraSmall = RoundedCornerShape(0.dp)
        var medium = RoundedCornerShape(0.dp)
        var large = RoundedCornerShape(0.dp)

        composeRule.setContent {
            AperireTheme {
                AperireMenuTheme {
                    extraSmall = MaterialTheme.shapes.extraSmall as RoundedCornerShape
                    medium = MaterialTheme.shapes.medium as RoundedCornerShape
                    large = MaterialTheme.shapes.large as RoundedCornerShape
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(RoundedCornerShape(4.dp), extraSmall)
        assertEquals(RoundedCornerShape(12.dp), medium)
        assertEquals(RoundedCornerShape(16.dp), large)
    }

    @Test
    fun expressiveSwitchCoversCheckedUncheckedAndDisabledStates() {
        var checked by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                Column {
                    AperireSwitch(
                        checked = checked,
                        onCheckedChange = { checked = it },
                        modifier = Modifier.testTag("enabled"),
                    )
                    AperireSwitch(
                        checked = true,
                        onCheckedChange = {},
                        enabled = false,
                        modifier = Modifier.testTag("disabled_checked"),
                    )
                    AperireSwitch(
                        checked = false,
                        onCheckedChange = {},
                        enabled = false,
                        modifier = Modifier.testTag("disabled_unchecked"),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("enabled").assertIsOff().assertIsEnabled()
        composeRule.onNodeWithTag("enabled").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("enabled").assertIsOn()

        composeRule.onNodeWithTag("disabled_checked").assertIsOn().assertIsNotEnabled()
        composeRule.onNodeWithTag("disabled_unchecked").assertIsOff().assertIsNotEnabled()
    }

    @Test
    fun destructiveMenuItemColorsUseErrorColor() {
        var expectedError = Color.Unspecified
        var colors: SelectableMenuItemColors? = null

        composeRule.setContent {
            AperireTheme(
                appearanceSettings = AppearanceSettings(
                    darkMode = DarkModePreference.Light,
                    seedColorHex = "#2E6B47",
                )
            ) {
                expectedError = MaterialTheme.colorScheme.error
                colors = aperireDestructiveMenuItemColors()
            }
        }
        composeRule.waitForIdle()

        val resolved = requireNotNull(colors)
        assertEquals(expectedError, resolved.textColor)
        assertEquals(expectedError, resolved.leadingIconColor)
        assertEquals(expectedError, resolved.trailingContentColor)
    }

    @Test
    fun scrollableMenuGroupKeepsTitleFixedWhileBodyScrolls() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperireMenuTheme {
                        AperireScrollableMenuGroup(
                            maxHeight = 180.dp,
                            title = "Header",
                            modifier = Modifier.testTag("menu_group"),
                        ) {
                            repeat(12) { index ->
                                AperireSelectableMenuItem(
                                    selected = false,
                                    onClick = {},
                                    text = { Text("Item ${index + 1}") },
                                    shapes = MenuDefaults.itemShape(index = index, count = 12),
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val headerTopBefore = composeRule.onNodeWithText("Header")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .top
        composeRule.onNodeWithText("Item 12")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.waitForIdle()
        val headerTopAfter = composeRule.onNodeWithText("Header")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .top
        assertEquals(headerTopBefore, headerTopAfter, 0.5f)
    }

    @Test
    fun menuPositionClampsBleedFrameInsideWindow() {
        lateinit var provider: PopupPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Below,
                    alignment = PopoverAlignment.Start,
                )
            }
        }
        composeRule.waitForIdle()

        val position = provider.calculatePosition(
            anchorBounds = IntRect(-20, 100, 20, 140),
            windowSize = IntSize(1200, 800),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = IntSize(200, 100),
        )

        assertEquals(0, position.x)
    }

    @Test
    fun menuPositionKeepsAnchorSpacingOnBothSides() {
        lateinit var provider: PopupPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.End,
                )
            }
        }
        composeRule.waitForIdle()

        val spacing = with(composeRule.density) { AperireMenuDefaults.AnchorSpacing.roundToPx() }
        val windowSize = IntSize(1000, 2000)
        val menuSize = IntSize(400, 600)

        val anchorWithSpaceBelow = IntRect(200, 300, 600, 400)
        val below = provider.calculatePosition(
            anchorBounds = anchorWithSpaceBelow,
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        assertEquals(anchorWithSpaceBelow.bottom + spacing, below.y)
        assertEquals(anchorWithSpaceBelow.right, below.x + menuSize.width)

        val anchorWithSpaceAbove = IntRect(200, 1500, 600, 1600)
        val above = provider.calculatePosition(
            anchorBounds = anchorWithSpaceAbove,
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        assertEquals(anchorWithSpaceAbove.top - menuSize.height - spacing, above.y)
        assertEquals(anchorWithSpaceAbove.right, above.x + menuSize.width)
    }

    @Test
    fun menuPositionWithShadowBleedKeepsVisualGapAndClampsInsideWindow() {
        lateinit var provider: PopupPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.End,
                    shadowLevel = AperireShadowLevel.Panel,
                )
            }
        }
        composeRule.waitForIdle()

        val spacing = with(composeRule.density) { AperireMenuDefaults.AnchorSpacing.roundToPx() }
        val bleedH = with(composeRule.density) { AperireShadowLevel.Panel.bleedHorizontal.roundToPx() }
        val bleedTop = with(composeRule.density) { AperireShadowLevel.Panel.bleedTop.roundToPx() }
        val bleedBottom = with(composeRule.density) { AperireShadowLevel.Panel.bleedBottom.roundToPx() }
        val cardSize = IntSize(400, 300)
        val popupSize = IntSize(cardSize.width + bleedH * 2, cardSize.height + bleedTop + bleedBottom)

        val anchor = IntRect(600, 300, 960, 380)
        val below = provider.calculatePosition(
            anchorBounds = anchor,
            windowSize = IntSize(1080, 1920),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = popupSize,
        )
        assertEquals(anchor.bottom + spacing, below.y + bleedTop)
        assertEquals(anchor.right, below.x + bleedH + cardSize.width)

        val edgeAnchor = IntRect(1020, 300, 1080, 380)
        val edgeClamped = provider.calculatePosition(
            anchorBounds = edgeAnchor,
            windowSize = IntSize(1080, 1920),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = popupSize,
        )
        assertEquals(1080 - popupSize.width, edgeClamped.x)
    }

    @Test
    fun closingMenuIgnoresItemClicksAndReversesWhenReopenedMidExit() {
        var expanded by mutableStateOf(false)
        var clickCount = 0

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AperireMenuTheme {
                        AperirePopoverMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            width = 220.dp,
                        ) {
                            AperireMenuGroup {
                                AperireSelectableMenuItem(
                                    selected = false,
                                    onClick = { clickCount += 1 },
                                    text = { Text("Action") },
                                    shapes = MenuDefaults.itemShape(index = 0, count = 1),
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { expanded = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Action").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { expanded = false }
        composeRule.mainClock.advanceTimeBy(32L)

        composeRule.onNodeWithText("Action").performClick()
        assertEquals(0, clickCount)

        composeRule.runOnIdle { expanded = true }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Action").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, clickCount)
    }

    @Test
    fun shortActionGroupsShareTheWidestContentWithoutFillingTheWidthLimit() {
        composeRule.setContent {
            AperireTheme {
                AperirePopoverMenu(expanded = true, onDismissRequest = {}, width = 236.dp) {
                    AperireScrollableMenuColumn(maxHeight = AperireMenuDefaults.MaxHeight) {
                        AperireMenuActionGroup(
                            actions = listOf(AperireMenuAction("Import", {})),
                            modifier = Modifier.testTag("first"),
                            groupIndex = 0,
                            groupCount = 2,
                        )
                        AperireMenuGroupDivider()
                        AperireMenuActionGroup(
                            actions = listOf(AperireMenuAction("New category", {})),
                            modifier = Modifier.testTag("second"),
                            groupIndex = 1,
                            groupCount = 2,
                        )
                    }
                }
            }
        }
        val first = composeRule.onNodeWithTag("first").assertIsDisplayed().fetchSemanticsNode().size.width
        val second = composeRule.onNodeWithTag("second").assertIsDisplayed().fetchSemanticsNode().size.width
        assertEquals(first, second)
        assertTrue(first < with(composeRule.density) { 236.dp.roundToPx() })
    }

    @Test
    fun singleChoiceMenuGroupSelectsAndDismissesPopover() {
        var expanded by mutableStateOf(true)
        var selected by mutableStateOf("A")

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = listOf("A", "B"),
                            selectedOption = selected,
                            onSelect = { selected = it },
                            labelProvider = { it },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("B").performClick()
        composeRule.waitForIdle()

        assertEquals("B", selected)
        assertEquals(false, expanded)
    }

    @Test
    fun singleChoiceMenuGroupShiftsSelectedLabelRightForCheckIcon() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = true,
                        onDismissRequest = {},
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = listOf("Selected Option", "Unselected Option"),
                            selectedOption = "Selected Option",
                            onSelect = {},
                            labelProvider = { it },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val selectedLeft = composeRule.onNodeWithText("Selected Option", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val unselectedLeft = composeRule.onNodeWithText("Unselected Option", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val expectedShiftPx = with(composeRule.density) { MenuDefaults.LeadingIconSize.toPx() }
        assertTrue(
            "Expected selectedLeft ($selectedLeft) > unselectedLeft ($unselectedLeft)",
            selectedLeft > unselectedLeft,
        )
        assertEquals(expectedShiftPx, selectedLeft - unselectedLeft, 2f)
    }

    @Test
    fun checkableMenuItemShiftsLabelRightWhenChecked() {
        var checked by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = true,
                        onDismissRequest = {},
                    ) {
                        AperireMenuGroup {
                            AperireCheckableMenuItem(
                                checked = checked,
                                onCheckedChange = { checked = it },
                                text = { Text("Toggle Item") },
                                shapes = MenuDefaults.itemShape(index = 0, count = 1),
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val uncheckedLeft = composeRule.onNodeWithText("Toggle Item", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        composeRule.onNodeWithText("Toggle Item").performClick()
        composeRule.waitForIdle()

        val checkedLeft = composeRule.onNodeWithText("Toggle Item", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val expectedShiftPx = with(composeRule.density) { MenuDefaults.LeadingIconSize.toPx() }
        assertTrue(checked)
        assertTrue(
            "Expected checkedLeft ($checkedLeft) > uncheckedLeft ($uncheckedLeft)",
            checkedLeft > uncheckedLeft,
        )
        assertEquals(expectedShiftPx, checkedLeft - uncheckedLeft, 2f)
    }

    @Test
    fun singleChoiceMenuGroupWithTrailingKeepsTrailingSingleLineAndRightAligned() {
        val longTitle = "第一卷：相遇，相识，相知，相恋"
        val shortTitle = "第二卷：相爱"

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = true,
                        onDismissRequest = {},
                        width = 268.dp,
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = listOf(longTitle, shortTitle),
                            selectedOption = longTitle,
                            onSelect = {},
                            labelProvider = { it },
                            optionTrailingContent = { option, _ ->
                                val count = if (option == longTitle) "133 章" else "140 章"
                                Text(
                                    text = count,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val selectedTitleLeft = composeRule.onNodeWithText(longTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val unselectedTitleLeft = composeRule.onNodeWithText(shortTitle, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        assertTrue(
            "Expected selectedTitleLeft ($selectedTitleLeft) > unselectedTitleLeft ($unselectedTitleLeft)",
            selectedTitleLeft > unselectedTitleLeft,
        )

        val selectedCountBounds = composeRule.onNodeWithText("133 章", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val unselectedCountBounds = composeRule.onNodeWithText("140 章", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(unselectedCountBounds.right, selectedCountBounds.right, 2f)
        assertEquals(unselectedCountBounds.height, selectedCountBounds.height, 2f)
    }

    @Test
    fun singleChoiceMenuGroupReplacesLeadingIconWithCheckWhenSelected() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = true,
                        onDismissRequest = {},
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = listOf("Tonal Spot", "Neutral"),
                            selectedOption = "Tonal Spot",
                            onSelect = {},
                            labelProvider = { it },
                            leadingIcon = { option ->
                                Box(
                                    modifier = Modifier
                                        .size(MenuDefaults.LeadingIconSize)
                                        .testTag("leading_$option"),
                                )
                            },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("leading_Tonal Spot", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("leading_Neutral", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun menuPositionRemainsFrozenWhileClosingWhenAnchorShifts() {
        var frozen = false
        lateinit var provider: AperireMenuPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.End,
                    isFrozen = { frozen },
                )
            }
        }
        composeRule.waitForIdle()

        val windowSize = IntSize(1080, 1920)
        val menuSize = IntSize(400, 300)
        val initialPosition = provider.calculatePosition(
            anchorBounds = IntRect(600, 300, 960, 380),
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        frozen = true
        val closingPosition = provider.calculatePosition(
            anchorBounds = IntRect(600, 1650, 960, 1730),
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        assertEquals(initialPosition, closingPosition)
        assertEquals(false, provider.isAbove())
    }

    @Test
    fun menuPositionAnchorsToTouchOffsetAndTracksClampedPivotX() {
        lateinit var touchProvider: AperireMenuPositionProvider
        lateinit var startProvider: AperireMenuPositionProvider

        composeRule.setContent {
            AperireTheme {
                touchProvider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.Center,
                    anchorOffset = IntOffset(120, 80),
                )
                startProvider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.Start,
                )
            }
        }
        composeRule.waitForIdle()

        val spacing = with(composeRule.density) { AperireMenuDefaults.AnchorSpacing.roundToPx() }
        val cardBounds = IntRect(40, 300, 1040, 700)
        val menuSize = IntSize(400, 260)
        val position = touchProvider.calculatePosition(
            anchorBounds = cardBounds,
            windowSize = IntSize(1080, 1920),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        // Touch point is (160, 380): menu clamps to x = 0 and opens directly below y = 380.
        assertEquals(0, position.x)
        assertEquals(380 + spacing, position.y)
        assertEquals(160f / 400f, touchProvider.pivotX(), 0.01f)

        // When a Start-aligned narrow chip is clamped near the right edge, pivotX follows the chip.
        startProvider.calculatePosition(
            anchorBounds = IntRect(880, 200, 1040, 280),
            windowSize = IntSize(1080, 1920),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = IntSize(500, 260),
        )
        // Clamped card occupies x = [580, 1080]; anchor center is 960 -> (960 - 580) / 500 = 0.76f.
        assertEquals(0.76f, startProvider.pivotX(), 0.01f)
    }

    @Test
    fun menuPositionWithVerticalBoundsTracksTouchXWithoutCoveringRow() {
        lateinit var rowProvider: AperireMenuPositionProvider

        composeRule.setContent {
            AperireTheme {
                rowProvider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.Center,
                    anchorOffset = IntOffset(360, 20),
                    anchorVerticalToBounds = true,
                )
            }
        }
        composeRule.waitForIdle()

        val spacing = with(composeRule.density) { AperireMenuDefaults.AnchorSpacing.roundToPx() }
        val rowBounds = IntRect(40, 300, 1040, 460)
        val menuSize = IntSize(400, 260)
        val position = rowProvider.calculatePosition(
            anchorBounds = rowBounds,
            windowSize = IntSize(1080, 1920),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        // Touch X is 400 (centered -> x = 200); vertically opens below rowBounds.bottom (460), not y = 320.
        assertEquals(200, position.x)
        assertEquals(rowBounds.bottom + spacing, position.y)
        assertEquals(0.5f, rowProvider.pivotX(), 0.01f)
    }

    @Test
    fun menuPositionAutoAlignmentOpensBottomRightOrFlipsBottomLeftAtTouchPoint() {
        lateinit var leftTapProvider: AperireMenuPositionProvider
        lateinit var rightTapProvider: AperireMenuPositionProvider

        composeRule.setContent {
            AperireTheme {
                leftTapProvider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.Auto,
                    anchorSpacing = AperireMenuDefaults.TouchAnchorSpacing,
                    anchorOffset = IntOffset(160, 40),
                )
                rightTapProvider = rememberAperireMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.Auto,
                    anchorSpacing = AperireMenuDefaults.TouchAnchorSpacing,
                    anchorOffset = IntOffset(860, 40),
                )
            }
        }
        composeRule.waitForIdle()

        val rowBounds = IntRect(40, 300, 1040, 460)
        val menuSize = IntSize(400, 260)
        val windowSize = IntSize(1080, 1920)

        // Tap at (200, 340): fits to the right -> opens bottom-right with left corner at x = 200.
        val bottomRight = leftTapProvider.calculatePosition(
            anchorBounds = rowBounds,
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        assertEquals(200, bottomRight.x)
        assertEquals(340, bottomRight.y)
        assertEquals(0f, leftTapProvider.pivotX(), 0.01f)

        // Tap at (900, 340): overflows right -> flips to bottom-left with right corner at x = 900.
        val bottomLeft = rightTapProvider.calculatePosition(
            anchorBounds = rowBounds,
            windowSize = windowSize,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = menuSize,
        )
        assertEquals(500, bottomLeft.x)
        assertEquals(340, bottomLeft.y)
        assertEquals(1f, rightTapProvider.pivotX(), 0.01f)
    }

    @Test
    fun actionMenuGroupKeepsBalancedTrailingPaddingWithLeadingIcons() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    AperirePopoverMenu(
                        expanded = true,
                        onDismissRequest = {},
                        width = 320.dp,
                    ) {
                        AperireMenuGroup(modifier = Modifier.testTag("action_menu_group")) {
                            AperireSelectableMenuItem(
                                selected = false,
                                onClick = {},
                                shapes = MenuDefaults.itemShape(index = 0, count = 1),
                                leadingIcon = {
                                    Box(modifier = Modifier.size(MenuDefaults.LeadingIconSize).testTag("menu_leading_icon"))
                                },
                                text = {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 140.dp, height = 20.dp)
                                            .testTag("menu_label_box"),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val groupBounds = composeRule.onNodeWithTag("action_menu_group", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val iconBounds = composeRule.onNodeWithTag("menu_leading_icon", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val textBounds = composeRule.onNodeWithTag("menu_label_box", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val leadingMarginPx = iconBounds.left - groupBounds.left
        val trailingMarginPx = groupBounds.right - textBounds.right
        val expectedOuterAndInnerPx = with(composeRule.density) { 20.dp.toPx() }
        assertEquals(expectedOuterAndInnerPx, leadingMarginPx, 2f)
        assertEquals(leadingMarginPx, trailingMarginPx, 2f)
    }
}
