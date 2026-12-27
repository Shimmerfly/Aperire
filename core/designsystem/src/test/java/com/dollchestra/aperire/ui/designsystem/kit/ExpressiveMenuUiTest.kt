package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuPopupPositionProvider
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
class ExpressiveMenuUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun expressiveMenuThemeRestoresStockMaterialShapes() {
        var extraSmall = RoundedCornerShape(0.dp)
        var medium = RoundedCornerShape(0.dp)
        var large = RoundedCornerShape(0.dp)

        composeRule.setContent {
            AperireTheme {
                ExpressiveMenuTheme {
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
                    ExpressiveSwitch(
                        checked = checked,
                        onCheckedChange = { checked = it },
                        modifier = Modifier.testTag("enabled"),
                    )
                    ExpressiveSwitch(
                        checked = true,
                        onCheckedChange = {},
                        enabled = false,
                        modifier = Modifier.testTag("disabled_checked"),
                    )
                    ExpressiveSwitch(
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
                colors = expressiveDestructiveMenuItemColors()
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
                    ExpressiveMenuTheme {
                        ScrollableMenuGroup(
                            maxHeight = 180.dp,
                            title = "Header",
                            modifier = Modifier.testTag("menu_group"),
                        ) {
                            repeat(12) { index ->
                                ExpressiveSelectableMenuItem(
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
    fun menuPositionFallbackKeepsRequestedStartAlignmentClamped() {
        lateinit var provider: DropdownMenuPopupPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberExpressiveMenuPositionProvider(
                    direction = PopoverDirection.Below,
                    alignment = PopoverAlignment.Start,
                )
            }
        }
        composeRule.waitForIdle()

        val margin = with(composeRule.density) { 8.dp.roundToPx() }
        val position = provider.calculatePosition(
            anchorBounds = IntRect(-20, 100, 20, 140),
            windowSize = IntSize(1200, 800),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = IntSize(200, 100),
        )

        assertEquals(margin, position.x)
    }

    @Test
    fun menuPositionKeepsAnchorSpacingOnBothSides() {
        lateinit var provider: DropdownMenuPopupPositionProvider

        composeRule.setContent {
            AperireTheme {
                provider = rememberExpressiveMenuPositionProvider(
                    direction = PopoverDirection.Auto,
                    alignment = PopoverAlignment.End,
                )
            }
        }
        composeRule.waitForIdle()

        val spacing = with(composeRule.density) { ExpressiveMenuDefaults.AnchorSpacing.roundToPx() }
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
}
