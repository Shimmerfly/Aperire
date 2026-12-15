package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneSegmentShape
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// region 1. 契约、状态与入口

private object LicensesDefaults {
    const val TAG = "LicensesScreen"
    const val ASSET_PATH = "legal/THIRD_PARTY_NOTICES.md"
    const val EXPANDED_ARROW_ROTATION = 180f

    val HeaderHorizontalPadding = 4.dp
    val ItemHorizontalPadding = 16.dp
    val ItemVerticalPadding = 14.dp
    val ActionButtonIconSize = 16.dp
    val ActionButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
}

@Immutable
data class OpenSourceLibrary(
    val id: String,
    val name: String,
    val detail: String?,
    val licenses: List<String>,
    val websiteLabel: String?,
    val websiteUrl: String?,
)

@Immutable
data class OpenSourceSection(
    val title: String,
    val libraries: List<OpenSourceLibrary>,
)

@Immutable
data class LicenseReference(
    val id: String,
    val name: String,
    val summary: String,
    val url: String?,
)

@Immutable
data class ParsedOpenSourceNotices(
    val sections: List<OpenSourceSection>,
    val licenseReferences: List<LicenseReference>,
) {
    val totalLibraryCount: Int
        get() = sections.sumOf { it.libraries.size }

    val distinctLicenses: List<String>
        get() = sections
            .flatMap { it.libraries }
            .flatMap { it.licenses }
            .distinct()
}

sealed interface LicensesUiState {
    data object Loading : LicensesUiState
    data class Loaded(val notices: ParsedOpenSourceNotices) : LicensesUiState
    data object Error : LicensesUiState
}

@Volatile
private var cachedOpenSourceNotices: ParsedOpenSourceNotices? = null

@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var reloadNonce by remember { mutableIntStateOf(0) }
    val initialState = remember {
        cachedOpenSourceNotices?.let(LicensesUiState::Loaded) ?: LicensesUiState.Loading
    }

    val uiState by produceState(initialValue = initialState, key1 = context, key2 = reloadNonce) {
        val cached = cachedOpenSourceNotices
        if (cached != null) {
            value = LicensesUiState.Loaded(cached)
            return@produceState
        }
        value = LicensesUiState.Loading
        val parsed = withContext(Dispatchers.IO) {
            try {
                context.assets.open(LicensesDefaults.ASSET_PATH)
                    .bufferedReader()
                    .use { parseOpenSourceNotices(it.readText()) }
                    .takeIf { it.sections.isNotEmpty() }
            } catch (e: IOException) {
                Log.w(LicensesDefaults.TAG, "Failed to read ${LicensesDefaults.ASSET_PATH}", e)
                null
            }
        }
        if (parsed != null) {
            cachedOpenSourceNotices = parsed
            value = LicensesUiState.Loaded(parsed)
        } else {
            value = LicensesUiState.Error
        }
    }

    LicensesContent(
        uiState = uiState,
        onBack = onBack,
        onRetry = {
            cachedOpenSourceNotices = null
            reloadNonce++
        },
        onOpenUrl = { url -> openExternalBrowser(context, url) },
        modifier = modifier,
    )
}

// endregion

// region 2. 页面主体与分段列表

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LicensesContent(
    uiState: LicensesUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedLicense by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedItemId by rememberSaveable { mutableStateOf<String?>(null) }

    AperireScaffold(
        title = stringResource(R.string.about_licenses),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            IconButton(onClick = { onOpenUrl(AppUpdateRepository.GITHUB_THIRD_PARTY_NOTICES) }) {
                Icon(
                    imageVector = AperireIcons.OpenInNew,
                    contentDescription = stringResource(R.string.about_update_open_release),
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        when (uiState) {
            LicensesUiState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    ContainedLoadingIndicator()
                }
            }
            LicensesUiState.Error -> {
                AperireEmptyState(
                    title = stringResource(R.string.about_document_error),
                    icon = AperireIcons.Description,
                    decoration = AperireEmptyStateDecoration.Interrupted,
                    tone = AperireEmptyStateTone.Error,
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onOpenUrl(AppUpdateRepository.GITHUB_THIRD_PARTY_NOTICES) },
                                shape = PillShape,
                            ) {
                                Text(text = stringResource(R.string.about_update_open_release))
                            }
                            Button(onClick = onRetry, shape = PillShape) {
                                Text(text = stringResource(R.string.about_action_retry))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                )
            }
            is LicensesUiState.Loaded -> {
                val notices = uiState.notices
                val activeFilter = selectedLicense?.takeIf { it in notices.distinctLicenses }
                val filteredSections = remember(notices, activeFilter) {
                    if (activeFilter == null) {
                        notices.sections
                    } else {
                        notices.sections.mapNotNull { section ->
                            val matched = section.libraries.filter { activeFilter in it.licenses }
                            if (matched.isEmpty()) null else section.copy(libraries = matched)
                        }
                    }
                }
                val toggleExpand: (String) -> Unit = { id ->
                    expandedItemId = if (expandedItemId == id) null else id
                }

                LazyColumn(
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "licenses_filter_header", contentType = "licenses_filter_header") {
                        LicensesFilterHeader(
                            totalLibraryCount = notices.totalLibraryCount,
                            availableLicenses = notices.distinctLicenses,
                            selectedLicense = activeFilter,
                            onSelectLicense = { selectedLicense = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = LicensesDefaults.HeaderHorizontalPadding,
                                    end = LicensesDefaults.HeaderHorizontalPadding,
                                    top = 4.dp,
                                    bottom = AperireListSpacing.BlockGap,
                                ),
                        )
                    }

                    filteredSections.forEachIndexed { index, section ->
                        item(key = "section_header_$index", contentType = "section_header") {
                            SectionHeader(title = section.title)
                        }
                        segmentedGroup(
                            keyPrefix = "license_section_$index",
                            bottomSpacing = AperireListSpacing.SectionGap,
                        ) {
                            section.libraries.forEach { library ->
                                item(key = library.id) {
                                    ExpandableLibrarySegmentItem(
                                        library = library,
                                        references = notices.licenseReferences,
                                        expanded = expandedItemId == library.id,
                                        onToggle = { toggleExpand(library.id) },
                                        onOpenUrl = onOpenUrl,
                                    )
                                }
                            }
                        }
                    }

                    if (notices.licenseReferences.isNotEmpty()) {
                        item(key = "license_refs_header", contentType = "section_header") {
                            SectionHeader(title = stringResource(R.string.about_licenses_section_references))
                        }
                        segmentedGroup(keyPrefix = "license_refs") {
                            notices.licenseReferences.forEach { reference ->
                                item(key = reference.id) {
                                    ExpandableLicenseReferenceItem(
                                        reference = reference,
                                        expanded = expandedItemId == reference.id,
                                        onToggle = { toggleExpand(reference.id) },
                                        onOpenUrl = onOpenUrl,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LicensesFilterHeader(
    totalLibraryCount: Int,
    availableLicenses: List<String>,
    selectedLicense: String?,
    onSelectLicense: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.about_licenses_summary_count, totalLibraryCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (availableLicenses.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = selectedLicense == null,
                    onClick = {
                        haptics.click()
                        onSelectLicense(null)
                    },
                    label = { Text(text = stringResource(R.string.about_licenses_filter_all)) },
                    shape = PillShape,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ),
                )
                availableLicenses.forEach { license ->
                    FilterChip(
                        selected = selectedLicense == license,
                        onClick = {
                            haptics.click()
                            onSelectLicense(if (selectedLicense == license) null else license)
                        },
                        label = { Text(text = license) },
                        shape = PillShape,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                        ),
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 原地展开分段条目

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandableLibrarySegmentItem(
    library: OpenSourceLibrary,
    references: List<LicenseReference>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) LicensesDefaults.EXPANDED_ARROW_ROTATION else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "license_item_arrow",
    )
    val matchedReferences = remember(library.licenses, references) {
        library.licenses.mapNotNull { token -> resolveLicenseReference(token, references) }.distinctBy { it.id }
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            haptics.click()
                            onToggle()
                        },
                    )
                    .padding(
                        horizontal = LicensesDefaults.ItemHorizontalPadding,
                        vertical = LicensesDefaults.ItemVerticalPadding,
                    ),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = library.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!library.detail.isNullOrBlank()) {
                        Text(
                            text = library.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    library.licenses.forEach { license ->
                        LicenseBadgePill(license = license)
                    }
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colorScheme.outline,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowRotationState.value },
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = MotionTokens.SmoothPlacementIntSize) + fadeIn(),
                exit = shrinkVertically(animationSpec = MotionTokens.SmoothPlacementIntSize) + fadeOut(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = LicensesDefaults.ItemHorizontalPadding,
                            end = LicensesDefaults.ItemHorizontalPadding,
                            bottom = LicensesDefaults.ItemVerticalPadding,
                        ),
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                    if (!library.websiteLabel.isNullOrBlank()) {
                        Text(
                            text = library.websiteLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary,
                        )
                    }

                    matchedReferences.forEach { reference ->
                        Text(
                            text = reference.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }

                    val primaryLicenseUrl = matchedReferences.firstOrNull { !it.url.isNullOrBlank() }?.url
                    if (!library.websiteUrl.isNullOrBlank() || !primaryLicenseUrl.isNullOrBlank()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!library.websiteUrl.isNullOrBlank()) {
                                FilledTonalButton(
                                    onClick = { onOpenUrl(library.websiteUrl) },
                                    shape = PillShape,
                                    contentPadding = LicensesDefaults.ActionButtonPadding,
                                ) {
                                    Icon(
                                        imageVector = AperireIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(LicensesDefaults.ActionButtonIconSize),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.about_licenses_project_page),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            if (!primaryLicenseUrl.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { onOpenUrl(primaryLicenseUrl) },
                                    shape = PillShape,
                                    contentPadding = LicensesDefaults.ActionButtonPadding,
                                ) {
                                    Icon(
                                        imageVector = AperireIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(LicensesDefaults.ActionButtonIconSize),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.about_licenses_view_license),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableLicenseReferenceItem(
    reference: LicenseReference,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) LicensesDefaults.EXPANDED_ARROW_ROTATION else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "license_ref_arrow",
    )

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            haptics.click()
                            onToggle()
                        },
                    )
                    .padding(
                        horizontal = LicensesDefaults.ItemHorizontalPadding,
                        vertical = LicensesDefaults.ItemVerticalPadding,
                    ),
            ) {
                Text(
                    text = reference.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = AperireIcons.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colorScheme.outline,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRotationState.value },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = MotionTokens.SmoothPlacementIntSize) + fadeIn(),
                exit = shrinkVertically(animationSpec = MotionTokens.SmoothPlacementIntSize) + fadeOut(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = LicensesDefaults.ItemHorizontalPadding,
                            end = LicensesDefaults.ItemHorizontalPadding,
                            bottom = LicensesDefaults.ItemVerticalPadding,
                        ),
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = reference.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    if (!reference.url.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { onOpenUrl(reference.url) },
                            shape = PillShape,
                            contentPadding = LicensesDefaults.ActionButtonPadding,
                        ) {
                            Icon(
                                imageVector = AperireIcons.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(LicensesDefaults.ActionButtonIconSize),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.about_licenses_view_license),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseBadgePill(license: String) {
    val accents = MaterialTheme.accentColors
    val pair = when {
        license.contains("LGPL", ignoreCase = true) || license.contains("GPL", ignoreCase = true) -> {
            accents[ExpressiveAccent.Amber]
        }
        license.contains("MIT", ignoreCase = true) -> {
            accents[ExpressiveAccent.Teal]
        }
        else -> {
            accents[ExpressiveAccent.Blue]
        }
    }
    Surface(
        shape = PillShape,
        color = pair.container,
        contentColor = pair.onContainer,
    ) {
        Text(
            text = license,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

// endregion

// region 4. Markdown 声明解析与预览

private val SECTION_HEADING_REGEX = Regex("^##\\s+(.+)$")
private val LIBRARY_LINE_REGEX = Regex("""^-\s+\*\*([^*]+)\*\*(?:\s+\(([^)]+)\))?\s+—\s+(.+)$""")
private val LICENSE_REF_LINE_REGEX = Regex("""^-\s+\*\*([^*]+)\*\*:\s+(.+)$""")
private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")

internal fun parseOpenSourceNotices(markdown: String): ParsedOpenSourceNotices {
    val sections = mutableListOf<OpenSourceSection>()
    val references = mutableListOf<LicenseReference>()

    var currentSectionTitle: String? = null
    var currentLibraries = mutableListOf<OpenSourceLibrary>()
    var inReferencesBlock = false

    fun flushSection() {
        val title = currentSectionTitle
        if (!title.isNullOrBlank() && currentLibraries.isNotEmpty()) {
            sections.add(OpenSourceSection(title = title, libraries = currentLibraries.toList()))
        }
        currentLibraries = mutableListOf()
    }

    markdown.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trim()
        when {
            trimmed == "---" -> {
                flushSection()
                currentSectionTitle = null
                inReferencesBlock = true
            }
            SECTION_HEADING_REGEX.matches(trimmed) -> {
                if (!inReferencesBlock) {
                    flushSection()
                    currentSectionTitle = SECTION_HEADING_REGEX.matchEntire(trimmed)?.groupValues?.get(1)?.trim()
                }
            }
            !inReferencesBlock && trimmed.startsWith("- ") -> {
                currentSectionTitle?.let { title ->
                    parseLibraryLine(trimmed, currentLibraries.size, title)?.let(currentLibraries::add)
                }
            }
            inReferencesBlock && trimmed.startsWith("- ") -> {
                parseLicenseReferenceLine(trimmed, references.size)?.let(references::add)
            }
        }
    }
    flushSection()

    return ParsedOpenSourceNotices(
        sections = sections,
        licenseReferences = references,
    )
}

internal fun resolveLicenseReference(
    licenseToken: String,
    references: List<LicenseReference>,
): LicenseReference? {
    val normalized = licenseToken.trim().lowercase()
    if (normalized.isEmpty()) return null
    return references.firstOrNull { ref ->
        val refLower = ref.name.lowercase()
        when {
            normalized.contains("apache") -> refLower.contains("apache")
            normalized.contains("lgpl") -> refLower.contains("lgpl") || refLower.contains("lesser")
            normalized == "mit" || normalized.contains("mit") -> refLower.contains("mit")
            else -> refLower.contains(normalized)
        }
    }
}

private fun parseLibraryLine(
    line: String,
    index: Int,
    sectionTitle: String,
): OpenSourceLibrary? {
    val match = LIBRARY_LINE_REGEX.matchEntire(line) ?: return null
    val name = match.groupValues[1].trim()
    val rawDetail = match.groupValues[2].trim().takeIf { it.isNotEmpty() }?.replace("`", "")
    val meta = match.groupValues[3]
    val linkMatch = MARKDOWN_LINK_REGEX.find(meta)
    val licensePart = if (linkMatch != null) meta.substring(0, linkMatch.range.first) else meta
    val licenses = INLINE_CODE_REGEX.findAll(licensePart)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() }
        .toList()
    if (name.isEmpty() || licenses.isEmpty()) return null

    return OpenSourceLibrary(
        id = "lib_${sectionTitle.hashCode()}_$index",
        name = name,
        detail = rawDetail,
        licenses = licenses,
        websiteLabel = linkMatch?.groupValues?.get(1)?.trim(),
        websiteUrl = linkMatch?.groupValues?.get(2)?.trim(),
    )
}

private fun parseLicenseReferenceLine(line: String, index: Int): LicenseReference? {
    val match = LICENSE_REF_LINE_REGEX.matchEntire(line) ?: return null
    val name = match.groupValues[1].trim()
    val rawSummary = match.groupValues[2].trim()
    val url = MARKDOWN_LINK_REGEX.find(rawSummary)?.groupValues?.get(2)?.trim()
    val cleanSummary = MARKDOWN_LINK_REGEX.replace(rawSummary) { it.groupValues[1] }.replace("`", "")
    if (name.isEmpty() || cleanSummary.isEmpty()) return null

    return LicenseReference(
        id = "ref_$index",
        name = name,
        summary = cleanSummary,
        url = url,
    )
}

private val PreviewNotices = ParsedOpenSourceNotices(
    sections = listOf(
        OpenSourceSection(
            title = "UI, Navigation & Design",
            libraries = listOf(
                OpenSourceLibrary(
                    id = "preview_androidx",
                    name = "AndroidX & Jetpack Libraries",
                    detail = "Compose, Material 3, Navigation 3, Room, DataStore",
                    licenses = listOf("Apache-2.0"),
                    websiteLabel = "developer.android.com/jetpack",
                    websiteUrl = "https://developer.android.com/jetpack",
                ),
                OpenSourceLibrary(
                    id = "preview_sora",
                    name = "Sora Editor",
                    detail = null,
                    licenses = listOf("LGPL-2.1"),
                    websiteLabel = "github.com/Rosemoe/sora-editor",
                    websiteUrl = "https://github.com/Rosemoe/sora-editor",
                ),
            ),
        ),
        OpenSourceSection(
            title = "Parsing & Networking",
            libraries = listOf(
                OpenSourceLibrary(
                    id = "preview_jsoup",
                    name = "jsoup",
                    detail = null,
                    licenses = listOf("MIT"),
                    websiteLabel = "jsoup.org",
                    websiteUrl = "https://jsoup.org/",
                ),
            ),
        ),
    ),
    licenseReferences = listOf(
        LicenseReference(
            id = "preview_apache",
            name = "Apache License 2.0",
            summary = "Licensed under the Apache License, Version 2.0.",
            url = "https://www.apache.org/licenses/LICENSE-2.0",
        ),
    ),
)

@Preview(name = "Licenses - Light", showBackground = true)
@Composable
private fun LicensesContentLightPreview() {
    AperireTheme {
        LicensesContent(
            uiState = LicensesUiState.Loaded(PreviewNotices),
            onBack = {},
            onRetry = {},
            onOpenUrl = {},
        )
    }
}

@Preview(
    name = "Licenses - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun LicensesContentDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        LicensesContent(
            uiState = LicensesUiState.Loaded(PreviewNotices),
            onBack = {},
            onRetry = {},
            onOpenUrl = {},
        )
    }
}

// endregion
