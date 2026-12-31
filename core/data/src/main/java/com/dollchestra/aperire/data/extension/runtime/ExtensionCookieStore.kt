package com.dollchestra.aperire.data.extension.runtime

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.data.preferences.CryptoEngine
import com.dollchestra.aperire.domain.extension.ExtensionAuthSpec
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

@Serializable
private data class StoredCookieDto(
    val name: String,
    val value: String,
    val expiresAt: Long,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val hostOnly: Boolean,
)

interface ExtensionCookiePersistence {
    fun loadCookies(extensionId: String): List<Cookie>
    fun saveCookies(extensionId: String, cookies: List<Cookie>)
    fun clearCookies(extensionId: String)
}

class EncryptedExtensionCookieStore(context: Context) : ExtensionCookiePersistence {

    companion object {
        private const val TAG = "ExtensionCookieStore"
        private const val COOKIE_DIR = "extensions/cookies"
    }

    private val dir = File(context.applicationContext.filesDir, COOKIE_DIR)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    override fun loadCookies(extensionId: String): List<Cookie> = synchronized(lock) {
        val file = cookieFile(extensionId)
        if (!file.isFile) return emptyList()
        val encrypted = runCatching { file.readText() }.getOrNull().orEmpty()
        if (encrypted.isBlank()) return emptyList()
        val decrypted = CryptoEngine.decryptOrNull(encrypted) ?: return emptyList()
        val now = System.currentTimeMillis()
        runCatching {
            json.decodeFromString<List<StoredCookieDto>>(decrypted)
                .filter { it.expiresAt > now }
                .mapNotNull { it.toOkHttpCookie() }
        }.onFailure {
            Log.w(TAG, "Failed to parse stored cookies for $extensionId", it)
        }.getOrDefault(emptyList())
    }

    override fun saveCookies(extensionId: String, cookies: List<Cookie>) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val valid = cookies.filter { it.expiresAt > now }.map { it.toDto() }
            val file = cookieFile(extensionId)
            if (valid.isEmpty()) {
                file.delete()
                return
            }
            dir.mkdirs()
            val plain = json.encodeToString(valid)
            val encrypted = CryptoEngine.encrypt(plain)
            val temp = File(dir, "${file.name}.tmp")
            temp.writeText(encrypted)
            if (!temp.renameTo(file)) {
                file.writeText(encrypted)
                temp.delete()
            }
        }
    }

    override fun clearCookies(extensionId: String) {
        synchronized(lock) {
            cookieFile(extensionId).delete()
        }
    }

    fun replaceFromHeaderString(extensionId: String, url: HttpUrl, cookieHeader: String) {
        replaceDomainCookies(extensionId, mapOf(url.host to cookieHeader))
    }

    fun replaceDomainCookies(extensionId: String, domainCookies: Map<String, String>) {
        synchronized(lock) {
            val parsed = parseWebViewDomainCookies(domainCookies)
            val targetDomains = domainCookies.keys
                .map { it.trim().trimStart('.').lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
            val keptExisting = loadCookies(extensionId)
                .filterNot { it.domain.lowercase() in targetDomains }
            saveCookies(extensionId, mergeCookies(keptExisting, parsed))
        }
    }

    private fun cookieFile(extensionId: String): File {
        val safeName = extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(dir, "$safeName.enc")
    }

    private fun StoredCookieDto.toOkHttpCookie(): Cookie? = runCatching {
        Cookie.Builder()
            .name(name)
            .value(value)
            .expiresAt(expiresAt)
            .apply {
                if (hostOnly) hostOnlyDomain(domain) else domain(domain)
                path(path)
                if (secure) secure()
                if (httpOnly) httpOnly()
            }
            .build()
    }.getOrNull()

    private fun Cookie.toDto(): StoredCookieDto = StoredCookieDto(
        name = name,
        value = value,
        expiresAt = expiresAt,
        domain = domain,
        path = path,
        secure = secure,
        httpOnly = httpOnly,
        hostOnly = hostOnly,
    )
}

class ExtensionScopedCookieJar(
    private val extensionId: String,
    private val persistence: ExtensionCookiePersistence,
) : CookieJar {

    private val lock = Any()
    private var cached: MutableList<Cookie>? = null

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        synchronized(lock) {
            val current = ensureLoadedLocked()
            val merged = mergeCookies(current, cookies)
            cached = merged.toMutableList()
            persistence.saveCookies(extensionId, merged)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(lock) {
        val now = System.currentTimeMillis()
        ensureLoadedLocked().filter { it.expiresAt > now && it.matches(url) }
    }

    fun invalidateCache() = synchronized(lock) {
        cached = null
    }

    private fun ensureLoadedLocked(): MutableList<Cookie> {
        cached?.let { return it }
        return persistence.loadCookies(extensionId).toMutableList().also { cached = it }
    }
}

private fun mergeCookies(existing: List<Cookie>, incoming: List<Cookie>): List<Cookie> {
    val now = System.currentTimeMillis()
    val byKey = LinkedHashMap<String, Cookie>()
    for (cookie in existing) {
        if (cookie.expiresAt > now) {
            byKey["${cookie.domain}|${cookie.path}|${cookie.name}"] = cookie
        }
    }
    for (cookie in incoming) {
        val key = "${cookie.domain}|${cookie.path}|${cookie.name}"
        if (cookie.expiresAt <= now) {
            byKey.remove(key)
        } else {
            byKey[key] = cookie
        }
    }
    return byKey.values.toList()
}

private const val SYNCED_COOKIE_TTL_MS = 30L * 24 * 60 * 60 * 1000

fun parseWebViewDomainCookies(
    domainCookies: Map<String, String>,
    nowMs: Long = System.currentTimeMillis(),
): List<Cookie> {
    val expiresAt = nowMs + SYNCED_COOKIE_TTL_MS
    val parsed = ArrayList<Cookie>()
    for ((rawDomain, cookieHeader) in domainCookies) {
        val host = rawDomain.trim().trimStart('.')
        if (host.isEmpty() || cookieHeader.isBlank()) continue
        cookieHeader.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .forEach { pair ->
                val idx = pair.indexOf('=')
                val name = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (name.isNotEmpty()) {
                    parsed.add(
                        Cookie.Builder()
                            .name(name)
                            .value(value)
                            .domain(host)
                            .path("/")
                            .expiresAt(expiresAt)
                            .secure()
                            .build()
                    )
                }
            }
    }
    return parsed
}

fun isCookieDomainAllowed(cookieDomain: String, allowedDomains: List<String>): Boolean {
    val normalizedCookie = cookieDomain.trim().trimStart('.').lowercase()
    if (normalizedCookie.isEmpty()) return false
    return allowedDomains.any { raw ->
        val domain = raw.trim().trimStart('.').lowercase()
        domain.isNotEmpty() && (normalizedCookie == domain || normalizedCookie.endsWith(".$domain"))
    }
}

fun hasSatisfiedSessionCookies(
    cookies: List<Cookie>,
    authSpec: ExtensionAuthSpec,
    nowMs: Long = System.currentTimeMillis(),
): Boolean {
    if (authSpec.cookieDomains.isEmpty()) return true
    val domains = authSpec.cookieDomains
        .map { it.trim().trimStart('.').lowercase() }
        .filter { it.isNotEmpty() }
    if (domains.isEmpty()) return false
    val requiredNames = authSpec.requiredCookieNames
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()
    return cookies.any { cookie ->
        if (cookie.expiresAt <= nowMs || cookie.value.isBlank()) return@any false
        if (requiredNames.isNotEmpty() && cookie.name !in requiredNames) return@any false
        val host = cookie.domain.trim().trimStart('.').lowercase()
        host.isNotEmpty() && domains.any { domain -> host == domain || host.endsWith(".$domain") }
    }
}
