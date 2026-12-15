package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderDockMathTest {

    @Test
    fun `normalizeDockOrder removes duplicates and keeps first occurrence`() {
        val stored = listOf(
            ReaderDockAction.Bookmark,
            ReaderDockAction.Toc,
            ReaderDockAction.Bookmark
        )
        val normalized = ReaderDockMath.normalizeDockOrder(stored)
        assertEquals(ReaderDockAction.entries.size, normalized.size)
        assertEquals(ReaderDockAction.Bookmark, normalized[0])
        assertEquals(ReaderDockAction.Toc, normalized[1])
        assertEquals(normalized.size, normalized.distinct().size)
    }

    @Test
    fun `normalizeDockOrder appends future enum entries to the tail`() {
        val stored = listOf(ReaderDockAction.Settings, ReaderDockAction.Toc)
        val normalized = ReaderDockMath.normalizeDockOrder(stored)
        assertEquals(listOf(ReaderDockAction.Settings, ReaderDockAction.Toc), normalized.take(2))
        val tail = normalized.drop(2)
        assertEquals(ReaderDockAction.entries - stored.toSet(), tail)
    }

    @Test
    fun `normalizeDockOrder restores default when stored is empty`() {
        val normalized = ReaderDockMath.normalizeDockOrder(emptyList())
        assertEquals(DEFAULT_DOCK_ACTION_ORDER, normalized)
    }

    @Test
    fun `normalizeDockOrder returns same instance when already normalized`() {
        val stored = DEFAULT_DOCK_ACTION_ORDER
        assertSame(stored, ReaderDockMath.normalizeDockOrder(stored))
    }

    @Test
    fun `default dock order pins toc gallery bookmark settings first`() {
        assertEquals(
            listOf(
                ReaderDockAction.Toc,
                ReaderDockAction.Gallery,
                ReaderDockAction.Bookmark,
                ReaderDockAction.Settings
            ),
            DEFAULT_DOCK_ACTION_ORDER.take(ReaderDockMath.PINNED_SLOT_COUNT)
        )
    }

    @Test
    fun `cycle enums wrap across all states`() {
        // 系统开启自动旋转：竖屏先锁竖屏 -> 横屏 -> 恢复自动旋转；横屏先锁横屏 -> 恢复自动旋转
        assertEquals(
            ScreenOrientation.Portrait,
            ScreenOrientation.System.next(isCurrentlyLandscape = false, isSystemAutoRotateEnabled = true)
        )
        assertEquals(
            ScreenOrientation.Landscape,
            ScreenOrientation.Portrait.next(isCurrentlyLandscape = false, isSystemAutoRotateEnabled = true)
        )
        assertEquals(
            ScreenOrientation.System,
            ScreenOrientation.Landscape.next(isCurrentlyLandscape = true, isSystemAutoRotateEnabled = true)
        )
        assertEquals(
            ScreenOrientation.Landscape,
            ScreenOrientation.System.next(isCurrentlyLandscape = true, isSystemAutoRotateEnabled = true)
        )

        // 系统关闭自动旋转：从 System 直接切向另一方向，再点恢复 System
        assertEquals(
            ScreenOrientation.Landscape,
            ScreenOrientation.System.next(isCurrentlyLandscape = false, isSystemAutoRotateEnabled = false)
        )
        assertEquals(
            ScreenOrientation.System,
            ScreenOrientation.Landscape.next(isCurrentlyLandscape = true, isSystemAutoRotateEnabled = false)
        )
        assertEquals(
            ScreenOrientation.Portrait,
            ScreenOrientation.System.next(isCurrentlyLandscape = true, isSystemAutoRotateEnabled = false)
        )
        assertEquals(
            ScreenOrientation.System,
            ScreenOrientation.Portrait.next(isCurrentlyLandscape = false, isSystemAutoRotateEnabled = false)
        )

        assertEquals(WritingMode.Horizontal, WritingMode.Auto.next())
        assertEquals(WritingMode.VerticalRtl, WritingMode.Horizontal.next())
        assertEquals(WritingMode.Auto, WritingMode.VerticalRtl.next())

        assertEquals(ChineseConversionMode.ToSimplified, ChineseConversionMode.None.next())
        assertEquals(ChineseConversionMode.ToTraditional, ChineseConversionMode.ToSimplified.next())
        assertEquals(ChineseConversionMode.None, ChineseConversionMode.ToTraditional.next())
    }
}
