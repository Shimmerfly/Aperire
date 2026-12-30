package com.dollchestra.aperire.data

import android.content.Context
import com.dollchestra.aperire.data.tts.TtsBackendRegistry
import com.dollchestra.aperire.domain.book.CoverColorProfile
import java.io.File

data class AppDataConfig(
    val isDebug: Boolean = false,
    val isNightly: Boolean = false,
    val buildType: String = "debug",
    val versionName: String = "0.0.0",
    val versionCode: Long = 1L,
    val oneDriveClientId: String = "",
    val oneDriveRedirectUri: String = "",
    val googleOAuthClientId: String = "",
    val googleOAuthRedirectUri: String = "",
    val googleDriveReadOnlyEnabled: Boolean = false,
    val updateGithubRepo: String = "sayakaho/Aperire",
    val updateGithubToken: String = "",
    val analyzeCoverColor: ((File, String) -> CoverColorProfile?)? = null,
    val onClearImageDiskCache: (Context) -> File? = { null },
    val onTransferForegroundChanged: (Context, Boolean) -> Unit = { _, _ -> },
    val onTtsServiceStateChanged: (Context, Boolean) -> Unit = { _, _ -> },
    val onTtsBackendRegistryCreated: (Context, TtsBackendRegistry) -> Unit = { _, _ -> },
    val permissionExpiredMessage: (Context) -> String = {
        "File access permission expired. Select the file again."
    },
)
