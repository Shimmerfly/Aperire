package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LocalPinnableContainer
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.abs

private const val PAGER_SETTLE_FRACTION_EPSILON = 0.001f
private const val PAGER_RESIDUAL_PX_EPSILON = 0.5f

/**
 * Controlled horizontal tab pager with interruptible critically-damped spring slides and
 * [LocalPinnableContainer] page pinning so switching tabs never tears down or re-creates pages.
 */
@Composable
fun <T : Any> AperireTabPager(
    selectedTab: T,
    tabs: List<T>,
    modifier: Modifier = Modifier,
    beyondViewportPageCount: Int = 0,
    key: (T) -> Any = { it },
    content: @Composable (T) -> Unit,
) {
    val targetPage = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = targetPage,
        pageCount = { tabs.size },
    )
    var lastSelectedTab by remember { mutableStateOf(selectedTab) }
    val scrollVelocityRef = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(targetPage, selectedTab, tabs) {
        val tabChanged = lastSelectedTab != selectedTab
        lastSelectedTab = selectedTab
        val needsMove = pagerState.currentPage != targetPage ||
            abs(pagerState.currentPageOffsetFraction) > PAGER_SETTLE_FRACTION_EPSILON
        if (needsMove) {
            if (!tabChanged) {
                scrollVelocityRef.floatValue = 0f
                pagerState.scrollToPage(targetPage)
            } else {
                pagerState.springScrollToPage(
                    target = targetPage,
                    velocityRef = scrollVelocityRef,
                )
            }
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = false,
        beyondViewportPageCount = beyondViewportPageCount,
        key = { key(tabs[it]) },
    ) { page ->
        val pageContainer = LocalPinnableContainer.current
        DisposableEffect(pageContainer) {
            val handle = pageContainer?.pin()
            onDispose { handle?.release() }
        }
        content(tabs[page])
    }
}

suspend fun PagerState.springScrollToPage(
    target: Int,
    velocityRef: MutableFloatState,
) {
    if (target !in 0 until pageCount) return
    scroll(MutatePriority.UserInput) {
        if (pageCount == 0) return@scroll
        val destination = target.coerceIn(0, pageCount - 1)
        val pageSize = layoutInfo.pageSize + layoutInfo.pageSpacing
        if (pageSize > 0) {
            val distance = (destination - currentPage - currentPageOffsetFraction) * pageSize
            var previousValue = 0f
            animate(
                initialValue = 0f,
                targetValue = distance,
                initialVelocity = velocityRef.floatValue,
                animationSpec = MotionTokens.SmoothPlacementFloat,
            ) { currentValue, currentVelocity ->
                velocityRef.floatValue = currentVelocity
                previousValue += scrollBy(currentValue - previousValue)
            }
            velocityRef.floatValue = 0f
            val residual = (destination - currentPage - currentPageOffsetFraction) * pageSize
            if (abs(residual) > PAGER_RESIDUAL_PX_EPSILON) {
                scrollBy(residual)
            }
        }
    }
}
