package com.dollchestra.aperire.ui.discover

import android.annotation.SuppressLint
import android.app.Application
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.runtime.hasSatisfiedSessionCookies
import com.dollchestra.aperire.data.extension.runtime.isCookieDomainAllowed
import com.dollchestra.aperire.data.extension.runtime.parseWebViewDomainCookies
import com.dollchestra.aperire.domain.extension.ExtensionAuthSpec
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val STANDARD_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

private val AUTH_PAGE_PATH_SUFFIXES = listOf(
    "/login",
    "/signin",
    "/sign_in",
    "/signup",
    "/sign_up",
    "/register",
)

@Immutable
data class ExtensionLoginUiState(
    val extensionId: String = "",
    val extensionName: String = "",
    val authSpec: ExtensionAuthSpec? = null,
    val authStatus: ExtensionAuthStatus? = null,
    val isLoadingSpec: Boolean = true,
    val isVerifying: Boolean = false,
    val error: Throwable? = null,
)

class ExtensionLoginViewModel(
    application: Application,
    private val extensionId: String,
) : AndroidViewModel(application) {

    companion object {
        fun provideFactory(
            application: Application,
            extensionId: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ExtensionLoginViewModel(application, extensionId) as T
        }
    }

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)

    private val _uiState = MutableStateFlow(
        ExtensionLoginUiState(
            extensionId = extensionId,
            authStatus = extensionRepository.cachedAuthStatus(extensionId),
        )
    )
    val uiState: StateFlow<ExtensionLoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.authStatuses.collect { statuses ->
                _uiState.update { it.copy(authStatus = statuses[extensionId]) }
            }
        }
        loadSpec()
    }

    fun loadSpec() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSpec = true, error = null) }
            runCatching {
                val manifest = extensionRepository.getManifest(extensionId)
                val caps = extensionRepository.getCapabilities(extensionId)
                manifest.name to caps.auth
            }.onSuccess { (name, authSpec) ->
                _uiState.update {
                    it.copy(
                        extensionName = name,
                        authSpec = authSpec,
                        authStatus = if (authSpec != null) extensionRepository.cachedAuthStatus(extensionId) else null,
                        isLoadingSpec = false,
                    )
                }
                if (authSpec != null) {
                    launch { extensionRepository.revalidateAuthStatus(extensionId) }
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(isLoadingSpec = false, error = error) }
            }
        }
    }

    suspend fun syncCookiesAndVerify(domainCookies: Map<String, String>): Result<ExtensionAuthStatus> {
        if (_uiState.value.isVerifying) {
            return Result.success(_uiState.value.authStatus ?: ExtensionAuthStatus(isLoggedIn = false))
        }
        _uiState.update { it.copy(isVerifying = true) }
        return try {
            runCatching {
                extensionRepository.verifyAndSyncCookies(extensionId, domainCookies)
            }.onSuccess { verified ->
                _uiState.update { it.copy(authStatus = verified) }
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        } finally {
            _uiState.update { it.copy(isVerifying = false) }
        }
    }

    suspend fun signOut(domains: List<String>) {
        withContext(Dispatchers.IO) {
            extensionRepository.clearCookies(extensionId)
        }
        clearWebViewCookiesForDomains(domains)
        _uiState.update { it.copy(authStatus = ExtensionAuthStatus(isLoggedIn = false)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionLoginScreen(
    viewModel: ExtensionLoginViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val layoutDirection = LocalLayoutDirection.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf<String?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isPageLoading by remember { mutableStateOf(false) }
    var canWebGoBack by remember { mutableStateOf(false) }
    var autoVerifiedOnce by remember { mutableStateOf(false) }
    var lastProbedSignature by remember { mutableStateOf<Pair<String, Map<String, String>>?>(null) }

    val currentHost = remember(currentUrl, state.authSpec?.loginUrl) {
        (currentUrl ?: state.authSpec?.loginUrl)?.trim()?.toHttpUrlOrNull()?.host
    }

    val webBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = webBackState,
        isBackEnabled = canWebGoBack,
        onBackComplete = { webViewRef?.goBack() },
    )

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { view ->
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeAllViews()
                view.destroy()
            }
            webViewRef = null
        }
    }

    val performManualVerify: () -> Unit = {
        state.authSpec?.let { spec ->
            coroutineScope.launch {
                val cookies = collectWebViewCookies(spec.cookieDomains)
                viewModel.syncCookiesAndVerify(cookies)
                    .onSuccess { status ->
                        if (status.isLoggedIn) {
                            autoVerifiedOnce = true
                        } else {
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.discover_login_not_detected)
                            )
                        }
                    }
                    .onFailure { error ->
                        snackbarHostState.showSnackbar(
                            resolveDiscoverErrorMessage(context, error)
                        )
                    }
            }
        }
    }

    val probeUrlCandidate: (String, ExtensionAuthSpec) -> Unit = { url, authSpec ->
        if (!autoVerifiedOnce && state.authStatus?.isLoggedIn != true && !state.isVerifying) {
            val cookies = collectWebViewCookies(authSpec.cookieDomains)
            val signature = url to cookies
            if (signature != lastProbedSignature && shouldProbeSession(url, authSpec, cookies)) {
                lastProbedSignature = signature
                coroutineScope.launch {
                    viewModel.syncCookiesAndVerify(cookies).onSuccess { verified ->
                        if (verified.isLoggedIn) {
                            autoVerifiedOnce = true
                        }
                    }
                }
            }
        }
    }

    val titleText = if (state.extensionName.isNotBlank()) {
        stringResource(R.string.discover_login_title, state.extensionName)
    } else {
        stringResource(R.string.discover_account_sign_in)
    }

    AperireScaffold(
        title = {
            ExtensionLoginTopBarTitle(
                title = titleText,
                host = currentHost,
            )
        },
        modifier = modifier,
        onBack = onBack,
        featherEnabled = false,
        contentWidth = AperireContentWidth.FullBleed,
        contentHorizontalPadding = 0.dp,
        contentTopSpacing = 0.dp,
        contentBottomSpacing = 0.dp,
        actions = {
            if (state.authSpec != null) {
                ExpressiveToggleIconButton(
                    icon = AperireIcons.Refresh,
                    contentDescription = stringResource(R.string.discover_refresh),
                    tooltip = stringResource(R.string.discover_refresh),
                    onClick = {
                        lastProbedSignature = null
                        webViewRef?.reload()
                    },
                )
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    top = contentPadding.calculateTopPadding(),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                )
                .imePadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                ExtensionLoginContentBody(
                    state = state,
                    onRetry = viewModel::loadSpec,
                    onResetAutoVerify = {
                        autoVerifiedOnce = false
                        lastProbedSignature = null
                        currentUrl = state.authSpec?.loginUrl
                    },
                    onWebViewCreate = { webViewRef = it },
                    onProgressChange = { progress ->
                        loadProgress = progress
                        isPageLoading = progress in 1..99
                    },
                    onCanGoBackChange = { canWebGoBack = it },
                    onUrlChange = { url -> currentUrl = url },
                    onUrlVisit = { visitedUrl, authSpec ->
                        currentUrl = visitedUrl
                        probeUrlCandidate(visitedUrl, authSpec)
                    },
                    onPageFinish = { finishedUrl, authSpec ->
                        isPageLoading = false
                        currentUrl = finishedUrl
                        probeUrlCandidate(finishedUrl, authSpec)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                ExtensionLoginProgressBar(
                    isPageLoading = isPageLoading,
                    isVerifying = state.isVerifying,
                    loadProgress = loadProgress,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            AnimatedVisibility(
                visible = state.authSpec != null && !isImeVisible,
                enter = expandVertically(animationSpec = MotionTokens.SnappyNoBounceIntSize) + fadeIn(),
                exit = shrinkVertically(animationSpec = MotionTokens.SnappyNoBounceIntSize) + fadeOut(),
            ) {
                ExtensionLoginBottomBar(
                    isLoggedIn = state.authStatus?.isLoggedIn == true,
                    isVerifying = state.isVerifying,
                    displayName = state.authStatus?.displayName,
                    onVerify = performManualVerify,
                    onSignOut = {
                        val spec = state.authSpec ?: return@ExtensionLoginBottomBar
                        coroutineScope.launch {
                            viewModel.signOut(spec.cookieDomains)
                            autoVerifiedOnce = false
                            lastProbedSignature = null
                            currentUrl = spec.loginUrl
                            webViewRef?.loadUrl(spec.loginUrl)
                        }
                    },
                    onDone = onBack,
                )
            }
        }
    }
}

@Composable
private fun ExtensionLoginTopBarTitle(
    title: String,
    host: String?,
) {
    if (host.isNullOrBlank()) {
        Text(
            text = title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = host,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExtensionLoginProgressBar(
    isPageLoading: Boolean,
    isVerifying: Boolean,
    loadProgress: Int,
    modifier: Modifier = Modifier,
) {
    if (!isPageLoading && !isVerifying) return
    if (isVerifying || loadProgress <= 0 || loadProgress >= 100) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(2.dp),
        )
    } else {
        LinearProgressIndicator(
            progress = { loadProgress / 100f },
            modifier = modifier
                .fillMaxWidth()
                .height(2.dp),
        )
    }
}

@Composable
private fun ExtensionLoginBottomBar(
    isLoggedIn: Boolean,
    isVerifying: Boolean,
    displayName: String?,
    onVerify: () -> Unit,
    onSignOut: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
            AnimatedContent(
                targetState = isLoggedIn,
                transitionSpec = { MotionTokens.crossfadeTransition(sizeAnimationSpec = null) },
                label = "ExtensionLoginBottomBarState",
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { loggedIn ->
                if (loggedIn) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Person,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (!displayName.isNullOrBlank()) {
                                stringResource(R.string.discover_login_synced_as, displayName)
                            } else {
                                stringResource(R.string.discover_login_synced)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onSignOut, shape = PillShape) {
                            Text(stringResource(R.string.discover_account_sign_out))
                        }
                        Button(onClick = onDone, shape = PillShape) {
                            Text(
                                text = stringResource(R.string.discover_login_sync_done),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isVerifying) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = AperireIcons.AccountCircle,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isVerifying) {
                                    R.string.discover_login_verifying
                                } else {
                                    R.string.discover_account_not_signed_in
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = onVerify,
                            enabled = !isVerifying,
                            shape = PillShape,
                        ) {
                            Text(
                                text = stringResource(R.string.discover_login_verify_session),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExtensionLoginContentBody(
    state: ExtensionLoginUiState,
    onRetry: () -> Unit,
    onResetAutoVerify: () -> Unit,
    onWebViewCreate: (WebView) -> Unit,
    onProgressChange: (Int) -> Unit,
    onCanGoBackChange: (Boolean) -> Unit,
    onUrlChange: (String) -> Unit,
    onUrlVisit: (String, ExtensionAuthSpec) -> Unit,
    onPageFinish: (String, ExtensionAuthSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentOnResetAutoVerify by rememberUpdatedState(onResetAutoVerify)
    val error = state.error
    val authSpec = state.authSpec
    when {
        state.isLoadingSpec -> {
            Box(contentAlignment = Alignment.Center, modifier = modifier) {
                ContainedLoadingIndicator()
            }
        }

        error != null -> {
            Box(contentAlignment = Alignment.Center, modifier = modifier) {
                AperireEmptyState(
                    title = stringResource(R.string.discover_error_title),
                    description = resolveDiscoverErrorMessage(context, error),
                    icon = AperireIcons.ErrorOutline,
                    decoration = AperireEmptyStateDecoration.Interrupted,
                    tone = AperireEmptyStateTone.Error,
                    action = {
                        Button(onClick = onRetry, shape = PillShape) {
                            Text(stringResource(R.string.discover_retry))
                        }
                    },
                )
            }
        }

        authSpec == null -> {
            Box(contentAlignment = Alignment.Center, modifier = modifier) {
                AperireEmptyState(
                    title = stringResource(R.string.discover_login_unsupported),
                    description = state.extensionName,
                    icon = AperireIcons.NoAccounts,
                    decoration = AperireEmptyStateDecoration.Interrupted,
                )
            }
        }

        else -> {
            LaunchedEffect(authSpec.loginUrl) {
                currentOnResetAutoVerify()
            }
            ExtensionAuthWebView(
                authSpec = authSpec,
                onWebViewCreate = onWebViewCreate,
                onProgressChange = onProgressChange,
                onCanGoBackChange = onCanGoBackChange,
                onUrlChange = onUrlChange,
                onUrlVisit = { visitedUrl -> onUrlVisit(visitedUrl, authSpec) },
                onPageFinish = { finishedUrl -> onPageFinish(finishedUrl, authSpec) },
                modifier = modifier,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExtensionAuthWebView(
    authSpec: ExtensionAuthSpec,
    onWebViewCreate: (WebView) -> Unit,
    onProgressChange: (Int) -> Unit,
    onCanGoBackChange: (Boolean) -> Unit,
    onUrlChange: (String) -> Unit,
    onUrlVisit: (String) -> Unit,
    onPageFinish: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnProgressChange by rememberUpdatedState(onProgressChange)
    val currentOnCanGoBackChange by rememberUpdatedState(onCanGoBackChange)
    val currentOnUrlChange by rememberUpdatedState(onUrlChange)
    val currentOnUrlVisit by rememberUpdatedState(onUrlVisit)
    val currentOnPageFinish by rememberUpdatedState(onPageFinish)

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.userAgentString = STANDARD_MOBILE_UA

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        currentOnProgressChange(newProgress)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                        return scheme != "https" && scheme != "http"
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        currentOnProgressChange(10)
                        currentOnCanGoBackChange(view?.canGoBack() == true)
                        if (!url.isNullOrBlank()) {
                            currentOnUrlChange(url)
                        }
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        currentOnCanGoBackChange(view?.canGoBack() == true)
                        if (!url.isNullOrBlank()) {
                            currentOnUrlVisit(url)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        currentOnProgressChange(100)
                        currentOnCanGoBackChange(view?.canGoBack() == true)
                        if (!url.isNullOrBlank()) {
                            currentOnPageFinish(url)
                        }
                    }
                }

                onWebViewCreate(this)
                loadUrl(authSpec.loginUrl)
            }
        },
        modifier = modifier,
    )
}

internal fun shouldProbeSession(
    finishedUrl: String,
    authSpec: ExtensionAuthSpec,
    domainCookies: Map<String, String>,
): Boolean {
    val parsedFinished = finishedUrl.trim().toHttpUrlOrNull() ?: return false
    if (!isCookieDomainAllowed(parsedFinished.host, authSpec.cookieDomains)) return false

    val finishedPath = parsedFinished.encodedPath.lowercase().trimEnd('/').ifEmpty { "/" }
    val loginPath = authSpec.loginUrl.trim().toHttpUrlOrNull()
        ?.encodedPath
        ?.lowercase()
        ?.trimEnd('/')
        ?.ifEmpty { "/" }
    if (loginPath != null && (finishedPath == loginPath || finishedPath.startsWith("$loginPath/"))) {
        return false
    }
    if (AUTH_PAGE_PATH_SUFFIXES.any { suffix -> finishedPath == suffix || finishedPath.endsWith(suffix) }) {
        return false
    }

    val candidateCookies = parseWebViewDomainCookies(domainCookies)
    return hasSatisfiedSessionCookies(candidateCookies, authSpec)
}

internal fun collectWebViewCookies(domains: List<String>): Map<String, String> {
    val cookieManager = CookieManager.getInstance()
    cookieManager.flush()
    val collected = LinkedHashMap<String, String>()
    for (rawDomain in domains) {
        val host = rawDomain.trim().trimStart('.')
        if (host.isEmpty()) continue
        val header = cookieManager.getCookie("https://$host")?.trim().orEmpty()
        if (header.isNotEmpty()) {
            collected[host] = header
        }
    }
    return collected
}

internal fun clearWebViewCookiesForDomains(domains: List<String>) {
    val cookieManager = CookieManager.getInstance()
    val hosts = domains.map { it.trim().trimStart('.') }.filter { it.isNotEmpty() }
    for (host in hosts) {
        val url = "https://$host"
        val existing = cookieManager.getCookie(url).orEmpty()
        if (existing.isNotBlank()) {
            existing.split(";").forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    // __Host- and __Secure- cookies require the Secure attribute to expire in Chromium.
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Path=/; Secure")
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Path=/")
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Domain=$host; Path=/; Secure")
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Domain=.$host; Path=/; Secure")
                }
            }
        }
    }
    cookieManager.flush()
}
