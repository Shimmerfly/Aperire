package com.dollchestra.aperire.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import com.dollchestra.aperire.R

private val CUSTOM_OEM_SKIN_PROPS = listOf(
    "ro.miui.ui.version.name",
    "ro.mi.os.version.name",
    "ro.build.version.oplusrom",
    "ro.build.version.opporom",
    "ro.vivo.os.version",
    "ro.vivo.os.name",
    "ro.build.version.emui",
    "ro.build.version.magic",
    "hw_sc.build.platform.version",
    "ro.build.version.oneui",
    "ro.flyme.version.id",
    "ro.com.zui.version",
    "ro.build.MiFavor_version",
)

private val AOSP_DERIVED_ROM_PROPS = listOf(
    "ro.lineage.version",
    "ro.lineage.display.version",
    "ro.grapheneos.version",
    "ro.calyxos.version",
    "ro.crdroid.version",
    "ro.evolution.version",
    "ro.pixelos.version",
    "ro.pixelexperience.version",
    "ro.aospa.version",
    "ro.arrow.version",
    "ro.derpfest.version",
    "ro.rising.version",
    "ro.nameless.version",
    "ro.yaap.version",
    "ro.modversion",
)

private val AOSP_BUILD_TOKENS = listOf(
    "aosp",
    "lineage",
    "graphene",
    "calyx",
    "crdroid",
    "evolution",
    "pixelos",
    "pixelexperience",
    "aospa",
    "paranoid",
    "derpfest",
    "yaap",
    "rising",
    "nameless",
    "divest",
    "sdk_gphone",
)

private val CUSTOM_SKIN_BUILD_TOKENS = listOf(
    "miui",
    "hyperos",
    "coloros",
    "originos",
    "funtouch",
    "flyme",
    "oneui",
    "emui",
    "magicos",
    "harmony",
)

private val STOCK_LIKE_BRANDS = setOf(
    "google",
    "android",
    "generic",
    "aosp",
    "nothing",
    "sony",
    "motorola",
    "fairphone",
    "nokia",
    "hmd",
    "hmd global",
)

private val cachedSystemClipboardOverlay: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
    hasSystemClipboardOverlay(
        sdkInt = Build.VERSION.SDK_INT,
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        display = Build.DISPLAY.orEmpty(),
        fingerprint = Build.FINGERPRINT.orEmpty(),
        readProp = ::readSystemProperty,
    )
}

/**
 * Returns `true` when Android 13+'s built-in AOSP clipboard preview overlay is expected to appear
 * (stock Google/Pixel, AOSP, GrapheneOS, LineageOS and other AOSP-based ROMs without heavy OEM skins).
 */
internal fun hasSystemClipboardOverlay(): Boolean = cachedSystemClipboardOverlay

internal fun hasSystemClipboardOverlay(
    sdkInt: Int,
    manufacturer: String,
    brand: String,
    display: String,
    fingerprint: String,
    readProp: (String) -> String = { "" },
): Boolean {
    if (sdkInt < Build.VERSION_CODES.TIRAMISU) return false

    val normalizedBuild = "${display.lowercase()} ${fingerprint.lowercase()}"
    val hasCustomSkin = CUSTOM_OEM_SKIN_PROPS.any { readProp(it).isNotBlank() } ||
        CUSTOM_SKIN_BUILD_TOKENS.any { it in normalizedBuild }
    if (hasCustomSkin) return false

    if (AOSP_DERIVED_ROM_PROPS.any { readProp(it).isNotBlank() }) return true
    if (AOSP_BUILD_TOKENS.any { it in normalizedBuild }) return true

    val normalizedBrand = brand.trim().lowercase()
    val normalizedManufacturer = manufacturer.trim().lowercase()
    return normalizedBrand in STOCK_LIKE_BRANDS || normalizedManufacturer in STOCK_LIKE_BRANDS
}

private fun readSystemProperty(key: String): String = runCatching {
    val clazz = Class.forName("android.os.SystemProperties")
    val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
    (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
}.getOrDefault("")

/**
 * Copies [text] to the system clipboard and shows a confirmation toast unless the OS already
 * provides Android 13+'s stock AOSP clipboard preview overlay.
 * Pass `toastMessage = null` only when the caller renders its own feedback (such as a Snackbar).
 */
internal fun Context.copyTextToClipboard(
    label: String,
    text: String,
    toastMessage: CharSequence? = getString(R.string.book_detail_copied),
): Boolean {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
    val copied = runCatching {
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }.isSuccess
    if (copied && !toastMessage.isNullOrEmpty() && !hasSystemClipboardOverlay()) {
        showToast(toastMessage)
    }
    return copied
}

internal fun Context.copyTextToClipboard(
    label: String,
    text: String,
    @StringRes toastRes: Int,
): Boolean = copyTextToClipboard(
    label = label,
    text = text,
    toastMessage = getString(toastRes),
)

internal fun Context.readTextFromClipboard(): String? {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(this)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}
