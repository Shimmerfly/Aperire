package com.dollchestra.aperire.ui.components

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardUtilsTest {

    @Test
    fun belowAndroid13_alwaysShowsAppFeedbackEvenOnPixelOrAosp() {
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.S_V2,
                manufacturer = "Google",
                brand = "google",
                display = "SP2A.220505.002",
                fingerprint = "google/oriole/oriole:12/SP2A.220505.002/8353555:user/release-keys",
            ),
        )
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.S_V2,
                manufacturer = "Xiaomi",
                brand = "Xiaomi",
                display = "lineage_mondrian-userdebug 12",
                fingerprint = "Xiaomi/lineage_mondrian:12/SQ3A/1234:userdebug/test-keys",
                readProp = { if (it == "ro.lineage.version") "19.1-20230101" else "" },
            ),
        )
    }

    @Test
    fun android13Plus_detectsStockPixelAospGrapheneAndLineageRoms() {
        assertTrue(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                manufacturer = "Google",
                brand = "google",
                display = "AP2A.240805.005",
                fingerprint = "google/husky/husky:14/AP2A.240805.005/12025142:user/release-keys",
            ),
        )
        assertTrue(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                manufacturer = "Google",
                brand = "google",
                display = "2025010100",
                fingerprint = "google/akita/akita:14/AP2A/2025010100:user/release-keys",
                readProp = { if (it == "ro.grapheneos.version") "2025010100" else "" },
            ),
        )
        assertTrue(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                manufacturer = "Xiaomi",
                brand = "Xiaomi",
                display = "lineage_fuxi-userdebug 14 AP2A",
                fingerprint = "Xiaomi/lineage_fuxi/fuxi:14/AP2A/1234:userdebug/dev-keys",
                readProp = { if (it == "ro.lineage.version") "21.0-20250101-NIGHTLY-fuxi" else "" },
            ),
        )
        assertTrue(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                manufacturer = "OnePlus",
                brand = "OnePlus",
                display = "crDroidAndroid-14.0-20250101",
                fingerprint = "OnePlus/crdroid_aston:14/AP2A/1:userdebug/test-keys",
                readProp = { if (it == "ro.crdroid.version") "10.10" else "" },
            ),
        )
        assertTrue(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                manufacturer = "Nothing",
                brand = "Nothing",
                display = "Pong-U2.6-240828-1906",
                fingerprint = "Nothing/Pong/Pong:14/UKQ1/1:user/release-keys",
            ),
        )
    }

    @Test
    fun android13Plus_fallsBackToAppFeedbackOnHeavyOemSkins() {
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                manufacturer = "Xiaomi",
                brand = "Xiaomi",
                display = "UKQ1.230804.001",
                fingerprint = "Xiaomi/houji/houji:14/UKQ1/OS1.0.10.0:user/release-keys",
                readProp = { if (it == "ro.mi.os.version.name") "OS1.0" else "" },
            ),
        )
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                manufacturer = "OPPO",
                brand = "OPPO",
                display = "PHZ110_14.0.0.600",
                fingerprint = "OPPO/PHZ110/OP594DL1:14/UKQ1/1:user/release-keys",
                readProp = { if (it == "ro.build.version.oplusrom") "V14.0.0" else "" },
            ),
        )
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                manufacturer = "vivo",
                brand = "vivo",
                display = "PD2324_A_14.0.15.2",
                fingerprint = "vivo/PD2324/PD2324:14/UP1A/1:user/release-keys",
                readProp = { if (it == "ro.vivo.os.name") "OriginOS" else "" },
            ),
        )
        assertFalse(
            hasSystemClipboardOverlay(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                manufacturer = "samsung",
                brand = "samsung",
                display = "UP1A.231005.007.S9280ZCU2AXG1",
                fingerprint = "samsung/e3qzcx/e3q:14/UP1A/S9280:user/release-keys",
                readProp = { if (it == "ro.build.version.oneui") "60100" else "" },
            ),
        )
    }
}
