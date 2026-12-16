package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class StageTransitionUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `hidden stagePageLayer survives TopAppBar AnimatedContent text update and reshow`() {
        var outerVisible by mutableStateOf(true)
        var innerVisible by mutableStateOf(true)
        var titleMode by mutableStateOf("home")
        var homeTitle by mutableStateOf("书架")

        composeRule.setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .stagePageLayer(
                        transformProvider = { PageLayerTransform.Identity },
                        pointerKey = "outer",
                        isVisibleProvider = { outerVisible },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .stagePageLayer(
                            transformProvider = { PageLayerTransform.Identity },
                            pointerKey = "inner",
                            isVisibleProvider = { innerVisible },
                        ),
                ) {
                    TopAppBar(
                        title = {
                            AnimatedContent(
                                targetState = titleMode,
                                transitionSpec = { fadeIn().togetherWith(fadeOut()) },
                                label = "test_topbar_title",
                            ) { mode ->
                                Text(text = if (mode == "home") homeTitle else "Selected")
                            }
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithText("书架").assertIsDisplayed()

        // 模拟隐藏双层舞台（切 Tab + 压栈设置子页）后原地切换语言导致后台 TopAppBar 标题重测
        composeRule.runOnIdle {
            innerVisible = false
            outerVisible = false
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            homeTitle = "Bookshelf"
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            outerVisible = true
            innerVisible = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bookshelf").assertIsDisplayed()

        composeRule.runOnIdle {
            titleMode = "selection"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Selected").assertIsDisplayed()

        composeRule.runOnIdle {
            titleMode = "home"
            innerVisible = false
            outerVisible = false
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            homeTitle = "本棚"
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            outerVisible = true
            innerVisible = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("本棚").assertIsDisplayed()
    }
}
