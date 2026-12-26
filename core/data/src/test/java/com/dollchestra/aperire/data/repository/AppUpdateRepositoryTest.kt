package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.domain.system.UpdateChannel
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateRepositoryTest {

    @Test
    fun fetchLatestRelease_treats404AsNoPublishedRelease() = runBlocking {
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockHttpClient(code = 404, body = """{"message":"Not Found"}""")
        )

        val result = repository.fetchLatestRelease(supportedAbis = listOf("arm64-v8a"))

        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test
    fun fetchLatestRelease_parsesMetadataAndSelectsBestAbiApk() = runBlocking {
        val sha256 = "a".repeat(64)
        val payload = """
            {
              "tag_name": "v0.2.0",
              "name": "Aperire 0.2.0",
              "body": "## What's New\n- In-app updater",
              "published_at": "2026-12-05T08:00:00Z",
              "html_url": "https://github.com/sayakaho/Aperire/releases/tag/v0.2.0",
              "prerelease": false,
              "assets": [
                {
                  "name": "aperire-0.2.0-armeabi-v7a.apk",
                  "browser_download_url": "https://example.com/v7a.apk",
                  "size": 1000
                },
                {
                  "name": "aperire-0.2.0-arm64-v8a.apk",
                  "browser_download_url": "https://example.com/arm64.apk",
                  "size": 2048,
                  "digest": "sha256:$sha256"
                }
              ]
            }
        """.trimIndent()
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockHttpClient(code = 200, body = payload)
        )

        val release = repository.fetchLatestRelease(supportedAbis = listOf("arm64-v8a", "armeabi-v7a")).getOrThrow()

        assertNotNull(release)
        assertEquals("v0.2.0", release?.tagName)
        assertEquals("Aperire 0.2.0", release?.name)
        assertEquals("aperire-0.2.0-arm64-v8a.apk", release?.apkAsset?.name)
        assertEquals(2048L, release?.apkAsset?.sizeBytes)
        assertEquals(sha256, release?.apkAsset?.sha256)
    }

    @Test
    fun selectBestApkAsset_fallsBackToUniversalWhenAbiMissing() {
        val assets = listOf(
            ReleaseApkAsset("aperire-x86_64.apk", "https://example.com/x86_64.apk", 10L),
            ReleaseApkAsset("aperire-universal.apk", "https://example.com/universal.apk", 20L),
        )

        val chosen = AppUpdateRepository.selectBestApkAsset(assets, listOf("arm64-v8a"))

        assertEquals("aperire-universal.apk", chosen?.name)
    }

    @Test
    fun fetchLatestRelease_previewChannelSelectsHighestNonNightlyRelease() = runBlocking {
        val payload = """
            [
              {
                "tag_name": "nightly",
                "name": "Aperire Nightly",
                "prerelease": true,
                "draft": false,
                "html_url": "https://github.com/sayakaho/Aperire/releases/tag/nightly",
                "assets": []
              },
              {
                "tag_name": "v0.2.0-beta.2",
                "name": "Aperire v0.2.0-beta.2",
                "prerelease": true,
                "draft": false,
                "html_url": "https://github.com/sayakaho/Aperire/releases/tag/v0.2.0-beta.2",
                "assets": []
              },
              {
                "tag_name": "v0.2.0-rc.1",
                "name": "Aperire v0.2.0-rc.1",
                "prerelease": true,
                "draft": false,
                "html_url": "https://github.com/sayakaho/Aperire/releases/tag/v0.2.0-rc.1",
                "assets": []
              },
              {
                "tag_name": "v0.1.0",
                "name": "Aperire v0.1.0",
                "prerelease": false,
                "draft": false,
                "html_url": "https://github.com/sayakaho/Aperire/releases/tag/v0.1.0",
                "assets": []
              }
            ]
        """.trimIndent()
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockHttpClient(code = 200, body = payload)
        )

        val release = repository.fetchLatestRelease(channel = UpdateChannel.PREVIEW).getOrThrow()

        assertNotNull(release)
        assertEquals("v0.2.0-rc.1", release?.tagName)
    }

    @Test
    fun fetchLatestRelease_nightlyChannelFetchesRollingTagAndParsesMeta() = runBlocking {
        val sha256 = "b".repeat(64)
        var requestedUrl: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    requestedUrl = chain.request().url.toString()
                    val payload = """
                        {
                          "tag_name": "nightly",
                          "name": "Aperire Nightly (0.1.1-nightly.20261207.a1b2c3d)",
                          "body": "<!-- aperire-nightly-meta: versionName=0.1.1-nightly.20261207.a1b2c3d versionCode=26120718 -->\nAutomated nightly build.",
                          "published_at": "2026-12-07T18:00:00Z",
                          "html_url": "https://github.com/sayakaho/Aperire/releases/tag/nightly",
                          "prerelease": true,
                          "assets": [
                            {
                              "name": "Aperire-Nightly.apk",
                              "browser_download_url": "https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk",
                              "size": 4096,
                              "digest": "sha256:$sha256"
                            }
                          ]
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(payload.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            )
            .build()
        val repository = AppUpdateRepository(baseOkHttpClient = client)

        val release = repository.fetchLatestRelease(channel = UpdateChannel.NIGHTLY).getOrThrow()

        assertEquals("https://api.github.com/repos/sayakaho/Aperire/releases/tags/nightly", requestedUrl)
        assertNotNull(release)
        assertEquals("nightly", release?.tagName)
        assertEquals("0.1.1-nightly.20261207.a1b2c3d", release?.versionName)
        assertEquals("0.1.1-nightly.20261207.a1b2c3d", release?.displayVersion)
        assertEquals(26120718L, release?.versionCode)
        assertEquals("Aperire-Nightly.apk", release?.apkAsset?.name)
    }

    @Test
    fun downloadApk_verifiesSha256AndCleansStaleFiles() = runBlocking {
        val apkBytes = "fake-apk-binary-payload".toByteArray()
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(apkBytes)
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }

        val repository = AppUpdateRepository(
            baseOkHttpClient = mockBinaryHttpClient(code = 200, bytes = apkBytes)
        )
        val tempDir = Files.createTempDirectory("aperire_updates_test").toFile()
        try {
            val staleFile = tempDir.resolve("old-release.apk").apply { writeText("stale") }
            val progressReports = mutableListOf<Pair<Long, Long>>()
            val asset = ReleaseApkAsset(
                name = "../aperire-0.2.0.apk",
                downloadUrl = "https://github.com/sayakaho/Aperire/releases/download/v0.2.0/aperire-0.2.0.apk",
                sizeBytes = apkBytes.size.toLong(),
                sha256 = expectedSha,
            )

            val downloaded = repository.downloadApk(asset, tempDir) { done, total ->
                progressReports.add(done to total)
            }.getOrThrow()

            assertEquals("aperire-0.2.0.apk", downloaded.name)
            assertTrue(downloaded.isFile)
            assertEquals(apkBytes.toList(), downloaded.readBytes().toList())
            assertTrue(!staleFile.exists())
            assertTrue(progressReports.last().first == apkBytes.size.toLong())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_failsAndDeletesPartFileOnChecksumMismatch() = runBlocking {
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockBinaryHttpClient(code = 200, bytes = "corrupted".toByteArray())
        )
        val tempDir = Files.createTempDirectory("aperire_updates_mismatch_test").toFile()
        try {
            val asset = ReleaseApkAsset(
                name = "aperire-0.2.0.apk",
                downloadUrl = "https://github.com/sayakaho/Aperire/releases/download/v0.2.0/aperire-0.2.0.apk",
                sizeBytes = 9L,
                sha256 = "0".repeat(64),
            )

            val result = repository.downloadApk(asset, tempDir)

            assertTrue(result.isFailure)
            assertTrue(tempDir.listFiles().orEmpty().isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_rejectsUntrustedHostCleartextAndMissingSha256() = runBlocking {
        val payload = "apk-data".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256")
            .digest(payload)
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockBinaryHttpClient(code = 200, bytes = payload)
        )
        val tempDir = Files.createTempDirectory("aperire_updates_sec_test").toFile()
        try {
            val untrustedHost = ReleaseApkAsset(
                name = "aperire-0.2.0.apk",
                downloadUrl = "https://evil.example.com/aperire.apk",
                sizeBytes = payload.size.toLong(),
                sha256 = sha,
            )
            assertTrue(repository.downloadApk(untrustedHost, tempDir).isFailure)

            val cleartextUrl = ReleaseApkAsset(
                name = "aperire-0.2.0.apk",
                downloadUrl = "http://github.com/sayakaho/Aperire/releases/download/v0.2.0/aperire.apk",
                sizeBytes = payload.size.toLong(),
                sha256 = sha,
            )
            assertTrue(repository.downloadApk(cleartextUrl, tempDir).isFailure)

            val missingSha = ReleaseApkAsset(
                name = "aperire-0.2.0.apk",
                downloadUrl = "https://github.com/sayakaho/Aperire/releases/download/v0.2.0/aperire.apk",
                sizeBytes = payload.size.toLong(),
                sha256 = null,
            )
            assertTrue(repository.downloadApk(missingSha, tempDir).isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun customRepoAndToken_usesConfiguredRepoAndAuthenticatedAssetApi() = runBlocking {
        val apkBytes = "private-release-apk-bytes".toByteArray()
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(apkBytes)
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
        val recordedRequests = mutableListOf<Triple<String, String?, String?>>()

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    recordedRequests.add(
                        Triple(
                            req.url.toString(),
                            req.header("Authorization"),
                            req.header("Accept")
                        )
                    )
                    val isAssetDownload = req.url.encodedPath.contains("/releases/assets/")
                    val body = if (isAssetDownload) {
                        apkBytes.toResponseBody("application/vnd.android.package-archive".toMediaType())
                    } else {
                        """
                        {
                          "tag_name": "v0.3.0",
                          "name": "Aperire Personal v0.3.0",
                          "assets": [
                            {
                              "name": "Aperire-Personal-0.3.0.apk",
                              "url": "https://api.github.com/repos/alice/aperire-personal/releases/assets/9981",
                              "browser_download_url": "https://github.com/alice/aperire-personal/releases/download/v0.3.0/Aperire-Personal-0.3.0.apk",
                              "size": ${apkBytes.size},
                              "digest": "sha256:$expectedSha"
                            }
                          ]
                        }
                        """.trimIndent().toResponseBody("application/json".toMediaType())
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body)
                        .build()
                }
            )
            .build()

        val repository = AppUpdateRepository(
            baseOkHttpClient = client,
            githubRepo = "alice/aperire-personal",
            githubToken = "github_pat_test_readonly",
        )

        val release = repository.fetchLatestRelease().getOrThrow()
        assertNotNull(release)
        assertEquals("https://github.com/alice/aperire-personal/releases", release?.htmlUrl)
        assertEquals(
            "https://api.github.com/repos/alice/aperire-personal/releases/assets/9981",
            release?.apkAsset?.apiUrl
        )

        val tempDir = Files.createTempDirectory("aperire_private_update_test").toFile()
        try {
            val file = repository.downloadApk(requireNotNull(release?.apkAsset), tempDir).getOrThrow()
            assertEquals("Aperire-Personal-0.3.0.apk", file.name)
            assertEquals(apkBytes.toList(), file.readBytes().toList())
        } finally {
            tempDir.deleteRecursively()
        }

        assertEquals(2, recordedRequests.size)
        assertEquals(
            Triple(
                "https://api.github.com/repos/alice/aperire-personal/releases/latest",
                "Bearer github_pat_test_readonly",
                "application/vnd.github+json"
            ),
            recordedRequests[0]
        )
        assertEquals(
            Triple(
                "https://api.github.com/repos/alice/aperire-personal/releases/assets/9981",
                "Bearer github_pat_test_readonly",
                "application/octet-stream"
            ),
            recordedRequests[1]
        )
    }

    @Test
    fun checkLatestRelease_sendsIfNoneMatchAndReplaysCachedBodyOn304() = runBlocking {
        val payload = """
            {
              "tag_name": "v0.2.0",
              "name": "Aperire 0.2.0",
              "body": "notes",
              "published_at": "2026-12-05T08:00:00Z",
              "html_url": "https://github.com/sayakaho/Aperire/releases/tag/v0.2.0",
              "prerelease": false,
              "assets": []
            }
        """.trimIndent()
        var observedEtag: String? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                observedEtag = chain.request().header("If-None-Match")
                val isNotModified = observedEtag == "\"etag-v1\""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(if (isNotModified) 304 else 200)
                    .message("Mock")
                    .header("ETag", "\"etag-v1\"")
                    .body((if (isNotModified) "" else payload).toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val repository = AppUpdateRepository(baseOkHttpClient = client)

        val first = repository.checkLatestRelease(channel = UpdateChannel.STABLE).getOrThrow()
        assertEquals("\"etag-v1\"", first.etag)
        assertEquals("v0.2.0", first.release?.tagName)

        val second = repository.checkLatestRelease(
            channel = UpdateChannel.STABLE,
            etag = first.etag,
            cachedBody = first.rawBody,
        ).getOrThrow()
        assertEquals("\"etag-v1\"", observedEtag)
        assertEquals("v0.2.0", second.release?.tagName)
    }

    @Test
    fun checkLatestRelease_mapsRateLimitToTypedException() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("rate limited")
                    .header("X-RateLimit-Remaining", "0")
                    .header("X-RateLimit-Reset", "1800000000")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val repository = AppUpdateRepository(baseOkHttpClient = client)

        val result = repository.checkLatestRelease(channel = UpdateChannel.STABLE)

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull() as UpdateRateLimitException
        assertEquals(1_800_000_000_000L, error.resetAtMs)
    }

    @Test
    fun issueTemplateUrls_useGitHubIssueForms() {
        assertEquals(
            "https://github.com/sayakaho/Aperire/issues/new/choose",
            AppUpdateRepository.GITHUB_ISSUE_TEMPLATE_CHOOSER,
        )
        assertEquals(
            "https://github.com/sayakaho/Aperire/issues/new?template=bug_report.yml",
            AppUpdateRepository.GITHUB_NEW_BUG_REPORT_ISSUE,
        )
    }

    private fun mockHttpClient(code: Int, body: String): OkHttpClient =
        mockBinaryHttpClient(code = code, bytes = body.toByteArray(), contentType = "application/json")

    private fun mockBinaryHttpClient(
        code: Int,
        bytes: ByteArray,
        contentType: String = "application/vnd.android.package-archive",
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Mock")
                    .body(bytes.toResponseBody(contentType.toMediaType()))
                    .build()
            }
        )
        .build()
}
