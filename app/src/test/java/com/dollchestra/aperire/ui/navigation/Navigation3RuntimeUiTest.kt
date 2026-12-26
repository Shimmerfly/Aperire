package com.dollchestra.aperire.ui.navigation

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackGestureHandler
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackScope
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class Navigation3RuntimeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    class ScopedTrackingViewModel : ViewModel() {
        var cleared: Boolean = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }

    @Test
    fun `combined NavBackStack decorators scope and clear ViewModels per route and reader session`() {
        lateinit var regularStack: NavBackStack<NavKey>
        lateinit var readerStack: NavBackStack<NavKey>
        val capturedViewModels = mutableMapOf<String, ScopedTrackingViewModel>()

        composeRule.setContent {
            regularStack = rememberNavBackStack(BookshelfRoute)
            readerStack = rememberNavBackStack()

            val provider = remember {
                entryProvider<NavKey> {
                    entry<BookshelfRoute> {
                        val vm: ScopedTrackingViewModel = viewModel()
                        capturedViewModels["bookshelf"] = vm
                    }
                    entry<BookDetailRoute> { route ->
                        val vm: ScopedTrackingViewModel = viewModel()
                        capturedViewModels["detail_${route.bookId}"] = vm
                    }
                    entry<ReaderRoute> { route ->
                        val vm: ScopedTrackingViewModel = viewModel()
                        capturedViewModels["reader_${route.bookId}_${route.sessionId}"] = vm
                    }
                }
            }

            val combined by remember(regularStack, readerStack) {
                derivedStateOf { regularStack.toList() + readerStack.toList() }
            }
            val decorated = rememberDecoratedNavEntries(
                backStack = combined,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = provider,
            )
            val decoratedByRoute = remember(combined, decorated) {
                combined.zip(decorated).toMap()
            }
            combined.forEach { route ->
                decoratedByRoute.getValue(route).Content()
            }
        }

        composeRule.waitForIdle()
        val bookshelfVm = capturedViewModels.getValue("bookshelf")
        assertFalse(bookshelfVm.cleared)

        // 压入 BookDetail 与 Reader 会话 1
        val detailRoute = BookDetailRoute(42L)
        val firstReader = ReaderRoute(bookId = 42L, sessionId = 1)
        composeRule.runOnIdle {
            regularStack.add(detailRoute)
            readerStack.add(firstReader)
        }
        composeRule.waitForIdle()

        val detailVm = capturedViewModels.getValue("detail_42")
        val firstReaderVm = capturedViewModels.getValue("reader_42_1")
        assertFalse(detailVm.cleared)
        assertFalse(firstReaderVm.cleared)

        // 同书籍以新 sessionId 替换阅读器：旧 ReaderViewModel 应被自动回收并创建新实例
        val secondReader = ReaderRoute(bookId = 42L, sessionId = 2)
        composeRule.runOnIdle {
            readerStack.clear()
            readerStack.add(secondReader)
        }
        composeRule.waitForIdle()

        val secondReaderVm = capturedViewModels.getValue("reader_42_2")
        assertTrue(firstReaderVm.cleared)
        assertFalse(secondReaderVm.cleared)
        assertNotSame(firstReaderVm, secondReaderVm)
        assertFalse(detailVm.cleared)

        // 退出详情页与阅读器后，对应 ViewModelStore 应全部清理且书架根页保持存活
        composeRule.runOnIdle {
            regularStack.remove(detailRoute)
            readerStack.remove(secondReader)
        }
        composeRule.waitForIdle()

        assertTrue(detailVm.cleared)
        assertTrue(secondReaderVm.cleared)
        assertFalse(bookshelfVm.cleared)
        assertEquals(listOf<NavKey>(BookshelfRoute), regularStack.toList())
        assertTrue(readerStack.isEmpty())
    }

    @Test
    fun `NavigationBackScope cascades disabled state to mounted child handlers and falls back to root`() {
        val input = DirectNavigationEventInput()
        var isChildScopeActive by mutableStateOf(true)
        val handledBy = mutableListOf<String>()

        composeRule.setContent {
            val owner = LocalNavigationEventDispatcherOwner.current!!
            DisposableEffect(owner) {
                owner.navigationEventDispatcher.addInput(input)
                onDispose {
                    owner.navigationEventDispatcher.removeInput(input)
                }
            }
            NavigationBackGestureHandler(
                enabled = true,
                onBackComplete = { handledBy.add("root") },
            )
            NavigationBackScope(enabled = isChildScopeActive) {
                val childState = rememberNavigationEventState(NavigationEventInfo.None)
                ScopedNavigationBackHandler(
                    state = childState,
                    isBackEnabled = true,
                    onBackComplete = { handledBy.add("child") },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child"), handledBy)

        composeRule.runOnIdle { isChildScopeActive = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child", "root"), handledBy)

        composeRule.runOnIdle { isChildScopeActive = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child", "root", "child"), handledBy)
    }
}
