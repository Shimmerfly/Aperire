package com.dollchestra.aperire.data.extension.repo

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.extension.runtime.EncryptedExtensionCookieStore
import com.dollchestra.aperire.data.extension.runtime.EncryptedExtensionSettingsStore
import com.dollchestra.aperire.data.extension.runtime.ExtensionHtmlBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionHttpBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionJsRuntime
import com.dollchestra.aperire.data.extension.runtime.ExtensionKvStorage
import com.dollchestra.aperire.data.extension.runtime.ExtensionScopedCookieJar
import com.dollchestra.aperire.data.extension.runtime.HostRateLimiter
import com.dollchestra.aperire.data.extension.runtime.hasSatisfiedSessionCookies
import com.dollchestra.aperire.data.extension.runtime.parseWebViewDomainCookies
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionEngine
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionNotFoundException
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryConfig
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryManifest
import com.dollchestra.aperire.domain.extension.ExtensionRepositorySnapshot
import com.dollchestra.aperire.domain.extension.ExtensionUpdateCandidate
import com.dollchestra.aperire.domain.extension.FeedRequest
import com.dollchestra.aperire.domain.extension.FilterOptionGroup
import com.dollchestra.aperire.domain.extension.FilterValueMap
import com.dollchestra.aperire.domain.extension.InstalledExtensionMetadata
import com.dollchestra.aperire.domain.extension.MatchedTarget
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RemoteAuthorProfile
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.domain.extension.ResolvedUrlMatch
import com.dollchestra.aperire.domain.extension.SUPPORTED_EXTENSION_API_VERSION
import com.dollchestra.aperire.domain.extension.SearchRequest
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class InstalledExtensionRecord(
    val manifest: ExtensionManifest,
    val sourceRepoUrl: String = "",
    val enabled: Boolean = true,
) {
    val iconDataUri: String?
        get() = normalizeExtensionIconDataUri(manifest.icon)
}

class ExtensionRepositoryManager(
    context: Context,
    private val httpClientProvider: () -> OkHttpClient,
) : ExtensionEngine {

    constructor(context: Context, httpClient: OkHttpClient) : this(context, { httpClient })

    private val httpClient: OkHttpClient
        get() = httpClientProvider()

    companion object {
        private const val TAG = "ExtensionRepoManager"
        const val EXTENSIONS_ROOT_DIR = "extensions"
        private const val INSTALLED_DIR = "extensions/installed"
        private const val KV_DIR = "extensions/kv"
        private const val REPOS_FILENAME = "repos.json"
        private const val INSTALLED_MANIFEST_FILENAME = "installed.json"
        private const val AUTH_CACHE_FILENAME = "auth_status.json"
        private const val DEFAULT_MANIFEST_FILENAME = "manifest.json"
        private const val MAX_MANIFEST_BYTES = 1 * 1024 * 1024
        private const val MAX_SCRIPT_BYTES = 8 * 1024 * 1024
        private const val MAX_TOC_PAGES = 200
    }

    private val appContext = context.applicationContext
    private val extensionsRootDir = File(appContext.filesDir, EXTENSIONS_ROOT_DIR)
    private val installedDir = File(appContext.filesDir, INSTALLED_DIR)
    private val kvDir = File(appContext.filesDir, KV_DIR)

    val cookieStore = EncryptedExtensionCookieStore(appContext)
    val settingsStore = EncryptedExtensionSettingsStore(appContext)
    private val sharedRateLimiter = HostRateLimiter()
    private val htmlBridge = ExtensionHtmlBridge()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val storageMutex = Mutex()
    private val authCachePersistMutex = Mutex()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runtimes = ConcurrentHashMap<String, ExtensionJsRuntime>()
    private val cookieJars = ConcurrentHashMap<String, ExtensionScopedCookieJar>()
    private val httpBridges = ConcurrentHashMap<String, ExtensionHttpBridge>()
    private val capabilityCache = ConcurrentHashMap<String, ExtensionCapabilities>()
    private val filterOptionsCache = ConcurrentHashMap<String, List<FilterOptionGroup>>()
    private val authSyncMutexes = ConcurrentHashMap<String, Mutex>()

    private val _repositories = MutableStateFlow<List<ExtensionRepositoryConfig>>(emptyList())
    val repositories: StateFlow<List<ExtensionRepositoryConfig>> = _repositories.asStateFlow()

    private val _installedExtensions = MutableStateFlow<List<InstalledExtensionRecord>>(emptyList())
    val installedExtensions: StateFlow<List<InstalledExtensionRecord>> = _installedExtensions.asStateFlow()

    private val authStateCache: ExtensionAuthStateCache = ExtensionAuthStateCache(
        scope = backgroundScope,
        onPersist = { snapshot ->
            backgroundScope.launch {
                authCachePersistMutex.withLock {
                    saveAuthCache(snapshot)
                }
            }
        },
    )

    val authStatuses: StateFlow<Map<String, ExtensionAuthStatus>>
        get() = authStateCache.authStatuses

    private val initialLoadJob: Job = backgroundScope.launch {
        storageMutex.withLock {
            refreshRepositories()
            val installed = refreshInstalledList()
            val validIds = installed.mapTo(HashSet()) { it.manifest.id }
            val loadedAuth = loadAuthCache().filterKeys { it in validIds }
            authStateCache.hydrateInitialEntries(loadedAuth)
        }
    }

    fun cachedAuthStatus(extensionId: String): ExtensionAuthStatus? =
        authStateCache.cachedStatus(extensionId)

    fun cachedCapabilities(extensionId: String): ExtensionCapabilities? =
        capabilityCache[extensionId]

    fun markAuthExpired(extensionId: String) {
        authStateCache.recordSignedOut(extensionId)
    }

    fun listRepositories(): List<ExtensionRepositoryConfig> = _repositories.value

    fun refreshRepositories(): List<ExtensionRepositoryConfig> {
        val loaded = loadRepositoryConfigs()
        _repositories.value = loaded
        return loaded
    }

    fun listInstalledExtensions(): List<InstalledExtensionRecord> {
        val current = _installedExtensions.value
        if (current.isNotEmpty()) return current
        return refreshInstalledList()
    }

    fun refreshInstalledList(): List<InstalledExtensionRecord> {
        val records = loadInstalledMetadata()
            .filter { meta ->
                meta.manifest.apiVersion == SUPPORTED_EXTENSION_API_VERSION &&
                    isValidInstalledScript(meta.manifest)
            }
            .map { meta ->
                InstalledExtensionRecord(
                    manifest = meta.manifest,
                    sourceRepoUrl = meta.sourceRepoUrl,
                    enabled = meta.enabled,
                )
            }
        _installedExtensions.value = records
        return records
    }

    suspend fun addRepository(rawUrl: String): ExtensionRepositorySnapshot = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeExtensionRepoUrl(rawUrl)
        val remoteManifest = fetchManifestFromUrl(normalizedUrl)
        val derivedName = remoteManifest.repositoryName?.trim().orEmpty().ifBlank {
            normalizedUrl.toHttpUrlOrNull()?.host.orEmpty()
        }
        val config = ExtensionRepositoryConfig(
            url = normalizedUrl,
            name = derivedName,
            addedAtMs = System.currentTimeMillis(),
        )
        storageMutex.withLock {
            val existing = loadRepositoryConfigs().toMutableList()
            val index = existing.indexOfFirst { it.url.equals(normalizedUrl, ignoreCase = true) }
            if (index >= 0) {
                existing[index] = existing[index].copy(name = derivedName)
            } else {
                existing.add(config)
            }
            saveRepositoryConfigs(existing)
            _repositories.value = existing
        }
        ExtensionRepositorySnapshot(repo = config, manifest = remoteManifest)
    }

    suspend fun removeRepository(repoUrl: String) = withContext(Dispatchers.IO) {
        storageMutex.withLock {
            val remaining = loadRepositoryConfigs().filterNot { it.url.equals(repoUrl, ignoreCase = true) }
            saveRepositoryConfigs(remaining)
            _repositories.value = remaining
        }
    }

    suspend fun fetchRepositoryCatalog(repoUrl: String): ExtensionRepositoryManifest = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeExtensionRepoUrl(repoUrl)
        val manifest = fetchManifestFromUrl(normalizedUrl)
        val resolvedName = manifest.repositoryName?.trim().orEmpty()
        if (resolvedName.isNotEmpty()) {
            storageMutex.withLock {
                val current = loadRepositoryConfigs()
                val updated = current.map { repo ->
                    if (repo.url.equals(normalizedUrl, ignoreCase = true) && repo.name != resolvedName) {
                        repo.copy(name = resolvedName)
                    } else {
                        repo
                    }
                }
                if (updated != current) {
                    saveRepositoryConfigs(updated)
                    _repositories.value = updated
                }
            }
        }
        manifest
    }

    suspend fun fetchAllRepositoryCatalogs(): List<ExtensionRepositorySnapshot> = withContext(Dispatchers.IO) {
        val repos = refreshRepositories()
        repos.map { repo ->
            runCatching {
                val manifest = fetchRepositoryCatalog(repo.url)
                val updatedRepo = _repositories.value.firstOrNull { it.url.equals(repo.url, ignoreCase = true) } ?: repo
                ExtensionRepositorySnapshot(repo = updatedRepo, manifest = manifest)
            }.getOrElse { error ->
                ExtensionRepositorySnapshot(
                    repo = repo,
                    manifest = null,
                    errorMessage = error.localizedMessage ?: error.message ?: "Failed to load repository",
                )
            }
        }
    }

    suspend fun checkInstalledUpdates(): List<ExtensionUpdateCandidate> = withContext(Dispatchers.IO) {
        val installedById = refreshInstalledList().associateBy { it.manifest.id }
        if (installedById.isEmpty()) return@withContext emptyList()
        computeInstalledUpdates(installedById, fetchAllRepositoryCatalogs())
    }

    suspend fun installOrUpdateExtension(
        repoUrl: String,
        manifest: ExtensionManifest,
        allowRepoTransfer: Boolean = false,
    ): InstalledExtensionRecord = withContext(Dispatchers.IO) {
        val normalizedRepoUrl = normalizeExtensionRepoUrl(repoUrl)
        validateManifestForInstall(manifest)

        val currentInstalled = loadInstalledMetadata().firstOrNull { it.manifest.id == manifest.id }
        val installedFromOtherRepo = currentInstalled != null &&
            currentInstalled.sourceRepoUrl.isNotBlank() &&
            !currentInstalled.sourceRepoUrl.equals(normalizedRepoUrl, ignoreCase = true)
        requireIo(!installedFromOtherRepo || allowRepoTransfer) {
            "Extension '${manifest.id}' is already installed from another repository"
        }

        val scriptBytes = downloadVerifiedExtensionScript(
            httpClient = httpClient,
            normalizedRepoUrl = normalizedRepoUrl,
            manifest = manifest,
            maxScriptBytes = MAX_SCRIPT_BYTES,
        )

        val preservedEnabled = currentInstalled?.enabled ?: true

        storageMutex.withLock {
            installedDir.mkdirs()
            val targetFile = installedScriptFile(manifest.id)
            atomicWriteBytes(targetFile, scriptBytes)

            val updatedList = loadInstalledMetadata()
                .filterNot { it.manifest.id == manifest.id }
                .plus(
                    InstalledExtensionMetadata(
                        manifest = manifest.copy(sizeBytes = scriptBytes.size.toLong()),
                        sourceRepoUrl = normalizedRepoUrl,
                        installedAtMs = System.currentTimeMillis(),
                        enabled = preservedEnabled,
                    )
                )
            saveInstalledMetadata(updatedList)
            reloadRuntime(manifest.id)
            refreshInstalledList()
        }

        InstalledExtensionRecord(
            manifest = manifest.copy(sizeBytes = scriptBytes.size.toLong()),
            sourceRepoUrl = normalizedRepoUrl,
            enabled = preservedEnabled,
        )
    }

    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        setExtensionsEnabled(setOf(extensionId), enabled)
    }

    suspend fun setExtensionsEnabled(extensionIds: Set<String>, enabled: Boolean): Unit = withContext(Dispatchers.IO) {
        if (extensionIds.isEmpty()) return@withContext
        storageMutex.withLock {
            val current = loadInstalledMetadata()
            val updated = current.map { meta ->
                if (meta.manifest.id in extensionIds) meta.copy(enabled = enabled) else meta
            }
            if (updated != current) {
                saveInstalledMetadata(updated)
                if (!enabled) {
                    extensionIds.forEach(::reloadRuntime)
                }
                refreshInstalledList()
            }
        }
    }

    suspend fun uninstallExtension(extensionId: String): Unit = withContext(Dispatchers.IO) {
        storageMutex.withLock {
            reloadRuntime(extensionId)
            cookieJars.remove(extensionId)
            cookieStore.clearCookies(extensionId)
            authStateCache.remove(extensionId)
            settingsStore.clear(extensionId)
            installedScriptFile(extensionId).delete()
            kvFileFor(extensionId).delete()
            val remaining = loadInstalledMetadata().filterNot { it.manifest.id == extensionId }
            saveInstalledMetadata(remaining)
            refreshInstalledList()
            Unit
        }
    }

    fun invalidateCookies(extensionId: String) {
        cookieJars[extensionId]?.invalidateCache()
    }

    fun clearCookies(extensionId: String) {
        cookieStore.clearCookies(extensionId)
        cookieJars[extensionId]?.invalidateCache()
        authStateCache.recordSignedOut(extensionId)
    }

    fun httpBridgeFor(extensionId: String): ExtensionHttpBridge {
        val record = findRecord(extensionId)
        return httpBridges.computeIfAbsent(extensionId) {
            val jar = cookieJars.computeIfAbsent(extensionId) {
                ExtensionScopedCookieJar(extensionId, cookieStore)
            }
            ExtensionHttpBridge(
                extensionId = extensionId,
                allowedDomains = record.manifest.domains.toSet(),
                baseClient = httpClient,
                cookieJar = jar,
                rateLimiter = sharedRateLimiter,
            )
        }
    }

    override suspend fun getManifest(extensionId: String): ExtensionManifest {
        initialLoadJob.join()
        return findRecord(extensionId).manifest
    }

    override suspend fun getCapabilities(extensionId: String): ExtensionCapabilities {
        capabilityCache[extensionId]?.let { return it }
        return runtimeFor(extensionId)
            .dispatch("capabilities", "{}", ExtensionCapabilities.serializer())
            .also { capabilityCache[extensionId] = it }
    }

    override suspend fun getFilterOptions(
        extensionId: String,
        scope: String,
        fieldKey: String,
        filters: FilterValueMap,
        query: String?,
    ): List<FilterOptionGroup> {
        val normalizedQuery = query?.trim()?.takeIf { it.isNotEmpty() }
        val filtersKey = json.encodeToString(filters)
        val cacheKey = if (normalizedQuery == null) {
            "$extensionId::$scope::$fieldKey::$filtersKey"
        } else {
            null
        }
        if (cacheKey != null) {
            filterOptionsCache[cacheKey]?.let { return it }
        }
        val payload = json.encodeToString(
            FilterOptionsPayload(
                scope = scope,
                fieldKey = fieldKey,
                filters = filters,
                query = normalizedQuery,
            )
        )
        return runtimeFor(extensionId)
            .dispatch("getFilterOptions", payload, ListSerializer(FilterOptionGroup.serializer()))
            .also { groups ->
                if (cacheKey != null && groups.isNotEmpty()) {
                    filterOptionsCache[cacheKey] = groups
                }
            }
    }

    override suspend fun matchUrl(url: String): ResolvedUrlMatch? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        initialLoadJob.join()
        val payload = json.encodeToString(mapOf("url" to trimmed))
        for (record in listInstalledExtensions()) {
            if (!record.enabled) continue
            val matched = runtimeFor(record.manifest.id).dispatch(
                method = "matchUrl",
                payloadJson = payload,
                deserializer = MatchedTarget.serializer().nullable,
            )
            if (matched != null) {
                return ResolvedUrlMatch(extensionId = record.manifest.id, target = matched)
            }
        }
        return null
    }

    override suspend fun getFeed(
        extensionId: String,
        request: FeedRequest,
    ): PagedResult<RemoteWorkSummary> = runtimeFor(extensionId).dispatch(
        method = "getFeed",
        payloadJson = json.encodeToString(request),
        deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
    )

    override suspend fun search(
        extensionId: String,
        request: SearchRequest,
    ): PagedResult<RemoteWorkSummary> = runtimeFor(extensionId).dispatch(
        method = "search",
        payloadJson = json.encodeToString(request),
        deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
    )

    override suspend fun getAuthor(
        extensionId: String,
        authorId: String,
        page: Int,
        cursor: String?,
    ): RemoteAuthorProfile {
        val payload = json.encodeToString(
            AuthorRequestPayload(
                authorId = authorId,
                page = page,
                cursor = cursor,
            )
        )
        return runtimeFor(extensionId).dispatch(
            method = "getAuthor",
            payloadJson = payload,
            deserializer = RemoteAuthorProfile.serializer(),
        )
    }

    override suspend fun getWorkDetail(
        extensionId: String,
        workId: String,
    ): RemoteWorkDetail {
        val payload = """{"workId":${json.encodeToString(workId)}}"""
        return runtimeFor(extensionId).dispatch(
            method = "getWorkDetail",
            payloadJson = payload,
            deserializer = RemoteWorkDetail.serializer(),
        )
    }

    override suspend fun getToc(
        extensionId: String,
        workId: String,
    ): List<RemoteTocNode> = collectAllTocPages(MAX_TOC_PAGES) { page, cursor ->
        getTocPage(extensionId, workId, page = page, cursor = cursor)
    }

    override suspend fun getTocPage(
        extensionId: String,
        workId: String,
        page: Int,
        cursor: String?,
    ): PagedResult<RemoteTocNode> {
        val payload = json.encodeToString(
            TocRequestPayload(
                workId = workId,
                page = page,
                cursor = cursor,
            )
        )
        return runtimeFor(extensionId).dispatch(
            method = "getToc",
            payloadJson = payload,
            deserializer = PagedResult.serializer(RemoteTocNode.serializer()),
        )
    }

    override suspend fun getChapterContent(
        extensionId: String,
        workId: String,
        chapterId: String,
    ): RemoteChapterContent {
        val payload = """{"workId":${json.encodeToString(workId)},"chapterId":${json.encodeToString(chapterId)}}"""
        return runtimeFor(extensionId).dispatch(
            method = "getChapterContent",
            payloadJson = payload,
            deserializer = RemoteChapterContent.serializer(),
        )
    }

    override suspend fun checkAuthStatus(extensionId: String): ExtensionAuthStatus =
        checkAuthStatus(extensionId, force = false)

    suspend fun checkAuthStatus(extensionId: String, force: Boolean): ExtensionAuthStatus {
        val authSpec = getCapabilities(extensionId).auth
            ?: return ExtensionAuthStatus(isLoggedIn = false)
        return authStateCache.coalesceCheck(extensionId, force = force) {
            val mutex = authSyncMutexes.computeIfAbsent(extensionId) { Mutex() }
            mutex.withLock {
                val storedCookies = withContext(Dispatchers.IO) { cookieStore.loadCookies(extensionId) }
                if (!hasSatisfiedSessionCookies(storedCookies, authSpec)) {
                    return@withLock ExtensionAuthStatus(isLoggedIn = false)
                }
                dispatchCheckAuthStatus(extensionId)
            }
        }
    }

    suspend fun revalidateAuthStatus(extensionId: String) {
        val result = runCatching { checkAuthStatus(extensionId, force = false) }
        result.exceptionOrNull()?.let { error ->
            if (error is CancellationException) throw error
            Log.d(TAG, "Background auth revalidation failed for $extensionId", error)
        }
    }

    suspend fun verifyAndSyncCookies(
        extensionId: String,
        domainCookies: Map<String, String>,
    ): ExtensionAuthStatus {
        val authSpec = getCapabilities(extensionId).auth
            ?: return ExtensionAuthStatus(isLoggedIn = false)
        if (domainCookies.isEmpty()) {
            return ExtensionAuthStatus(isLoggedIn = false)
        }
        val mutex = authSyncMutexes.computeIfAbsent(extensionId) { Mutex() }
        return mutex.withLock {
            val candidateCookies = parseWebViewDomainCookies(domainCookies)
            if (!hasSatisfiedSessionCookies(candidateCookies, authSpec)) {
                return@withLock ExtensionAuthStatus(isLoggedIn = false)
            }
            val previousCookies = withContext(Dispatchers.IO) {
                cookieStore.loadCookies(extensionId).also {
                    cookieStore.replaceDomainCookies(extensionId, domainCookies)
                    invalidateCookies(extensionId)
                }
            }
            val verificationResult = runCatching { dispatchCheckAuthStatus(extensionId) }
            val verified = verificationResult.getOrElse { error ->
                withContext(Dispatchers.IO) { restoreCookiesLocked(extensionId, previousCookies) }
                throw error
            }
            if (!verified.isLoggedIn) {
                withContext(Dispatchers.IO) { restoreCookiesLocked(extensionId, previousCookies) }
            } else {
                authStateCache.recordVerified(extensionId, verified)
            }
            verified
        }
    }

    override suspend fun getUserCollection(
        extensionId: String,
        collectionId: String,
        page: Int,
        cursor: String?,
    ): PagedResult<RemoteWorkSummary> {
        val payload = json.encodeToString(
            CollectionRequestPayload(
                collectionId = collectionId,
                page = page,
                cursor = cursor,
            )
        )
        return runtimeFor(extensionId).dispatch(
            method = "getUserCollection",
            payloadJson = payload,
            deserializer = PagedResult.serializer(RemoteWorkSummary.serializer()),
        )
    }

    override fun getExtensionSettings(extensionId: String): Map<String, String> =
        settingsStore.loadAll(extensionId)

    override suspend fun updateExtensionSettings(
        extensionId: String,
        updates: Map<String, String?>,
    ): List<String> {
        val changedKeys = withContext(Dispatchers.IO) {
            settingsStore.saveUpdates(extensionId, updates)
        }
        if (changedKeys.isEmpty()) return emptyList()
        capabilityCache.remove(extensionId)
        val prefix = "$extensionId::"
        filterOptionsCache.keys.removeIf { it.startsWith(prefix) }
        val payload = json.encodeToString(SettingsChangedPayload(changedKeys = changedKeys))
        runCatching {
            runtimeFor(extensionId).dispatchRaw("onSettingsChanged", payload)
        }.onFailure { error ->
            Log.w(TAG, "onSettingsChanged failed for $extensionId", error)
        }
        return changedKeys
    }

    private suspend fun dispatchCheckAuthStatus(extensionId: String): ExtensionAuthStatus =
        runtimeFor(extensionId).dispatch(
            method = "checkAuthStatus",
            payloadJson = "{}",
            deserializer = ExtensionAuthStatus.serializer(),
        )

    private fun restoreCookiesLocked(extensionId: String, previousCookies: List<Cookie>) {
        if (previousCookies.isEmpty()) {
            cookieStore.clearCookies(extensionId)
        } else {
            cookieStore.saveCookies(extensionId, previousCookies)
        }
        invalidateCookies(extensionId)
    }

    private suspend fun runtimeFor(extensionId: String): ExtensionJsRuntime {
        runtimes[extensionId]?.let { return it }
        initialLoadJob.join()
        val record = findRecord(extensionId)
        val scriptSource = withContext(Dispatchers.IO) { loadScriptSource(record) }
        val runtime = ExtensionJsRuntime(
            manifest = record.manifest,
            scriptSource = scriptSource,
            httpBridge = httpBridgeFor(extensionId),
            htmlBridge = htmlBridge,
            storage = FileExtensionKvStorage(kvDir, extensionId),
            settings = settingsStore.accessorFor(extensionId),
            onLog = { level, message ->
                val androidLevel = when (level.lowercase()) {
                    "error" -> Log.ERROR
                    "warn" -> Log.WARN
                    "debug" -> Log.DEBUG
                    else -> Log.INFO
                }
                Log.println(androidLevel, "Ext:$extensionId", message)
                DiagnosticLogManager.record(androidLevel, "Ext:$extensionId", message)
            },
        )
        val existing = runtimes.putIfAbsent(extensionId, runtime)
        if (existing != null) {
            runtime.close()
            return existing
        }
        return runtime
    }

    private fun reloadRuntime(extensionId: String) {
        runtimes.remove(extensionId)?.close()
        httpBridges.remove(extensionId)
        capabilityCache.remove(extensionId)
        val prefix = "$extensionId::"
        filterOptionsCache.keys.removeIf { it.startsWith(prefix) }
    }

    private fun findRecord(extensionId: String): InstalledExtensionRecord =
        listInstalledExtensions().firstOrNull { it.manifest.id == extensionId }
            ?: throw ExtensionNotFoundException(extensionId)

    private fun loadScriptSource(record: InstalledExtensionRecord): String =
        readVerifiedScriptSource(installedScriptFile(record.manifest.id), record.manifest)

    private fun fetchManifestFromUrl(manifestUrl: String): ExtensionRepositoryManifest =
        fetchRepositoryManifest(httpClient, json, manifestUrl, MAX_MANIFEST_BYTES)

    private fun loadRepositoryConfigs(): List<ExtensionRepositoryConfig> =
        readJsonListFile(File(extensionsRootDir, REPOS_FILENAME), json, TAG, "extension repositories")

    private fun saveRepositoryConfigs(repos: List<ExtensionRepositoryConfig>) {
        extensionsRootDir.mkdirs()
        atomicWriteBytes(File(extensionsRootDir, REPOS_FILENAME), json.encodeToString(repos).toByteArray())
    }

    private fun loadInstalledMetadata(): List<InstalledExtensionMetadata> =
        readJsonListFile(File(installedDir, INSTALLED_MANIFEST_FILENAME), json, TAG, "installed extension metadata")

    private fun saveInstalledMetadata(items: List<InstalledExtensionMetadata>) {
        installedDir.mkdirs()
        atomicWriteBytes(File(installedDir, INSTALLED_MANIFEST_FILENAME), json.encodeToString(items).toByteArray())
    }

    private fun loadAuthCache(): Map<String, CachedExtensionAuthEntry> {
        val file = File(extensionsRootDir, AUTH_CACHE_FILENAME)
        if (!file.isFile) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, CachedExtensionAuthEntry>>(file.readText())
        }.onFailure { error ->
            Log.w(TAG, "Failed to read cached extension auth statuses", error)
        }.getOrDefault(emptyMap())
    }

    private fun saveAuthCache(entries: Map<String, CachedExtensionAuthEntry>) {
        extensionsRootDir.mkdirs()
        atomicWriteBytes(File(extensionsRootDir, AUTH_CACHE_FILENAME), json.encodeToString(entries).toByteArray())
    }

    private fun isValidInstalledScript(manifest: ExtensionManifest): Boolean =
        isVerifiedInstalledScript(installedScriptFile(manifest.id), manifest, TAG)

    private fun installedScriptFile(extensionId: String): File =
        File(installedDir, "${sanitizeExtensionFilename(extensionId)}.js")

    private fun kvFileFor(extensionId: String): File =
        File(kvDir, "${sanitizeExtensionFilename(extensionId)}.json")
}

private fun computeInstalledUpdates(
    installedById: Map<String, InstalledExtensionRecord>,
    snapshots: List<ExtensionRepositorySnapshot>,
): List<ExtensionUpdateCandidate> = snapshots.flatMap { snapshot ->
    val manifest = snapshot.manifest ?: return@flatMap emptyList()
    manifest.extensions.mapNotNull { remote ->
        val current = installedById[remote.id] ?: return@mapNotNull null
        val matchesRepo = current.sourceRepoUrl.equals(snapshot.repo.url, ignoreCase = true)
        val isCompatibleUpdate = matchesRepo &&
            remote.apiVersion == SUPPORTED_EXTENSION_API_VERSION &&
            isRemoteUpdateAvailable(remote, current.manifest)
        if (!isCompatibleUpdate) {
            null
        } else {
            ExtensionUpdateCandidate(
                repoUrl = snapshot.repo.url,
                remote = remote,
                current = current.manifest,
                newlyAddedDomains = computeAddedDomains(current.manifest.domains, remote.domains),
            )
        }
    }
}

private fun downloadVerifiedExtensionScript(
    httpClient: OkHttpClient,
    normalizedRepoUrl: String,
    manifest: ExtensionManifest,
    maxScriptBytes: Int,
): ByteArray {
    val entry = manifest.entry.ifBlank { "${manifest.id}.js" }
    val scriptUrl = resolveExtensionScriptUrl(normalizedRepoUrl, entry)
    val scriptReq = Request.Builder().url(scriptUrl).get().build()
    val scriptBytes = httpClient.newCall(scriptReq).execute().use { resp ->
        requireIo(resp.isSuccessful) { "Extension script '${manifest.id}' HTTP ${resp.code}" }
        val bytes = resp.body.bytes()
        requireIo(bytes.size <= maxScriptBytes) {
            "Extension script '${manifest.id}' exceeds maximum allowed size"
        }
        bytes
    }
    requireIo(sha256Hex(scriptBytes).equals(manifest.sha256, ignoreCase = true)) {
        "SHA-256 mismatch for extension '${manifest.id}'"
    }
    return scriptBytes
}

private fun readVerifiedScriptSource(file: File, manifest: ExtensionManifest): String {
    if (!file.isFile) {
        throw ExtensionNotFoundException(manifest.id)
    }
    val bytes = file.readBytes()
    if (manifest.sha256.isBlank() || !sha256Hex(bytes).equals(manifest.sha256, ignoreCase = true)) {
        throw IOException("Integrity check failed for extension '${manifest.id}'")
    }
    return bytes.decodeToString()
}

private fun fetchRepositoryManifest(
    httpClient: OkHttpClient,
    json: Json,
    manifestUrl: String,
    maxManifestBytes: Int,
): ExtensionRepositoryManifest {
    val req = Request.Builder().url(manifestUrl).get().build()
    return httpClient.newCall(req).execute().use { resp ->
        requireIo(resp.isSuccessful) { "Extension repository manifest HTTP ${resp.code}" }
        val bytes = resp.body.bytes()
        requireIo(bytes.size <= maxManifestBytes) {
            "Extension repository manifest exceeds maximum allowed size"
        }
        val parsed = json.decodeFromString<ExtensionRepositoryManifest>(bytes.decodeToString())
        requireIo(parsed.schemaVersion == 1) {
            "Unsupported repository schema version: ${parsed.schemaVersion}"
        }
        parsed
    }
}

private fun isVerifiedInstalledScript(file: File, manifest: ExtensionManifest, tag: String): Boolean {
    if (!file.isFile || manifest.sha256.isBlank()) return false
    if (!sha256Hex(file.readBytes()).equals(manifest.sha256, ignoreCase = true)) {
        Log.w(tag, "Ignoring corrupted installed script for ${manifest.id}")
        return false
    }
    return true
}

private suspend fun collectAllTocPages(
    maxPages: Int,
    fetchPage: suspend (page: Int, cursor: String?) -> PagedResult<RemoteTocNode>,
): List<RemoteTocNode> {
    val collected = ArrayList<RemoteTocNode>()
    val seenIds = HashSet<String>()
    val seenCursors = HashSet<String>()
    var page = 1
    var cursor: String? = null
    var hasMore = true
    while (hasMore && page <= maxPages) {
        val result = fetchPage(page, cursor)
        var added = 0
        for (node in result.items) {
            val uniqueKey = if (node.isGroup) "group:${node.id}" else "ep:${node.id}"
            if (seenIds.add(uniqueKey)) {
                collected.add(node)
                added++
            }
        }
        val nextCursor = result.nextCursor?.takeIf { it.isNotBlank() }
        val cursorRepeated = nextCursor != null && !seenCursors.add(nextCursor)
        hasMore = result.hasNextPage && result.items.isNotEmpty() && added > 0 && !cursorRepeated
        cursor = nextCursor
        page = maxOf(result.page + 1, page + 1)
    }
    return collected
}

private inline fun <reified T> readJsonListFile(
    file: File,
    json: Json,
    tag: String,
    label: String,
): List<T> {
    if (!file.isFile) return emptyList()
    return runCatching {
        json.decodeFromString<List<T>>(file.readText())
    }.onFailure {
        Log.w(tag, "Failed to load $label", it)
    }.getOrDefault(emptyList())
}

private fun sanitizeExtensionFilename(extensionId: String): String =
    extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")

private fun atomicWriteBytes(target: File, bytes: ByteArray) {
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(target)) {
        target.writeBytes(bytes)
        tmp.delete()
    }
}

@Serializable
private data class FilterOptionsPayload(
    val scope: String,
    val fieldKey: String,
    val filters: FilterValueMap = FilterValueMap(),
    val query: String? = null,
)

@Serializable
private data class AuthorRequestPayload(
    val authorId: String,
    val page: Int,
    val cursor: String? = null,
)

@Serializable
private data class TocRequestPayload(
    val workId: String,
    val page: Int,
    val cursor: String? = null,
)

@Serializable
private data class CollectionRequestPayload(
    val collectionId: String,
    val page: Int,
    val cursor: String? = null,
)

@Serializable
private data class SettingsChangedPayload(
    val changedKeys: List<String>,
)

private val EXTENSION_ID_REGEX = Regex("""^[a-z0-9][a-z0-9._-]{1,63}$""")
private val SAFE_ENTRY_JS_REGEX = Regex("""^[A-Za-z0-9._-]+\.js$""")
private val HEX_SHA256_REGEX = Regex("""^[0-9a-fA-F]{64}$""")
private val IPV4_LITERAL_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
private val EXTENSION_ICON_DATA_URI_REGEX = Regex("""^data:image/(?:png|webp|jpeg);base64,[A-Za-z0-9+/=]+$""")
private const val MAX_INLINE_ICON_URI_CHARS = 128 * 1024
private val PUBLIC_DOMAIN_REGEX = Regex("""^(?!-)(?:[a-z0-9-]{1,63}\.)+[a-z]{2,63}$""")
private val FORBIDDEN_HOST_SUFFIXES = listOf(".local", ".localhost", ".internal", ".lan", ".home.arpa")

private inline fun requireIo(condition: Boolean, lazyMessage: () -> String) {
    if (!condition) {
        throw IOException(lazyMessage())
    }
}

internal fun isPublicHostname(rawHost: String): Boolean {
    val host = rawHost.trim().lowercase().trimStart('.')
    if (host.isEmpty() || host == "localhost" || host.contains(':')) return false
    if (IPV4_LITERAL_REGEX.matches(host)) return false
    if (FORBIDDEN_HOST_SUFFIXES.any { host.endsWith(it) }) return false
    return PUBLIC_DOMAIN_REGEX.matches(host)
}

internal fun normalizeExtensionRepoUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    val parsed = requireNotNull(trimmed.toHttpUrlOrNull()) { "Invalid repository URL" }
    require(parsed.scheme.equals("https", ignoreCase = true)) { "Repository URL must use HTTPS" }
    require(isPublicHostname(parsed.host)) { "Repository host must be a public domain" }
    val segments = parsed.pathSegments.filter { it.isNotEmpty() }
    val lastSegment = segments.lastOrNull().orEmpty()
    val builder = parsed.newBuilder().fragment(null)
    if (!lastSegment.endsWith(".json", ignoreCase = true)) {
        val normalizedPath = if (segments.isEmpty()) {
            "/manifest.json"
        } else {
            "/" + segments.joinToString("/") + "/manifest.json"
        }
        builder.encodedPath(normalizedPath)
    }
    return builder.build().toString()
}

private inline fun <T : Any> requireNotNullIo(value: T?, lazyMessage: () -> String): T =
    value ?: throw IOException(lazyMessage())

internal fun resolveExtensionScriptUrl(repoManifestUrl: String, entry: String): String {
    val trimmedEntry = entry.trim()
    requireIo(SAFE_ENTRY_JS_REGEX.matches(trimmedEntry) && !trimmedEntry.contains("..")) {
        "Invalid extension entry filename: $entry"
    }
    val manifestUrl = requireNotNullIo(repoManifestUrl.toHttpUrlOrNull()) {
        "Invalid repository manifest URL"
    }
    val resolved = requireNotNullIo(manifestUrl.resolve(trimmedEntry)) {
        "Failed to resolve script URL for entry: $entry"
    }
    requireIo(resolved.scheme.equals("https", ignoreCase = true) && isPublicHostname(resolved.host)) {
        "Resolved script URL is not a valid public HTTPS endpoint"
    }
    return resolved.toString()
}

fun normalizeExtensionIconDataUri(icon: String?): String? {
    val trimmed = icon?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.length > MAX_INLINE_ICON_URI_CHARS) return null
    return trimmed.takeIf { EXTENSION_ICON_DATA_URI_REGEX.matches(it) }
}

internal fun validateManifestForInstall(manifest: ExtensionManifest) {
    requireIo(EXTENSION_ID_REGEX.matches(manifest.id)) { "Invalid extension id: ${manifest.id}" }
    requireIo(manifest.name.isNotBlank() && manifest.version.isNotBlank()) {
        "Extension manifest missing required name or version"
    }
    requireIo(manifest.apiVersion == SUPPORTED_EXTENSION_API_VERSION) {
        "Unsupported extension API version: ${manifest.apiVersion}"
    }
    requireIo(HEX_SHA256_REGEX.matches(manifest.sha256)) {
        "Extension manifest missing valid SHA-256 digest"
    }
    requireIo(manifest.domains.isNotEmpty() && manifest.domains.all { isPublicHostname(it) }) {
        "Extension manifest declares invalid domains"
    }
}

fun computeAddedDomains(previous: List<String>, next: List<String>): List<String> {
    val prevSet = previous.map { it.trim().lowercase().trimStart('.') }.toSet()
    return next
        .map { it.trim().lowercase().trimStart('.') }
        .filter { it.isNotEmpty() && it !in prevSet }
        .distinct()
}

fun isRemoteUpdateAvailable(remote: ExtensionManifest, local: ExtensionManifest?): Boolean {
    if (local == null) return true
    val cmp = compareExtensionVersions(remote.version, local.version)
    return cmp > 0 || (cmp == 0 && remote.sha256.isNotBlank() && !remote.sha256.equals(local.sha256, ignoreCase = true))
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

internal fun compareExtensionVersions(a: String, b: String): Int {
    val partsA = a.split('.').map { it.toIntOrNull() ?: 0 }
    val partsB = b.split('.').map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(partsA.size, partsB.size)
    for (i in 0 until maxLen) {
        val va = partsA.getOrElse(i) { 0 }
        val vb = partsB.getOrElse(i) { 0 }
        if (va != vb) return va.compareTo(vb)
    }
    return 0
}

private class FileExtensionKvStorage(
    private val baseDir: File,
    extensionId: String,
) : ExtensionKvStorage {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(baseDir, "${extensionId.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.json")
    private val lock = Any()
    private var cache: MutableMap<String, String>? = null

    override fun get(key: String): String? = synchronized(lock) {
        ensureLoadedLocked()[key]
    }

    override fun set(key: String, value: String?) = synchronized(lock) {
        val map = ensureLoadedLocked()
        if (value == null) map.remove(key) else map[key] = value
        baseDir.mkdirs()
        file.writeText(json.encodeToString(map))
    }

    private fun ensureLoadedLocked(): MutableMap<String, String> {
        cache?.let { return it }
        val loaded = if (file.isFile) {
            runCatching { json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap() }
                .getOrDefault(mutableMapOf())
        } else {
            mutableMapOf()
        }
        cache = loaded
        return loaded
    }
}
