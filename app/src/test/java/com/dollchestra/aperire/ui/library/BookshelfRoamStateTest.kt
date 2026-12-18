package com.dollchestra.aperire.ui.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.RoamWorldBounds
import com.dollchestra.aperire.domain.library.createRoamSpatialField
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class BookshelfRoamStateTest {

    @Test
    fun computeRoamZoomTransform_keepsWorldPointUnderFocalCentroidAnchored() {
        val worldUnitPx = 200f
        val startCam = Offset(2.66f, 2.64f)
        val startZoom = 1.0f
        val focal = Offset(140f, -90f)

        val worldAtFocalBefore = Offset(
            x = startCam.x + focal.x / (worldUnitPx * startZoom),
            y = startCam.y + focal.y / (worldUnitPx * startZoom),
        )

        val result = computeRoamZoomTransform(
            currentZoom = startZoom,
            currentCameraWorldOffset = startCam,
            zoomChange = 1.4f,
            previousFocalFromCenterPx = focal,
            currentFocalFromCenterPx = focal,
            worldUnitPx = worldUnitPx,
        )

        assertEquals(1.4f, result.nextZoom, 1e-4f)
        assertFalse(result.crossedBoundary)
        val worldAtFocalAfter = Offset(
            x = result.nextCameraWorldOffset.x + focal.x / (worldUnitPx * result.nextZoom),
            y = result.nextCameraWorldOffset.y + focal.y / (worldUnitPx * result.nextZoom),
        )
        assertEquals(worldAtFocalBefore.x, worldAtFocalAfter.x, 1e-4f)
        assertEquals(worldAtFocalBefore.y, worldAtFocalAfter.y, 1e-4f)
    }

    @Test
    fun computeRoamZoomTransform_combinesPinchZoomAndCentroidPanWithoutDrift() {
        val worldUnitPx = 250f
        val startCam = Offset(3.0f, 4.0f)
        val startZoom = 1.2f
        val prevFocal = Offset(-80f, 120f)
        val currFocal = Offset(-30f, 95f)

        val worldUnderPrevFocal = Offset(
            x = startCam.x + prevFocal.x / (worldUnitPx * startZoom),
            y = startCam.y + prevFocal.y / (worldUnitPx * startZoom),
        )

        val result = computeRoamZoomTransform(
            currentZoom = startZoom,
            currentCameraWorldOffset = startCam,
            zoomChange = 0.75f,
            previousFocalFromCenterPx = prevFocal,
            currentFocalFromCenterPx = currFocal,
            worldUnitPx = worldUnitPx,
        )

        assertEquals(0.9f, result.nextZoom, 1e-4f)
        val worldUnderCurrFocal = Offset(
            x = result.nextCameraWorldOffset.x + currFocal.x / (worldUnitPx * result.nextZoom),
            y = result.nextCameraWorldOffset.y + currFocal.y / (worldUnitPx * result.nextZoom),
        )
        assertEquals(worldUnderPrevFocal.x, worldUnderCurrFocal.x, 1e-4f)
        assertEquals(worldUnderPrevFocal.y, worldUnderCurrFocal.y, 1e-4f)
    }

    @Test
    fun computeRoamZoomTransform_appliesOverscrollDampingClampsAndCrossesBoundaryOnce() {
        val overMax = computeRoamZoomTransform(
            currentZoom = ROAM_MAX_ZOOM,
            currentCameraWorldOffset = Offset.Zero,
            zoomChange = 1.5f,
            previousFocalFromCenterPx = Offset.Zero,
            currentFocalFromCenterPx = Offset.Zero,
            worldUnitPx = 200f,
        )
        assertTrue(overMax.crossedBoundary)
        assertTrue(overMax.nextZoom > ROAM_MAX_ZOOM)
        assertTrue(overMax.nextZoom <= ROAM_OVERSCROLL_MAX_ZOOM)

        val furtherOverMax = computeRoamZoomTransform(
            currentZoom = overMax.nextZoom,
            currentCameraWorldOffset = Offset.Zero,
            zoomChange = 3.0f,
            previousFocalFromCenterPx = Offset.Zero,
            currentFocalFromCenterPx = Offset.Zero,
            worldUnitPx = 200f,
        )
        assertFalse(furtherOverMax.crossedBoundary)
        assertEquals(ROAM_OVERSCROLL_MAX_ZOOM, furtherOverMax.nextZoom, 1e-4f)

        val underMin = computeRoamZoomTransform(
            currentZoom = ROAM_MIN_ZOOM,
            currentCameraWorldOffset = Offset.Zero,
            zoomChange = 0.5f,
            previousFocalFromCenterPx = Offset.Zero,
            currentFocalFromCenterPx = Offset.Zero,
            worldUnitPx = 200f,
        )
        assertTrue(underMin.crossedBoundary)
        assertTrue(underMin.nextZoom < ROAM_MIN_ZOOM)
        assertTrue(underMin.nextZoom >= ROAM_OVERSCROLL_MIN_ZOOM)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun roamState_onPanDeltaScalesWorldDisplacementByActiveZoom() = runTest(UnconfinedTestDispatcher()) {
        val state = BookshelfRoamState(scope = this)
        val initialCam = state.cameraWorldOffset.value

        state.onZoomAndPan(
            zoomChange = 0.6f,
            previousFocalFromCenterPx = Offset.Zero,
            currentFocalFromCenterPx = Offset.Zero,
            worldUnitPx = 200f,
        )
        assertEquals(0.6f, state.cameraZoom.value, 1e-4f)

        state.onPanDelta(deltaPx = Offset(120f, -60f), worldUnitPx = 200f)
        // Effective world unit = 200 * 0.6 = 120px -> delta (-1.0, +0.5) world units.
        assertEquals(initialCam.x - 1.0f, state.cameraWorldOffset.value.x, 1e-3f)
        assertEquals(initialCam.y + 0.5f, state.cameraWorldOffset.value.y, 1e-3f)
    }

    @Test
    fun quantizedZoomBucket_expandsVisibleSlotsWhenZoomedOutAndNeverExceedsCurrentZoom() {
        val books = List(24) { idx ->
            Book(
                id = (idx + 1).toLong(),
                bookUuid = "roam-test-${idx + 1}",
                title = "Book ${idx + 1}",
            )
        }
        val field = createRoamSpatialField(books = books, seed = 17L)
        val cam = Offset(2.66f, 2.64f)
        val viewport = IntSize(1080, 2400)
        val worldUnitPx = 312f

        for (zoom in listOf(ROAM_OVERSCROLL_MIN_ZOOM, ROAM_MIN_ZOOM, 0.78f, 1.0f, 1.45f, ROAM_MAX_ZOOM)) {
            val chunk = quantizeRoamViewportChunk(cam, zoom)
            val bucketMin = resolveChunkBucketMinZoom(chunk.qz)
            assertTrue("Bucket min zoom $bucketMin must not exceed active zoom $zoom", bucketMin <= zoom + 1e-5f)
        }

        val defaultSlots = queryChunkVisibleSlots(
            spatialField = field,
            chunk = quantizeRoamViewportChunk(cam, 1.0f),
            viewportSize = viewport,
            worldUnitPx = worldUnitPx,
        )
        val zoomedOutSlots = queryChunkVisibleSlots(
            spatialField = field,
            chunk = quantizeRoamViewportChunk(cam, ROAM_MIN_ZOOM),
            viewportSize = viewport,
            worldUnitPx = worldUnitPx,
        )
        val zoomedInSlots = queryChunkVisibleSlots(
            spatialField = field,
            chunk = quantizeRoamViewportChunk(cam, ROAM_MAX_ZOOM),
            viewportSize = viewport,
            worldUnitPx = worldUnitPx,
        )

        assertTrue(
            "Zoomed-out query (${zoomedOutSlots.size}) must yield more slots than 1x (${defaultSlots.size})",
            zoomedOutSlots.size > defaultSlots.size,
        )
        assertTrue(
            "Zoomed-in query (${zoomedInSlots.size}) should yield fewer slots than 1x (${defaultSlots.size})",
            zoomedInSlots.size < defaultSlots.size,
        )
    }

    @Test
    fun resolveRoamFlingParams_preservesHighVelocityFlicksAndScalesThresholdsWithZoom() {
        val worldUnitPx = 300f

        assertNull(
            resolveRoamFlingParams(
                velocityPxPerSec = Offset(30f, 20f),
                worldUnitPx = worldUnitPx,
                zoom = 1f,
            ),
        )

        val fastFlick = resolveRoamFlingParams(
            velocityPxPerSec = Offset(-12_000f, -6_000f),
            worldUnitPx = worldUnitPx,
            zoom = 1f,
        )
        assertNotNull(fastFlick)
        val fastSpeed = hypot(fastFlick!!.initialWorldVelocity.x, fastFlick.initialWorldVelocity.y)
        assertTrue("High-speed flick ($fastSpeed world/s) should not be crushed below 40 world/s", fastSpeed > 40f)
        assertTrue("Friction multiplier should deliver long-tail glide", fastFlick.frictionMultiplier < 1f)
        assertTrue(
            "Dock reveal threshold must stay above stop threshold so dock joins tail smoothly",
            fastFlick.dockRevealWorldSpeedThreshold > fastFlick.stopWorldSpeedThreshold,
        )

        val zoomedOut = resolveRoamFlingParams(
            velocityPxPerSec = Offset(-3_000f, 0f),
            worldUnitPx = worldUnitPx,
            zoom = ROAM_MIN_ZOOM,
        )!!
        val zoomedIn = resolveRoamFlingParams(
            velocityPxPerSec = Offset(-3_000f, 0f),
            worldUnitPx = worldUnitPx,
            zoom = ROAM_MAX_ZOOM,
        )!!
        assertEquals(
            zoomedOut.stopWorldSpeedThreshold * ROAM_MIN_ZOOM,
            zoomedIn.stopWorldSpeedThreshold * ROAM_MAX_ZOOM,
            1e-4f,
        )
        assertEquals(
            zoomedOut.dockRevealWorldSpeedThreshold * ROAM_MIN_ZOOM,
            zoomedIn.dockRevealWorldSpeedThreshold * ROAM_MAX_ZOOM,
            1e-4f,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun roamState_slowReleaseRestoresDockImmediatelyWithoutArtificialDelay() = runTest(UnconfinedTestDispatcher()) {
        val state = BookshelfRoamState(scope = this)
        state.onDragStarted()
        assertTrue(state.isDockHidden)

        state.onDragEnded(velocityPxPerSec = Offset.Zero, worldUnitPx = 300f)
        assertFalse(state.isDockHidden)
    }

    @Test
    fun resolveRoamCameraBounds_centersCompactContentBetweenInsetsAndClampsLargeContentToEdges() {
        val metrics = RoamViewportMetrics(
            viewportSize = IntSize(1000, 2000),
            worldUnitPx = 200f,
            topInsetPx = 200f,
            bottomInsetPx = 100f,
        )

        val compactBounds = RoamWorldBounds(minX = 2f, minY = 2f, maxX = 4f, maxY = 4f)
        val compactCam = resolveRoamCameraBounds(compactBounds, metrics, zoom = 1f)!!
        assertEquals(3f, compactCam.minX, 1e-4f)
        assertEquals(3f, compactCam.maxX, 1e-4f)
        // centerY = 3.0; (bottomInsetWorld - topInsetWorld) / 2 = (0.5 - 1.0) / 2 = -0.25 -> 2.75
        assertEquals(2.75f, compactCam.minY, 1e-4f)
        assertEquals(2.75f, compactCam.maxY, 1e-4f)

        val largeBounds = RoamWorldBounds(minX = -10f, minY = -12f, maxX = 10f, maxY = 12f)
        val largeCam = resolveRoamCameraBounds(largeBounds, metrics, zoom = 1f)!!
        assertTrue("Large finite canvas should permit horizontal panning", largeCam.minX < largeCam.maxX)
        assertTrue("Large finite canvas should permit vertical panning", largeCam.minY < largeCam.maxY)
        assertTrue(
            "Top inset should shift minY upward so topmost covers clear the top bar",
            largeCam.minY < (-12f - 0.45f) + 5f,
        )
        assertTrue(
            "Bottom inset should shift maxY downward so bottommost covers clear the dock",
            largeCam.maxY > (12f + 0.45f) - 5f,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun roamState_finiteBoundsDampOverscrollAndReconcileOutOfBoundsCamera() = runTest(UnconfinedTestDispatcher()) {
        val state = BookshelfRoamState(scope = this)
        val worldBounds = RoamWorldBounds(minX = 0f, minY = 0f, maxX = 6f, maxY = 6f)
        val metrics = RoamViewportMetrics(
            viewportSize = IntSize(800, 1200),
            worldUnitPx = 200f,
        )
        val expectedBounds = resolveRoamCameraBounds(worldBounds, metrics, zoom = 1f)!!

        // Far outside camera from infinite roaming reconciles back inside finite bounds.
        state.onPanDelta(deltaPx = Offset(-20_000f, -20_000f), worldUnitPx = 200f)
        assertTrue(expectedBounds.isOutOfBounds(state.cameraWorldOffset.value))

        state.reconcileCameraBounds(worldBounds, metrics, animate = false)
        assertFalse(expectedBounds.isOutOfBounds(state.cameraWorldOffset.value))

        // Dragging further past finite edge applies rubber-band damping and caps overscroll.
        val before = state.cameraWorldOffset.value
        state.onPanDelta(
            deltaPx = Offset(-4_000f, 0f),
            worldUnitPx = 200f,
            worldBounds = worldBounds,
            viewportMetrics = metrics,
        )
        val after = state.cameraWorldOffset.value
        assertTrue("Overscroll should still give tactile feedback beyond edge", after.x > expectedBounds.maxX)
        assertTrue("Overscroll must be damped far below raw 20-world drag", after.x - before.x < 1.5f)
    }
}
