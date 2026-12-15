package com.dollchestra.aperire.ui.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.DirectoryListSection
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedItemSubtitle
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedItemTitle
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.resolveSeedColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import com.dollchestra.aperire.ui.settings.AccountTaskState
import com.dollchestra.aperire.ui.settings.AccountsUiState
import com.dollchestra.aperire.ui.settings.GoogleDriveConfigurationContent
import com.dollchestra.aperire.ui.settings.OneDriveConfigurationContent
import com.dollchestra.aperire.ui.settings.S3ConfigurationContent
import com.dollchestra.aperire.ui.settings.SeedColorFourZoneRow
import com.dollchestra.aperire.ui.settings.SyncServiceState
import com.dollchestra.aperire.ui.settings.WebDavConfigurationContent

// region 1. Constants & Editorial Print Header

private object OnboardingStepDefaults {
    val SupportedFormats = listOf("EPUB", "MOBI", "AZW3", "TXT")
    val CloudServiceOrder = listOf(
        CloudServiceType.GoogleDrive,
        CloudServiceType.OneDrive,
        CloudServiceType.WebDAV,
        CloudServiceType.S3,
    )

    const val WATERMARK_ROTATION_DEG = -14f
    const val SPECIMEN_PROGRESS_RATIO = 0.62f

    val WelcomeMonographStageHeight = 266.dp
    val SpecimenDockHeight = 148.dp
    val SpecimenMonographSlotWidth = 112.dp
    val LeadingBadgeSize = 38.dp
    val LeadingIconSize = 20.dp
    val ListWatermarkSize = 78.dp
    val ListWatermarkOffsetX = 10.dp
    val ListWatermarkOffsetY = 10.dp
    val ExpandedCardCornerRadius = 24.dp
    val ExpandedWatermarkSize = 116.dp
    val ExpandedWatermarkOffsetX = 18.dp
    val ExpandedWatermarkOffsetY = (-14).dp
}

@Composable
private fun OnboardingEditorialHeader(
    step: OnboardingStep,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    statusBadge: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(0.76f),
        ) {
            Text(
                text = step.folioNumber(),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = FontFamily.Serif,
                    fontSize = 42.sp,
                    lineHeight = 42.sp,
                    letterSpacing = (-1.5).sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
            )

            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 26.dp)
                    .background(colorScheme.outlineVariant.copy(alpha = 0.72f)),
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                statusBadge?.invoke()
            }
        }

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.84f),
        )
    }
}

// endregion

// region 2. Step 1 - Welcome (Asymmetric Japanese Title Page)

@Composable
internal fun OnboardingWelcomeStep(
    onNudgeMonograph: () -> Unit,
    onOpenLocalRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark

    Column(
        horizontalAlignment = Alignment.Start,
        modifier = modifier.fillMaxWidth(),
    ) {
        // 上半区非对称扉页舞台：左侧印极简书版卷号与三色装帧色标，右侧留空给共享精装实体书（点击轻拨回弹）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(OnboardingStepDefaults.WelcomeMonographStageHeight)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onNudgeMonograph,
                ),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 26.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        colorScheme.primary,
                        colorScheme.secondary,
                        colorScheme.tertiary,
                    ).forEach { swatch ->
                        Box(
                            modifier = Modifier
                                .size(width = 14.dp, height = 2.5.dp)
                                .background(swatch.copy(alpha = 0.78f)),
                        )
                    }
                }
                Text(
                    text = OnboardingStep.Welcome.folioNumber(),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontSize = 58.sp,
                        lineHeight = 58.sp,
                        letterSpacing = (-2.2).sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary.copy(alpha = 0.22f),
                )
                Box(
                    modifier = Modifier
                        .width(30.dp)
                        .height(1.dp)
                        .background(colorScheme.outlineVariant.copy(alpha = 0.85f)),
                )
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Serif,
                        letterSpacing = 2.8.sp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }

        // 下半区左对齐扉页题字：克制、直接、无多余装饰框
        Text(
            text = stringResource(R.string.onboarding_welcome_title),
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = FontFamily.Serif,
                fontSize = 34.sp,
                lineHeight = 41.sp,
                letterSpacing = (-0.6).sp,
            ),
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.90f),
        )

        Spacer(modifier = Modifier.height(22.dp))

        HorizontalDivider(
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.34f else 0.48f),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OnboardingStepDefaults.SupportedFormats.forEachIndexed { index, format ->
                if (index > 0) {
                    Text(
                        text = "/",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.outlineVariant,
                    )
                }
                Text(
                    text = format,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Serif,
                        letterSpacing = 1.4.sp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // 本地备份恢复入口：带左侧书脊色标竖线的克制便签条
        Surface(
            shape = ExpressiveShapes.medium,
            color = colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.84f),
            border = BorderStroke(
                width = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.36f),
            ),
            onClick = onOpenLocalRestore,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 2.5.dp, height = 28.dp)
                        .clip(PillShape)
                        .background(colorScheme.primary.copy(alpha = 0.75f)),
                )
                Icon(
                    imageVector = AperireIcons.SettingsBackupRestore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_action_restore_local_backup),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.onboarding_welcome_restore_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colorScheme.outline,
                )
            }
        }
    }
}

// endregion

// region 3. Step 2 - Appearance (Docked Shared Monograph Specimen)

@Composable
internal fun OnboardingAppearanceStep(
    settings: AppearanceSettings,
    skeuomorphicCover: Boolean,
    onNudgeMonograph: () -> Unit,
    onSpecimenSlotCenterY: (Float) -> Unit,
    onAction: (OnboardingAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showCustomColorDialog by remember { mutableStateOf(false) }

    val normalized = remember(settings) { settings.normalized() }
    val currentSeedColor = remember(settings.seedColorHex, context) {
        resolveSeedColor(context, settings.seedColorHex)
    }
    val currentTertiarySeed = remember(settings.tertiarySeedColorHex) {
        parseOptionalHexColor(settings.tertiarySeedColorHex)
    }
    val isAmoledAvailable = settings.darkMode != DarkModePreference.Light

    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        OnboardingEditorialHeader(
            step = OnboardingStep.Appearance,
            title = stringResource(R.string.onboarding_appearance_title),
            subtitle = stringResource(R.string.onboarding_appearance_subtitle),
        )

        // 右侧书槽首帧上报窗口中心 Y 坐标，使 Welcome 飞过来的同一本精装实体书严丝合缝落位
        AppearanceSpecimenDockCard(
            onClick = onNudgeMonograph,
            onSlotCenterY = onSpecimenSlotCenterY,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(title = stringResource(R.string.appearance_theme_mode))
            ButtonGroup(
                items = DarkModePreference.entries,
                selectedItem = settings.darkMode,
                onItemSelected = { onAction(OnboardingAction.SelectDarkMode(it)) },
                itemIcon = { it.icon },
                itemLabel = { stringResource(it.labelRes) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(title = stringResource(R.string.onboarding_appearance_color_section))
            SeedColorFourZoneRow(
                selectedHex = settings.seedColorHex,
                paletteStyle = normalized.paletteStyle,
                specVersion = normalized.specVersion,
                contrastLevel = settings.contrastLevel,
                tertiarySeedColor = currentTertiarySeed,
                onColorSelected = { onAction(OnboardingAction.SelectSeedColor(it)) },
                onOpenCustomDialog = { showCustomColorDialog = true },
            )
        }

        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "onboarding_amoled") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.appearance_amoled_black),
                    subtitle = stringResource(R.string.appearance_amoled_black_desc),
                    checked = settings.amoledDark && isAmoledAvailable,
                    enabled = isAmoledAvailable,
                    onCheckedChange = { onAction(OnboardingAction.ToggleAmoledDark(it)) },
                )
            }
            item(key = "onboarding_skeuomorphic_cover") {
                SegmentedSwitchItem(
                    title = stringResource(R.string.bookshelf_settings_skeuomorphic_cover),
                    checked = skeuomorphicCover,
                    onCheckedChange = { onAction(OnboardingAction.ToggleSkeuomorphicCover(it)) },
                )
            }
        }
    }

    if (showCustomColorDialog) {
        ColorPickerDialog(
            title = stringResource(R.string.appearance_seed_color_dialog_title),
            initialColorHex = currentSeedColor.toHex(),
            onConfirm = { hex ->
                onAction(OnboardingAction.SelectSeedColor(hex))
                showCustomColorDialog = false
            },
            onDismiss = { showCustomColorDialog = false },
        )
    }
}

@Composable
private fun AppearanceSpecimenDockCard(
    onClick: () -> Unit,
    onSlotCenterY: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark

    Surface(
        shape = ExpressiveShapes.large,
        color = colorScheme.surfaceContainer.copy(alpha = if (isDark) 0.86f else 0.90f),
        border = BorderStroke(
            width = 0.75.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.38f),
        ),
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(OnboardingStepDefaults.SpecimenDockHeight),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            // 左侧 3dp 装帧色标书脊线
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(3.dp)
                    .background(colorScheme.primary),
            )

            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_appearance_preview_tag),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(
                            colorScheme.primary,
                            colorScheme.secondary,
                            colorScheme.tertiary,
                        ).forEach { swatch ->
                            Surface(
                                shape = CircleShape,
                                color = swatch,
                                border = BorderStroke(
                                    width = 0.5.dp,
                                    color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                                ),
                                modifier = Modifier.size(9.dp),
                            ) {}
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.onboarding_appearance_preview_book_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.onboarding_appearance_preview_excerpt),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val trackColor = colorScheme.outlineVariant.copy(alpha = 0.45f)
                val fillColor = colorScheme.primary
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .drawBehind {
                            val radius = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
                            drawRoundRect(
                                color = fillColor,
                                size = Size(size.width * OnboardingStepDefaults.SPECIMEN_PROGRESS_RATIO, size.height),
                                cornerRadius = radius,
                            )
                        },
                )
            }

            // 右侧实体精装书精确停靠槽（透明占位 + 首帧实测中心 Y）
            Box(
                modifier = Modifier
                    .width(OnboardingStepDefaults.SpecimenMonographSlotWidth)
                    .fillMaxHeight()
                    .onGloballyPositioned { coords ->
                        onSlotCenterY(coords.positionInRoot().y + coords.size.height * 0.49f)
                    },
            )
        }
    }
}

// endregion

// region 4. Step 3 - Cloud Sync (In-Place Morph Card)

@Composable
internal fun OnboardingCloudSyncStep(
    accountsState: AccountsUiState,
    configuredCloudCount: Int,
    expandedService: CloudServiceType?,
    onAction: (OnboardingAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]

    Column(modifier = modifier.fillMaxWidth()) {
        OnboardingEditorialHeader(
            step = OnboardingStep.CloudSync,
            title = stringResource(R.string.onboarding_cloud_title),
            subtitle = stringResource(R.string.onboarding_cloud_subtitle),
            statusBadge = {
                val isConnected = configuredCloudCount > 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (isConnected) AperireIcons.CloudDone else AperireIcons.CloudOff,
                        contentDescription = null,
                        tint = if (isConnected) greenAccent.onContainer else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (isConnected) {
                            pluralStringResource(
                                R.plurals.onboarding_cloud_connected_count,
                                configuredCloudCount,
                                configuredCloudCount,
                            )
                        } else {
                            stringResource(R.string.onboarding_cloud_offline_badge)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isConnected) greenAccent.onContainer else colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MotionTokens.SmoothPlacementIntSize),
        ) {
            AnimatedContent(
                targetState = expandedService,
                transitionSpec = {
                    MotionTokens.crossfadeTransition(
                        clip = true,
                        sizeAnimationSpec = MotionTokens.SmoothPlacementIntSize,
                    )
                },
                label = "onboarding_cloud_morph",
            ) { activeService ->
                if (activeService == null) {
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        OnboardingStepDefaults.CloudServiceOrder.forEach { service ->
                            item(key = "cloud_service_${service.name}") {
                                CloudServiceMorphListItem(
                                    service = service,
                                    accountsState = accountsState,
                                    onClick = { onAction(OnboardingAction.ExpandCloudService(service)) },
                                )
                            }
                        }
                    }
                } else {
                    ExpandedCloudServiceCard(
                        service = activeService,
                        accountsState = accountsState,
                        onAction = onAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudServiceMorphListItem(
    service: CloudServiceType,
    accountsState: AccountsUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]
    val isConnected = service.isConfiguredIn(accountsState)
    val subtitle = service.resolveSubtitle(accountsState)

    ExpressiveSegmentedListItem(
        onClick = onClick,
        leadingContent = {
            CloudServiceBadge(
                service = service,
                isConnected = isConnected,
                size = OnboardingStepDefaults.LeadingBadgeSize,
            )
        },
        content = {
            SegmentedItemTitle(
                text = stringResource(service.titleRes()),
                enabled = true,
            )
        },
        supportingContent = {
            SegmentedItemSubtitle(
                text = subtitle,
                enabled = true,
            )
        },
        trailingContent = {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(0, 0) {
                                placeable.placeRelative(
                                    x = -placeable.width / 2,
                                    y = -placeable.height / 2,
                                )
                            }
                        }
                        .wrapContentSize(unbounded = true)
                        .offset(
                            x = OnboardingStepDefaults.ListWatermarkOffsetX,
                            y = OnboardingStepDefaults.ListWatermarkOffsetY,
                        ),
                ) {
                    CloudServiceWatermark(
                        service = service,
                        tint = colorScheme.onSurface.copy(alpha = if (isDark) 0.065f else 0.05f),
                        modifier = Modifier
                            .requiredSize(OnboardingStepDefaults.ListWatermarkSize)
                            .graphicsLayer { rotationZ = OnboardingStepDefaults.WATERMARK_ROTATION_DEG },
                    )
                }

                if (isConnected) {
                    Icon(
                        imageVector = AperireIcons.CheckCircle,
                        contentDescription = stringResource(R.string.onboarding_status_connected),
                        tint = greenAccent.onContainer,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colorScheme.outline,
                    )
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun ExpandedCloudServiceCard(
    service: CloudServiceType,
    accountsState: AccountsUiState,
    onAction: (OnboardingAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]
    val isConnected = service.isConfiguredIn(accountsState)
    val isTaskIdle = accountsState.taskState == AccountTaskState.Idle
    val shape = RoundedCornerShape(OnboardingStepDefaults.ExpandedCardCornerRadius)

    Surface(
        shape = shape,
        color = defaultSegmentedContainerColor(),
        border = BorderStroke(
            width = 0.75.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.36f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            CloudServiceWatermark(
                service = service,
                tint = colorScheme.onSurface.copy(alpha = if (isDark) 0.055f else 0.042f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = OnboardingStepDefaults.ExpandedWatermarkOffsetX,
                        y = OnboardingStepDefaults.ExpandedWatermarkOffsetY,
                    )
                    .requiredSize(OnboardingStepDefaults.ExpandedWatermarkSize)
                    .graphicsLayer { rotationZ = OnboardingStepDefaults.WATERMARK_ROTATION_DEG },
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                ) {
                    IconButton(onClick = { onAction(OnboardingAction.CollapseCloudService) }) {
                        Icon(
                            imageVector = AperireIcons.ArrowBack,
                            contentDescription = stringResource(R.string.onboarding_cloud_other_services),
                        )
                    }
                    CloudServiceBadge(
                        service = service,
                        isConnected = isConnected,
                        size = 34.dp,
                    )
                    Text(
                        text = stringResource(service.titleRes()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isConnected) {
                        Surface(
                            shape = PillShape,
                            color = greenAccent.container,
                            contentColor = greenAccent.onContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_status_connected),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )

                when (service) {
                    CloudServiceType.GoogleDrive -> GoogleDriveConfigurationContent(
                        googleProfile = accountsState.googleProfile,
                        errorMessage = (accountsState.googleDriveState as? SyncServiceState.Error)?.message,
                        isTaskIdle = isTaskIdle,
                        isSigningIn = accountsState.taskState == AccountTaskState.GoogleSigningIn,
                        onSignIn = { onAction(OnboardingAction.SignInGoogle) },
                        onSignOut = { onAction(OnboardingAction.SignOutGoogle) },
                    )
                    CloudServiceType.OneDrive -> OneDriveConfigurationContent(
                        oneDriveProfile = accountsState.oneDriveProfile,
                        errorMessage = (accountsState.oneDriveState as? SyncServiceState.Error)?.message,
                        isTaskIdle = isTaskIdle,
                        isSigningIn = accountsState.taskState == AccountTaskState.OneDriveSigningIn,
                        onSignIn = { onAction(OnboardingAction.SignInOneDrive) },
                        onSignOut = { onAction(OnboardingAction.SignOutOneDrive) },
                    )
                    CloudServiceType.WebDAV -> WebDavConfigurationContent(
                        draftConfig = accountsState.draftConfig,
                        selectedProtocol = accountsState.draftWebDavProtocol,
                        savedConfig = accountsState.savedConfig,
                        errorMessage = (accountsState.webDavState as? SyncServiceState.Error)?.message,
                        isTaskIdle = isTaskIdle,
                        isTestingConnection = accountsState.taskState == AccountTaskState.TestingConnection,
                        onProtocolChange = { onAction(OnboardingAction.SelectWebDavProtocol(it)) },
                        onServerUrlChange = { onAction(OnboardingAction.UpdateWebDavUrl(it)) },
                        onUsernameChange = { onAction(OnboardingAction.UpdateWebDavUsername(it)) },
                        onPasswordChange = { onAction(OnboardingAction.UpdateWebDavPassword(it)) },
                        onRootDirChange = { onAction(OnboardingAction.UpdateWebDavRootDir(it)) },
                        onTestConnection = { onAction(OnboardingAction.TestWebDavConnection) },
                        onSaveConfig = { onAction(OnboardingAction.SaveWebDavConfig) },
                        onClearConfig = { onAction(OnboardingAction.ClearWebDavConfig) },
                    )
                    CloudServiceType.S3 -> S3ConfigurationContent(
                        draftConfig = accountsState.draftS3Config,
                        selectedProtocol = accountsState.draftS3Protocol,
                        savedConfig = accountsState.savedS3Config,
                        errorMessage = (accountsState.s3State as? SyncServiceState.Error)?.message,
                        isTaskIdle = isTaskIdle,
                        isTestingConnection = accountsState.taskState == AccountTaskState.TestingConnection,
                        onProtocolChange = { onAction(OnboardingAction.SelectS3Protocol(it)) },
                        onEndpointChange = { onAction(OnboardingAction.UpdateS3Endpoint(it)) },
                        onRegionChange = { onAction(OnboardingAction.UpdateS3Region(it)) },
                        onBucketChange = { onAction(OnboardingAction.UpdateS3Bucket(it)) },
                        onAccessKeyChange = { onAction(OnboardingAction.UpdateS3AccessKey(it)) },
                        onSecretKeyChange = { onAction(OnboardingAction.UpdateS3SecretKey(it)) },
                        onRootDirChange = { onAction(OnboardingAction.UpdateS3RootDir(it)) },
                        onPathStyleChange = { onAction(OnboardingAction.ToggleS3PathStyle(it)) },
                        onTestConnection = { onAction(OnboardingAction.TestS3Connection) },
                        onSaveConfig = { onAction(OnboardingAction.SaveS3Config) },
                        onClearConfig = { onAction(OnboardingAction.ClearS3Config) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudServiceBadge(
    service: CloudServiceType,
    isConnected: Boolean,
    size: androidx.compose.ui.unit.Dp,
) {
    val colorScheme = MaterialTheme.colorScheme
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]
    val containerColor = if (isConnected) {
        greenAccent.container
    } else {
        colorScheme.surfaceContainerHigh
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = if (isConnected) greenAccent.onContainer else colorScheme.primary,
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            val drawableRes = service.brandDrawableRes()
            if (drawableRes != null) {
                Icon(
                    painter = painterResource(drawableRes),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(OnboardingStepDefaults.LeadingIconSize),
                )
            } else {
                Icon(
                    imageVector = AperireIcons.Cloud,
                    contentDescription = null,
                    modifier = Modifier.size(OnboardingStepDefaults.LeadingIconSize),
                )
            }
        }
    }
}

@Composable
private fun CloudServiceWatermark(
    service: CloudServiceType,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val drawableRes = service.brandDrawableRes()
    if (drawableRes != null) {
        Icon(
            painter = painterResource(drawableRes),
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
    } else {
        Icon(
            imageVector = AperireIcons.Cloud,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
    }
}

// endregion

// region 5. Step 4 - Storage & Permissions

@Composable
internal fun OnboardingStoragePermissionsStep(
    uiState: OnboardingUiState,
    onAction: (OnboardingAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val configuredCloudServices = remember(uiState.accountsState) {
        CloudServiceType.entries.filterTo(LinkedHashSet()) { it.isConfiguredIn(uiState.accountsState) }
    }
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]

    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap),
        modifier = modifier.fillMaxWidth(),
    ) {
        OnboardingEditorialHeader(
            step = OnboardingStep.StorageAndPermissions,
            title = stringResource(R.string.onboarding_storage_title),
            subtitle = stringResource(R.string.onboarding_storage_subtitle),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))
            DirectoryListSection(
                directories = uiState.bookManagementSettings.scanDirectories,
                isExcluded = false,
                emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
                addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
                onAddClick = { onAction(OnboardingAction.RequestAddLocalScanDirectory) },
                onRemoveClick = { onAction(OnboardingAction.RemoveLocalScanDirectory(it)) },
                persistedUris = uiState.persistedUris,
            )
        }

        if (uiState.hasAnyCloudConfigured) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = stringResource(R.string.cloud_import_section_cloud_dirs))
                CloudDirectoryListSection(
                    directories = uiState.bookManagementSettings.cloudScanDirectories,
                    configuredServices = configuredCloudServices,
                    onAddServiceClick = {
                        onAction(OnboardingAction.RequestAddCloudScanDirectory(it))
                    },
                    onRemoveClick = { onAction(OnboardingAction.RemoveCloudScanDirectory(it)) },
                    onConfigureCloudAccounts = { onAction(OnboardingAction.PreviousStep) },
                )
            }
        }

        if (uiState.hasAnyScanDirectory) {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                item(key = "onboarding_auto_sync_launch") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.book_management_auto_sync_title),
                        subtitle = stringResource(R.string.book_management_auto_sync_desc),
                        icon = AperireIcons.Sync,
                        checked = uiState.bookManagementSettings.autoSyncOnLaunch,
                        onCheckedChange = { onAction(OnboardingAction.ToggleAutoSyncOnLaunch(it)) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(title = stringResource(R.string.onboarding_storage_permissions_section))
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                item(key = "onboarding_local_backup_dir") {
                    val folderName = uiState.localBackupSettings.directoryDisplayName
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_auto_folder),
                        subtitle = folderName.ifBlank {
                            stringResource(R.string.onboarding_storage_backup_folder_desc)
                        },
                        icon = AperireIcons.Folder,
                        onClick = { onAction(OnboardingAction.RequestLocalBackupDirectory) },
                    )
                }

                if (uiState.requiresNotificationPermission) {
                    item(key = "onboarding_notification_permission") {
                        ExpressiveSegmentedListItem(
                            onClick = if (uiState.isNotificationGranted) {
                                null
                            } else {
                                { onAction(OnboardingAction.RequestNotificationPermission) }
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = AperireIcons.Notifications,
                                    contentDescription = null,
                                    tint = if (uiState.isNotificationGranted) {
                                        greenAccent.onContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            content = {
                                SegmentedItemTitle(
                                    text = stringResource(R.string.onboarding_permission_notifications_title),
                                    enabled = true,
                                )
                            },
                            supportingContent = {
                                SegmentedItemSubtitle(
                                    text = stringResource(R.string.onboarding_permission_notifications_desc),
                                    enabled = true,
                                )
                            },
                            trailingContent = {
                                if (uiState.isNotificationGranted) {
                                    Surface(
                                        shape = PillShape,
                                        color = greenAccent.container,
                                        contentColor = greenAccent.onContainer,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        ) {
                                            Icon(
                                                imageVector = AperireIcons.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.onboarding_status_granted),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.onboarding_action_grant),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 6. Service Helpers

private fun CloudServiceType.isConfiguredIn(state: AccountsUiState): Boolean = when (this) {
    CloudServiceType.GoogleDrive -> state.googleProfile.isConfigured
    CloudServiceType.OneDrive -> state.oneDriveProfile.isConfigured
    CloudServiceType.WebDAV -> state.savedConfig.isValid
    CloudServiceType.S3 -> state.savedS3Config.isValid
}

private fun CloudServiceType.titleRes(): Int = when (this) {
    CloudServiceType.GoogleDrive -> R.string.accounts_service_google_drive
    CloudServiceType.OneDrive -> R.string.accounts_service_onedrive
    CloudServiceType.WebDAV -> R.string.accounts_service_webdav
    CloudServiceType.S3 -> R.string.accounts_service_s3
}

@DrawableRes
private fun CloudServiceType.brandDrawableRes(): Int? = when (this) {
    CloudServiceType.GoogleDrive -> R.drawable.ic_google_drive
    CloudServiceType.OneDrive -> R.drawable.ic_onedrive
    CloudServiceType.S3 -> R.drawable.ic_s3
    CloudServiceType.WebDAV -> null
}

@Composable
private fun CloudServiceType.resolveSubtitle(state: AccountsUiState): String = when (this) {
    CloudServiceType.GoogleDrive -> if (state.googleProfile.isConfigured) {
        state.googleProfile.email.ifBlank { state.googleProfile.displayName }
    } else {
        stringResource(R.string.onboarding_cloud_google_hint)
    }
    CloudServiceType.OneDrive -> if (state.oneDriveProfile.isConfigured) {
        state.oneDriveProfile.email.ifBlank { state.oneDriveProfile.displayName }
    } else {
        stringResource(R.string.onboarding_cloud_onedrive_hint)
    }
    CloudServiceType.WebDAV -> if (state.savedConfig.isValid) {
        state.savedConfig.endpointWithoutScheme.ifBlank { state.savedConfig.serverUrl }
    } else {
        stringResource(R.string.onboarding_cloud_webdav_hint)
    }
    CloudServiceType.S3 -> if (state.savedS3Config.isValid) {
        listOf(state.savedS3Config.bucket, state.savedS3Config.endpointWithoutScheme)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    } else {
        stringResource(R.string.onboarding_cloud_s3_hint)
    }
}

// endregion
