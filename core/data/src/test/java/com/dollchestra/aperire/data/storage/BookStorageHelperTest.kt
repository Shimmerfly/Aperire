package com.dollchestra.aperire.data.storage

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.ParcelFileDescriptor
import android.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class BookStorageHelperTest {

    @Test
    fun calculateFastFingerprint_fileAndParcelFileDescriptorProduceIdenticalHash() {
        val file = File.createTempFile("test_fingerprint_", ".dat").apply { deleteOnExit() }
        file.writeBytes(ByteArray(1024) { it.toByte() })

        val hashFromFile = BookStorageHelper.calculateFastFingerprint(file)
        val hashFromPfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            BookStorageHelper.calculateFastFingerprint(it)
        }

        assertEquals(32, hashFromFile.length)
        assertEquals(hashFromFile, hashFromPfd)
    }

    @Test
    fun calculateFastFingerprint_detectsTailModificationBetween64KBAnd128KB() {
        val size = 100 * 1024
        val bytesA = ByteArray(size) { (it % 256).toByte() }
        val bytesB = bytesA.copyOf()
        bytesB[90 * 1024] = (bytesB[90 * 1024] + 1).toByte()

        val fileA = File.createTempFile("test_fingerprint_a_", ".dat").apply { deleteOnExit() }
        val fileB = File.createTempFile("test_fingerprint_b_", ".dat").apply { deleteOnExit() }
        fileA.writeBytes(bytesA)
        fileB.writeBytes(bytesB)

        val hashA = BookStorageHelper.calculateFastFingerprint(fileA)
        val hashB = BookStorageHelper.calculateFastFingerprint(fileB)

        assertNotEquals(hashA, hashB)
    }

    @Test
    fun isSandboxBook_distinguishesSandboxPathsAndContentUris() {
        assertTrue(BookStorageHelper.isSandboxBook("/data/user/0/com.dollchestra.aperire/files/books/book.epub"))
        assertTrue(BookStorageHelper.isSandboxBook("books/book.epub"))
        assertFalse(BookStorageHelper.isSandboxBook("content://com.android.externalstorage.documents/document/primary%3ABooks%2Fbook.epub"))
    }

    @Test
    fun decodeSampledBitmap_zeroOrNegativeDimensions_returnsNullWithoutInvokingDecoder() {
        val dummyFile = File("dummy.jpg")
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 0, 100))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 100, 0))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, -10, 100))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 100, -10))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 0, 0))
    }

    @Test
    fun resolveCoverPathByHash_usesUnifiedCoversDirectoryAndContentHash() {
        val context = RuntimeEnvironment.getApplication()
        val hash = BookStorageHelper.computeCoverHash(MINIMAL_1X1_VP8_WEBP)
        assertEquals(16, hash.length)
        assertEquals("covers/$hash.webp", BookStorageHelper.resolveCoverRelativePathByHash(hash))
        val resolved = BookStorageHelper.resolveCoverFileByHash(context, hash)
        assertEquals(File(context.filesDir, "covers/$hash.webp"), resolved)

        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val stagingA = File(coversDir, "staging_a.webp.tmp").apply { writeBytes(MINIMAL_1X1_VP8_WEBP) }
        val committedA = BookStorageHelper.commitContentAddressedCover(context, stagingA)
        assertEquals(hash to "covers/$hash.webp", committedA)
        assertTrue(resolved.isFile)
        assertFalse(stagingA.exists())

        val stagingB = File(coversDir, "staging_b.webp.tmp").apply { writeBytes(MINIMAL_1X1_VP8_WEBP) }
        val committedB = BookStorageHelper.commitContentAddressedCover(context, stagingB)
        assertEquals(committedA, committedB)
        assertFalse(stagingB.exists())

        val backupWebp = BookStorageHelper.encodeBackupCoverWebp(resolved)
        assertNotNull(backupWebp)
        assertArrayEquals(MINIMAL_1X1_VP8_WEBP, backupWebp)

        resolved.delete()
    }

    @Test
    fun writeNormalizedCover_downscalesOversizedImageToWebpAndPreservesSmallImage() = withTempDir("cover-normalize-test") { tempDir ->
        val largePngBytes = createSolidImageBytes(1200, 1800, Color.rgb(40, 120, 200), Bitmap.CompressFormat.PNG)
        val normalizedLarge = File(tempDir, "large.webp")
        BookStorageHelper.writeNormalizedCover(
            rawBytes = largePngBytes,
            outputFile = normalizedLarge,
            maxDimensionPx = 600
        )
        assertTrue(normalizedLarge.isFile && normalizedLarge.length() > 0L)
        val decodedLarge = BookStorageHelper.decodeSampledBitmap(
            bytes = normalizedLarge.readBytes(),
            reqWidth = 1000,
            reqHeight = 1000,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(decodedLarge)
        assertEquals(400, decodedLarge!!.width)
        assertEquals(600, decodedLarge.height)

        val smallPngBytes = createSolidImageBytes(240, 360, Color.argb(128, 20, 80, 160), Bitmap.CompressFormat.PNG)
        val normalizedSmall = File(tempDir, "small.webp")
        BookStorageHelper.writeNormalizedCover(
            rawBytes = smallPngBytes,
            outputFile = normalizedSmall,
            maxDimensionPx = 600
        )
        val decodedSmall = BookStorageHelper.decodeSampledBitmap(
            bytes = normalizedSmall.readBytes(),
            reqWidth = 1000,
            reqHeight = 1000,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(decodedSmall)
        assertEquals(240, decodedSmall!!.width)
        assertEquals(360, decodedSmall.height)
        assertFalse(decodedSmall.hasAlpha())
    }

    @Test
    fun writeNormalizedCover_passesThroughSimpleOpaqueLossyWebpWithinBounds() = withTempDir("cover-webp-passthrough") { tempDir ->
        val output = File(tempDir, "passthrough.webp")
        BookStorageHelper.writeNormalizedCover(
            rawBytes = MINIMAL_1X1_VP8_WEBP,
            outputFile = output,
            maxDimensionPx = 1000
        )
        assertArrayEquals(MINIMAL_1X1_VP8_WEBP, output.readBytes())
    }

    @Test
    fun decodeSampledBitmap_scalesProportionallyToFitWithoutUpscaling() = withTempDir("cover-decode-fit") { tempDir ->
        val imageFile = File(tempDir, "sample.webp")
        val bytes = createSolidImageBytes(800, 1200, Color.rgb(60, 140, 90), Bitmap.CompressFormat.PNG)
        BookStorageHelper.writeNormalizedCover(bytes, imageFile, maxDimensionPx = 2048)

        val fitted = BookStorageHelper.decodeSampledBitmap(
            file = imageFile,
            reqWidth = 400,
            reqHeight = 1000,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
            mutable = true
        )
        assertNotNull(fitted)
        assertEquals(400, fitted!!.width)
        assertEquals(600, fitted.height)
        assertTrue(fitted.isMutable)

        val notUpscaled = BookStorageHelper.decodeSampledBitmap(
            file = imageFile,
            reqWidth = 2000,
            reqHeight = 2000,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(notUpscaled)
        assertEquals(800, notUpscaled!!.width)
        assertEquals(1200, notUpscaled.height)
    }

    @Test
    fun decodeSampledBitmap_fillModeCoversShortEdgeForCropAndCapsExtremeAspectRatios() {
        // 横图（1600x1000）进入竖框（160x220）：FILL 模式按高度 220 对齐，避免 Crop 二次拉伸糊化
        val landscapeBytes = createSolidImageBytes(1600, 1000, Color.rgb(90, 120, 150), Bitmap.CompressFormat.PNG)
        val filled = BookStorageHelper.decodeSampledBitmap(
            bytes = landscapeBytes,
            reqWidth = 160,
            reqHeight = 220,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
            scaleMode = BitmapScaleMode.FILL
        )
        assertNotNull(filled)
        assertEquals(352, filled!!.width)
        assertEquals(220, filled.height)

        // 超长条漫（200x4000）进入 200x200 框：受长边 4x 上限保护，防止超长纹理内存失控
        val (cappedW, cappedH) = computeTargetDecodeDimensions(
            srcWidth = 200f,
            srcHeight = 4000f,
            reqWidth = 200,
            reqHeight = 200,
            scaleMode = BitmapScaleMode.FILL
        )
        assertEquals(40, cappedW)
        assertEquals(800, cappedH)
    }

    @Test
    fun sharpenThumbnailInPlace_enhancesHighContrastEdgeAndIgnoresLowNoiseWhilePreservingAlpha() {
        val bitmap = Bitmap.createBitmap(5, 5, Bitmap.Config.ARGB_8888)
        // 构造半透明背景与低幅值噪点，验证噪点阈值与 Alpha 保留
        bitmap.eraseColor(Color.argb(200, 120, 120, 120))
        bitmap.setPixel(1, 1, Color.argb(200, 124, 124, 124))
        // 在中心构造一条清晰的暗色线条，期望锐化后暗线更实、但不溢出
        bitmap.setPixel(2, 2, Color.argb(180, 40, 40, 40))

        sharpenThumbnailInPlace(bitmap)

        // 低幅值噪点（差值 4 <= 阈值 6）应原样保留
        assertEquals(Color.argb(200, 124, 124, 124), bitmap.getPixel(1, 1))

        // 高反差边缘（中心 40，邻域均 120，d = -80 -> delta = -25 -> 15）应增强反差且保留 Alpha 180
        val sharpenedCenter = bitmap.getPixel(2, 2)
        assertEquals(180, Color.alpha(sharpenedCenter))
        assertTrue(Color.red(sharpenedCenter) < 40)
        assertEquals(15, Color.red(sharpenedCenter))
        bitmap.recycle()
    }

    @Test
    fun decodeSampledBitmap_sharpenOnDownscaleProducesValidBitmap() {
        val bytes = createSolidImageBytes(1200, 800, Color.rgb(70, 130, 180), Bitmap.CompressFormat.PNG)
        val decoded = BookStorageHelper.decodeSampledBitmap(
            bytes = bytes,
            reqWidth = 300,
            reqHeight = 300,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
            scaleMode = BitmapScaleMode.FILL,
            sharpenOnDownscale = true
        )
        assertNotNull(decoded)
        assertEquals(450, decoded!!.width)
        assertEquals(300, decoded.height)
        decoded.recycle()
    }

    @Test
    fun decodeSampledBitmap_decodesKf8EmbeddedImageSvgAndRespectsTargetBounds() {
        val embeddedPng = createSolidImageBytes(800, 1200, Color.rgb(180, 70, 90), Bitmap.CompressFormat.PNG)
        val b64 = Base64.encodeToString(embeddedPng, Base64.NO_WRAP)
        val svgXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 800 1200">
                <image width="800" height="1200" xlink:href="data:image/png;base64,$b64"/>
            </svg>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        assertTrue(BookStorageHelper.isLikelySvgBytes(svgXml))
        assertArrayEquals(embeddedPng, BookStorageHelper.extractSingleEmbeddedImageBytes(svgXml))

        val decoded = BookStorageHelper.decodeSampledBitmap(
            bytes = svgXml,
            reqWidth = 400,
            reqHeight = 400,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(decoded)
        assertEquals(267, decoded!!.width)
        assertEquals(400, decoded.height)
    }

    @Test
    fun decodeSampledBitmap_rendersPureVectorSvgAndPreservesAspectRatio() {
        val vectorSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 400">
                <rect x="0" y="0" width="800" height="400" fill="#336699"/>
            </svg>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        assertTrue(BookStorageHelper.isLikelySvgBytes(vectorSvg))
        assertNull(BookStorageHelper.extractSingleEmbeddedImageBytes(vectorSvg))

        val decoded = BookStorageHelper.decodeSampledBitmap(
            bytes = vectorSvg,
            reqWidth = 400,
            reqHeight = 400,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(decoded)
        assertEquals(400, decoded!!.width)
        assertEquals(200, decoded.height)
    }

    @Test
    fun decodeSampledImage_upscalesSmallVectorSvgForSharpDisplayAndDetectsDarkInkBackdrop() {
        val smallVectorSvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 100">
                <line x1="10" y1="50" x2="190" y2="50" stroke="#111111" stroke-width="12"/>
            </svg>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decoded = BookStorageHelper.decodeSampledImage(
            bytes = smallVectorSvg,
            reqWidth = 1200,
            reqHeight = 1200,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        )
        assertNotNull(decoded)
        assertEquals(1200, decoded!!.bitmap.width)
        assertEquals(600, decoded.bitmap.height)
        assertEquals(ImageBackdropKind.LightPaper, decoded.backdropKind)
        decoded.bitmap.recycle()
    }

    @Test
    fun classifyBitmapBackdrop_distinguishesOpaqueDarkInkAndLightInkTransparency() {
        val opaqueRgba = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(30, 30, 30))
        }
        assertEquals(ImageBackdropKind.Opaque, classifyBitmapBackdrop(opaqueRgba))
        opaqueRgba.recycle()

        val darkInkTransparent = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (x in 16 until 48) {
                for (y in 28 until 36) {
                    setPixel(x, y, Color.BLACK)
                }
            }
        }
        assertEquals(ImageBackdropKind.LightPaper, classifyBitmapBackdrop(darkInkTransparent))
        darkInkTransparent.recycle()

        val lightInkTransparent = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (x in 16 until 48) {
                for (y in 28 until 36) {
                    setPixel(x, y, Color.WHITE)
                }
            }
        }
        assertEquals(ImageBackdropKind.DarkMatte, classifyBitmapBackdrop(lightInkTransparent))
        lightInkTransparent.recycle()
    }

    @Test
    fun decodeSampledImage_transparentPngClassifiesDarkAndLightInkCorrectly() {
        val darkPng = createTransparentDiagramPng(Color.rgb(18, 18, 18))
        val darkDecoded = BookStorageHelper.decodeSampledImage(
            bytes = darkPng,
            reqWidth = 400,
            reqHeight = 400
        )
        assertNotNull(darkDecoded)
        assertEquals(ImageBackdropKind.LightPaper, darkDecoded!!.backdropKind)
        darkDecoded.bitmap.recycle()

        val lightPng = createTransparentDiagramPng(Color.rgb(245, 245, 245))
        val lightDecoded = BookStorageHelper.decodeSampledImage(
            bytes = lightPng,
            reqWidth = 400,
            reqHeight = 400
        )
        assertNotNull(lightDecoded)
        assertEquals(ImageBackdropKind.DarkMatte, lightDecoded!!.backdropKind)
        lightDecoded.bitmap.recycle()
    }

    private fun createTransparentDiagramPng(inkColor: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        for (x in 20 until 100) {
            for (y in 34 until 46) {
                bitmap.setPixel(x, y, inkColor)
            }
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun createSolidImageBytes(
        width: Int,
        height: Int,
        color: Int,
        format: Bitmap.CompressFormat
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        if (Color.alpha(color) == 255) {
            bitmap.setHasAlpha(false)
        }
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(format, 90, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private inline fun withTempDir(prefix: String, block: (File) -> Unit) {
        val dir = Files.createTempDirectory(prefix).toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    companion object {
        // 最小合法 1x1 静态有损 VP8 WebP（无 VP8X / EXIF / Alpha）
        private val MINIMAL_1X1_VP8_WEBP = byteArrayOf(
            0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00,
            0x57, 0x45, 0x42, 0x50, 0x56, 0x50, 0x38, 0x20,
            0x18, 0x00, 0x00, 0x00, 0x30, 0x01, 0x00, 0x9D.toByte(),
            0x01, 0x2A, 0x01, 0x00, 0x01, 0x00, 0x02, 0x00,
            0x34, 0x25, 0xA4.toByte(), 0x00, 0x03, 0x70, 0x00, 0xFE.toByte(),
            0xFB.toByte(), 0xFD.toByte(), 0x50, 0x00
        )
    }

    @Test
    fun commitStagingFile_movesAtomicallyAndOverwritesExistingTarget() = withTempDir("staging-commit-test") { tempDir ->
        val staging = File(tempDir, "cover.jpg.tmp").apply { writeText("new-cover-bytes") }
        val target = File(tempDir, "cover.jpg").apply { writeText("old-cover-bytes") }

        val committed = BookStorageHelper.commitStagingFile(staging, target)

        assertTrue(committed)
        assertFalse(staging.exists())
        assertEquals("new-cover-bytes", target.readText())
    }

    @Test
    fun commitStagingFile_emptyOrMissingStaging_cleansStagingAndPreservesTarget() = withTempDir("staging-invalid-test") { tempDir ->
        val target = File(tempDir, "cover.jpg").apply { writeText("valid-cover") }
        val missingStaging = File(tempDir, "missing.jpg.tmp")
        assertFalse(BookStorageHelper.commitStagingFile(missingStaging, target))
        assertEquals("valid-cover", target.readText())

        val emptyStaging = File(tempDir, "empty.jpg.tmp").apply { writeBytes(ByteArray(0)) }
        assertFalse(BookStorageHelper.commitStagingFile(emptyStaging, target))
        assertFalse(emptyStaging.exists())
        assertEquals("valid-cover", target.readText())
    }

    @Test
    fun writeNormalizedCoverWithHash_matchesFileHashAndCommitsWithoutReread() = withTempDir("cover-hash-stream") { tempDir ->
        val pngBytes = createSolidImageBytes(300, 450, Color.rgb(35, 110, 190), Bitmap.CompressFormat.PNG)
        val staging = File(tempDir, "streamed.webp.tmp")
        val streamedHash = BookStorageHelper.writeNormalizedCoverWithHash(pngBytes, staging, maxDimensionPx = 600)
        assertEquals(BookStorageHelper.computeCoverHash(staging), streamedHash)

        val context = RuntimeEnvironment.getApplication()
        val committed = BookStorageHelper.commitContentAddressedCoverWithStatus(
            context = context,
            stagingFile = staging,
            precomputedHash = streamedHash,
        )
        assertNotNull(committed)
        assertEquals(streamedHash, committed!!.coverHash)
        assertFalse(staging.exists())
        val finalFile = File(context.filesDir, committed.relativePath)
        assertTrue(finalFile.isFile)
        finalFile.delete()
    }
}
