package com.dollchestra.aperire.data.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.dollchestra.aperire.domain.reader.CustomFontItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 阅读器全局定制资产（自定义 CSS、导入字体）与插图相册导出存储网关。
 */
object ReaderResourceStorage {

    const val CUSTOM_CSS_FILE_NAME = "custom_reader.css"
    const val FONTS_DIR = "fonts"

    private const val GALLERY_ALBUM_RELATIVE_PATH = "Pictures/Aperire"
    private const val GALLERY_FILE_PREFIX = "Aperire_"
    private const val FONT_WARMUP_BYTES = 65536
    private val SAFE_FONT_FILE_NAME_REGEX = Regex("^[A-Za-z0-9._-]+\\.(ttf|otf|woff|woff2)$", RegexOption.IGNORE_CASE)

    @Volatile
    private var cachedCustomCss: String? = null

    fun customCssFile(context: Context): File =
        context.filesDir.resolve(CUSTOM_CSS_FILE_NAME)

    fun hasCustomCss(context: Context): Boolean =
        readCustomCss(context).isNotEmpty()

    fun readCustomCss(context: Context): String {
        cachedCustomCss?.let { return it }
        return synchronized(this) {
            cachedCustomCss ?: run {
                val file = customCssFile(context)
                val content = if (file.exists() && file.length() > 0L) file.readText() else ""
                cachedCustomCss = content
                content
            }
        }
    }

    fun writeCustomCss(context: Context, cssText: String) {
        synchronized(this) {
            val targetFile = customCssFile(context)
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
            tempFile.writeText(cssText)
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            cachedCustomCss = cssText
        }
    }

    fun deleteCustomCss(context: Context) {
        synchronized(this) {
            val file = customCssFile(context)
            if (file.exists()) {
                file.delete()
            }
            cachedCustomCss = ""
        }
    }

    fun fontsDir(context: Context): File =
        context.filesDir.resolve(FONTS_DIR)

    fun isSafeFontFileName(fileName: String): Boolean =
        fileName.isNotEmpty() &&
            !fileName.contains("..") &&
            SAFE_FONT_FILE_NAME_REGEX.matches(fileName)

    fun resolveFontFile(context: Context, fileName: String): File? {
        if (!isSafeFontFileName(fileName)) return null
        val canonicalDir = runCatching { fontsDir(context).canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(canonicalDir, fileName).canonicalFile }.getOrNull() ?: return null
        if (candidate.parentFile != canonicalDir) return null
        return candidate
    }

    fun importFontFromUri(context: Context, uri: Uri, fileName: String): File? {
        val dir = fontsDir(context)
        if (!dir.exists()) dir.mkdirs()
        val targetFile = resolveFontFile(context, fileName) ?: return null
        val copySuccess = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }.isSuccess

        if (!copySuccess || !targetFile.exists() || targetFile.length() == 0L) {
            targetFile.delete()
            return null
        }
        return targetFile
    }

    fun deleteFontFile(context: Context, fileName: String) {
        val file = resolveFontFile(context, fileName) ?: return
        if (file.exists()) {
            file.delete()
        }
    }

    fun warmupCustomCss(context: Context) {
        runCatching { readCustomCss(context) }
    }

    /**
     * 仅预热当前激活字体栈（主字体 + 回退字体）涉及的自定义字体文件进系统页缓存，避免冷启动遍历无关字体产生无效磁盘 I/O。
     */
    fun warmupActiveFont(
        context: Context,
        fontPreset: String,
        customFonts: List<CustomFontItem>,
        fallbackFontPresets: List<String> = emptyList()
    ) {
        val activeIds = buildSet {
            if (fontPreset.startsWith("custom_")) add(fontPreset)
            for (preset in fallbackFontPresets) {
                if (preset.startsWith("custom_")) add(preset)
            }
        }
        if (activeIds.isEmpty()) return
        val buf = ByteArray(FONT_WARMUP_BYTES)
        for (font in customFonts) {
            if (font.id !in activeIds) continue
            runCatching {
                val file = resolveFontFile(context, font.fileName) ?: return@runCatching
                if (file.exists() && file.isFile) {
                    file.inputStream().use { it.read(buf, 0, buf.size) }
                }
            }
        }
    }

    suspend fun saveImageToGallery(
        context: Context,
        imageBytes: ByteArray,
        suggestedExt: String = "jpg"
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val extension = suggestedExt.lowercase().trim().ifEmpty { "jpg" }
            val mimeType = when (extension) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "svg" -> "image/svg+xml"
                else -> "image/jpeg"
            }
            val filename = "$GALLERY_FILE_PREFIX${System.currentTimeMillis()}.$extension"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, GALLERY_ALBUM_RELATIVE_PATH)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            var writeSuccess = false
            try {
                val outputStream = resolver.openOutputStream(uri)
                if (outputStream != null) {
                    outputStream.use { stream ->
                        stream.write(imageBytes)
                        stream.flush()
                    }
                    writeSuccess = true
                }
            } catch (_: Exception) {
                writeSuccess = false
            }

            if (writeSuccess) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            } else {
                resolver.delete(uri, null, null)
                false
            }
        }.getOrDefault(false)
    }
}
