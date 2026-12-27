package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireButtonGroupUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun standardVariant_overflowingTightWidthDoesNotCrash() {
        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.width(240.dp)) {
                    AperireButtonGroup(
                        items = listOf("WebDAV", "Google Drive", "OneDrive"),
                        selectedItem = "WebDAV",
                        onSelectItem = {},
                        variant = AperireButtonGroupVariant.Standard,
                        itemIcon = { AperireIcons.Cloud },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("WebDAV").assertIsDisplayed()
    }
}
