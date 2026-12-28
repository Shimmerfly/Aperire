package com.dollchestra.aperire.data.extension

import com.dollchestra.aperire.data.extension.repo.compareExtensionVersions
import com.dollchestra.aperire.data.extension.repo.computeAddedDomains
import com.dollchestra.aperire.data.extension.repo.normalizeExtensionIconDataUri
import com.dollchestra.aperire.data.extension.repo.normalizeExtensionRepoUrl
import com.dollchestra.aperire.data.extension.repo.resolveExtensionScriptUrl
import com.dollchestra.aperire.data.extension.repo.sha256Hex
import com.dollchestra.aperire.data.extension.repo.validateManifestForInstall
import com.dollchestra.aperire.data.extension.runtime.ExtensionCookiePersistence
import com.dollchestra.aperire.data.extension.runtime.ExtensionHttpBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionScopedCookieJar
import com.dollchestra.aperire.data.extension.runtime.HostHttpRequestDto
import com.dollchestra.aperire.data.extension.runtime.HostHttpResponseDto
import com.dollchestra.aperire.data.extension.runtime.HostRateLimiter
import com.dollchestra.aperire.data.extension.runtime.InMemoryExtensionKvStorage
import com.dollchestra.aperire.data.extension.runtime.InMemoryExtensionSettingsAccessor
import com.dollchestra.aperire.data.extension.runtime.hasSatisfiedSessionCookies
import com.dollchestra.aperire.data.extension.runtime.parseWebViewDomainCookies
import com.dollchestra.aperire.domain.extension.ExtensionAuthSpec
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionDomainBlockedException
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.SettingFieldSpec
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import uniffi.aperire_core.extensionHtmlCleanChapter
import uniffi.aperire_core.extensionHtmlSelectFirst

class ExtensionRuntimeTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `html bridge sanitizes scripts and inline styles while preserving ruby and emphasisDots`() {
        val dirty = """
            <p style="color:red" onclick="alert(1)">彼女は<ruby><rb>星</rb><rt>ほし</rt></ruby>を見た。</p>
            <p><em class="emphasisDots">重要</em><script>evil()</script></p>
        """.trimIndent()

        val cleaned = extensionHtmlCleanChapter(dirty)
        assertTrue(cleaned.contains("<ruby><rb>星</rb><rt>ほし</rt></ruby>"))
        assertTrue(cleaned.contains("""class="emphasisDots""""))
        assertFalse(cleaned.contains("<script"))
        assertFalse(cleaned.contains("onclick"))
        assertFalse(cleaned.contains("style="))

        val firstJson = extensionHtmlSelectFirst("""<div><a href="/works/1">Title</a></div>""", "a")
        assertTrue(firstJson.contains(""""text":"Title"""") && firstJson.contains(""""href":"/works/1""""))
        val nextDataJson = extensionHtmlSelectFirst(
            """<html><body><script id="__NEXT_DATA__" type="application/json">{"props":{"ok":true}}</script></body></html>""",
            "script#__NEXT_DATA__",
        )
        assertTrue(nextDataJson.contains("""\"props\":{\"ok\":true}"""))
        assertEquals("null", extensionHtmlSelectFirst("<div></div>", ".missing"))
    }

    @Test
    fun `http bridge enforces declared domain whitelist`() = runBlocking {
        val bridge = ExtensionHttpBridge(
            extensionId = "com.example.source",
            allowedDomains = setOf("source.example"),
            baseClient = OkHttpClient(),
        )

        assertTrue(bridge.isHostAllowed("source.example"))
        assertTrue(bridge.isHostAllowed("m.source.example"))
        assertFalse(bridge.isHostAllowed("evil-source.example"))
        assertFalse(bridge.isHostAllowed("other.example"))

        try {
            bridge.fetch(HostHttpRequestDto(url = "https://other.example/steal"))
            fail("Expected ExtensionDomainBlockedException")
        } catch (_: ExtensionDomainBlockedException) {
            // Expected
        }
    }

    @Test
    fun `http bridge serializes responses preserves host user-agent and blocks cross-domain redirects`() = runBlocking {
        var observedUserAgent: String? = null
        var observedCustomHeader: String? = null

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                observedUserAgent = req.header("User-Agent")
                observedCustomHeader = req.header("X-Test")
                val finalReq = if (req.url.encodedPath == "/redirect-outside") {
                    Request.Builder().url("https://evil.example/leak").build()
                } else {
                    req
                }
                Response.Builder()
                    .request(finalReq)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("X-Server-Tag", "ok")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val bridge = ExtensionHttpBridge(
            extensionId = "com.example.source",
            allowedDomains = setOf("source.example"),
            baseClient = fakeClient,
            rateLimiter = HostRateLimiter(minIntervalMs = 0L),
        )

        val responseRaw = bridge.fetchJson(
            """{"url":"https://source.example/works/1","headers":{"User-Agent":"spoof","X-Test":"yes"}}"""
        )
        val response = json.decodeFromString<HostHttpResponseDto>(responseRaw)
        assertEquals(200, response.status)
        assertEquals("""{"ok":true}""", response.body)
        assertEquals("ok", response.headers["x-server-tag"])
        assertEquals("yes", observedCustomHeader)
        assertTrue(observedUserAgent.orEmpty().contains("Aperire/"))

        try {
            bridge.fetch(HostHttpRequestDto(url = "https://source.example/redirect-outside"))
            fail("Expected ExtensionDomainBlockedException on cross-domain redirect")
        } catch (_: ExtensionDomainBlockedException) {
            // Expected
        }
    }

    @Test
    fun `downloadBytes allows external https image cdns without cookies and blocks unsafe targets`() = runBlocking {
        var cookieJarReadForExternal = false
        val fakeCookieJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                if (url.host != "source.example") {
                    cookieJarReadForExternal = true
                }
                return listOf(
                    Cookie.Builder().name("session").value("secret").domain("source.example").path("/").build(),
                )
            }
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val (contentType, payload) = when (req.url.encodedPath) {
                    "/cover.webp" -> "image/webp" to byteArrayOf(0x52, 0x49, 0x46, 0x46)
                    "/not-an-image" -> "text/html; charset=utf-8" to "<html>nope</html>".toByteArray()
                    else -> "image/png" to byteArrayOf(1, 2, 3)
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", contentType)
                    .body(payload.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val bridge = ExtensionHttpBridge(
            extensionId = "com.example.source",
            allowedDomains = setOf("source.example"),
            baseClient = fakeClient,
            cookieJar = fakeCookieJar,
            rateLimiter = HostRateLimiter(minIntervalMs = 0L),
        )

        val downloaded = bridge.downloadBytes("https://cdn.images.example/cover.webp")
        assertEquals(4, downloaded.size)
        assertFalse(cookieJarReadForExternal)

        for (blockedUrl in listOf(
            "http://cdn.images.example/cover.webp",
            "https://localhost/cover.webp",
            "https://127.0.0.1/cover.webp",
            "https://internal.local/cover.webp",
        )) {
            try {
                bridge.downloadBytes(blockedUrl)
                fail("Expected ExtensionDomainBlockedException for $blockedUrl")
            } catch (_: ExtensionDomainBlockedException) {
                // Expected
            }
        }

        try {
            bridge.downloadBytes("https://cdn.images.example/not-an-image")
            fail("Expected IOException for non-image external Content-Type")
        } catch (_: IOException) {
            // Expected
        }
    }

    @Test
    fun `in-memory kv storage reads updates and deletes keys`() {
        val storage = InMemoryExtensionKvStorage()
        assertNull(storage.get("cursor"))
        storage.set("cursor", "page-2")
        assertEquals("page-2", storage.get("cursor"))
        storage.set("cursor", null)
        assertNull(storage.get("cursor"))
    }

    @Test
    fun `scoped cookie jar isolates domains expires stale entries and reloads after invalidation`() {
        val backing = linkedMapOf<String, List<Cookie>>()
        val persistence = object : ExtensionCookiePersistence {
            override fun loadCookies(extensionId: String): List<Cookie> = backing[extensionId].orEmpty()
            override fun saveCookies(extensionId: String, cookies: List<Cookie>) {
                backing[extensionId] = cookies
            }
            override fun clearCookies(extensionId: String) {
                backing.remove(extensionId)
            }
        }

        val jar = ExtensionScopedCookieJar("com.example.source", persistence)
        val sourceUrl = "https://source.example/my".toHttpUrl()
        val otherUrl = "https://other.example/my".toHttpUrl()
        val future = System.currentTimeMillis() + 3_600_000L
        val past = System.currentTimeMillis() - 1_000L

        jar.saveFromResponse(
            sourceUrl,
            listOf(
                Cookie.Builder().name("session").value("v1").domain("source.example").path("/").expiresAt(future).build(),
                Cookie.Builder().name("expired").value("old").domain("source.example").path("/").expiresAt(past).build(),
            ),
        )

        assertEquals(listOf("session=v1"), jar.loadForRequest(sourceUrl).map { "${it.name}=${it.value}" })
        assertTrue(jar.loadForRequest(otherUrl).isEmpty())

        // External sync writes a refreshed session cookie; invalidating the cache must observe it.
        persistence.saveCookies(
            "com.example.source",
            listOf(
                Cookie.Builder().name("session").value("v2").domain("source.example").path("/").expiresAt(future).build(),
            ),
        )
        assertEquals(listOf("session=v1"), jar.loadForRequest(sourceUrl).map { "${it.name}=${it.value}" })
        jar.invalidateCache()
        assertEquals(listOf("session=v2"), jar.loadForRequest(sourceUrl).map { "${it.name}=${it.value}" })
    }

    @Test
    fun `version comparison and sha256 helper handle multi-segment versions and digests`() {
        assertTrue(compareExtensionVersions("1.2.10", "1.2.2") > 0)
        assertEquals(0, compareExtensionVersions("1.0", "1.0.0"))
        assertTrue(compareExtensionVersions("1.9.9", "2.0.0") < 0)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun `external repository URL normalization and script resolution enforce HTTPS and block traversal`() {
        assertEquals(
            "https://org.github.io/aperire-extensions/manifest.json",
            normalizeExtensionRepoUrl("https://org.github.io/aperire-extensions/"),
        )
        assertEquals(
            "https://org.github.io/aperire-extensions/index.json",
            normalizeExtensionRepoUrl("https://org.github.io/aperire-extensions/index.json#frag"),
        )
        assertEquals(
            "https://org.github.io/aperire-extensions/com.example.source.js",
            resolveExtensionScriptUrl(
                "https://org.github.io/aperire-extensions/manifest.json",
                "com.example.source.js",
            ),
        )

        for (badRepo in listOf(
            "http://org.github.io/aperire-extensions/manifest.json",
            "https://localhost/manifest.json",
            "https://127.0.0.1/manifest.json",
            "https://internal.local/manifest.json",
            "not-a-url",
        )) {
            try {
                normalizeExtensionRepoUrl(badRepo)
                fail("Expected IllegalArgumentException for $badRepo")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }

        for (badEntry in listOf("../evil.js", "sub/evil.js", "evil.txt", "https://evil.example/a.js")) {
            try {
                resolveExtensionScriptUrl("https://org.github.io/repo/manifest.json", badEntry)
                fail("Expected IOException for $badEntry")
            } catch (_: IOException) {
                // Expected
            }
        }
    }

    @Test
    fun `manifest validation and added domain detection enforce digest and domain boundaries`() {
        val validDigest = "a".repeat(64)
        val valid = ExtensionManifest(
            id = "com.example.source",
            name = "Example Source",
            version = "1.0.0",
            lang = "en",
            domains = listOf("source.example"),
            entry = "com.example.source.js",
            sha256 = validDigest,
        )
        validateManifestForInstall(valid)

        assertEquals(
            listOf("extra.example"),
            computeAddedDomains(listOf("source.example"), listOf("SOURCE.EXAMPLE", "extra.example")),
        )

        for (invalid in listOf(
            valid.copy(sha256 = ""),
            valid.copy(sha256 = "not-hex"),
            valid.copy(domains = emptyList()),
            valid.copy(domains = listOf("localhost")),
            valid.copy(apiVersion = 99),
        )) {
            try {
                validateManifestForInstall(invalid)
                fail("Expected IOException for invalid manifest: $invalid")
            } catch (_: IOException) {
                // Expected
            }
        }
    }

    @Test
    fun `session cookie precondition rejects empty expired blank or wrong-domain cookies`() {
        val now = 1_700_000_000_000L
        val authAnyCookie = ExtensionAuthSpec(
            loginUrl = "https://source.example/auth/login",
            cookieDomains = listOf("source.example"),
            requiredCookieNames = emptyList(),
        )
        val authNamedCookie = authAnyCookie.copy(requiredCookieNames = listOf("session_id"))

        assertFalse(hasSatisfiedSessionCookies(emptyList(), authAnyCookie, nowMs = now))

        val expired = listOf(
            Cookie.Builder().name("session_id").value("abc").domain("source.example").path("/").expiresAt(now - 1L).build(),
        )
        assertFalse(hasSatisfiedSessionCookies(expired, authAnyCookie, nowMs = now))

        val blankValue = parseWebViewDomainCookies(mapOf("source.example" to "session_id=; empty="), nowMs = now)
        assertFalse(hasSatisfiedSessionCookies(blankValue, authAnyCookie, nowMs = now))

        val wrongDomain = parseWebViewDomainCookies(mapOf("evil-source.example" to "session_id=abc"), nowMs = now)
        assertFalse(hasSatisfiedSessionCookies(wrongDomain, authAnyCookie, nowMs = now))

        val otherCookie = parseWebViewDomainCookies(mapOf("source.example" to "ga=123"), nowMs = now)
        assertTrue(hasSatisfiedSessionCookies(otherCookie, authAnyCookie, nowMs = now))
        assertFalse(hasSatisfiedSessionCookies(otherCookie, authNamedCookie, nowMs = now))

        val subdomainSession = parseWebViewDomainCookies(mapOf("m.source.example" to "session_id=tok"), nowMs = now)
        assertTrue(hasSatisfiedSessionCookies(subdomainSession, authNamedCookie, nowMs = now))
    }

    @Test
    fun `http bridge retries transient connection closed once for GET but not for POST`() = runBlocking {
        val getAttempts = AtomicInteger(0)
        val postAttempts = AtomicInteger(0)

        val flakyClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.method == "GET") {
                    if (getAttempts.incrementAndGet() == 1) {
                        throw IOException("connection closed")
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("recovered".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    postAttempts.incrementAndGet()
                    throw IOException("connection closed")
                }
            }
            .build()

        val bridge = ExtensionHttpBridge(
            extensionId = "com.example.source",
            allowedDomains = setOf("source.example"),
            baseClient = flakyClient,
            rateLimiter = HostRateLimiter(minIntervalMs = 0L),
        )

        val getRes = bridge.fetch(HostHttpRequestDto(url = "https://source.example/rankings/all/weekly", method = "GET"))
        assertEquals(200, getRes.status)
        assertEquals("recovered", getRes.body)
        assertEquals(2, getAttempts.get())

        try {
            bridge.fetch(HostHttpRequestDto(url = "https://source.example/action", method = "POST", body = "{}"))
            fail("Expected IOException for non-idempotent POST")
        } catch (_: IOException) {
            assertEquals(1, postAttempts.get())
        }
    }

    @Test
    fun `rate limiter skips cooldown penalty when caller is cancelled`() = runBlocking {
        val clock = AtomicLong(1_000L)
        val limiter = HostRateLimiter(minIntervalMs = 5_000L, clockMillis = { clock.get() })

        try {
            limiter.withPermit("source.example") {
                throw CancellationException("switched tab")
            }
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // Expected
        }

        // If cooldown had been applied, the next call would wait 5_000ms.
        val started = System.nanoTime()
        val result = limiter.withPermit("source.example") { "ok" }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        assertEquals("ok", result)
        assertTrue("Expected immediate permit without cooldown, took ${elapsedMs}ms", elapsedMs < 1_000L)
    }

    @Test
    fun `extension models deserialize settings, cascading filters, inline icons, and cursor pagination`() {
        val rawCaps = """
            {
              "feeds": [],
              "searchFilters": [
                {
                  "type": "multi",
                  "key": "sub_tag",
                  "label": "Sub Tag",
                  "dependsOn": ["genre"],
                  "remoteSearch": true,
                  "dynamicOptions": true
                }
              ],
              "supportsSearch": true,
              "supportsAuthorPage": true,
              "supportsChapterPreview": false,
              "settings": [
                { "type": "toggle", "key": "r18", "label": "R18", "defaultValue": false, "icon": "visibility" },
                { "type": "select", "key": "mirror", "label": "Mirror", "style": "segmented", "options": [{"value": "main", "label": "Main"}], "defaultValue": "main" },
                { "type": "multi_select", "key": "muted", "label": "Muted", "options": [{"value": "a", "label": "A"}], "defaultValues": ["a"] },
                { "type": "slider", "key": "concurrency", "label": "Concurrency", "defaultValue": 2, "min": 1, "max": 8, "step": 1 },
                { "type": "text", "key": "proxy", "label": "Host", "defaultValue": "" },
                { "type": "secret", "key": "token", "label": "API Token" },
                { "type": "number", "key": "page_size", "label": "Page Size", "defaultValue": 20, "min": 10, "max": 100 },
                { "type": "color", "key": "accent", "label": "Accent", "defaultValue": "#6750A4" },
                { "type": "info", "key": "throttle", "label": "Throttle", "value": "2 req/s", "copyable": true },
                {
                  "type": "form",
                  "key": "proxy",
                  "label": "Proxy",
                  "fields": [
                    { "type": "text", "key": "proxy_host", "label": "Host", "required": true },
                    { "type": "number", "key": "proxy_port", "label": "Port", "min": 1, "max": 65535 },
                    { "type": "secret", "key": "proxy_pass", "label": "Password" },
                    { "type": "toggle", "key": "proxy_tls", "label": "TLS", "defaultValue": true }
                  ]
                }
              ],
              "settingGroups": [
                { "id": "network", "label": "Network" }
              ]
            }
        """.trimIndent()

        val caps = json.decodeFromString<ExtensionCapabilities>(rawCaps)
        assertEquals(10, caps.settings.size)
        assertTrue(caps.settings[0] is SettingFieldSpec.Toggle)
        assertTrue(caps.settings[2] is SettingFieldSpec.MultiSelect)
        assertTrue(caps.settings[3] is SettingFieldSpec.Slider)
        assertTrue(caps.settings[5] is SettingFieldSpec.Secret)
        assertTrue(caps.settings[7] is SettingFieldSpec.Color)
        assertTrue(caps.settings[8] is SettingFieldSpec.Info)
        val form = caps.settings[9] as SettingFieldSpec.Form
        assertEquals(4, form.fields.size)
        val filter = caps.searchFilters.single() as FilterFieldSpec.Multi
        assertEquals(listOf("genre"), filter.dependsOn)
        assertTrue(filter.remoteSearch)

        val inlinePng = "data:image/png;base64,iVBORw0KGgo="
        assertEquals(inlinePng, normalizeExtensionIconDataUri(inlinePng))
        assertNull(normalizeExtensionIconDataUri("https://cdn.example.com/logo.png"))
        assertNull(normalizeExtensionIconDataUri("icons/jp.kakuyomu.png"))
        assertNull(normalizeExtensionIconDataUri("data:image/svg+xml;base64,PHN2Zz4="))

        val pagedToc = json.decodeFromString(
            PagedResult.serializer(RemoteTocNode.serializer()),
            """{"items":[{"id":"ep1","title":"Ch 1","isGroup":false}],"page":1,"hasNextPage":true,"nextCursor":"cur-2"}""",
        )
        assertEquals("cur-2", pagedToc.nextCursor)
        assertTrue(pagedToc.hasNextPage)

        val accessor = InMemoryExtensionSettingsAccessor(mapOf("mirror" to "main"))
        assertEquals(listOf("token"), accessor.update(mapOf("mirror" to "main", "token" to "s3cr3t")))
        assertEquals("s3cr3t", accessor.get("token"))
        assertEquals(listOf("token"), accessor.update(mapOf("token" to null)))
        assertNull(accessor.get("token"))
    }
}
