package com.dollchestra.aperire.data

import android.content.Context
import com.dollchestra.aperire.data.extension.repo.ExtensionDownloadExecutor
import com.dollchestra.aperire.data.extension.repo.ExtensionRepositoryManager
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.preferences.AppIconSettingsStore
import com.dollchestra.aperire.data.preferences.AppLanguageStore
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.DeveloperSettingsStore
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.InteractionSettingsStore
import com.dollchestra.aperire.data.preferences.LocalBackupSettingsStore
import com.dollchestra.aperire.data.preferences.OnboardingSettingsStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.ReaderSearchHistoryStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.UpdateSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.transfer.CloudDirectoryScanner
import com.dollchestra.aperire.data.remote.transfer.CloudScanCacheStore
import com.dollchestra.aperire.data.transfer.TransferManager
import com.dollchestra.aperire.data.remote.BookMetadataSearchService
import com.dollchestra.aperire.data.remote.CoverSearchService
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.sync.CloudAutoSyncManager
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.AppUpdateManager
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import com.dollchestra.aperire.data.storage.LocalAutoBackupManager
import com.dollchestra.aperire.data.storage.StorageInspector
import com.dollchestra.aperire.data.tts.TtsBackendRegistry
import com.dollchestra.aperire.data.tts.TtsPlaybackController

import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * 应用级数据层统一注册表与按需惰性服务定位器。
 *
 * 集中管理应用全局各领域仓储、DataStore 偏好存储与同步协调器的惰性单例构建与全局访问。
 */
object AppDataRegistry {

    @Volatile
    var config: AppDataConfig = AppDataConfig()
        private set

    fun configure(config: AppDataConfig) {
        this.config = config
    }

    @Volatile
    private var instance: Holder? = null

    /**
     * 仅供 Robolectric 测试：每个测试方法会重建 application 与主 Looper，
     * 必须丢弃缓存在旧 applicationContext 上的单例，否则其 DataStore 写入会
     * 挂起等待已消亡的旧 Looper 而永久阻塞。
     */
    @androidx.annotation.VisibleForTesting
    fun resetForTest() {
        val previous = instance
        instance = null
        previous?.close()
    }

    private class Holder(context: Context) {
        val sharedOkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            OkHttpClient.Builder().build()
        }
        private val bookRepositoryLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            BookRepository(context = context)
        }
        val bookRepository: BookRepository by bookRepositoryLazy

        fun close() {
            ttsActiveMirrorScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            if (bookRepositoryLazy.isInitialized()) {
                bookRepositoryLazy.value.close()
            }
        }
        val categoryRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { CategoryRepository(context) }
        val annotationRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AnnotationRepository(context) }
        val bookLibraryService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            BookLibraryService(
                context = context,
                categoryRepository = categoryRepository,
                bookRepository = bookRepository,
            )
        }
        val readingSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { ReadingSettingsStore(context) }
        val readerSearchHistoryStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { ReaderSearchHistoryStore(context) }
        val bookshelfSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookshelfSettingsStore(context) }
        val appearanceSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppearanceSettingsStore(context) }
        val interactionSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { InteractionSettingsStore(context) }
        val appIconSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppIconSettingsStore(context) }
        val appLanguageStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppLanguageStore(context) }
        val onboardingSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OnboardingSettingsStore(context) }
        val developerSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { DeveloperSettingsStore(context) }
        val updateSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { UpdateSettingsStore(context) }
        val bookManagementSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookManagementSettingsStore(context) }
        val webDavConfigStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WebDavConfigStore(context) }
        val webDavClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            WebDavClient(WebDavClient.defaultOkHttpClient(sharedOkHttpClient))
        }
        val s3ConfigStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { S3ConfigStore(context) }
        val s3Client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            S3Client(S3Client.defaultOkHttpClient(sharedOkHttpClient))
        }
        val googleAccountStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { GoogleAccountStore(context) }
        val googleDriveClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            GoogleDriveClient(GoogleDriveClient.defaultOkHttpClient(sharedOkHttpClient))
        }
        val oneDriveAccountStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OneDriveAccountStore(context) }
        val oneDriveClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            OneDriveClient(OneDriveClient.defaultOkHttpClient(sharedOkHttpClient))
        }
        val oneDriveAuthManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            OneDriveAuthManager(
                accountStore = oneDriveAccountStore,
                clientId = config.oneDriveClientId,
                redirectUri = config.oneDriveRedirectUri,
            )
        }
        val userAvatarRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            UserAvatarRepository(
                context = context,
                googleAccountStore = googleAccountStore,
                httpClient = sharedOkHttpClient,
                oneDriveAccountStore = oneDriveAccountStore,
                oneDriveAuthManager = oneDriveAuthManager,
                oneDriveClient = oneDriveClient
            )
        }
        val syncSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { SyncSettingsStore(context) }
        val localBackupSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { LocalBackupSettingsStore(context) }
        val syncCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            SyncCoordinator(
                context = context,
                bookRepository = bookRepository,
                categoryRepository = categoryRepository,
                annotationRepository = annotationRepository,
                syncSettingsStore = syncSettingsStore,
                appearanceSettingsStore = appearanceSettingsStore,
                readingSettingsStore = readingSettingsStore,
                bookshelfSettingsStore = bookshelfSettingsStore,
                bookManagementSettingsStore = bookManagementSettingsStore
            )
        }
        val googleAuthManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            GoogleAuthManager(
                accountStore = googleAccountStore,
                okHttpClient = GoogleAuthManager.defaultOkHttpClient(sharedOkHttpClient),
                clientId = config.googleOAuthClientId,
                redirectUri = config.googleOAuthRedirectUri,
                isDriveReadOnlyEnabled = config.googleDriveReadOnlyEnabled,
            )
        }
        val storageInspector by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            StorageInspector(
                context = context,
                bookRepository = bookRepository,
                onlineChapterAssetLoaderProvider = { onlineChapterAssetLoader },
                onClearCloudScanCache = { cloudDirectoryScanner.invalidateCache() },
                onClearImageDiskCache = { config.onClearImageDiskCache(context) },
            )
        }
        val cloudSyncRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CloudSyncRepository(
                googleAccountStore = googleAccountStore,
                webDavConfigStore = webDavConfigStore,
                syncCoordinator = syncCoordinator,
                googleAuthManager = googleAuthManager,
                googleDriveClient = googleDriveClient,
                webDavClient = webDavClient,
                context = context,
                oneDriveAccountStore = oneDriveAccountStore,
                oneDriveAuthManager = oneDriveAuthManager,
                oneDriveClient = oneDriveClient,
                s3ConfigStore = s3ConfigStore,
                s3Client = s3Client
            )
        }
        val cloudAutoSyncManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CloudAutoSyncManager(
                context = context,
                syncSettingsStore = syncSettingsStore,
                cloudSyncRepository = cloudSyncRepository
            )
        }
        val localAutoBackupManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            LocalAutoBackupManager(
                context = context,
                settingsStore = localBackupSettingsStore,
                cloudSyncRepository = cloudSyncRepository
            )
        }
        val appUpdateRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            AppUpdateRepository(
                baseOkHttpClientProvider = { sharedOkHttpClient },
                githubRepo = config.updateGithubRepo,
                githubToken = config.updateGithubToken,
            )
        }
        private val _appUpdateManagerInitialized = MutableStateFlow(false)
        val appUpdateManagerInitialized: StateFlow<Boolean> = _appUpdateManagerInitialized.asStateFlow()
        val appUpdateManagerLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            AppUpdateManager(
                context = context,
                updateRepository = appUpdateRepository,
                updateSettingsStore = updateSettingsStore,
                isNightlyBuild = config.isNightly,
                installedVersionName = config.versionName,
                installedVersionCode = config.versionCode,
            ).also {
                _appUpdateManagerInitialized.value = true
            }
        }
        val appUpdateManager: AppUpdateManager by appUpdateManagerLazy
        val coverSearchService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CoverSearchService(sharedOkHttpClient)
        }
        val bookMetadataSearchService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            BookMetadataSearchService(sharedOkHttpClient)
        }
        val ttsBackendRegistry by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            TtsBackendRegistry(context).also { config.onTtsBackendRegistryCreated(context, it) }
        }
        private val ttsActiveMirrorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val _ttsActive = MutableStateFlow(false)
        val ttsActive: StateFlow<Boolean> = _ttsActive.asStateFlow()
        val ttsPlaybackControllerLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            TtsPlaybackController(
                context = context,
                bookRepository = bookRepository,
                settingsStore = readingSettingsStore,
                backendCatalog = ttsBackendRegistry,
                onServiceStateChanged = { active -> config.onTtsServiceStateChanged(context, active) },
            ).also { controller ->
                ttsActiveMirrorScope.launch {
                    controller.state
                        .map { it.isActive }
                        .distinctUntilChanged()
                        .collect { active -> _ttsActive.value = active }
                }
            }
        }
        val ttsPlaybackController: TtsPlaybackController by ttsPlaybackControllerLazy
        val cloudDirectoryScanner by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CloudDirectoryScanner(
                webDavConfigStore = webDavConfigStore,
                googleAccountStore = googleAccountStore,
                googleAuthManager = googleAuthManager,
                webDavClient = webDavClient,
                googleDriveClient = googleDriveClient,
                cacheStore = CloudScanCacheStore(context),
                oneDriveAccountStore = oneDriveAccountStore,
                oneDriveAuthManager = oneDriveAuthManager,
                oneDriveClient = oneDriveClient,
                s3ConfigStore = s3ConfigStore,
                s3Client = s3Client
            )
        }
        val extensionRepositoryManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            ExtensionRepositoryManager(
                context = context,
                httpClientProvider = { sharedOkHttpClient },
            )
        }
        val onlineChapterAssetLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            OnlineChapterAssetLoader(
                context = context,
                extensionRepository = extensionRepositoryManager,
                bookRepository = bookRepository,
            )
        }
        val extensionDownloadExecutor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            ExtensionDownloadExecutor(
                context = context,
                extensionRepository = extensionRepositoryManager,
                bookRepository = bookRepository,
                onlineChapterLoader = onlineChapterAssetLoader,
            )
        }
        val transferManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            TransferManager(
                context = context,
                bookRepositoryProvider = { bookRepository },
                bookLibraryServiceProvider = { bookLibraryService },
                webDavConfigStoreProvider = { webDavConfigStore },
                googleAccountStoreProvider = { googleAccountStore },
                googleAuthManagerProvider = { googleAuthManager },
                webDavClientProvider = { webDavClient },
                googleDriveClientProvider = { googleDriveClient },
                cloudDirectoryScannerProvider = { cloudDirectoryScanner },
                onForegroundNeededChanged = { needed ->
                    config.onTransferForegroundChanged(context, needed)
                },
                oneDriveAccountStoreProvider = { oneDriveAccountStore },
                oneDriveAuthManagerProvider = { oneDriveAuthManager },
                oneDriveClientProvider = { oneDriveClient },
                s3ConfigStoreProvider = { s3ConfigStore },
                s3ClientProvider = { s3Client },
                extensionDownloadExecutorProvider = { extensionDownloadExecutor },
                permissionExpiredMessageProvider = { config.permissionExpiredMessage(context) },
            )
        }
    }

    private fun holder(context: Context): Holder {
        return instance ?: synchronized(this) {
            instance ?: Holder(context.applicationContext).also { instance = it }
        }
    }

    fun sharedOkHttpClient(context: Context): OkHttpClient = holder(context).sharedOkHttpClient

    fun bookRepository(context: Context): BookRepository = holder(context).bookRepository

    fun categoryRepository(context: Context): CategoryRepository = holder(context).categoryRepository

    fun annotationRepository(context: Context): AnnotationRepository = holder(context).annotationRepository

    fun bookLibraryService(context: Context): BookLibraryService = holder(context).bookLibraryService

    fun readingSettingsStore(context: Context): ReadingSettingsStore = holder(context).readingSettingsStore

    fun readerSearchHistoryStore(context: Context): ReaderSearchHistoryStore = holder(context).readerSearchHistoryStore

    fun bookshelfSettingsStore(context: Context): BookshelfSettingsStore = holder(context).bookshelfSettingsStore

    fun appearanceSettingsStore(context: Context): AppearanceSettingsStore = holder(context).appearanceSettingsStore

    fun interactionSettingsStore(context: Context): InteractionSettingsStore = holder(context).interactionSettingsStore

    fun appIconSettingsStore(context: Context): AppIconSettingsStore = holder(context).appIconSettingsStore

    fun appLanguageStore(context: Context): AppLanguageStore = holder(context).appLanguageStore

    fun onboardingSettingsStore(context: Context): OnboardingSettingsStore = holder(context).onboardingSettingsStore

    fun developerSettingsStore(context: Context): DeveloperSettingsStore = holder(context).developerSettingsStore

    fun updateSettingsStore(context: Context): UpdateSettingsStore = holder(context).updateSettingsStore

    fun bookManagementSettingsStore(context: Context): BookManagementSettingsStore = holder(context).bookManagementSettingsStore

    fun webDavConfigStore(context: Context): WebDavConfigStore = holder(context).webDavConfigStore

    fun s3ConfigStore(context: Context): S3ConfigStore = holder(context).s3ConfigStore

    fun googleAccountStore(context: Context): GoogleAccountStore = holder(context).googleAccountStore

    fun oneDriveAccountStore(context: Context): OneDriveAccountStore = holder(context).oneDriveAccountStore

    fun configuredCloudServicesFlow(context: Context): Flow<Set<CloudServiceType>> {
        val h = holder(context)
        return combine(
            h.webDavConfigStore.configFlow.map { it.isValid }.distinctUntilChanged(),
            h.s3ConfigStore.configFlow.map { it.isValid }.distinctUntilChanged(),
            h.googleAccountStore.profileFlow.map { it.isConfigured }.distinctUntilChanged(),
            h.oneDriveAccountStore.profileFlow.map { it.isConfigured }.distinctUntilChanged(),
        ) { webDav, s3, google, oneDrive ->
            buildSet {
                if (webDav) add(CloudServiceType.WebDAV)
                if (s3) add(CloudServiceType.S3)
                if (google) add(CloudServiceType.GoogleDrive)
                if (oneDrive) add(CloudServiceType.OneDrive)
            }
        }.distinctUntilChanged()
    }

    fun oneDriveAuthManager(context: Context): OneDriveAuthManager = holder(context).oneDriveAuthManager

    fun userAvatarRepository(context: Context): UserAvatarRepository = holder(context).userAvatarRepository

    fun googleAuthManager(context: Context): GoogleAuthManager = holder(context).googleAuthManager

    fun syncSettingsStore(context: Context): SyncSettingsStore = holder(context).syncSettingsStore

    fun localBackupSettingsStore(context: Context): LocalBackupSettingsStore = holder(context).localBackupSettingsStore

    fun syncCoordinator(context: Context): SyncCoordinator = holder(context).syncCoordinator

    fun storageInspector(context: Context): StorageInspector = holder(context).storageInspector

    fun cloudSyncRepository(context: Context): CloudSyncRepository = holder(context).cloudSyncRepository

    fun cloudAutoSyncManager(context: Context): CloudAutoSyncManager = holder(context).cloudAutoSyncManager

    fun localAutoBackupManager(context: Context): LocalAutoBackupManager = holder(context).localAutoBackupManager

    fun appUpdateRepository(context: Context): AppUpdateRepository = holder(context).appUpdateRepository

    fun appUpdateManager(context: Context): AppUpdateManager = holder(context).appUpdateManager

    fun observeAppUpdateManagerInitialized(context: Context): StateFlow<Boolean> =
        holder(context).appUpdateManagerInitialized

    fun coverSearchService(context: Context): CoverSearchService = holder(context).coverSearchService

    fun bookMetadataSearchService(context: Context): BookMetadataSearchService =
        holder(context).bookMetadataSearchService

    fun ttsBackendRegistry(context: Context): TtsBackendRegistry = holder(context).ttsBackendRegistry

    fun ttsPlaybackController(context: Context): TtsPlaybackController = holder(context).ttsPlaybackController

    fun observeTtsActive(context: Context): StateFlow<Boolean> = holder(context).ttsActive

    fun isTtsActiveNow(): Boolean = instance?.ttsActive?.value == true

    fun cloudDirectoryScanner(context: Context): CloudDirectoryScanner = holder(context).cloudDirectoryScanner

    fun transferManager(context: Context): TransferManager = holder(context).transferManager

    fun extensionRepositoryManager(context: Context): ExtensionRepositoryManager =
        holder(context).extensionRepositoryManager

    fun onlineChapterAssetLoader(context: Context): OnlineChapterAssetLoader =
        holder(context).onlineChapterAssetLoader

    fun extensionDownloadExecutor(context: Context): ExtensionDownloadExecutor =
        holder(context).extensionDownloadExecutor
}
