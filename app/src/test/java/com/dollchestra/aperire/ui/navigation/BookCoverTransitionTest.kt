package com.dollchestra.aperire.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.SkeuomorphicBookShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookCoverTransitionTest {

    private val density = Density(density = 3f)
    private val sourceSize = Size(width = 300f, height = 424f)
    private val layerSize = Size(width = 1200f, height = 1696f)

    @Test
    fun `progress 0 preserves exact visual corner radius under non-uniform layer scale`() {
        val scaleX = 0.29f
        val scaleY = 0.25f
        val shape = resolveScaledCoverCornerShape(
            baseShape = FlatBookShape,
            sourceSize = sourceSize,
            density = density,
            expandProgress = 0f,
            scaleX = scaleX,
            scaleY = scaleY,
        )
        assertNotNull(shape)
        val outline = shape!!.createOutline(layerSize, LayoutDirection.Ltr, density) as Outline.Rounded
        val expectedVisualPx = with(density) { 6.dp.toPx() }

        assertEquals(expectedVisualPx, outline.roundRect.topLeftCornerRadius.x * scaleX, 0.01f)
        assertEquals(expectedVisualPx, outline.roundRect.topLeftCornerRadius.y * scaleY, 0.01f)
        assertEquals(expectedVisualPx, outline.roundRect.bottomRightCornerRadius.x * scaleX, 0.01f)
        assertEquals(expectedVisualPx, outline.roundRect.bottomRightCornerRadius.y * scaleY, 0.01f)
    }

    @Test
    fun `visual corner radius decreases monotonically from 0 to 1 without jump`() {
        val expectedStartPx = with(density) { 6.dp.toPx() }
        var previousVisualPx = Float.MAX_VALUE
        val steps = 100

        for (step in 0..steps) {
            val progress = step / steps.toFloat()
            val scale = 0.25f + 0.75f * progress
            val shape = resolveScaledCoverCornerShape(
                baseShape = FlatBookShape,
                sourceSize = sourceSize,
                density = density,
                expandProgress = progress,
                scaleX = scale,
                scaleY = scale,
            )
            val visualPx = if (shape == null) {
                0f
            } else {
                val outline = shape.createOutline(layerSize, LayoutDirection.Ltr, density) as Outline.Rounded
                outline.roundRect.topLeftCornerRadius.x * scale
            }
            if (step == 0) {
                assertEquals(expectedStartPx, visualPx, 0.01f)
            }
            assertTrue(
                "Expected monotonic decrease at progress=$progress ($visualPx > $previousVisualPx)",
                visualPx <= previousVisualPx + 0.001f,
            )
            if (step > 0) {
                assertTrue(
                    "Unexpected radius jump at progress=$progress: $previousVisualPx -> $visualPx",
                    previousVisualPx - visualPx <= expectedStartPx * 0.05f,
                )
            }
            previousVisualPx = visualPx
        }
        assertEquals(0f, previousVisualPx, 0.001f)
    }

    @Test
    fun `progress at or above 1 releases clip cleanly and below 0 clamps to full radius`() {
        assertNull(
            resolveScaledCoverCornerShape(
                baseShape = FlatBookShape,
                sourceSize = sourceSize,
                density = density,
                expandProgress = 1f,
                scaleX = 1f,
                scaleY = 1f,
            )
        )
        assertNull(
            resolveScaledCoverCornerShape(
                baseShape = FlatBookShape,
                sourceSize = sourceSize,
                density = density,
                expandProgress = 1.02f,
                scaleX = 1.02f,
                scaleY = 1.02f,
            )
        )

        val underflowShape = resolveScaledCoverCornerShape(
            baseShape = FlatBookShape,
            sourceSize = sourceSize,
            density = density,
            expandProgress = -0.05f,
            scaleX = 0.25f,
            scaleY = 0.25f,
        )
        assertNotNull(underflowShape)
        val expectedVisualPx = with(density) { 6.dp.toPx() }
        assertEquals(expectedVisualPx, underflowShape!!.topStartX * 0.25f, 0.01f)
    }

    @Test
    fun `skeuomorphic shape respects RTL corner mirroring`() {
        val scale = 0.25f
        val shape = resolveScaledCoverCornerShape(
            baseShape = SkeuomorphicBookShape,
            sourceSize = sourceSize,
            density = density,
            expandProgress = 0f,
            scaleX = scale,
            scaleY = scale,
        )
        assertNotNull(shape)
        val ltrOutline = shape!!.createOutline(layerSize, LayoutDirection.Ltr, density) as Outline.Rounded
        val rtlOutline = shape.createOutline(layerSize, LayoutDirection.Rtl, density) as Outline.Rounded

        val spinePx = with(density) { 2.dp.toPx() }
        val foreEdgePx = with(density) { 3.dp.toPx() }

        assertEquals(spinePx, ltrOutline.roundRect.topLeftCornerRadius.x * scale, 0.01f)
        assertEquals(foreEdgePx, ltrOutline.roundRect.topRightCornerRadius.x * scale, 0.01f)
        assertEquals(foreEdgePx, rtlOutline.roundRect.topLeftCornerRadius.x * scale, 0.01f)
        assertEquals(spinePx, rtlOutline.roundRect.topRightCornerRadius.x * scale, 0.01f)
    }

    @Test
    fun `uniform scale on flat shape keeps circular corners for hardware round rect path`() {
        val shape = resolveScaledCoverCornerShape(
            baseShape = FlatBookShape,
            sourceSize = sourceSize,
            density = density,
            expandProgress = 0.3f,
            scaleX = 0.5f,
            scaleY = 0.5f,
        )
        assertNotNull(shape)
        val outline = shape!!.createOutline(layerSize, LayoutDirection.Ltr, density) as Outline.Rounded
        assertEquals(outline.roundRect.topLeftCornerRadius.x, outline.roundRect.topLeftCornerRadius.y, 0f)
    }

    @Test
    fun `content compensation matches Crop at source and converges to Fit at target`() {
        // 1:1 正方形封面在 300x424 书架卡片中应以等比覆盖高度裁切左右，落位 1080x1080 后完全归 1。
        val atSource = computeCoverContentCompensation(
            frameWidth = 300f,
            frameHeight = 424f,
            targetWidth = 1080f,
            targetHeight = 1080f,
        )
        val totalScaleX = (300f / 1080f) * atSource.scaleX
        val totalScaleY = (424f / 1080f) * atSource.scaleY
        assertEquals(totalScaleX, totalScaleY, 0.0001f)
        assertEquals(424f / 1080f, totalScaleX, 0.0001f)
        assertTrue(atSource.needsViewportClip)

        val atTarget = computeCoverContentCompensation(
            frameWidth = 1080f,
            frameHeight = 1080f,
            targetWidth = 1080f,
            targetHeight = 1080f,
        )
        assertEquals(1f, atTarget.scaleX, 0.0001f)
        assertEquals(1f, atTarget.scaleY, 0.0001f)
        assertFalse(atTarget.needsViewportClip)
    }

    @Test
    fun `no overshoot velocity clamp caps high fling speed near boundary without altering safe velocity`() {
        // stiffness = 1600 -> omega = 40; distance = -0.05 -> safe max toward 0 is -2.0.
        assertEquals(-2f, clampNoOvershootVelocity(start = 0.05f, target = 0f, velocity = -6f, stiffness = 1600f), 0.001f)
        assertEquals(-1.2f, clampNoOvershootVelocity(start = 0.05f, target = 0f, velocity = -1.2f, stiffness = 1600f), 0.001f)
        // 向目标外侧运动的速度无需截断，允许弹簧自然回拉。
        assertEquals(3f, clampNoOvershootVelocity(start = 0.05f, target = 0f, velocity = 3f, stiffness = 1600f), 0.001f)
        // 开书方向同理。
        assertEquals(4f, clampNoOvershootVelocity(start = 0.90f, target = 1f, velocity = 10f, stiffness = 1600f), 0.001f)
    }

    @Test
    fun `book open 3D keeps the reader inside the moving page and clears all shadows at fullscreen`() {
        val sourceRect = Rect(left = 60f, top = 240f, right = 360f, bottom = 680f)
        val source = CoverFlightSource(sourceRect)
        val stageSize = IntSize(width = 1080, height = 2400)

        val closed = computeBookOpen3DFrame(expandProgress = 0f, source = source, stageSize = stageSize)
        assertEquals(sourceRect.left, closed.left, 0.01f)
        assertEquals(sourceRect.width, closed.width, 0.01f)
        assertEquals(0f, closed.rotationY, 0.01f)
        assertFalse(closed.isBackFace)
        assertEquals(1f, closed.coverLeafAlpha, 0.01f)
        assertEquals(0f, closed.scrimAlpha, 0f)
        assertEquals(0f, closed.castShadowAlpha, 0f)

        val mid = computeBookOpen3DFrame(expandProgress = 0.5f, source = source, stageSize = stageSize)
        assertEquals(30f, mid.left, 0.01f)
        assertEquals(120f, mid.top, 0.01f)
        assertEquals(690f, mid.width, 0.01f)
        assertEquals(1420f, mid.height, 0.01f)
        assertTrue(mid.rotationY < 0f)
        assertTrue(mid.castShadowAlpha > 0f)
        assertTrue(mid.scrimAlpha > 0f)

        val opened = computeBookOpen3DFrame(expandProgress = 1f, source = source, stageSize = stageSize)
        assertEquals(0f, opened.left, 0.01f)
        assertEquals(stageSize.width.toFloat(), opened.width, 0.01f)
        assertEquals(stageSize.height.toFloat(), opened.height, 0.01f)
        assertTrue(opened.isBackFace)
        assertEquals(0f, opened.coverLeafAlpha, 0.01f)
        assertEquals(0f, opened.top, 0f)
        assertEquals(0f, opened.scrimAlpha, 0f)
        assertEquals(0f, opened.castShadowAlpha, 0f)
        assertEquals(0f, opened.spineAlpha, 0f)

        val nearOpen = computeBookOpen3DFrame(0.999f, source, stageSize)
        assertTrue(nearOpen.scrimAlpha < 0.01f)
        assertTrue(nearOpen.spineAlpha < 0.01f)
        assertTrue(nearOpen.coverLeafAlpha < 0.01f)
    }

    @Test
    fun `roam keeps the tilted sprite pivot while its page edges recede into the reader`() {
        val stage = IntSize(1080, 2400)
        val source = CoverFlightSource(
            rect = Rect(40f, 120f, 490f, 756f),
            hasPageBlock = true,
            rotationZ = -3f,
            sprite = CoverFlightSprite(IntSize(300, 424), IntSize(291, 415), image = null),
        )
        val closed = computeBookOpen3DFrame(0f, source, stage)
        assertEquals(source.rect, closed.bookBounds)
        assertEquals(-3f, closed.rotationZ, 0f)
        assertEquals(436.5f, closed.width, 0.001f)
        assertEquals(622.5f, closed.height, 0.001f)

        var lastTilt = closed.rotationZ
        for (step in 1..100) {
            val progress = step / 100f
            val frame = computeBookOpen3DFrame(progress, source, stage)
            assertTrue(frame.rotationZ in lastTilt..0f)
            lastTilt = frame.rotationZ
            assertEquals(13.5f * (1f - progress), frame.bookBounds.width - frame.width, 0.001f)
            assertEquals(13.5f * (1f - progress), frame.bookBounds.height - frame.height, 0.001f)
        }
        assertEquals(0f, lastTilt, 0f)
    }

    @Test
    fun `inner sheets separate behind the cover and settle in order at the spine`() {
        val source = CoverFlightSource(Rect(50f, 200f, 350f, 640f))
        val stage = IntSize(1080, 2400)
        val sheets = 0 until BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS
        for (step in 0..100) {
            val frame = computeBookOpen3DFrame(step / 100f, source, stage)
            var previousTop = 0f
            var previousBottom = 0f
            for (index in sheets) {
                val curl = computeBookSheetCurl(frame, index)
                val top = curl.edgeXAt(0f).coerceAtLeast(0f)
                val bottom = curl.edgeXAt(frame.height).coerceAtLeast(0f)
                assertTrue(top >= previousTop - 0.001f && bottom >= previousBottom - 0.001f)
                when (step) {
                    0 -> assertEquals(frame.width, top, 0.001f)
                    60 -> {
                        assertTrue(curl.radius > 0f && top > bottom)
                        assertTrue(bottom > previousBottom && top < frame.width)
                    }
                    100 -> assertEquals(0f, top, 0f)
                }
                previousTop = top
                previousBottom = bottom
            }
        }
    }

    @Test
    fun `crop compensation preserves original cover aspect ratio across stretched fullscreen frame`() {
        val imageAspect = 0.68f
        val comp = computeCoverCropCompensation(
            frameWidth = 1080f,
            frameHeight = 2400f,
            imageAspectRatio = imageAspect,
        )
        val renderedAspect = (1080f * comp.scaleX) / (2400f * comp.scaleY)
        assertEquals(imageAspect, renderedAspect, 0.001f)
        assertEquals(1f, comp.scaleY, 0.0001f)
        assertTrue(comp.scaleX > 1f)
    }
}
