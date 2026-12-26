package com.dollchestra.aperire.ui.discover

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import coil3.compose.AsyncImage
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.extension.BadgeTone
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionRateLimitException
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.domain.extension.SemanticBadge
import com.dollchestra.aperire.domain.extension.SemanticIcon
import com.dollchestra.aperire.domain.extension.SemanticMetric
import com.dollchestra.aperire.domain.extension.WorkSerialStatus
import com.dollchestra.aperire.ui.components.book.isCjkBookTitle
import com.dollchestra.aperire.ui.components.book.procedural.drawEditorialProceduralCover
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.aperireMenuToggleAnchor
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireMenuToggleGuard
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveMenuDefaults
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveMenuPopup
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveMenuTheme
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSelectableMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PopoverDirection
import com.dollchestra.aperire.ui.designsystem.kit.ScrollableMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.currentSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.io.IOException

private val semanticIconLookup: Map<SemanticIcon, () -> ImageVector> = mapOf(
    SemanticIcon.Star to { AperireIcons.Star },
    SemanticIcon.Favorite to { AperireIcons.Favorite },
    SemanticIcon.Visibility to { AperireIcons.Visibility },
    SemanticIcon.Words to { AperireIcons.Article },
    SemanticIcon.Chapters to { AperireIcons.FormatListNumbered },
    SemanticIcon.Schedule to { AperireIcons.Schedule },
    SemanticIcon.Award to { AperireIcons.WorkspacePremium },
    SemanticIcon.Warning to { AperireIcons.Warning },
    SemanticIcon.Person to { AperireIcons.Person },
    SemanticIcon.Tag to { AperireIcons.Tag },
    SemanticIcon.Tune to { AperireIcons.Tune },
    SemanticIcon.Language to { AperireIcons.Language },
    SemanticIcon.Lock to { AperireIcons.Lock },
    SemanticIcon.Palette to { AperireIcons.Palette },
    SemanticIcon.Link to { AperireIcons.Link },
    SemanticIcon.Dns to { AperireIcons.Dns },
    SemanticIcon.Bolt to { AperireIcons.Bolt },
    SemanticIcon.Translate to { AperireIcons.Translate },
    SemanticIcon.Storage to { AperireIcons.Storage },
    SemanticIcon.Policy to { AperireIcons.Policy },
)

fun SemanticIcon.toImageVector(): ImageVector =
    semanticIconLookup.getValue(this).invoke()

@Composable
fun ExtensionAvatar(
    name: String,
    iconDataUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    cornerRadius: Dp = 12.dp,
    dimmed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)
    val toneIndex = remember(name) { kotlin.math.abs(name.hashCode()) % 3 }
    val (containerColor, contentColor) = when {
        dimmed -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        toneIndex == 0 -> colors.primaryContainer to colors.onPrimaryContainer
        toneIndex == 1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val decodedBitmap = remember(iconDataUri) { decodeInlineExtensionIcon(iconDataUri) }
    val monogram = remember(name) {
        name.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .size(size)
            .graphicsLayer { alpha = if (dimmed) 0.55f else 1f },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .clip(shape),
                )
            } else if (monogram.isNotEmpty()) {
                Text(
                    text = monogram,
                    fontSize = (size.value * 0.44f).sp,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                )
            } else {
                Icon(
                    imageVector = AperireIcons.Extension,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(size * 0.52f),
                )
            }
        }
    }
}

private fun decodeInlineExtensionIcon(dataUri: String?): ImageBitmap? {
    val raw = dataUri?.trim() ?: return null
    val commaIndex = raw.indexOf(";base64,")
    if (commaIndex <= 0) return null
    val encoded = raw.substring(commaIndex + ";base64,".length)
    return runCatching {
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

@StringRes
fun WorkSerialStatus.labelResOrNull(): Int? = when (this) {
    WorkSerialStatus.Ongoing -> R.string.discover_status_ongoing
    WorkSerialStatus.Completed -> R.string.discover_status_completed
    WorkSerialStatus.Short -> R.string.discover_status_short
    WorkSerialStatus.Hiatus -> R.string.discover_status_hiatus
    WorkSerialStatus.Unknown -> null
}

fun resolveDiscoverErrorMessage(context: Context, error: Throwable): String = when (error) {
    is ExtensionRateLimitException -> context.getString(R.string.discover_error_rate_limited)
    is ExtensionAuthRequiredException -> context.getString(R.string.discover_error_auth_required)
    is IOException -> context.getString(R.string.discover_error_network)
    else -> error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.discover_error_title)
}

fun openExternalBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.w("DiscoverBrowser", "No browser found to open $url", e)
    }
}

@Composable
fun DiscoverSortMenuChip(
    spec: FilterFieldSpec.Select,
    currentValue: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    surfaceStyle: AperireChipSurfaceStyle = AperireChipSurfaceStyle.Standard,
    menuDirection: PopoverDirection = PopoverDirection.Auto,
    menuAlignment: PopoverAlignment = PopoverAlignment.Start,
    menuFocusable: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val toggleGuard = rememberAperireMenuToggleGuard()
    val chipModifier = if (menuFocusable) {
        Modifier
    } else {
        Modifier.aperireMenuToggleAnchor(toggleGuard) { expanded }
    }
    val currentOption = spec.options.firstOrNull { it.value == currentValue }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "discover_sort_chip_arrow",
    )

    Box(modifier = modifier) {
        AperireFilterChip(
            label = currentOption?.label ?: spec.label,
            selected = false,
            onClick = {
                val shouldSuppress = toggleGuard.consumeShouldSuppress()
                expanded = if (shouldSuppress) false else !expanded
            },
            modifier = chipModifier,
            leadingIcon = AperireIcons.Sort,
            showSelectedCheck = false,
            surfaceStyle = surfaceStyle,
            tone = AperireChipTone.Primary,
            trailingIcon = {
                Icon(
                    imageVector = AperireIcons.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
            },
        )

        ExpressiveMenuTheme {
            ExpressiveMenuPopup(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                direction = menuDirection,
                alignment = menuAlignment,
                focusable = menuFocusable,
                onOutsideDismiss = { toggleGuard.onOutsideDismiss() },
            ) {
                ScrollableMenuGroup(
                    maxHeight = ExpressiveMenuDefaults.MaxHeight,
                    shapes = MenuDefaults.groupShapes(),
                ) {
                    spec.options.forEachIndexed { index, option ->
                        ExpressiveSelectableMenuItem(
                            text = { Text(option.label) },
                            selected = option.value == currentValue,
                            onClick = {
                                onSelect(option.value)
                                expanded = false
                            },
                            shapes = MenuDefaults.itemShape(
                                index = index,
                                count = spec.options.size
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
    }
}

@Composable
fun RemoteWorkCover(
    title: String,
    authorName: String?,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = FlatBookShape,
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val textMeasurer = rememberTextMeasurer(cacheSize = 24)
    val cleanTitle = remember(title) { title.trim().ifEmpty { "—" } }
    val isCjk = remember(cleanTitle) { isCjkBookTitle(cleanTitle) }
    val proceduralSpec = remember(cleanTitle, isDarkSurface) {
        resolveProceduralCoverSpec(cleanTitle = cleanTitle, isDarkSurface = isDarkSurface)
    }

    Box(
        modifier = modifier
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    drawEditorialProceduralCover(
                        cleanTitle = cleanTitle,
                        author = authorName,
                        isCjk = isCjk,
                        spec = proceduralSpec,
                        textMeasurer = textMeasurer,
                    )
                },
        )
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun SemanticBadgePill(
    badge: SemanticBadge,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (badge.tone) {
        BadgeTone.Default -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        BadgeTone.Accent -> colors.primaryContainer to colors.onPrimaryContainer
        BadgeTone.Warning -> colors.errorContainer to colors.onErrorContainer
        BadgeTone.Award -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    CompactMetaPill(
        text = badge.text,
        containerColor = container,
        contentColor = content,
        modifier = modifier,
    )
}

@Composable
fun CompactMetaPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SemanticMetricItem(
    metric: SemanticMetric,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier,
    ) {
        Icon(
            imageVector = metric.icon.toImageVector(),
            contentDescription = metric.label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = metric.value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val RemoteWorkSelectedShape = RoundedCornerShape(16.dp)
private const val RemoteWorkSelectedTintAlpha = 0.35f

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RemoteWorkSegmentedRow(
    work: RemoteWorkSummary,
    libraryStatus: RemoteWorkLibraryStatus?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val statusRes = work.status.labelResOrNull()
    val baseShapes = currentSegmentedShapes()
    val rowShapes = remember(baseShapes) {
        baseShapes.copy(selectedShape = RemoteWorkSelectedShape)
    }
    val baseContainerColor = defaultSegmentedContainerColor()
    val selectedContainerColor = remember(colors.primaryContainer, baseContainerColor) {
        colors.primaryContainer.copy(alpha = RemoteWorkSelectedTintAlpha).compositeOver(baseContainerColor)
    }
    val rowColors = ListItemDefaults.expressiveSegmentedColors(
        containerColor = baseContainerColor,
        selectedContainerColor = selectedContainerColor,
        selectedContentColor = colors.onSurface,
        selectedLeadingContentColor = colors.onSurface,
        selectedTrailingContentColor = colors.primary,
    )

    ExpressiveSegmentedListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        shapes = rowShapes,
        selected = selected,
        colors = rowColors,
        modifier = modifier,
        leadingContent = {
            RemoteWorkCover(
                title = work.title,
                authorName = work.authorName,
                coverUrl = work.coverUrl,
                modifier = Modifier.width(56.dp),
            )
        },
        trailingContent = if (selectionMode) {
            {
                Icon(
                    imageVector = if (selected) AperireIcons.CheckCircle else AperireIcons.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            null
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (work.authorName.isNotBlank()) {
                        Text(
                            text = work.authorName,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    val genre = work.genre
                    if (!genre.isNullOrBlank()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.outline,
                        )
                        Text(
                            text = genre,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val blurb = work.subtitle?.takeIf { it.isNotBlank() } ?: work.synopsis?.takeIf { it.isNotBlank() }
                if (blurb != null) {
                    Text(
                        text = blurb,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val hasBadges = statusRes != null || work.badges.isNotEmpty() || libraryStatus != null
                if (hasBadges) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (libraryStatus != null) {
                            if (libraryStatus.hasUnreadUpdate) {
                                CompactMetaPill(
                                    text = stringResource(R.string.discover_update_available),
                                    containerColor = colors.tertiaryContainer,
                                    contentColor = colors.onTertiaryContainer,
                                    leadingIcon = AperireIcons.NewReleases,
                                )
                            } else {
                                CompactMetaPill(
                                    text = stringResource(R.string.discover_in_library),
                                    containerColor = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer,
                                    leadingIcon = AperireIcons.BookmarkAdded,
                                )
                            }
                        }
                        if (statusRes != null) {
                            CompactMetaPill(
                                text = stringResource(statusRes),
                                containerColor = colors.surfaceContainerHigh,
                                contentColor = colors.onSurfaceVariant,
                            )
                        }
                        work.badges.take(3).forEach { badge ->
                            SemanticBadgePill(badge = badge)
                        }
                    }
                }

                if (work.metrics.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        work.metrics.take(4).forEach { metric ->
                            SemanticMetricItem(metric = metric)
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun DiscoverOpenUrlDialog(
    visible: Boolean,
    isResolving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmitUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val context = LocalContext.current
    var urlInput by remember { mutableStateOf("") }

    AperireDialog(
        title = stringResource(R.string.discover_url_dialog_title),
        icon = AperireIcons.Link,
        onDismissRequest = { if (!isResolving) onDismiss() },
        modifier = modifier,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.discover_url_dialog_open),
                enabled = urlInput.isNotBlank() && !isResolving,
                onClick = { onSubmitUrl(urlInput.trim()) },
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = { if (!isResolving) onDismiss() },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
                enabled = !isResolving,
                shape = ExpressiveShapes.medium,
                placeholder = {
                    Text(
                        text = stringResource(R.string.discover_url_dialog_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    if (isResolving) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else if (urlInput.isEmpty()) {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                if (!pasted.isNullOrBlank()) {
                                    urlInput = pasted
                                }
                            },
                        ) {
                            Text(stringResource(R.string.discover_url_dialog_paste))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = { if (urlInput.isNotBlank() && !isResolving) onSubmitUrl(urlInput.trim()) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
