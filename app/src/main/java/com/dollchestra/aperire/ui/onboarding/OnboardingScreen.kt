package com.dollchestra.aperire.ui.onboarding

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.domain.system.WebDavProtocol
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryPickerSheet
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.ThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.runWithReveal
import com.dollchestra.aperire.ui.navigation.findActivity
import com.dollchestra.aperire.ui.settings.AccountsSettingsViewModel
import com.dollchestra.aperire.ui.settings.AccountsUiEvent
import com.dollchestra.aperire.ui.settings.AccountsUiState
import com.dollchestra.aperire.ui.settings.AppearanceSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookManagementSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookshelfSettingsViewModel
import com.dollchestra.aperire.ui.settings.StorageSettingsViewModel
import com.dollchestra.aperire.ui.settings.StorageUiEvent
import java.util.Locale
import kotlinx.coroutines.launch

// region 1. Contracts & State

enum class OnboardingStep {
    Welcome,
    Appearance,
    CloudSync,
    StorageAndPermissions,
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.Welcome,
    val expandedCloudService: CloudServiceType? = null,
    val currentLanguage: AppLanguage = AppLanguage.System,
    val appearanceSettings: AppearanceSettings = AppearanceSettings(),
    val skeuomorphicCover: Boolean = true,
    val accountsState: AccountsUiState = AccountsUiState(),
    val bookManagementSettings: BookManagementSettings = BookManagementSettings(),
    val persistedUris: Set<String> = emptySet(),
    val localBackupSettings: LocalBackupSettings = LocalBackupSettings(),
    val requiresNotificationPermission: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    val isNotificationGranted: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
) {
    val configuredCloudCount: Int
        get() = listOf(
            accountsState.googleProfile.isConfigured,
            accountsState.oneDriveProfile.isConfigured,
            accountsState.savedConfig.isValid,
            accountsState.savedS3Config.isValid,
        ).count { it }

    val hasAnyCloudConfigured: Boolean
        get() = configuredCloudCount > 0

    val hasAnyScanDirectory: Boolean
        get() = bookManagementSettings.scanDirectories.isNotEmpty() ||
            bookManagementSettings.cloudScanDirectories.isNotEmpty()
}

sealed interface OnboardingAction {
    data object NextStep : OnboardingNavAction
    data object PreviousStep : OnboardingNavAction
    data object Skip : OnboardingNavAction
    data class Finish(val openImport: Boolean) : OnboardingNavAction
    data object OpenLocalRestore : OnboardingNavAction

    data class SelectLanguage(val language: AppLanguage) : OnboardingAppearanceAction
    data class SelectDarkMode(val mode: DarkModePreference) : OnboardingAppearanceAction
    data class ToggleAmoledDark(val enabled: Boolean) : OnboardingAppearanceAction
    data class SelectSeedColor(val hex: String) : OnboardingAppearanceAction
    data class ToggleSkeuomorphicCover(val enabled: Boolean) : OnboardingAppearanceAction

    data class ExpandCloudService(val service: CloudServiceType) : OnboardingCloudAction
    data object CollapseCloudService : OnboardingCloudAction
    data class SelectWebDavProtocol(val protocol: WebDavProtocol) : OnboardingWebDavAction
    data class UpdateWebDavUrl(val url: String) : OnboardingWebDavAction
    data class UpdateWebDavUsername(val username: String) : OnboardingWebDavAction
    data class UpdateWebDavPassword(val password: String) : OnboardingWebDavAction
    data class UpdateWebDavRootDir(val dir: String) : OnboardingWebDavAction
    data object TestWebDavConnection : OnboardingWebDavAction
    data object SaveWebDavConfig : OnboardingWebDavAction
    data object ClearWebDavConfig : OnboardingWebDavAction
    data class SelectS3Protocol(val protocol: WebDavProtocol) : OnboardingS3Action
    data class UpdateS3Endpoint(val endpoint: String) : OnboardingS3Action
    data class UpdateS3Region(val region: String) : OnboardingS3Action
    data class UpdateS3Bucket(val bucket: String) : OnboardingS3Action
    data class UpdateS3AccessKey(val accessKeyId: String) : OnboardingS3Action
    data class UpdateS3SecretKey(val secretAccessKey: String) : OnboardingS3Action
    data class UpdateS3RootDir(val dir: String) : OnboardingS3Action
    data class ToggleS3PathStyle(val pathStyle: Boolean) : OnboardingS3Action
    data object TestS3Connection : OnboardingS3Action
    data object SaveS3Config : OnboardingS3Action
    data object ClearS3Config : OnboardingS3Action
    data object SignInGoogle : OnboardingCloudAction
    data object SignOutGoogle : OnboardingCloudAction
    data object SignInOneDrive : OnboardingCloudAction
    data object SignOutOneDrive : OnboardingCloudAction

    data object RequestAddLocalScanDirectory : OnboardingStorageAction
    data class RemoveLocalScanDirectory(val path: String) : OnboardingStorageAction
    data class RequestAddCloudScanDirectory(val service: CloudServiceType) : OnboardingStorageAction
    data class RemoveCloudScanDirectory(val directoryId: String) : OnboardingStorageAction
    data class ToggleAutoSyncOnLaunch(val enabled: Boolean) : OnboardingStorageAction
    data object RequestLocalBackupDirectory : OnboardingStorageAction
    data object RequestNotificationPermission : OnboardingStorageAction
}

private sealed interface OnboardingNavAction : OnboardingAction
private sealed interface OnboardingAppearanceAction : OnboardingAction
private sealed interface OnboardingCloudAction : OnboardingAction
private sealed interface OnboardingWebDavAction : OnboardingCloudAction
private sealed interface OnboardingS3Action : OnboardingCloudAction
private sealed interface OnboardingStorageAction : OnboardingAction

private object OnboardingDefaults {
    val HorizontalPadding = 20.dp
    val TopBarHeight = 56.dp
    val BottomBarHorizontalPadding = 20.dp
    val BottomBarTopFadePadding = 20.dp
    val BottomBarBottomPadding = 16.dp
    val ActionButtonHeight = 50.dp
    const val STAGE_SPRING_DAMPING = Spring.DampingRatioNoBouncy
    const val STAGE_SPRING_STIFFNESS = 280f
    // Keeps spring termination sub-pixel across the 150dp vertical travel between steps.
    const val STAGE_PROGRESS_VISIBILITY_THRESHOLD = 0.0005f
    const val MONOGRAPH_NUDGE_DEG = 16f
    const val BUTTON_PRESS_SCALE = 0.976f
}

internal fun OnboardingStep.chapterLabelRes(): Int = when (this) {
    OnboardingStep.Welcome -> R.string.onboarding_step_label_welcome
    OnboardingStep.Appearance -> R.string.onboarding_step_label_appearance
    OnboardingStep.CloudSync -> R.string.onboarding_step_label_cloud
    OnboardingStep.StorageAndPermissions -> R.string.onboarding_step_label_storage
}

internal fun OnboardingStep.folioNumber(): String =
    String.format(Locale.US, "%02d", ordinal + 1)

// endregion

// region 2. Stateful Host Screen

@Composable
fun OnboardingScreen(
    onComplete: (openImport: Boolean) -> Unit,
    onOpenLocalRestore: () -> Unit,
    modifier: Modifier = Modifier,
    appearanceViewModel: AppearanceSettingsViewModel = viewModel(),
    bookshelfSettingsViewModel: BookshelfSettingsViewModel = viewModel(),
    accountsViewModel: AccountsSettingsViewModel = viewModel(),
    bookManagementViewModel: BookManagementSettingsViewModel = viewModel(),
    storageViewModel: StorageSettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val systemInDark = isSystemInDarkTheme()
    val themeRevealController = LocalThemeRevealController.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val appearanceSettings by appearanceViewModel.settings.collectAsStateWithLifecycle()
    val currentLanguage by appearanceViewModel.currentLanguage.collectAsStateWithLifecycle()
    val bookshelfSettings by bookshelfSettingsViewModel.settings.collectAsStateWithLifecycle()
    val accountsState by accountsViewModel.uiState.collectAsStateWithLifecycle()
    val bookManagementSettings by bookManagementViewModel.settings.collectAsStateWithLifecycle()
    val persistedUris by bookManagementViewModel.persistedUris.collectAsStateWithLifecycle()
    val localBackupSettings by storageViewModel.localBackupSettings.collectAsStateWithLifecycle()

    var currentStep by rememberSaveable { mutableStateOf(OnboardingStep.Welcome) }
    var expandedCloudService by rememberSaveable { mutableStateOf<CloudServiceType?>(null) }
    var pickingCloudService by remember { mutableStateOf<CloudServiceType?>(null) }
    var isNotificationGranted by remember {
        mutableStateOf(checkNotificationPermissionGranted(context))
    }

    val permissionRevokedMsg by rememberUpdatedState(stringResource(R.string.bookshelf_import_permission_revoked))

    LifecycleResumeEffect(accountsViewModel, bookManagementViewModel) {
        accountsViewModel.onHostResumed()
        bookManagementViewModel.refreshPersistedUris()
        isNotificationGranted = checkNotificationPermissionGranted(context)
        onPauseOrDispose {}
    }

    LaunchedEffect(accountsViewModel) {
        accountsViewModel.events.collect { event ->
            when (event) {
                is AccountsUiEvent.ShowSnackbar -> {
                    val text = if (event.arg != null) {
                        currentResources.getString(event.messageRes, event.arg)
                    } else {
                        currentResources.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    LaunchedEffect(storageViewModel) {
        storageViewModel.events.collect { event ->
            when (event) {
                is StorageUiEvent.ShowSnackbar -> {
                    val text = if (event.arg != null) {
                        currentResources.getString(event.messageRes, event.arg)
                    } else {
                        currentResources.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(text)
                }
                is StorageUiEvent.ShowPluralSnackbar -> {
                    val text = currentResources.getQuantityString(
                        event.messageRes,
                        event.quantity,
                        event.quantity,
                    )
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    LaunchedEffect(accountsState.pendingGoogleAuthScopes) {
        handlePendingGoogleAuthScopes(
            context = context,
            scopes = accountsState.pendingGoogleAuthScopes,
            accountsViewModel = accountsViewModel,
        )
    }

    val scanDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        uri?.let {
            bookManagementViewModel.addScanDirectory(
                uri = it,
                onPermissionRevoked = {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(permissionRevokedMsg)
                    }
                },
            )
        }
    }

    val backupDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        uri?.let { storageViewModel.setAutoBackupDirectory(it) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        isNotificationGranted = granted || checkNotificationPermissionGranted(context)
    }

    val shouldInterceptBack = (currentStep == OnboardingStep.CloudSync && expandedCloudService != null) ||
        currentStep != OnboardingStep.Welcome

    ScopedNavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = shouldInterceptBack,
    ) {
        if (currentStep == OnboardingStep.CloudSync && expandedCloudService != null) {
            expandedCloudService = null
        } else {
            currentStep = currentStep.previousOrSame()
        }
    }

    val uiState = OnboardingUiState(
        step = currentStep,
        expandedCloudService = expandedCloudService,
        currentLanguage = currentLanguage,
        appearanceSettings = appearanceSettings,
        skeuomorphicCover = bookshelfSettings.skeuomorphicCover,
        accountsState = accountsState,
        bookManagementSettings = bookManagementSettings,
        persistedUris = persistedUris,
        localBackupSettings = localBackupSettings,
        requiresNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        isNotificationGranted = isNotificationGranted,
    )

    OnboardingContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                is OnboardingNavAction -> dispatchOnboardingNavAction(
                    action = action,
                    currentStep = currentStep,
                    expandedCloudService = expandedCloudService,
                    onStepChange = { currentStep = it },
                    onExpandedCloudChange = { expandedCloudService = it },
                    onComplete = onComplete,
                    onOpenLocalRestore = onOpenLocalRestore,
                )
                is OnboardingAppearanceAction -> dispatchOnboardingAppearanceAction(
                    action = action,
                    context = context,
                    appearanceSettings = appearanceSettings,
                    systemInDark = systemInDark,
                    themeRevealController = themeRevealController,
                    appearanceViewModel = appearanceViewModel,
                    bookshelfSettingsViewModel = bookshelfSettingsViewModel,
                )
                is OnboardingCloudAction -> dispatchOnboardingCloudAction(
                    action = action,
                    context = context,
                    accountsViewModel = accountsViewModel,
                    onExpandedCloudChange = { expandedCloudService = it },
                )
                is OnboardingStorageAction -> dispatchOnboardingStorageAction(
                    action = action,
                    bookManagementViewModel = bookManagementViewModel,
                    onLaunchLocalScanDir = { scanDirLauncher.launch(null) },
                    onPickCloudService = { pickingCloudService = it },
                    onLaunchBackupDir = { backupDirLauncher.launch(null) },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }
        },
    )

    pickingCloudService?.let { serviceType ->
        CloudDirectoryPickerSheet(
            serviceType = serviceType,
            onDirectorySelected = { dir ->
                bookManagementViewModel.addCloudScanDirectory(dir)
                pickingCloudService = null
            },
            onDismissRequest = { pickingCloudService = null },
        )
    }
}

// endregion

// region 3. Print Spread & Monograph Shell

@Composable
fun OnboardingContent(
    uiState: OnboardingUiState,
    onAction: (OnboardingAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val coroutineScope = rememberCoroutineScope()
    val stepScrollStates = remember { mutableStateMapOf<OnboardingStep, ScrollState>() }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val stageOriginInRoot = remember { mutableStateOf(Offset.Zero) }
    val appearanceSlotBaseCenterY = remember { mutableStateOf<Float?>(null) }

    val scrollForStep: (Int) -> Float = { stepIndex ->
        val step = OnboardingStep.entries[stepIndex.coerceIn(0, OnboardingStep.entries.lastIndex)]
        stepScrollStates[step]?.value?.toFloat() ?: 0f
    }

    val stageProgressState = animateFloatAsState(
        targetValue = uiState.step.ordinal.toFloat(),
        animationSpec = spring(
            dampingRatio = OnboardingDefaults.STAGE_SPRING_DAMPING,
            stiffness = OnboardingDefaults.STAGE_SPRING_STIFFNESS,
            visibilityThreshold = OnboardingDefaults.STAGE_PROGRESS_VISIBILITY_THRESHOLD,
        ),
        visibilityThreshold = OnboardingDefaults.STAGE_PROGRESS_VISIBILITY_THRESHOLD,
        label = "onboarding_monograph_stage_progress",
    )

    val monographNudgeAnim = remember { Animatable(0f) }
    val triggerMonographNudge: () -> Unit = {
        haptics.click()
        coroutineScope.launch {
            monographNudgeAnim.snapTo(OnboardingDefaults.MONOGRAPH_NUDGE_DEG)
            monographNudgeAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.canvasContainer)
            .onGloballyPositioned { coords ->
                stageOriginInRoot.value = coords.positionInRoot()
            },
    ) {
        // Layer 0: 共享纸本对开折页、印刷版心线、十字套准标与极淡盲压花影
        OnboardingPrintSpreadBackdrop(
            stageProgress = { stageProgressState.value },
            scrollParallaxPx = { scrollForStep(uiState.step.ordinal) },
        )

        // Layer 1: 透明编辑内容骨架（出版物运行页眉 + 步骤内容 + 纸面渐变底栏）
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                OnboardingRunningHeader(
                    step = uiState.step,
                    stageProgress = { stageProgressState.value },
                    expandedCloudService = uiState.expandedCloudService,
                    currentLanguage = uiState.currentLanguage,
                    onBack = { onAction(OnboardingAction.PreviousStep) },
                    onSkip = { onAction(OnboardingAction.Skip) },
                    onSelectLanguage = { onAction(OnboardingAction.SelectLanguage(it)) },
                )
            },
            bottomBar = {
                OnboardingBottomBar(
                    uiState = uiState,
                    onAction = onAction,
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { contentPadding ->
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .imePadding(),
            ) {
                AnimatedContent(
                    targetState = uiState.step,
                    transitionSpec = {
                        val direction = MotionTokens.resolveSlideDirection(
                            orderedItems = OnboardingStep.entries,
                            initial = initialState,
                            target = targetState,
                        )
                        MotionTokens.horizontalSlideTransition(
                            direction = direction,
                            sizeTransform = null,
                        )
                    },
                    label = "onboarding_step_transition",
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = AdaptiveBreakpoints.EditorialContentMaxWidth),
                ) { step ->
                    val scrollState = rememberScrollState()
                    SideEffect {
                        stepScrollStates[step] = scrollState
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .aperireTopEdgeFade(
                                scrollOffsetPxProvider = { scrollState.value.toFloat() },
                            )
                            .verticalScroll(scrollState)
                            .padding(
                                horizontal = OnboardingDefaults.HorizontalPadding,
                                vertical = 10.dp,
                            ),
                    ) {
                        when (step) {
                            OnboardingStep.Welcome -> OnboardingWelcomeStep(
                                onNudgeMonograph = triggerMonographNudge,
                                onOpenLocalRestore = { onAction(OnboardingAction.OpenLocalRestore) },
                            )
                            OnboardingStep.Appearance -> OnboardingAppearanceStep(
                                settings = uiState.appearanceSettings,
                                skeuomorphicCover = uiState.skeuomorphicCover,
                                onNudgeMonograph = triggerMonographNudge,
                                onSpecimenSlotCenterY = { centerYInRoot ->
                                    appearanceSlotBaseCenterY.value =
                                        centerYInRoot - stageOriginInRoot.value.y + scrollState.value.toFloat()
                                },
                                onAction = onAction,
                            )
                            OnboardingStep.CloudSync -> OnboardingCloudSyncStep(
                                accountsState = uiState.accountsState,
                                configuredCloudCount = uiState.configuredCloudCount,
                                expandedService = uiState.expandedCloudService,
                                onAction = onAction,
                            )
                            OnboardingStep.StorageAndPermissions -> OnboardingStoragePermissionsStep(
                                uiState = uiState,
                                onAction = onAction,
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }
        }

        // Layer 2: 全流程唯一共享的精装实体文库本（触控穿透给下方热区，仅吊坠热区响应物理把玩）
        OnboardingSharedMonograph(
            stageProgress = { stageProgressState.value },
            scrollForStepPx = scrollForStep,
            tapNudgeDeg = { monographNudgeAnim.value },
            appearanceSlotCenterYInStage = { appearanceSlotBaseCenterY.value },
            skeuomorphicCover = uiState.skeuomorphicCover,
            topSystemInset = statusBarTop,
            onCharmImpulse = { impulseDeg ->
                coroutineScope.launch {
                    monographNudgeAnim.animateTo(
                        targetValue = 0f,
                        initialVelocity = impulseDeg * 14f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                    )
                }
            },
        )
    }
}

@Composable
private fun OnboardingRunningHeader(
    step: OnboardingStep,
    stageProgress: () -> Float,
    expandedCloudService: CloudServiceType?,
    currentLanguage: AppLanguage,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val showBack = step != OnboardingStep.Welcome || expandedCloudService != null
    val totalSteps = OnboardingStep.entries.size
    var languageMenuExpanded by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = AdaptiveBreakpoints.EditorialContentMaxWidth)
                .height(OnboardingDefaults.TopBarHeight)
                .padding(horizontal = 12.dp),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showBack,
                enter = fadeIn(MotionTokens.smoothPlacement()),
                exit = fadeOut(MotionTokens.smoothPlacement()),
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(DesignSystemR.string.action_back),
                    )
                }
            }

            // 极简出版物页眉：衬线页码 + 章节名
            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                label = "onboarding_running_header_folio",
                modifier = Modifier.align(Alignment.Center),
            ) { activeStep ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${activeStep.folioNumber()} / ${String.format(Locale.US, "%02d", totalSteps)}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Serif,
                            letterSpacing = 1.2.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.outline,
                    )
                    Text(
                        text = stringResource(activeStep.chapterLabelRes()),
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                if (step == OnboardingStep.Welcome) {
                    Surface(
                        shape = PillShape,
                        color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.84f),
                        contentColor = colorScheme.onSurface,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.40f else 0.45f),
                        ),
                        onClick = { languageMenuExpanded = true },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Language,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(currentLanguage.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    MaterialTheme(shapes = Shapes(), typography = Typography()) {
                        DropdownMenuPopup(
                            expanded = languageMenuExpanded,
                            onDismissRequest = { languageMenuExpanded = false },
                        ) {
                            DropdownMenuGroup(
                                shapes = MenuDefaults.groupShapes(),
                                modifier = Modifier
                                    .heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                AppLanguage.entries.forEachIndexed { index, language ->
                                    SelectableDropdownMenuItem(
                                        text = { Text(stringResource(language.labelRes)) },
                                        selected = language == currentLanguage,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            languageMenuExpanded = false
                                            onSelectLanguage(language)
                                        },
                                        shapes = MenuDefaults.itemShape(
                                            index = index,
                                            count = AppLanguage.entries.size
                                        ),
                                        selectedLeadingIcon = {
                                            Icon(
                                                AperireIcons.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    TextButton(
                        onClick = onSkip,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_action_skip),
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 极细发丝进度基准线 + 末端墨点光标，在 Draw 阶段连续随 stageProgress 延伸
        val trackColor = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.24f else 0.30f)
        val activeColor = colorScheme.primary
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .drawBehind {
                    val midY = size.height * 0.5f
                    drawLine(
                        color = trackColor,
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                    val fraction = ((stageProgress() + 1f) / totalSteps.toFloat()).coerceIn(0.25f, 1f)
                    val endX = size.width * fraction
                    drawLine(
                        color = activeColor,
                        start = Offset(0f, midY),
                        end = Offset(endX, midY),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                    drawCircle(
                        color = activeColor,
                        radius = 2.dp.toPx(),
                        center = Offset(endX.coerceAtMost(size.width - 2.dp.toPx()), midY),
                    )
                },
        )
    }
}

@Composable
private fun OnboardingBottomBar(
    uiState: OnboardingUiState,
    onAction: (OnboardingAction) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val canvasColor = colorScheme.canvasContainer

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.36f to canvasColor.copy(alpha = 0.90f),
                        1.0f to canvasColor,
                    ),
                )
            }
            .navigationBarsPadding()
            .padding(
                start = OnboardingDefaults.BottomBarHorizontalPadding,
                end = OnboardingDefaults.BottomBarHorizontalPadding,
                top = OnboardingDefaults.BottomBarTopFadePadding,
                bottom = OnboardingDefaults.BottomBarBottomPadding,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = AdaptiveBreakpoints.EditorialContentMaxWidth),
        ) {
            when (uiState.step) {
                OnboardingStep.Welcome -> {
                    OnboardingPrimaryActionButton(
                        label = stringResource(R.string.onboarding_action_get_started),
                        showTrailingArrow = true,
                        onClick = { onAction(OnboardingAction.NextStep) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OnboardingStep.Appearance -> {
                    OnboardingDualActionRow(
                        secondaryLabel = stringResource(R.string.onboarding_action_previous),
                        primaryLabel = stringResource(R.string.onboarding_action_next),
                        onSecondaryClick = { onAction(OnboardingAction.PreviousStep) },
                        onPrimaryClick = { onAction(OnboardingAction.NextStep) },
                    )
                }
                OnboardingStep.CloudSync -> {
                    val isCardExpanded = uiState.expandedCloudService != null
                    OnboardingDualActionRow(
                        secondaryLabel = stringResource(
                            if (isCardExpanded) {
                                R.string.onboarding_cloud_other_services
                            } else {
                                R.string.onboarding_action_previous
                            },
                        ),
                        primaryLabel = stringResource(
                            if (uiState.hasAnyCloudConfigured) {
                                R.string.onboarding_action_next
                            } else {
                                R.string.onboarding_action_later
                            },
                        ),
                        onSecondaryClick = {
                            if (isCardExpanded) {
                                onAction(OnboardingAction.CollapseCloudService)
                            } else {
                                onAction(OnboardingAction.PreviousStep)
                            }
                        },
                        onPrimaryClick = { onAction(OnboardingAction.NextStep) },
                    )
                }
                OnboardingStep.StorageAndPermissions -> {
                    if (uiState.hasAnyScanDirectory) {
                        OnboardingDualActionRow(
                            secondaryLabel = stringResource(R.string.onboarding_action_enter_bookshelf),
                            primaryLabel = stringResource(R.string.onboarding_action_start_import),
                            onSecondaryClick = { onAction(OnboardingAction.Finish(openImport = false)) },
                            onPrimaryClick = { onAction(OnboardingAction.Finish(openImport = true)) },
                        )
                    } else {
                        OnboardingDualActionRow(
                            secondaryLabel = stringResource(R.string.onboarding_action_previous),
                            primaryLabel = stringResource(R.string.onboarding_action_enter_bookshelf),
                            onSecondaryClick = { onAction(OnboardingAction.PreviousStep) },
                            onPrimaryClick = { onAction(OnboardingAction.Finish(openImport = false)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingDualActionRow(
    secondaryLabel: String,
    primaryLabel: String,
    onSecondaryClick: () -> Unit,
    onPrimaryClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OnboardingSecondaryActionButton(
            label = secondaryLabel,
            onClick = onSecondaryClick,
            modifier = Modifier.weight(1f),
        )
        OnboardingPrimaryActionButton(
            label = primaryLabel,
            showTrailingArrow = false,
            onClick = onPrimaryClick,
            modifier = Modifier.weight(1.4f),
        )
    }
}

@Composable
private fun OnboardingPrimaryActionButton(
    label: String,
    showTrailingArrow: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) OnboardingDefaults.BUTTON_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "onboarding_primary_press_scale",
    )

    Button(
        onClick = onClick,
        shape = PillShape,
        interactionSource = interactionSource,
        modifier = modifier
            .height(OnboardingDefaults.ActionButtonHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (showTrailingArrow) {
                Icon(
                    imageVector = AperireIcons.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardingSecondaryActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) OnboardingDefaults.BUTTON_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "onboarding_secondary_press_scale",
    )

    OutlinedButton(
        onClick = onClick,
        shape = PillShape,
        interactionSource = interactionSource,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.76f else 0.86f),
        ),
        border = BorderStroke(
            width = 1.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.65f),
        ),
        modifier = modifier
            .height(OnboardingDefaults.ActionButtonHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

// endregion

// region 4. Action Dispatchers & Helpers

private fun dispatchOnboardingNavAction(
    action: OnboardingNavAction,
    currentStep: OnboardingStep,
    expandedCloudService: CloudServiceType?,
    onStepChange: (OnboardingStep) -> Unit,
    onExpandedCloudChange: (CloudServiceType?) -> Unit,
    onComplete: (Boolean) -> Unit,
    onOpenLocalRestore: () -> Unit,
) {
    when (action) {
        OnboardingAction.NextStep -> {
            onExpandedCloudChange(null)
            onStepChange(currentStep.nextOrSame())
        }
        OnboardingAction.PreviousStep -> {
            if (currentStep == OnboardingStep.CloudSync && expandedCloudService != null) {
                onExpandedCloudChange(null)
            } else {
                onStepChange(currentStep.previousOrSame())
            }
        }
        OnboardingAction.Skip -> onComplete(false)
        is OnboardingAction.Finish -> onComplete(action.openImport)
        OnboardingAction.OpenLocalRestore -> onOpenLocalRestore()
    }
}

private fun dispatchOnboardingAppearanceAction(
    action: OnboardingAppearanceAction,
    context: android.content.Context,
    appearanceSettings: AppearanceSettings,
    systemInDark: Boolean,
    themeRevealController: ThemeRevealController?,
    appearanceViewModel: AppearanceSettingsViewModel,
    bookshelfSettingsViewModel: BookshelfSettingsViewModel,
) {
    when (action) {
        is OnboardingAction.SelectLanguage -> {
            if (appearanceViewModel.setLanguage(action.language)) {
                context.findActivity()?.recreate()
            }
        }
        is OnboardingAction.SelectDarkMode -> {
            val shouldReveal = appearanceSettings.hasSurfaceDifference(
                appearanceSettings.copy(darkMode = action.mode),
                systemInDark,
            )
            themeRevealController.runWithReveal(shouldReveal) {
                appearanceViewModel.setDarkMode(action.mode)
            }
        }
        is OnboardingAction.ToggleAmoledDark -> {
            val shouldReveal = appearanceSettings.hasSurfaceDifference(
                appearanceSettings.copy(amoledDark = action.enabled),
                systemInDark,
            )
            themeRevealController.runWithReveal(shouldReveal) {
                appearanceViewModel.setAmoledDark(action.enabled)
            }
        }
        is OnboardingAction.SelectSeedColor -> appearanceViewModel.setSeedColor(action.hex)
        is OnboardingAction.ToggleSkeuomorphicCover -> bookshelfSettingsViewModel.setSkeuomorphicCover(action.enabled)
    }
}

private fun handlePendingGoogleAuthScopes(
    context: android.content.Context,
    scopes: List<String>?,
    accountsViewModel: AccountsSettingsViewModel,
) {
    if (scopes == null) return
    val activity = context.findActivity()
    if (activity == null) {
        accountsViewModel.consumePendingGoogleAuthScopes()
        accountsViewModel.reportGoogleSignInUnavailable()
    } else {
        accountsViewModel.authorizeGoogleScopes(activity, scopes)
    }
}

private fun dispatchOnboardingCloudAction(
    action: OnboardingCloudAction,
    context: android.content.Context,
    accountsViewModel: AccountsSettingsViewModel,
    onExpandedCloudChange: (CloudServiceType?) -> Unit,
) {
    when (action) {
        is OnboardingAction.ExpandCloudService -> {
            accountsViewModel.onSelectCloudService(action.service)
            onExpandedCloudChange(action.service)
        }
        OnboardingAction.CollapseCloudService -> onExpandedCloudChange(null)
        is OnboardingWebDavAction -> dispatchWebDavAction(action, accountsViewModel)
        is OnboardingS3Action -> dispatchS3Action(action, accountsViewModel)
        OnboardingAction.SignInGoogle -> {
            val activity = context.findActivity()
            if (activity == null) accountsViewModel.reportGoogleSignInUnavailable() else accountsViewModel.signInGoogle(activity)
        }
        OnboardingAction.SignOutGoogle -> accountsViewModel.signOutGoogle()
        OnboardingAction.SignInOneDrive -> {
            val activity = context.findActivity()
            if (activity == null) accountsViewModel.reportOneDriveSignInUnavailable() else accountsViewModel.signInOneDrive(activity)
        }
        OnboardingAction.SignOutOneDrive -> accountsViewModel.signOutOneDrive()
    }
}

private fun dispatchWebDavAction(
    action: OnboardingWebDavAction,
    accountsViewModel: AccountsSettingsViewModel,
) {
    when (action) {
        is OnboardingAction.SelectWebDavProtocol -> accountsViewModel.onWebDavProtocolChange(action.protocol)
        is OnboardingAction.UpdateWebDavUrl -> accountsViewModel.onServerUrlChange(action.url)
        is OnboardingAction.UpdateWebDavUsername -> accountsViewModel.onUsernameChange(action.username)
        is OnboardingAction.UpdateWebDavPassword -> accountsViewModel.onPasswordChange(action.password)
        is OnboardingAction.UpdateWebDavRootDir -> accountsViewModel.onRootDirChange(action.dir)
        OnboardingAction.TestWebDavConnection -> accountsViewModel.testConnection()
        OnboardingAction.SaveWebDavConfig -> accountsViewModel.saveConfig()
        OnboardingAction.ClearWebDavConfig -> accountsViewModel.clearConfig()
    }
}

private fun dispatchS3Action(
    action: OnboardingS3Action,
    accountsViewModel: AccountsSettingsViewModel,
) {
    when (action) {
        is OnboardingAction.SelectS3Protocol -> accountsViewModel.onS3ProtocolChange(action.protocol)
        is OnboardingAction.UpdateS3Endpoint -> accountsViewModel.onS3EndpointChange(action.endpoint)
        is OnboardingAction.UpdateS3Region -> accountsViewModel.onS3RegionChange(action.region)
        is OnboardingAction.UpdateS3Bucket -> accountsViewModel.onS3BucketChange(action.bucket)
        is OnboardingAction.UpdateS3AccessKey -> accountsViewModel.onS3AccessKeyChange(action.accessKeyId)
        is OnboardingAction.UpdateS3SecretKey -> accountsViewModel.onS3SecretKeyChange(action.secretAccessKey)
        is OnboardingAction.UpdateS3RootDir -> accountsViewModel.onS3RootDirChange(action.dir)
        is OnboardingAction.ToggleS3PathStyle -> accountsViewModel.onS3PathStyleChange(action.pathStyle)
        OnboardingAction.TestS3Connection -> accountsViewModel.testS3Connection()
        OnboardingAction.SaveS3Config -> accountsViewModel.saveS3Config()
        OnboardingAction.ClearS3Config -> accountsViewModel.clearS3Config()
    }
}

private fun dispatchOnboardingStorageAction(
    action: OnboardingStorageAction,
    bookManagementViewModel: BookManagementSettingsViewModel,
    onLaunchLocalScanDir: () -> Unit,
    onPickCloudService: (CloudServiceType) -> Unit,
    onLaunchBackupDir: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    when (action) {
        OnboardingAction.RequestAddLocalScanDirectory -> onLaunchLocalScanDir()
        is OnboardingAction.RemoveLocalScanDirectory -> bookManagementViewModel.removeScanDirectory(action.path)
        is OnboardingAction.RequestAddCloudScanDirectory -> onPickCloudService(action.service)
        is OnboardingAction.RemoveCloudScanDirectory -> bookManagementViewModel.removeCloudScanDirectory(action.directoryId)
        is OnboardingAction.ToggleAutoSyncOnLaunch -> bookManagementViewModel.setAutoSyncOnLaunch(action.enabled)
        OnboardingAction.RequestLocalBackupDirectory -> onLaunchBackupDir()
        OnboardingAction.RequestNotificationPermission -> onRequestNotificationPermission()
    }
}

private fun OnboardingStep.nextOrSame(): OnboardingStep {
    val entries = OnboardingStep.entries
    return entries[(ordinal + 1).coerceAtMost(entries.lastIndex)]
}

private fun OnboardingStep.previousOrSame(): OnboardingStep {
    val entries = OnboardingStep.entries
    return entries[(ordinal - 1).coerceAtLeast(0)]
}

private fun checkNotificationPermissionGranted(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
}

@Preview(name = "Onboarding - Welcome", showBackground = true)
@Composable
private fun OnboardingWelcomePreview() {
    AperireTheme {
        OnboardingContent(
            uiState = OnboardingUiState(step = OnboardingStep.Welcome),
            onAction = {},
        )
    }
}

@Preview(name = "Onboarding - Appearance", showBackground = true)
@Composable
private fun OnboardingAppearancePreview() {
    AperireTheme {
        OnboardingContent(
            uiState = OnboardingUiState(step = OnboardingStep.Appearance),
            onAction = {},
        )
    }
}

@Preview(name = "Onboarding - Cloud Services", showBackground = true)
@Composable
private fun OnboardingCloudSyncPreview() {
    AperireTheme {
        OnboardingContent(
            uiState = OnboardingUiState(step = OnboardingStep.CloudSync),
            onAction = {},
        )
    }
}

@Preview(name = "Onboarding - Storage", showBackground = true)
@Composable
private fun OnboardingStoragePreview() {
    AperireTheme {
        OnboardingContent(
            uiState = OnboardingUiState(step = OnboardingStep.StorageAndPermissions),
            onAction = {},
        )
    }
}

// endregion
