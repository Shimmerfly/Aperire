package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-xhdpi")
class AperireAdaptiveLayoutUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolveWindowWidthClass_matchesMaterial3Breakpoints() {
        assertEquals(AperireWindowWidthClass.Compact, resolveWindowWidthClass(411.dp))
        assertEquals(AperireWindowWidthClass.Compact, resolveWindowWidthClass(599.dp))
        assertEquals(AperireWindowWidthClass.Medium, resolveWindowWidthClass(600.dp))
        assertEquals(AperireWindowWidthClass.Medium, resolveWindowWidthClass(673.dp))
        assertEquals(AperireWindowWidthClass.Medium, resolveWindowWidthClass(839.dp))
        assertEquals(AperireWindowWidthClass.Expanded, resolveWindowWidthClass(840.dp))
        assertEquals(AperireWindowWidthClass.Expanded, resolveWindowWidthClass(1280.dp))
    }

    @Test
    fun aperireScaffold_readableCentersContentOnTablet() {
        composeRule.setContent {
            AperireTheme {
                AperireScaffold(
                    title = "Settings",
                    contentWidth = AperireContentWidth.Readable,
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("readable_track")
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val bounds = composeRule.onNodeWithTag("readable_track").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected readable track width <= 682dp on 1280dp tablet, got ${bounds.width}",
            bounds.width <= AdaptiveBreakpoints.ReadableContentMaxWidth + 2.dp
        )
        assertTrue(
            "Expected readable track to be centered horizontally, left=${bounds.left}",
            bounds.left >= 280.dp
        )
    }

    @Test
    fun modalBottomSheet_rendersAsEndSideSheetOnExpandedWidth() {
        var measuredContentWidthPx = 0
        composeRule.setContent {
            AperireTheme {
                CompositionLocalProvider(
                    LocalAperireAdaptiveLayout provides AperireAdaptiveLayout.fromWidth(1280.dp)
                ) {
                    AperireModalBottomSheet(
                        onDismissRequest = {},
                        fixedHeightFraction = 0.72f,
                        sideSheetEdge = AperireAdaptiveSheetEdge.End,
                        sideSheetWidth = AdaptiveBreakpoints.SideSheetWidth,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .onSizeChanged { measuredContentWidthPx = it.width }
                                .testTag("side_sheet_content")
                        ) {
                            Text("Reader Settings")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val bounds = composeRule.onNodeWithTag("side_sheet_content").getUnclippedBoundsInRoot()
        assertTrue("Expected side sheet measured width > 0", measuredContentWidthPx > 0)
        assertTrue(
            "Expected side sheet width <= 402dp, got ${bounds.width}",
            bounds.width <= AdaptiveBreakpoints.SideSheetWidth + 2.dp
        )
        assertTrue(
            "Expected End side sheet anchored on right half of 1280dp tablet, left=${bounds.left}",
            bounds.left >= 800.dp
        )
        assertTrue(
            "Expected side sheet top padding >= 12dp, got top=${bounds.top}",
            bounds.top >= 11.dp
        )
        assertTrue(
            "Expected side sheet bottom padding >= 12dp on 800dp height, got bottom=${bounds.bottom}",
            bounds.bottom <= 800.dp - 11.dp
        )
    }
}
