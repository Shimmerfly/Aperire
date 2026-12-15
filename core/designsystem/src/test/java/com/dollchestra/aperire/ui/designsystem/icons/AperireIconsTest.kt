package com.dollchestra.aperire.ui.designsystem.icons

import androidx.compose.ui.graphics.vector.ImageVector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireIconsTest {

    @Test
    fun allGeneratedIconsBuildAndCacheCleanly() {
        val getters = AperireIcons::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == ImageVector::class.java }

        assertTrue("Expected generated AperireIcons getters", getters.size >= 150)

        for (getter in getters) {
            val first = getter.invoke(AperireIcons) as ImageVector
            val second = getter.invoke(AperireIcons) as ImageVector
            assertSame("Icon ${getter.name} should return cached instance", first, second)
            assertEquals(960f, first.viewportWidth)
            assertEquals(960f, first.viewportHeight)
            assertTrue("Icon ${getter.name} should have vector nodes", first.root.size > 0)
        }
    }

    @Test
    fun autoMirroredIconsPreserveAutoMirrorFlag() {
        val mirrored = listOf(
            AperireIcons.ArrowBack,
            AperireIcons.ArrowForward,
            AperireIcons.Article,
            AperireIcons.Checklist,
            AperireIcons.FormatAlignLeft,
            AperireIcons.KeyboardArrowLeft,
            AperireIcons.KeyboardArrowRight,
            AperireIcons.LibraryBooks,
            AperireIcons.Login,
            AperireIcons.Logout,
            AperireIcons.MenuBook,
            AperireIcons.OpenInNew,
            AperireIcons.Output,
            AperireIcons.Sort,
            AperireIcons.Toc,
            AperireIcons.Undo,
            AperireIcons.ViewList,
            AperireIcons.VolumeUp,
        )
        for (icon in mirrored) {
            assertTrue("${icon.name} must enable autoMirror", icon.autoMirror)
        }
    }
}
