package com.dollchestra.aperire.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.listGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.DefaultReaderFontOptions
import com.dollchestra.aperire.ui.reader.labelRes
import com.dollchestra.aperire.ui.reader.resolveReaderFontDisplayName
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import com.dollchestra.aperire.ui.reader.settings.FontImportEvent
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.reader.toReaderFontFamily
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

// region 0. Constants & State

private object ReaderFontSettingsDefaults {
    const val MIN_SPECIMEN_FONT_SIZE_SP = 16f
    const val MAX_SPECIMEN_FONT_SIZE_SP = 22f
    const val MIN_SPECIMEN_LINE_HEIGHT_MULT = 1.3f
    const val MAX_SPECIMEN_LINE_HEIGHT_MULT = 1.8f
    const val DIMMED_ALPHA = 0.45f
    const val DISABLED_ICON_ALPHA = 0.25f
    const val MUTED_ICON_ALPHA = 0.8f
    const val DELETE_ICON_ALPHA = 0.75f
    const val SPECIMEN_BORDER_ALPHA = 0.35f
    val SPECIMEN_SAVE_DEBOUNCE = 300.milliseconds

    val SectionSpacing = AperireListSpacing.SettingsGroupGap
    val FallbackActionButtonSize = 34.dp
    val SmallIconSize = 18.dp
    val StandardIconSize = 20.dp
    val ImportButtonHeight = 52.dp
    val SpecimenCardShape = RoundedCornerShape(16.dp)
    val SpecimenCardPadding = 18.dp
    val SpecimenResetTrailingSpace = 36.dp
    val SpecimenResetButtonSize = 32.dp
    val BadgeShape = RoundedCornerShape(6.dp)
    val BadgeSize = 22.dp
    val ChipTextSize = 11.sp
}

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "font/woff",
    "font/woff2",
    "application/x-font-ttf",
    "application/x-font-opentype"
)

private sealed interface FontPickTarget {
    data object Primary : FontPickTarget
    data class ReplaceFallback(val index: Int) : FontPickTarget
    data object AppendFallback : FontPickTarget
}

// endregion

// region 1. Screen Entry Point

@Composable
fun ReaderFontSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var fontToDelete by remember { mutableStateOf<CustomFontItem?>(null) }
    var pickTarget by remember { mutableStateOf<FontPickTarget>(FontPickTarget.Primary) }
    val latestPickTarget by rememberUpdatedState(pickTarget)

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importFontForTarget(viewModel, uri, latestPickTarget)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    FontImportSnackbarEffect(
        events = viewModel.fontImportEvent,
        snackbarHostState = snackbarHostState,
    )

    val activeFontFamily = rememberAsyncReaderFontFamily(settings = settings)
    val indexedFallbacks = remember(settings.fallbackFontPresets) {
        settings.fallbackFontPresets.withIndex().toList()
    }
    val canAddFallback = remember(settings.fontPreset, settings.fallbackFontPresets, settings.customFonts) {
        canAddFallbackFont(settings)
    }

    LaunchedEffect(canAddFallback, settings.fallbackFontPresets.size) {
        pickTarget = normalizePickTarget(pickTarget, canAddFallback, settings.fallbackFontPresets.size)
    }

    val pickTargetBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = pickTargetBackState,
        isBackEnabled = pickTarget !is FontPickTarget.Primary,
        onBackComplete = { pickTarget = FontPickTarget.Primary },
    )

    AperireScaffold(
        title = stringResource(R.string.reader_settings_font_family),
        collapsingTitle = true,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "specimen_hero") {
                Box(modifier = Modifier.padding(bottom = ReaderFontSettingsDefaults.SectionSpacing)) {
                    FontSpecimenCard(
                        activeFontFamily = activeFontFamily,
                        fontWeight = settings.fontWeight,
                        fontSizeSp = settings.fontSizeSp,
                        lineHeightMultiplier = settings.lineHeightMultiplier,
                        customSpecimenText = settings.customFontSpecimenText,
                        onUpdateSpecimenText = viewModel::setCustomFontSpecimenText,
                        onResetSpecimenText = { viewModel.setCustomFontSpecimenText("") }
                    )
                }
            }

            fallbackStackSection(
                settings = settings,
                indexedFallbacks = indexedFallbacks,
                pickTarget = pickTarget,
                canAddFallback = canAddFallback,
                onPickTargetChange = { pickTarget = it },
                onMoveStackFont = { fromStackIndex, toStackIndex ->
                    viewModel.moveFontInStack(fromStackIndex, toStackIndex)
                    pickTarget = remapTargetAfterStackMove(pickTarget, fromStackIndex, toStackIndex)
                },
                onRemoveFallback = { index, presetId ->
                    viewModel.removeFallbackFont(presetId)
                    pickTarget = remapTargetAfterRemove(pickTarget, index)
                },
            )

            systemFontsSection(
                settings = settings,
                pickTarget = pickTarget,
                onSelectFont = { fontId -> selectFontForTarget(viewModel, settings, pickTarget, fontId) },
            )

            customFontsSection(
                settings = settings,
                pickTarget = pickTarget,
                onSelectFont = { fontId -> selectFontForTarget(viewModel, settings, pickTarget, fontId) },
                onRequestDelete = { fontToDelete = it },
                onImportClick = { importLauncher.launch(FONT_MIME_TYPES) },
            )
        }
    }

    fontToDelete?.let { font ->
        AperireConfirmDialog(
            title = stringResource(R.string.reader_font_settings_delete_title),
            message = stringResource(R.string.reader_font_settings_delete_message, font.name),
            icon = AperireIcons.Delete,
            isDestructive = true,
            confirmText = stringResource(R.string.action_delete),
            dismissText = stringResource(DesignSystemR.string.action_cancel),
            onConfirm = {
                viewModel.deleteCustomFont(font.id)
                fontToDelete = null
            },
            onDismiss = { fontToDelete = null }
        )
    }
}

@Composable
private fun FontImportSnackbarEffect(
    events: Flow<FontImportEvent>,
    snackbarHostState: SnackbarHostState,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentResources by rememberUpdatedState(LocalResources.current)

    LaunchedEffect(events, lifecycleOwner, snackbarHostState) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            events.collect { event ->
                val message = when (event) {
                    is FontImportEvent.Success ->
                        currentResources.getString(R.string.reader_font_settings_import_success, event.fontName)
                    FontImportEvent.Failed ->
                        currentResources.getString(R.string.reader_font_settings_import_failed)
                }
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            }
        }
    }
}

@Composable
private fun rememberAsyncReaderFontFamily(settings: ReadingSettings): FontFamily {
    val context = LocalContext.current
    val initialFontFamily = remember(settings.fontPreset) {
        DefaultReaderFontOptions.find { it.id == settings.fontPreset }?.fontFamily
            ?: settings.fontPreset.toReaderFontFamily()
    }
    val fontFamily by produceState(
        initialValue = initialFontFamily,
        context,
        settings.fontPreset,
        settings.fallbackFontPresets,
        settings.customFonts,
    ) {
        value = withContext(Dispatchers.IO) {
            resolveReaderFontFamily(
                context = context,
                fontPreset = settings.fontPreset,
                customFonts = settings.customFonts,
                fallbackFontPresets = settings.fallbackFontPresets,
            )
        }
    }
    return fontFamily
}

private fun canAddFallbackFont(settings: ReadingSettings): Boolean {
    if (settings.fallbackFontPresets.size >= ReadingSettings.MAX_FALLBACK_FONTS) return false
    val occupiedIds = buildSet {
        add(settings.fontPreset)
        addAll(settings.fallbackFontPresets)
    }
    return DefaultReaderFontOptions.any { it.id !in occupiedIds } ||
        settings.customFonts.any { it.id !in occupiedIds }
}

private fun normalizePickTarget(
    target: FontPickTarget,
    canAddFallback: Boolean,
    fallbackCount: Int,
): FontPickTarget = when (target) {
    FontPickTarget.Primary -> target
    FontPickTarget.AppendFallback -> if (canAddFallback) target else FontPickTarget.Primary
    is FontPickTarget.ReplaceFallback ->
        if (target.index in 0 until fallbackCount) target else FontPickTarget.Primary
}

private fun importFontForTarget(
    viewModel: ReaderSettingsViewModel,
    uri: android.net.Uri,
    target: FontPickTarget,
) {
    when (target) {
        FontPickTarget.Primary -> viewModel.importCustomFont(uri)
        FontPickTarget.AppendFallback -> viewModel.importCustomFont(uri, appendAsFallback = true)
        is FontPickTarget.ReplaceFallback -> viewModel.importCustomFont(uri, replaceFallbackIndex = target.index)
    }
}

private fun selectFontForTarget(
    viewModel: ReaderSettingsViewModel,
    settings: ReadingSettings,
    target: FontPickTarget,
    fontId: String,
) {
    when (target) {
        FontPickTarget.Primary -> viewModel.setFontPreset(fontId)
        FontPickTarget.AppendFallback -> {
            if (fontId == settings.fontPreset) return
            if (fontId in settings.fallbackFontPresets) {
                viewModel.removeFallbackFont(fontId)
            } else {
                viewModel.addFallbackFont(fontId)
            }
        }
        is FontPickTarget.ReplaceFallback -> {
            val currentSlotFont = settings.fallbackFontPresets.getOrNull(target.index)
            if (fontId == currentSlotFont || fontId == settings.fontPreset || fontId in settings.fallbackFontPresets) {
                return
            }
            viewModel.replaceFallbackFont(target.index, fontId)
        }
    }
}

private fun remapTargetAfterStackMove(
    target: FontPickTarget,
    fromStackIndex: Int,
    toStackIndex: Int,
): FontPickTarget = when (target) {
    FontPickTarget.Primary,
    FontPickTarget.AppendFallback -> target
    is FontPickTarget.ReplaceFallback -> {
        val currentStackIndex = target.index + 1
        val nextStackIndex = when (currentStackIndex) {
            fromStackIndex -> toStackIndex
            toStackIndex -> fromStackIndex
            else -> currentStackIndex
        }
        if (nextStackIndex == 0) {
            FontPickTarget.Primary
        } else {
            FontPickTarget.ReplaceFallback(nextStackIndex - 1)
        }
    }
}

private fun remapTargetAfterRemove(
    target: FontPickTarget,
    removedIndex: Int,
): FontPickTarget = if (target is FontPickTarget.ReplaceFallback) {
    when {
        target.index == removedIndex -> FontPickTarget.Primary
        removedIndex < target.index -> FontPickTarget.ReplaceFallback(target.index - 1)
        else -> target
    }
} else {
    target
}

// endregion

// region 2. Section Builders

private fun LazyListScope.fallbackStackSection(
    settings: ReadingSettings,
    indexedFallbacks: List<IndexedValue<String>>,
    pickTarget: FontPickTarget,
    canAddFallback: Boolean,
    onPickTargetChange: (FontPickTarget) -> Unit,
    onMoveStackFont: (Int, Int) -> Unit,
    onRemoveFallback: (Int, String) -> Unit,
) {
    val hasFallbacks = indexedFallbacks.isNotEmpty()
    item(key = "fallback_stack_header") {
        Column(modifier = Modifier.padding(bottom = 4.dp)) {
            AperireSectionHeader(title = stringResource(R.string.reader_font_settings_fallback_section))
            Text(
                text = stringResource(R.string.reader_font_settings_fallback_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
            )
        }
    }

    listGroup(
        keyPrefix = "fallback_stack",
        bottomSpacing = ReaderFontSettingsDefaults.SectionSpacing,
    ) {
        item(key = "fallback_primary") {
            val isFocused = pickTarget is FontPickTarget.Primary
            val primaryDisplayName = resolveReaderFontDisplayName(settings.fontPreset, settings.customFonts)
            val primaryTag = stringResource(R.string.reader_font_settings_fallback_primary_tag)
            AperireListItem(
                selected = isFocused,
                onClick = { onPickTargetChange(FontPickTarget.Primary) },
                leadingContent = {
                    StackOrderBadge(order = 1, highlighted = isFocused)
                },
                content = {
                    Text(
                        text = primaryDisplayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                },
                trailingContent = {
                    if (hasFallbacks) {
                        FontStackReorderButtons(
                            canMoveUp = false,
                            canMoveDown = true,
                            isFocused = isFocused,
                            onMoveUp = {},
                            onMoveDown = { onMoveStackFont(0, 1) },
                            onRemove = null,
                            trailingTag = primaryTag,
                        )
                    } else {
                        FontClassificationChip(tag = primaryTag)
                    }
                }
            )
        }

        items(
            items = indexedFallbacks,
            key = { "fallback_${it.value}" },
            contentType = { "fallback_font_item" },
        ) { (index, presetId) ->
            val displayName = resolveReaderFontDisplayName(presetId, settings.customFonts)
            val stackIndex = index + 1
            val isLast = index == settings.fallbackFontPresets.lastIndex
            val isFocused = pickTarget == FontPickTarget.ReplaceFallback(index)
            AperireListItem(
                selected = isFocused,
                onClick = {
                    onPickTargetChange(
                        if (isFocused) FontPickTarget.Primary else FontPickTarget.ReplaceFallback(index)
                    )
                },
                leadingContent = {
                    StackOrderBadge(order = index + 2, highlighted = isFocused)
                },
                content = {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                },
                trailingContent = {
                    FontStackReorderButtons(
                        canMoveUp = true,
                        canMoveDown = !isLast,
                        isFocused = isFocused,
                        onMoveUp = { onMoveStackFont(stackIndex, stackIndex - 1) },
                        onMoveDown = { onMoveStackFont(stackIndex, stackIndex + 1) },
                        onRemove = { onRemoveFallback(index, presetId) },
                    )
                }
            )
        }

        if (canAddFallback) {
            item(key = "fallback_add") {
                val isFocused = pickTarget is FontPickTarget.AppendFallback
                AperireListItem(
                    selected = isFocused,
                    onClick = {
                        onPickTargetChange(
                            if (isFocused) FontPickTarget.Primary else FontPickTarget.AppendFallback
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = AperireIcons.Add,
                            contentDescription = null,
                            tint = if (isFocused) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
                        )
                    },
                    content = {
                        Text(
                            text = stringResource(R.string.reader_font_settings_fallback_add),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = if (isFocused) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun FontStackReorderButtons(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isFocused: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailingTag: String? = null,
) {
    val activeTint = if (isFocused) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val disabledTint = activeTint.copy(alpha = ReaderFontSettingsDefaults.DISABLED_ICON_ALPHA)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier.size(ReaderFontSettingsDefaults.FallbackActionButtonSize)
        ) {
            Icon(
                imageVector = AperireIcons.KeyboardArrowUp,
                contentDescription = stringResource(R.string.reader_font_settings_fallback_move_up),
                tint = if (canMoveUp) activeTint else disabledTint,
                modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier.size(ReaderFontSettingsDefaults.FallbackActionButtonSize)
        ) {
            Icon(
                imageVector = AperireIcons.KeyboardArrowDown,
                contentDescription = stringResource(R.string.reader_font_settings_fallback_move_down),
                tint = if (canMoveDown) activeTint else disabledTint,
                modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
            )
        }
        if (onRemove != null) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(ReaderFontSettingsDefaults.FallbackActionButtonSize)
            ) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = stringResource(R.string.reader_font_settings_fallback_remove),
                    tint = activeTint.copy(alpha = ReaderFontSettingsDefaults.MUTED_ICON_ALPHA),
                    modifier = Modifier.size(ReaderFontSettingsDefaults.SmallIconSize)
                )
            }
        } else if (trailingTag != null) {
            Spacer(modifier = Modifier.width(4.dp))
            FontClassificationChip(tag = trailingTag)
        }
    }
}

private fun LazyListScope.systemFontsSection(
    settings: ReadingSettings,
    pickTarget: FontPickTarget,
    onSelectFont: (String) -> Unit,
) {
    item(key = "system_fonts_header") {
        AperireSectionHeader(title = stringResource(R.string.reader_font_settings_system_section))
    }
    listGroup(
        keyPrefix = "system_fonts",
        bottomSpacing = ReaderFontSettingsDefaults.SectionSpacing,
    ) {
        items(
            items = DefaultReaderFontOptions,
            key = { it.id },
            contentType = { "system_font_item" },
        ) { option ->
            val isDimmed = isFontOccupiedForTarget(
                fontId = option.id,
                primaryFontId = settings.fontPreset,
                fallbackFontPresets = settings.fallbackFontPresets,
                pickTarget = pickTarget
            )
            val titleAlpha = if (isDimmed) ReaderFontSettingsDefaults.DIMMED_ALPHA else 1f
            AperireListItem(
                onClick = { onSelectFont(option.id) },
                content = {
                    Text(
                        text = stringResource(option.titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        fontFamily = option.fontFamily,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = titleAlpha)
                    )
                },
                supportingContent = option.descRes?.let { descRes ->
                    {
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = titleAlpha)
                        )
                    }
                },
                trailingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FontClassificationChip(tag = stringResource(option.classification.labelRes()))
                        FontSelectionIndicator(
                            fontId = option.id,
                            primaryFontId = settings.fontPreset,
                            fallbackFontPresets = settings.fallbackFontPresets,
                            pickTarget = pickTarget
                        )
                    }
                }
            )
        }
    }
}

private fun LazyListScope.customFontsSection(
    settings: ReadingSettings,
    pickTarget: FontPickTarget,
    onSelectFont: (String) -> Unit,
    onRequestDelete: (CustomFontItem) -> Unit,
    onImportClick: () -> Unit,
) {
    item(key = "custom_fonts_header") {
        AperireSectionHeader(title = stringResource(R.string.reader_font_settings_custom_section))
    }

    if (settings.customFonts.isNotEmpty()) {
        listGroup(
            keyPrefix = "custom_fonts",
            bottomSpacing = ReaderFontSettingsDefaults.SectionSpacing,
        ) {
            items(
                items = settings.customFonts,
                key = { it.id },
                contentType = { "custom_font_item" },
            ) { fontItem ->
                val isDimmed = isFontOccupiedForTarget(
                    fontId = fontItem.id,
                    primaryFontId = settings.fontPreset,
                    fallbackFontPresets = settings.fallbackFontPresets,
                    pickTarget = pickTarget
                )
                val titleAlpha = if (isDimmed) ReaderFontSettingsDefaults.DIMMED_ALPHA else 1f

                AperireListItem(
                    onClick = { onSelectFont(fontItem.id) },
                    content = {
                        Text(
                            text = fontItem.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = titleAlpha)
                        )
                    },
                    supportingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = fontItem.fileSize.formatFileSize(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = titleAlpha)
                            )
                            fontItem.classification?.let { cls ->
                                FontClassificationChip(tag = stringResource(cls.labelRes()))
                            }
                            if (fontItem.isVariable) {
                                FontClassificationChip(tag = stringResource(R.string.reader_font_settings_tag_variable))
                            }
                        }
                    },
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = { onRequestDelete(fontItem) }) {
                                Icon(
                                    imageVector = AperireIcons.Delete,
                                    contentDescription = stringResource(R.string.reader_font_settings_delete_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = ReaderFontSettingsDefaults.DELETE_ICON_ALPHA
                                    ),
                                    modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
                                )
                            }
                            FontSelectionIndicator(
                                fontId = fontItem.id,
                                primaryFontId = settings.fontPreset,
                                fallbackFontPresets = settings.fallbackFontPresets,
                                pickTarget = pickTarget
                            )
                        }
                    }
                )
            }
        }
    }

    item(key = "import_font_action") {
        OutlinedButton(
            onClick = onImportClick,
            shape = PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(ReaderFontSettingsDefaults.ImportButtonHeight)
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.reader_font_settings_import_button),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// endregion

// region 3. Specimen & Supporting Components

private fun isFontOccupiedForTarget(
    fontId: String,
    primaryFontId: String,
    fallbackFontPresets: List<String>,
    pickTarget: FontPickTarget
): Boolean = when (pickTarget) {
    FontPickTarget.Primary -> false
    FontPickTarget.AppendFallback -> fontId == primaryFontId
    is FontPickTarget.ReplaceFallback -> {
        val currentSlotFont = fallbackFontPresets.getOrNull(pickTarget.index)
        fontId != currentSlotFont && (fontId == primaryFontId || fontId in fallbackFontPresets)
    }
}

@Composable
private fun FontSelectionIndicator(
    fontId: String,
    primaryFontId: String,
    fallbackFontPresets: List<String>,
    pickTarget: FontPickTarget
) {
    val isPrimary = fontId == primaryFontId
    val fallbackIndex = fallbackFontPresets.indexOf(fontId)

    val badgeOrder = when {
        isPrimary && pickTarget !is FontPickTarget.Primary -> 1
        fallbackIndex >= 0 -> fallbackIndex + 2
        else -> null
    }
    val badgeHighlighted = when (pickTarget) {
        FontPickTarget.Primary -> false
        FontPickTarget.AppendFallback -> fallbackIndex >= 0
        is FontPickTarget.ReplaceFallback -> fallbackIndex == pickTarget.index
    }
    val badgeMuted = isFontOccupiedForTarget(fontId, primaryFontId, fallbackFontPresets, pickTarget)

    val isSelected = when (pickTarget) {
        FontPickTarget.Primary -> isPrimary
        FontPickTarget.AppendFallback -> fallbackIndex >= 0
        is FontPickTarget.ReplaceFallback -> fallbackIndex == pickTarget.index
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (badgeOrder != null) {
            StackOrderBadge(
                order = badgeOrder,
                highlighted = badgeHighlighted,
                muted = badgeMuted
            )
        }
        RadioButton(
            selected = isSelected,
            enabled = !badgeMuted,
            onClick = null
        )
    }
}

@Composable
private fun FontSpecimenCard(
    activeFontFamily: FontFamily,
    fontWeight: Int,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    customSpecimenText: String,
    onUpdateSpecimenText: (String) -> Unit,
    onResetSpecimenText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultSpecimen = stringResource(R.string.reader_font_settings_specimen_default)
    val textFieldState = rememberTextFieldState(initialText = customSpecimenText.ifEmpty { defaultSpecimen })
    var hasLocalEdit by remember { mutableStateOf(false) }

    val latestDefaultSpecimen by rememberUpdatedState(defaultSpecimen)
    val latestPersistedText by rememberUpdatedState(customSpecimenText)
    val latestOnUpdate by rememberUpdatedState(onUpdateSpecimenText)

    LaunchedEffect(customSpecimenText, defaultSpecimen) {
        val external = customSpecimenText.ifEmpty { defaultSpecimen }
        if (!hasLocalEdit && textFieldState.text.toString() != external) {
            textFieldState.setTextAndPlaceCursorAtEnd(external)
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { current ->
            val persisted = latestPersistedText.ifEmpty { latestDefaultSpecimen }
            if (current != persisted) {
                hasLocalEdit = true
            }
        }
    }

    val textValue = textFieldState.text.toString()
    LaunchedEffect(textValue, hasLocalEdit) {
        if (!hasLocalEdit) return@LaunchedEffect
        val targetToSave = if (textValue == latestDefaultSpecimen) "" else textValue
        if (targetToSave == latestPersistedText) {
            hasLocalEdit = false
            return@LaunchedEffect
        }
        delay(ReaderFontSettingsDefaults.SPECIMEN_SAVE_DEBOUNCE)
        latestOnUpdate(targetToSave)
        hasLocalEdit = false
    }

    DisposableEffect(Unit) {
        onDispose {
            if (hasLocalEdit) {
                val currentText = textFieldState.text.toString()
                val targetToSave = if (currentText == latestDefaultSpecimen) "" else currentText
                if (targetToSave != latestPersistedText) {
                    latestOnUpdate(targetToSave)
                }
            }
        }
    }

    val isCustomized = textValue != defaultSpecimen

    Surface(
        shape = ReaderFontSettingsDefaults.SpecimenCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = ReaderFontSettingsDefaults.SPECIMEN_BORDER_ALPHA)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.padding(ReaderFontSettingsDefaults.SpecimenCardPadding)) {
            val clampedFontSize = fontSizeSp.coerceIn(
                ReaderFontSettingsDefaults.MIN_SPECIMEN_FONT_SIZE_SP,
                ReaderFontSettingsDefaults.MAX_SPECIMEN_FONT_SIZE_SP
            )
            val specimenFontSize = clampedFontSize.sp
            val specimenLineHeight = (clampedFontSize * lineHeightMultiplier.coerceIn(
                ReaderFontSettingsDefaults.MIN_SPECIMEN_LINE_HEIGHT_MULT,
                ReaderFontSettingsDefaults.MAX_SPECIMEN_LINE_HEIGHT_MULT
            )).sp

            BasicTextField(
                state = textFieldState,
                textStyle = TextStyle(
                    fontFamily = activeFontFamily,
                    fontWeight = FontWeight(fontWeight),
                    fontSize = specimenFontSize,
                    lineHeight = specimenLineHeight,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = if (isCustomized) ReaderFontSettingsDefaults.SpecimenResetTrailingSpace else 0.dp),
                decorator = { innerTextField ->
                    if (textValue.isEmpty()) {
                        Text(
                            text = stringResource(R.string.reader_font_settings_specimen_placeholder),
                            style = TextStyle(
                                fontFamily = activeFontFamily,
                                fontWeight = FontWeight(fontWeight),
                                fontSize = specimenFontSize,
                                lineHeight = specimenLineHeight,
                                color = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                    innerTextField()
                }
            )

            if (isCustomized) {
                IconButton(
                    onClick = {
                        hasLocalEdit = false
                        textFieldState.setTextAndPlaceCursorAtEnd(defaultSpecimen)
                        onResetSpecimenText()
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(ReaderFontSettingsDefaults.SpecimenResetButtonSize)
                ) {
                    Icon(
                        imageVector = AperireIcons.RestartAlt,
                        contentDescription = stringResource(R.string.reader_font_settings_specimen_reset),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = ReaderFontSettingsDefaults.MUTED_ICON_ALPHA
                        ),
                        modifier = Modifier.size(ReaderFontSettingsDefaults.StandardIconSize)
                    )
                }
            }
        }
    }
}

@Composable
private fun StackOrderBadge(
    order: Int,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    muted: Boolean = false
) {
    val containerColor = when {
        highlighted -> MaterialTheme.colorScheme.primary
        muted -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        highlighted -> MaterialTheme.colorScheme.onPrimary
        muted -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = ReaderFontSettingsDefaults.BadgeShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.size(ReaderFontSettingsDefaults.BadgeSize)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = order.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun FontClassificationChip(
    tag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = ReaderFontSettingsDefaults.BadgeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            fontSize = ReaderFontSettingsDefaults.ChipTextSize,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

// endregion
