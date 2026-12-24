package com.dollchestra.aperire.ui.components.book

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.data.storage.ImageBackdropKind
import com.dollchestra.aperire.domain.book.BookIllustration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookImageViewerStateTest {

    @Test
    fun testInitialScaleAndPositionAreDefault() {
        val viewerState = GalleryViewerState()
        val pageState = viewerState.getPageState("image_0")

        assertEquals(GalleryPageState.DEFAULT_SCALE, pageState.scale, 0.0001f)
        assertEquals(0f, pageState.offsetX, 0.0001f)
        assertEquals(0f, pageState.offsetY, 0.0001f)
        assertFalse(pageState.isZoomed)
        assertFalse(viewerState.isCurrentPageZoomed)
        assertEquals(0, viewerState.currentPageIndex)
        assertEquals("", viewerState.currentPageKey)
    }

    @Test
    fun testDoubleTapTogglesZoomInAndZoomOut() {
        val pageState = GalleryPageState()
        val viewportSize = Size(1080f, 1920f)
        val centerTap = Offset(540f, 960f)

        val target1 = pageState.toggleDoubleTap(centerTap, viewportSize)
        assertEquals(GalleryPageState.DOUBLE_TAP_SCALE, target1.scale, 0.0001f)
        assertEquals(0f, target1.offsetX, 0.0001f)
        assertEquals(0f, target1.offsetY, 0.0001f)
        assertEquals(GalleryPageState.DOUBLE_TAP_SCALE, pageState.scale, 0.0001f)
        assertTrue(pageState.isZoomed)

        val target2 = pageState.toggleDoubleTap(centerTap, viewportSize)
        assertEquals(GalleryPageState.DEFAULT_SCALE, target2.scale, 0.0001f)
        assertEquals(0f, target2.offsetX, 0.0001f)
        assertEquals(0f, target2.offsetY, 0.0001f)
        assertEquals(GalleryPageState.DEFAULT_SCALE, pageState.scale, 0.0001f)
        assertFalse(pageState.isZoomed)
    }

    @Test
    fun testDoubleTapOffCenterCalculatesTargetWithinBounds() {
        val pageState = GalleryPageState()
        val viewportSize = Size(1000f, 2000f)
        val tapOffset = Offset(200f, 300f)

        val target = pageState.calculateDoubleTapTarget(tapOffset, viewportSize)
        assertEquals(2.5f, target.scale, 0.0001f)

        val maxOffsetX = (1000f * 1.5f) / 2f
        val maxOffsetY = (2000f * 1.5f) / 2f
        val expectedOffsetX = (500f - 200f) * 1.5f
        val expectedOffsetY = (1000f - 300f) * 1.5f

        assertEquals(expectedOffsetX, target.offsetX, 0.0001f)
        assertEquals(expectedOffsetY, target.offsetY, 0.0001f)
        assertTrue(target.offsetX in -maxOffsetX..maxOffsetX)
        assertTrue(target.offsetY in -maxOffsetY..maxOffsetY)

        val extremeTap = Offset(-500f, 5000f)
        val extremeTarget = pageState.calculateDoubleTapTarget(extremeTap, viewportSize)
        assertEquals(maxOffsetX, extremeTarget.offsetX, 0.0001f)
        assertEquals(-maxOffsetY, extremeTarget.offsetY, 0.0001f)
    }

    @Test
    fun testPageSwitchResetsOldPageTransformToDefault() {
        val viewerState = GalleryViewerState()
        viewerState.selectPage(0, "page_0")
        val page0 = viewerState.getPageState("page_0")
        page0.setTransform(newScale = 3.0f, newOffsetX = 120f, newOffsetY = -80f)

        assertTrue(viewerState.isCurrentPageZoomed)
        assertTrue(page0.isZoomed)
        assertEquals(3.0f, page0.scale, 0.0001f)

        viewerState.selectPage(1, "page_1")
        val page1 = viewerState.getPageState("page_1")

        assertEquals(1, viewerState.currentPageIndex)
        assertEquals("page_1", viewerState.currentPageKey)
        assertFalse(viewerState.isCurrentPageZoomed)
        assertFalse(page1.isZoomed)
        assertEquals(GalleryPageState.DEFAULT_SCALE, page1.scale, 0.0001f)

        assertEquals(GalleryPageState.DEFAULT_SCALE, page0.scale, 0.0001f)
        assertEquals(0f, page0.offsetX, 0.0001f)
        assertEquals(0f, page0.offsetY, 0.0001f)
        assertFalse(page0.isZoomed)
    }

    @Test
    fun testBoundaryTranslationClampingOnPan() {
        val pageState = GalleryPageState()
        val viewportSize = Size(1000f, 1000f)
        pageState.setTransform(2.0f, 0f, 0f)

        pageState.onGestureTransform(
            zoomChange = 1.0f,
            panChange = Offset(2000f, 2000f),
            centroid = Offset.Unspecified,
            viewportSize = viewportSize
        )
        assertEquals(500f, pageState.offsetX, 0.0001f)
        assertEquals(500f, pageState.offsetY, 0.0001f)

        pageState.onGestureTransform(
            zoomChange = 1.0f,
            panChange = Offset(-3000f, -3000f),
            centroid = Offset.Unspecified,
            viewportSize = viewportSize
        )
        assertEquals(-500f, pageState.offsetX, 0.0001f)
        assertEquals(-500f, pageState.offsetY, 0.0001f)
    }

    @Test
    fun testScaleClampingAndThresholdSnap() {
        val pageState = GalleryPageState()
        val viewportSize = Size(1000f, 1000f)

        pageState.onGestureTransform(
            zoomChange = 10.0f,
            panChange = Offset.Zero,
            centroid = Offset.Unspecified,
            viewportSize = viewportSize
        )
        assertEquals(GalleryPageState.MAX_SCALE, pageState.scale, 0.0001f)

        pageState.onGestureTransform(
            zoomChange = 0.05f,
            panChange = Offset.Zero,
            centroid = Offset.Unspecified,
            viewportSize = viewportSize
        )
        assertEquals(GalleryPageState.MIN_SCALE, pageState.scale, 0.0001f)

        pageState.setTransform(newScale = 1.015f, newOffsetX = 30f, newOffsetY = 40f)
        pageState.onGestureFinished()
        assertEquals(GalleryPageState.DEFAULT_SCALE, pageState.scale, 0.0001f)
        assertEquals(0f, pageState.offsetX, 0.0001f)
        assertEquals(0f, pageState.offsetY, 0.0001f)
        assertFalse(pageState.isZoomed)
    }

    @Test
    fun testResetAllOnGalleryDismiss() {
        val viewerState = GalleryViewerState()
        val p1 = viewerState.getPageState("img_a")
        val p2 = viewerState.getPageState("img_b")
        val p3 = viewerState.getPageState("img_c")

        p1.setTransform(2.0f, 50f, 50f)
        p2.setTransform(4.0f, -80f, 100f)
        p3.setTransform(1.5f, 20f, -10f)

        viewerState.selectPage(1, "img_b")
        assertTrue(viewerState.isCurrentPageZoomed)

        viewerState.resetAll()

        assertFalse(viewerState.isCurrentPageZoomed)
        assertEquals(GalleryPageState.DEFAULT_SCALE, p1.scale, 0.0001f)
        assertEquals(GalleryPageState.DEFAULT_SCALE, p2.scale, 0.0001f)
        assertEquals(GalleryPageState.DEFAULT_SCALE, p3.scale, 0.0001f)
        assertEquals(0f, p1.offsetX, 0.0001f)
        assertEquals(0f, p2.offsetX, 0.0001f)
        assertEquals(0f, p3.offsetX, 0.0001f)
    }

    @Test
    fun testSetTransformWithViewportClamping() {
        val pageState = GalleryPageState()
        val viewportSize = Size(600f, 800f)

        pageState.setTransform(
            newScale = 2.0f,
            newOffsetX = 500f,
            newOffsetY = -600f,
            viewportSize = viewportSize
        )

        assertEquals(2.0f, pageState.scale, 0.0001f)
        assertEquals(300f, pageState.offsetX, 0.0001f)
        assertEquals(-400f, pageState.offsetY, 0.0001f)
    }

    @Test
    fun testResolveGalleryItemsMatchesClickedUrlToBookIllustrations() {
        val illustrations = listOf(
            BookIllustration("OEBPS/Images/p1.jpg", 0, "序章", "图1", 800, 1200),
            BookIllustration("OEBPS/Images/p2.jpg", 1, "第一章", "图2", 800, 1200),
            BookIllustration("OEBPS/Images/p3.jpg", 2, "第二章", "图3", 800, 1200)
        )
        val preview = BookImagePreview(
            url = "https://reader.aperire.local/books/book-abc/OEBPS/Images/p2.jpg",
            alt = "图2",
            width = 800,
            height = 1200
        )

        val (items, initialIdx) = resolveGalleryItems(
            preview = preview,
            bookId = 1L,
            illustrations = illustrations,
            currentChapterIndex = 1,
            currentChapterTitle = "第一章"
        )
        assertEquals(3, items.size)
        assertEquals(1, initialIdx)
        assertEquals("第一章", items[initialIdx].chapterTitle)
        assertTrue(items[initialIdx].key.startsWith("1_"))
    }

    @Test
    fun testFilterBookGalleryIllustrationsDeduplicatesEmbeddedFirstChapterCover() {
        val illustrations = listOf(
            BookIllustration("OEBPS/Images/cover.jpg", 0, "封面", null, 800, 1200, blockIndex = 0),
            BookIllustration("OEBPS/Images/p1.jpg", 1, "第一章", "插画1", 1200, 800, blockIndex = 0)
        )

        val deduped = filterBookGalleryIllustrations(
            illustrations = illustrations,
            hasCover = true,
            isFirstChapterCover = true
        )
        assertEquals(1, deduped.size)
        assertEquals("OEBPS/Images/p1.jpg", deduped.first().path)

        val keptWhenNoCover = filterBookGalleryIllustrations(
            illustrations = illustrations,
            hasCover = false,
            isFirstChapterCover = true
        )
        assertEquals(2, keptWhenNoCover.size)
    }

    @Test
    fun testComputeCenteredImageRectFitsLandscapeAndPortrait() {
        val stage = IntSize(1080, 1920)
        val landscapeRect = computeCenteredImageRect(stage, aspectRatio = 2.0f)
        assertEquals(0f, landscapeRect.left, 0.01f)
        assertEquals(1080f, landscapeRect.width, 0.01f)
        assertEquals(540f, landscapeRect.height, 0.01f)
        assertEquals(690f, landscapeRect.top, 0.01f)

        val portraitRect = computeCenteredImageRect(stage, aspectRatio = 0.5f)
        assertEquals(0f, portraitRect.top, 0.01f)
        assertEquals(1920f, portraitRect.height, 0.01f)
        assertEquals(960f, portraitRect.width, 0.01f)
        assertEquals(60f, portraitRect.left, 0.01f)
    }

    @Test
    fun testResolveGalleryItemsAssignsStableCoverAnchorKeyRegardlessOfCoverPath() {
        val preview = BookImagePreview(url = BOOK_COVER_VIRTUAL_URL)
        val (itemsA, _) = resolveGalleryItems(
            preview = preview,
            bookId = 7L,
            illustrations = emptyList(),
            currentChapterIndex = 0,
            currentChapterTitle = "封面",
            coverPath = "covers/v1.jpg"
        )
        val (itemsB, _) = resolveGalleryItems(
            preview = preview,
            bookId = 7L,
            illustrations = emptyList(),
            currentChapterIndex = 0,
            currentChapterTitle = "封面",
            coverPath = "covers/v2.jpg"
        )
        assertEquals(bookCoverAnchorKey(7L), itemsA.first().anchorKey)
        assertEquals(itemsA.first().anchorKey, itemsB.first().anchorKey)
        assertTrue(itemsA.first().key != itemsB.first().key)
    }

    @Test
    fun testMorphingAnchorShapeInterpolatesExactSourceCornersToRectangle() {
        var progress = 0f
        val shape = MorphingAnchorShape(RoundedCornerShape(18.dp)) { progress }
        val density = Density(density = 2f)
        val size = Size(200f, 300f)

        val startOutline = shape.createOutline(size, LayoutDirection.Ltr, density)
        assertTrue(startOutline is Outline.Rounded)
        assertEquals(36f, (startOutline as Outline.Rounded).roundRect.topLeftCornerRadius.x, 0.01f)

        progress = 0.5f
        val midOutline = shape.createOutline(size, LayoutDirection.Ltr, density)
        assertTrue(midOutline is Outline.Rounded)
        assertEquals(9f, (midOutline as Outline.Rounded).roundRect.topLeftCornerRadius.x, 0.01f)

        progress = 1f
        val endOutline = shape.createOutline(size, LayoutDirection.Ltr, density)
        assertTrue(endOutline is Outline.Rectangle)
    }

    @Test
    fun testTransparentCanvasModeCycleForDarkAndLightInkImages() {
        assertEquals(
            TransparentCanvasMode.Paper,
            defaultTransparentCanvasMode(ImageBackdropKind.LightPaper)
        )
        assertEquals(
            TransparentCanvasMode.DarkInvert,
            nextTransparentCanvasMode(ImageBackdropKind.LightPaper, TransparentCanvasMode.Paper)
        )
        assertEquals(
            TransparentCanvasMode.Checkerboard,
            nextTransparentCanvasMode(ImageBackdropKind.LightPaper, TransparentCanvasMode.DarkInvert)
        )
        assertEquals(
            TransparentCanvasMode.Paper,
            nextTransparentCanvasMode(ImageBackdropKind.LightPaper, TransparentCanvasMode.Checkerboard)
        )

        assertEquals(
            TransparentCanvasMode.DarkMatte,
            defaultTransparentCanvasMode(ImageBackdropKind.DarkMatte)
        )
        assertEquals(
            TransparentCanvasMode.Paper,
            nextTransparentCanvasMode(ImageBackdropKind.DarkMatte, TransparentCanvasMode.DarkMatte)
        )
        assertEquals(
            TransparentCanvasMode.Checkerboard,
            nextTransparentCanvasMode(ImageBackdropKind.DarkMatte, TransparentCanvasMode.Paper)
        )
        assertEquals(
            TransparentCanvasMode.DarkMatte,
            nextTransparentCanvasMode(ImageBackdropKind.DarkMatte, TransparentCanvasMode.Checkerboard)
        )
        assertEquals(
            TransparentCanvasMode.DarkMatte,
            resolveEffectiveCanvasMode(ImageBackdropKind.DarkMatte, TransparentCanvasMode.DarkInvert)
        )
    }
}
