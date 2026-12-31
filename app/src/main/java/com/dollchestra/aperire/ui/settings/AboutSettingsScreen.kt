package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.data.repository.RemoteRelease
import com.dollchestra.aperire.data.repository.UpdateCheckState
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireBrandFlowerEmblem
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItemSubtitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItemTitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.listGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.isDark

// region 1. 常量与契约

private object AboutSettingsDefaults {
    const val TAG = "AboutSettingsScreen"
    const val GITHUB_REPO_HANDLE = "sayakaho/Aperire"

    const val HERO_WATERMARK_INITIAL_DEG = -14f
    const val HERO_WATERMARK_SCROLL_ROTATION_FACTOR = 0.03f
    const val HERO_WATERMARK_SCROLL_PARALLAX_FACTOR = 0.10f
    const val EMBLEM_TAP_ROTATION_STEP_DEG = 72f
    const val GITHUB_WATERMARK_ROTATION_DEG = -14f

    const val HERO_PRESS_SCALE = 0.96f
    const val STRIP_PRESS_SCALE = 0.975f

    val HeroTopPadding = 8.dp
    val HeroBottomSpacing = 18.dp
    val HeroPadding = 20.dp
    val HeroBorderWidth = 0.75.dp
    val HeroWatermarkSize = 188.dp
    val HeroWatermarkOffsetX = 46.dp
    val HeroWatermarkOffsetY = (-36).dp

    val EmblemBoxSize = 72.dp
    val EmblemCornerRadius = 22.dp
    val EmblemFlowerSize = 50.dp

    val UpdateStripCornerRadius = 18.dp
    val UpdateStripHorizontalPadding = 14.dp
    val UpdateStripVerticalPadding = 12.dp
    val UpdateSpinnerSize = 20.dp
    val UpdateSpinnerStrokeWidth = 2.dp
    val UpdateSpinnerWavelength = 9.dp
    val UpdateSpinnerWaveSpeed = 3.5.dp
    const val UpdateSpinnerWaveAmplitude = 0.35f

    val GitHubIconSize = 21.dp
    val GitHubWatermarkSize = 78.dp
    val GitHubWatermarkOffsetX = 10.dp
    val GitHubWatermarkOffsetY = 10.dp

    val LeadingBadgeSize = 38.dp
    val LeadingIconSize = 20.dp
    val TrailingSmallIconSize = 16.dp

    val FooterTopPadding = 24.dp
    val FooterBottomPadding = 12.dp
    val FooterEmblemSize = 18.dp
}

private enum class UpdateLeadingVisual {
    Busy,
    Available,
    ReadyToInstall,
    UpToDate,
    Idle,
}

sealed interface AboutAction {
    data object CheckForUpdates : AboutAction
    data class ToggleAutoCheckUpdates(val enabled: Boolean) : AboutAction
    data class SelectUpdateChannel(val channel: UpdateChannel) : AboutAction
    data object OpenChangelog : AboutAction
    data object RetryChangelog : AboutAction
    data class OpenLegalDocument(val document: LegalDocumentType) : AboutAction
    data object ReportIssue : AboutAction
    data object DismissSheet : AboutAction
    data class OpenUrl(val url: String) : AboutAction
    data object OpenLicenses : AboutAction
    data object OpenDeveloperOptions : AboutAction
    data object CopyVersion : AboutAction
    data object NavigateBack : AboutAction
}

@Composable
fun AboutSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToLicenses: () -> Unit = {},
    onNavigateToDeveloperOptions: () -> Unit = {},
    viewModel: AboutSettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val fullVersionText = stringResource(R.string.about_version_format, uiState.versionName, uiState.versionCode)
    val versionLabel = stringResource(R.string.about_version_label)
    val currentFullVersionText by rememberUpdatedState(fullVersionText)
    val currentVersionLabel by rememberUpdatedState(versionLabel)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnLicenses by rememberUpdatedState(onNavigateToLicenses)
    val currentOnDeveloperOptions by rememberUpdatedState(onNavigateToDeveloperOptions)

    val onAction = remember(context, viewModel) {
        { action: AboutAction ->
            dispatchAboutAction(
                action = action,
                context = context,
                viewModel = viewModel,
                versionLabel = currentVersionLabel,
                fullVersionText = currentFullVersionText,
                onBack = currentOnBack,
                onNavigateToLicenses = currentOnLicenses,
                onNavigateToDeveloperOptions = currentOnDeveloperOptions,
            )
        }
    }

    AboutSettingsContent(
        uiState = uiState,
        fullVersionText = fullVersionText,
        modifier = modifier,
        onAction = onAction,
    )
}

private fun dispatchAboutAction(
    action: AboutAction,
    context: Context,
    viewModel: AboutSettingsViewModel,
    versionLabel: String,
    fullVersionText: String,
    onBack: () -> Unit,
    onNavigateToLicenses: () -> Unit,
    onNavigateToDeveloperOptions: () -> Unit,
) {
    when (action) {
        AboutAction.NavigateBack -> onBack()
        AboutAction.OpenLicenses -> onNavigateToLicenses()
        AboutAction.OpenDeveloperOptions -> onNavigateToDeveloperOptions()
        AboutAction.CheckForUpdates -> viewModel.checkForUpdates()
        is AboutAction.ToggleAutoCheckUpdates -> viewModel.setAutoCheckUpdates(action.enabled)
        is AboutAction.SelectUpdateChannel -> viewModel.selectUpdateChannel(action.channel)
        AboutAction.OpenChangelog -> viewModel.openChangelog(forceRefresh = false)
        AboutAction.RetryChangelog -> viewModel.openChangelog(forceRefresh = true)
        is AboutAction.OpenLegalDocument -> viewModel.openLegalDocument(action.document)
        AboutAction.ReportIssue -> openExternalBrowser(context, viewModel.buildReportIssueUrl())
        AboutAction.DismissSheet -> viewModel.dismissSheet()
        is AboutAction.OpenUrl -> openExternalBrowser(context, action.url)
        AboutAction.CopyVersion -> copyVersionToClipboard(context, versionLabel, fullVersionText)
    }
}

internal fun openExternalBrowser(context: Context, url: String) {
    val uri = url.toUri()
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return

    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, R.string.about_error_open_browser, Toast.LENGTH_SHORT).show()
    }
}

private fun copyVersionToClipboard(context: Context, label: String, fullVersionText: String) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, fullVersionText))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, R.string.about_version_copied, Toast.LENGTH_SHORT).show()
        }
    }.onFailure { e ->
        Log.w(AboutSettingsDefaults.TAG, "Failed to copy version info", e)
    }
}

@Composable
fun AboutSettingsContent(
    uiState: AboutUiState,
    fullVersionText: String,
    onAction: (AboutAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = MaterialTheme.accentColors
    val listState = rememberLazyListState()
    val scrollOffsetPxProvider = remember(listState) {
        {
            if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                0f
            }
        }
    }

    AperireScaffold(
        title = stringResource(R.string.about_title),
        collapsingTitle = true,
        onBack = { onAction(AboutAction.NavigateBack) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "about_hero", contentType = "about_hero") {
                AboutBrandHeroCard(
                    fullVersionText = fullVersionText,
                    isNightlyBuild = uiState.isNightlyBuild,
                    scrollOffsetPxProvider = scrollOffsetPxProvider,
                    onCopyVersion = { onAction(AboutAction.CopyVersion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AboutSettingsDefaults.HeroTopPadding,
                            bottom = AboutSettingsDefaults.HeroBottomSpacing,
                        ),
                ) {
                    AboutUpdateActionStrip(
                        updateState = uiState.updateState,
                        onClick = { onAction(AboutAction.CheckForUpdates) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item(key = "header_updates", contentType = "section_header") {
                AperireSectionHeader(title = stringResource(R.string.about_section_version))
            }
            listGroup(
                keyPrefix = "about_updates",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "auto_check_updates") {
                    val autoCheckAccent = accents[ExpressiveAccent.Green]
                    AperireSwitchItem(
                        title = stringResource(R.string.about_auto_check_updates),
                        subtitle = stringResource(R.string.about_auto_check_updates_desc),
                        checked = uiState.autoCheckUpdates,
                        onCheckedChange = { onAction(AboutAction.ToggleAutoCheckUpdates(it)) },
                        leadingContent = {
                            AboutLeadingBadge(
                                containerColor = autoCheckAccent.container,
                                contentColor = autoCheckAccent.onContainer,
                            ) {
                                Icon(
                                    imageVector = AperireIcons.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                                )
                            }
                        },
                    )
                }
                item(key = "update_channel") {
                    AboutUpdateChannelListItem(
                        channel = uiState.updateChannel,
                        isNightlyBuild = uiState.isNightlyBuild,
                        enabled = uiState.updateState !is UpdateCheckState.Downloading,
                        onSelectChannel = { onAction(AboutAction.SelectUpdateChannel(it)) },
                    )
                }
                if (!uiState.isNightlyBuild) {
                    item(key = "nightly_builds") {
                        AboutAccentedListItem(
                            title = stringResource(R.string.about_nightly_builds),
                            subtitle = stringResource(R.string.about_nightly_builds_desc),
                            icon = AperireIcons.Bolt,
                            accent = accents[ExpressiveAccent.Teal],
                            trailingIcon = AperireIcons.OpenInNew,
                            onClick = { onAction(AboutAction.OpenUrl(AppUpdateRepository.GITHUB_NIGHTLY_RELEASE)) },
                        )
                    }
                }
            }

            item(key = "header_project", contentType = "section_header") {
                AperireSectionHeader(title = stringResource(R.string.about_section_project))
            }
            listGroup(
                keyPrefix = "about_project",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "source_code") {
                    AboutGitHubListItem(
                        onClick = { onAction(AboutAction.OpenUrl(AppUpdateRepository.GITHUB_REPO)) },
                    )
                }
                item(key = "changelog") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_changelog),
                        subtitle = stringResource(R.string.about_changelog_desc),
                        icon = AperireIcons.ReceiptLong,
                        accent = accents[ExpressiveAccent.Amber],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenChangelog) },
                    )
                }
                item(key = "report_issue") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_report_issue),
                        subtitle = stringResource(R.string.about_report_issue_desc),
                        icon = AperireIcons.BugReport,
                        accent = accents[ExpressiveAccent.Coral],
                        trailingIcon = AperireIcons.OpenInNew,
                        onClick = { onAction(AboutAction.ReportIssue) },
                    )
                }
            }

            item(key = "header_legal", contentType = "section_header") {
                AperireSectionHeader(title = stringResource(R.string.about_section_legal))
            }
            listGroup(
                keyPrefix = "about_legal",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "project_license") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_project_license),
                        subtitle = stringResource(R.string.about_project_license_desc),
                        icon = AperireIcons.Copyright,
                        accent = accents[ExpressiveAccent.Teal],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLegalDocument(LegalDocumentType.ProjectLicense)) },
                    )
                }
                item(key = "privacy_policy") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_privacy_policy),
                        subtitle = stringResource(R.string.about_privacy_policy_desc),
                        icon = AperireIcons.Policy,
                        accent = accents[ExpressiveAccent.Green],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLegalDocument(LegalDocumentType.PrivacyPolicy)) },
                    )
                }
                item(key = "open_source_licenses") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_licenses),
                        subtitle = stringResource(R.string.about_licenses_desc),
                        icon = AperireIcons.Description,
                        accent = accents[ExpressiveAccent.Purple],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLicenses) },
                    )
                }
            }

            item(key = "header_developer", contentType = "section_header") {
                AperireSectionHeader(title = stringResource(R.string.about_section_developer))
            }
            listGroup(keyPrefix = "about_developer") {
                item(key = "developer_options") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_developer_options),
                        subtitle = stringResource(R.string.about_developer_options_desc),
                        icon = AperireIcons.DeveloperMode,
                        accent = accents[ExpressiveAccent.Slate],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenDeveloperOptions) },
                    )
                }
            }

            item(key = "about_footer", contentType = "about_footer") {
                AboutFooterSignature(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AboutSettingsDefaults.FooterTopPadding,
                            bottom = AboutSettingsDefaults.FooterBottomPadding,
                        ),
                )
            }
        }
    }

    when (val sheet = uiState.activeSheet) {
        AboutSheetState.None -> Unit
        is AboutSheetState.Changelog -> {
            AboutChangelogSheet(
                state = sheet.state,
                onRetry = { onAction(AboutAction.RetryChangelog) },
                onOpenUrl = { onAction(AboutAction.OpenUrl(it)) },
                onDismiss = { onAction(AboutAction.DismissSheet) },
            )
        }
        is AboutSheetState.LegalDocument -> {
            AboutLegalDocumentSheet(
                document = sheet.document,
                state = sheet.state,
                onOpenUrl = { onAction(AboutAction.OpenUrl(it)) },
                onDismiss = { onAction(AboutAction.DismissSheet) },
            )
        }
    }
}

// endregion

// region 2. 顶部品牌 Hero 与更新状态条

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutBrandHeroCard(
    fullVersionText: String,
    isNightlyBuild: Boolean,
    scrollOffsetPxProvider: () -> Float,
    onCopyVersion: () -> Unit,
    modifier: Modifier = Modifier,
    footerSlot: @Composable () -> Unit,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightlyBuild) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]
    val isDark = colorScheme.isDark

    var emblemTapSteps by remember { mutableIntStateOf(0) }
    val emblemSpinState = animateFloatAsState(
        targetValue = emblemTapSteps * AboutSettingsDefaults.EMBLEM_TAP_ROTATION_STEP_DEG,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "about_emblem_tap_spin",
    )

    val topRightMist = lerp(brandPair.container, colorScheme.primaryContainer, 0.45f)
        .copy(alpha = if (isDark) 0.28f else 0.48f)
    val bottomLeftMist = amberPair.container
        .copy(alpha = if (isDark) 0.14f else 0.24f)

    Surface(
        shape = ExpressiveShapes.extraLarge,
        color = colorScheme.surfaceBright,
        border = BorderStroke(
            width = AboutSettingsDefaults.HeroBorderWidth,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f),
        ),
        modifier = modifier.aperireDropShadow(
            shape = ExpressiveShapes.extraLarge,
            level = AperireShadowLevel.Subtle,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val topRightOrigin = Offset(size.width * 0.88f, size.height * 0.14f)
                    val topRightRadius = size.maxDimension * 0.68f
                    val topRightBrush = Brush.radialGradient(
                        colors = listOf(topRightMist, Color.Transparent),
                        center = topRightOrigin,
                        radius = topRightRadius,
                    )
                    val bottomLeftOrigin = Offset(size.width * 0.12f, size.height * 0.90f)
                    val bottomLeftRadius = size.maxDimension * 0.50f
                    val bottomLeftBrush = Brush.radialGradient(
                        colors = listOf(bottomLeftMist, Color.Transparent),
                        center = bottomLeftOrigin,
                        radius = bottomLeftRadius,
                    )
                    onDrawBehind {
                        drawCircle(brush = topRightBrush, radius = topRightRadius, center = topRightOrigin)
                        drawCircle(brush = bottomLeftBrush, radius = bottomLeftRadius, center = bottomLeftOrigin)
                    }
                },
        ) {
            Box(modifier = Modifier.matchParentSize()) {
                Image(
                    painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(
                        colorScheme.primary.copy(alpha = if (isDark) 0.065f else 0.05f),
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(
                            x = AboutSettingsDefaults.HeroWatermarkOffsetX,
                            y = AboutSettingsDefaults.HeroWatermarkOffsetY,
                        )
                        .requiredSize(AboutSettingsDefaults.HeroWatermarkSize)
                        .graphicsLayer {
                            val scrollPx = scrollOffsetPxProvider().coerceAtLeast(0f)
                            rotationZ = AboutSettingsDefaults.HERO_WATERMARK_INITIAL_DEG +
                                scrollPx * AboutSettingsDefaults.HERO_WATERMARK_SCROLL_ROTATION_FACTOR
                            translationY = -scrollPx * AboutSettingsDefaults.HERO_WATERMARK_SCROLL_PARALLAX_FACTOR
                        },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AboutSettingsDefaults.HeroPadding),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val emblemShape = RoundedCornerShape(AboutSettingsDefaults.EmblemCornerRadius)
                    val emblemContainer = lerp(
                        colorScheme.surfaceContainerLow,
                        brandPair.container,
                        if (isDark) 0.24f else 0.34f,
                    )
                    Surface(
                        shape = emblemShape,
                        color = emblemContainer,
                        border = BorderStroke(
                            width = AboutSettingsDefaults.HeroBorderWidth,
                            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.32f else 0.24f),
                        ),
                        modifier = Modifier
                            .size(AboutSettingsDefaults.EmblemBoxSize)
                            .clip(emblemShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                onClick = {
                                    haptics.click()
                                    emblemTapSteps++
                                },
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AperireBrandFlowerEmblem(
                                isDark = isDark,
                                isNightly = isNightlyBuild,
                                modifier = Modifier
                                    .size(AboutSettingsDefaults.EmblemFlowerSize)
                                    .graphicsLayer { rotationZ = emblemSpinState.value },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            AboutVersionCopyPill(
                                fullVersionText = fullVersionText,
                                onCopyVersion = onCopyVersion,
                            )
                            if (isNightlyBuild) {
                                AboutMetaChip(
                                    label = stringResource(R.string.about_update_channel_nightly),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                footerSlot()
            }
        }
    }
}

@Composable
private fun AboutVersionCopyPill(
    fullVersionText: String,
    onCopyVersion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        shape = PillShape,
        color = colorScheme.secondaryContainer.copy(alpha = if (colorScheme.isDark) 0.65f else 0.78f),
        contentColor = colorScheme.onSecondaryContainer,
        modifier = modifier
            .pressScale(interactionSource, AboutSettingsDefaults.HERO_PRESS_SCALE)
            .clip(PillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = stringResource(R.string.about_version_label),
                onClick = {
                    haptics.confirm()
                    onCopyVersion()
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = fullVersionText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = AperireIcons.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun AboutUpdateActionStrip(
    updateState: UpdateCheckState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]
    val isChecking = updateState is UpdateCheckState.Checking
    val interactionSource = remember { MutableInteractionSource() }

    val (targetContainer, targetContent) = resolveUpdateStripColors(
        updateState = updateState,
        colorScheme = colorScheme,
        greenAccent = greenAccent,
    )
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "about_update_container",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "about_update_content",
    )

    val context = LocalContext.current
    val subtitle = when (updateState) {
        is UpdateCheckState.Checking -> stringResource(R.string.about_checking_update)
        is UpdateCheckState.Available -> stringResource(
            R.string.about_update_available,
            updateState.release.displayVersion,
        )
        is UpdateCheckState.Downloading -> formatDownloadProgress(
            context = context,
            downloadedBytes = updateState.downloadedBytes,
            totalBytes = updateState.totalBytes,
        )
        is UpdateCheckState.ReadyToInstall -> stringResource(
            R.string.about_update_ready_install,
            updateState.release.displayVersion,
        )
        is UpdateCheckState.UpToDate -> stringResource(R.string.about_check_update_latest)
        UpdateCheckState.Idle,
        UpdateCheckState.Failed -> stringResource(R.string.about_check_update_desc)
    }

    val shape = RoundedCornerShape(AboutSettingsDefaults.UpdateStripCornerRadius)
    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .pressScale(interactionSource, AboutSettingsDefaults.STRIP_PRESS_SCALE, enabled = !isChecking)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = !isChecking,
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onClick()
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = AboutSettingsDefaults.UpdateStripHorizontalPadding,
                    vertical = AboutSettingsDefaults.UpdateStripVerticalPadding,
                ),
        ) {
            AboutUpdateLeadingIcon(visual = updateState.toLeadingVisual())

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.about_check_update),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!isChecking) {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.72f),
                    modifier = Modifier.size(AboutSettingsDefaults.TrailingSmallIconSize),
                )
            }
        }
    }
}

private fun UpdateCheckState.toLeadingVisual(): UpdateLeadingVisual = when (this) {
    is UpdateCheckState.Checking,
    is UpdateCheckState.Downloading -> UpdateLeadingVisual.Busy
    is UpdateCheckState.Available -> UpdateLeadingVisual.Available
    is UpdateCheckState.ReadyToInstall -> UpdateLeadingVisual.ReadyToInstall
    is UpdateCheckState.UpToDate -> UpdateLeadingVisual.UpToDate
    UpdateCheckState.Idle,
    UpdateCheckState.Failed -> UpdateLeadingVisual.Idle
}

private fun resolveUpdateStripColors(
    updateState: UpdateCheckState,
    colorScheme: ColorScheme,
    greenAccent: ExpressiveAccentPair,
): Pair<Color, Color> = when (updateState) {
    is UpdateCheckState.Available,
    is UpdateCheckState.Downloading,
    is UpdateCheckState.ReadyToInstall -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
    is UpdateCheckState.UpToDate -> {
        val alpha = if (colorScheme.isDark) 0.55f else 0.72f
        greenAccent.container.copy(alpha = alpha) to greenAccent.onContainer
    }
    else -> {
        val alpha = if (colorScheme.isDark) 0.78f else 0.85f
        colorScheme.surfaceContainerHigh.copy(alpha = alpha) to colorScheme.onSurface
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutUpdateLeadingIcon(visual: UpdateLeadingVisual) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val spinnerStrokePx = with(density) { AboutSettingsDefaults.UpdateSpinnerStrokeWidth.toPx() }
    val spinnerStroke = remember(spinnerStrokePx) {
        Stroke(width = spinnerStrokePx, cap = StrokeCap.Round)
    }
    AnimatedContent(
        targetState = visual,
        transitionSpec = {
            (fadeIn() + scaleIn(initialScale = 0.82f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.82f))
        },
        label = "about_update_leading_icon",
    ) { state ->
        when (state) {
            UpdateLeadingVisual.Busy -> {
                CircularWavyProgressIndicator(
                    color = colorScheme.primary,
                    stroke = spinnerStroke,
                    trackStroke = spinnerStroke,
                    wavelength = AboutSettingsDefaults.UpdateSpinnerWavelength,
                    waveSpeed = AboutSettingsDefaults.UpdateSpinnerWaveSpeed,
                    amplitude = AboutSettingsDefaults.UpdateSpinnerWaveAmplitude,
                    modifier = Modifier.size(AboutSettingsDefaults.UpdateSpinnerSize),
                )
            }
            UpdateLeadingVisual.Available -> {
                Icon(
                    imageVector = AperireIcons.NewReleases,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                )
            }
            UpdateLeadingVisual.ReadyToInstall -> {
                Icon(
                    imageVector = AperireIcons.InstallMobile,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                )
            }
            UpdateLeadingVisual.UpToDate -> {
                Icon(
                    imageVector = AperireIcons.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                )
            }
            UpdateLeadingVisual.Idle -> {
                Icon(
                    imageVector = AperireIcons.SystemUpdate,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                )
            }
        }
    }
}

// endregion

// region 3. 社区分段列表与语义条目

@Composable
private fun AboutUpdateChannelListItem(
    channel: UpdateChannel,
    isNightlyBuild: Boolean,
    enabled: Boolean,
    onSelectChannel: (UpdateChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.accentColors[if (isNightlyBuild) ExpressiveAccent.Teal else ExpressiveAccent.Blue]
    val subtitleRes = when (channel) {
        UpdateChannel.STABLE -> R.string.about_update_channel_stable_desc
        UpdateChannel.PREVIEW -> R.string.about_update_channel_preview_desc
        UpdateChannel.NIGHTLY -> R.string.about_update_channel_nightly_desc
    }
    val leadingBadge: @Composable () -> Unit = {
        AboutLeadingBadge(containerColor = accent.container, contentColor = accent.onContainer) {
            Icon(
                imageVector = AperireIcons.AltRoute,
                contentDescription = null,
                modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
            )
        }
    }

    if (isNightlyBuild) {
        AperireListItem(
            modifier = modifier,
            leadingContent = leadingBadge,
            content = {
                AperireListItemTitle(
                    text = stringResource(R.string.about_update_channel),
                    enabled = true,
                )
            },
            supportingContent = {
                AperireListItemSubtitle(
                    text = stringResource(subtitleRes),
                    enabled = true,
                )
            },
            trailingContent = {
                AboutMetaChip(
                    label = stringResource(R.string.about_update_channel_nightly),
                )
            },
        )
    } else {
        AperireDropdownItem(
            title = stringResource(R.string.about_update_channel),
            subtitle = stringResource(subtitleRes),
            selectedValue = channel,
            options = UpdateChannel.selectableChannels,
            onSelectOption = onSelectChannel,
            leadingContent = leadingBadge,
            enabled = enabled,
            labelProvider = { item ->
                stringResource(
                    when (item) {
                        UpdateChannel.STABLE -> R.string.about_update_channel_stable
                        UpdateChannel.PREVIEW -> R.string.about_update_channel_preview
                        UpdateChannel.NIGHTLY -> R.string.about_update_channel_nightly
                    }
                )
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun AboutGitHubListItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val githubPainter = painterResource(R.drawable.ic_github)
    val watermarkTint = colorScheme.onSurface.copy(alpha = if (isDark) 0.06f else 0.045f)

    AperireListItem(
        onClick = onClick,
        leadingContent = {
            AboutLeadingBadge(
                containerColor = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
            ) {
                Icon(
                    painter = githubPainter,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.GitHubIconSize),
                )
            }
        },
        content = {
            AperireListItemTitle(
                text = stringResource(R.string.about_source_code),
                enabled = true,
            )
        },
        supportingContent = {
            AperireListItemSubtitle(
                text = AboutSettingsDefaults.GITHUB_REPO_HANDLE,
                enabled = true,
            )
        },
        trailingContent = {
            Icon(
                imageVector = AperireIcons.OpenInNew,
                contentDescription = null,
                tint = colorScheme.outline,
                modifier = Modifier.drawWithCache {
                    val watermarkSizePx = AboutSettingsDefaults.GitHubWatermarkSize.toPx()
                    val watermarkSize = Size(watermarkSizePx, watermarkSizePx)
                    val colorFilter = ColorFilter.tint(watermarkTint)
                    val pivot = Offset(
                        x = size.width / 2f + AboutSettingsDefaults.GitHubWatermarkOffsetX.toPx(),
                        y = size.height / 2f + AboutSettingsDefaults.GitHubWatermarkOffsetY.toPx(),
                    )
                    val topLeftX = pivot.x - watermarkSizePx / 2f
                    val topLeftY = pivot.y - watermarkSizePx / 2f
                    onDrawBehind {
                        rotate(degrees = AboutSettingsDefaults.GITHUB_WATERMARK_ROTATION_DEG, pivot = pivot) {
                            translate(left = topLeftX, top = topLeftY) {
                                with(githubPainter) {
                                    draw(size = watermarkSize, colorFilter = colorFilter)
                                }
                            }
                        }
                    }
                },
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun AboutAccentedListItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: ExpressiveAccentPair,
    trailingIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AperireListItem(
        onClick = onClick,
        leadingContent = {
            AboutLeadingBadge(containerColor = accent.container, contentColor = accent.onContainer) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize),
                )
            }
        },
        content = { AperireListItemTitle(text = title, enabled = true) },
        supportingContent = { AperireListItemSubtitle(text = subtitle, enabled = true) },
        trailingContent = {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun AboutLeadingBadge(
    containerColor: Color,
    contentColor: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(AboutSettingsDefaults.LeadingBadgeSize),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun AboutFooterSignature(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorScheme.primary.copy(alpha = 0.55f)),
            modifier = Modifier.size(AboutSettingsDefaults.FooterEmblemSize),
        )
        Text(
            text = stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

// endregion

// region 4. 辅助标签、修饰符与预览

@Composable
private fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float,
    enabled: Boolean = true,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "about_press_scale",
    )
    return graphicsLayer {
        scaleX = scaleState.value
        scaleY = scaleState.value
    }
}

@Composable
private fun AboutMetaChip(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = PillShape,
        color = colorScheme.tertiaryContainer.copy(alpha = if (colorScheme.isDark) 0.55f else 0.72f),
        contentColor = colorScheme.onTertiaryContainer,
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Preview(name = "About Settings - Light", showBackground = true)
@Composable
private fun AboutSettingsContentPreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {},
        )
    }
}

@Preview(name = "About Settings - Update Available", showBackground = true)
@Composable
private fun AboutSettingsUpdateAvailablePreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(
                updateState = UpdateCheckState.Available(
                    release = RemoteRelease(
                        tagName = "v0.2.0",
                        name = "Aperire 0.2.0",
                        body = "## Highlights\n- In-app update installer\n- Native changelog sheet",
                        publishedAt = "2026-12-05T00:00:00Z",
                        htmlUrl = AppUpdateRepository.GITHUB_RELEASES,
                    )
                )
            ),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {},
        )
    }
}

@Preview(
    name = "About Settings - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AboutSettingsDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AboutSettingsContent(
            uiState = AboutUiState(updateState = UpdateCheckState.UpToDate),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {},
        )
    }
}

// endregion
