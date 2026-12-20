package com.dollchestra.aperire.ui.reader.chrome

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ReaderSelectionToolbar(
    visible: Boolean,
    position: SelectionAnchorMath.ToolbarPosition,
    onCopy: () -> Unit,
    onReadAloud: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onWebSearch: () -> Unit,
    onProcessTextAction: (ProcessTextAction) -> Unit,
    modifier: Modifier = Modifier,
    onSizeMeasured: ((IntSize) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            showMoreMenu = false
        }
    }

    val context = LocalContext.current
    val processTextActions by produceState(
        initialValue = ProcessTextHelper.peekCachedActions().orEmpty(),
        key1 = context
    ) {
        if (ProcessTextHelper.peekCachedActions() == null) {
            value = withContext(Dispatchers.IO) {
                ProcessTextHelper.queryProcessTextActions(context)
            }
        }
    }

    val primaryAction = processTextActions.firstOrNull()
    val secondaryActions = remember(processTextActions) {
        if (processTextActions.size > 1) processTextActions.drop(1) else emptyList()
    }

    val transformOrigin = when (position.placement) {
        SelectionAnchorMath.VerticalPlacement.ABOVE -> TransformOrigin(0.5f, 1f)
        SelectionAnchorMath.VerticalPlacement.BELOW -> TransformOrigin(0.5f, 0f)
    }

    val density = LocalDensity.current
    val shadowLevel = AperireShadowLevel.Floating
    val bleedHorizontalPx = with(density) { shadowLevel.bleedHorizontal.toPx() }
    val bleedTopPx = with(density) { shadowLevel.bleedTop.toPx() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            transformOrigin = transformOrigin,
            initialScale = 0.85f
        ),
        exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            transformOrigin = transformOrigin,
            targetScale = 0.9f
        ),
        modifier = modifier.graphicsLayer {
            translationX = position.x - bleedHorizontalPx
            translationY = position.y - bleedTopPx
        }
    ) {
        Box(modifier = Modifier.padding(shadowLevel.bleedInsets)) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .aperireDropShadow(shape = PillShape, level = shadowLevel)
                    .onSizeChanged { onSizeMeasured?.invoke(it) }
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SelectionToolbarIconButton(
                        icon = AperireIcons.ContentCopy,
                        contentDescription = stringResource(R.string.reader_selection_copy),
                        onClick = onCopy
                    )

                    SelectionToolbarIconButton(
                        icon = AperireIcons.Headphones,
                        contentDescription = stringResource(R.string.reader_selection_read_aloud),
                        onClick = onReadAloud
                    )

                    if (primaryAction != null) {
                        IconButton(
                            onClick = { onProcessTextAction(primaryAction) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            ProcessTextActionIcon(
                                action = primaryAction,
                                contentDescription = primaryAction.label,
                                bitmapSize = 20.dp,
                                fallbackIconSize = 18.dp
                            )
                        }
                    }

                    SelectionToolbarIconButton(
                        icon = AperireIcons.Search,
                        contentDescription = stringResource(R.string.reader_selection_search),
                        onClick = onSearch
                    )

                    VerticalDivider(
                        modifier = Modifier
                            .height(16.dp)
                            .padding(horizontal = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )

                    Box {
                        SelectionToolbarIconButton(
                            icon = AperireIcons.MoreVert,
                            contentDescription = stringResource(R.string.reader_selection_more),
                            onClick = { showMoreMenu = true }
                        )

                        MaterialTheme(shapes = Shapes(), typography = Typography()) {
                            DropdownMenuPopup(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                            ) {
                                val hasSecondaryActions = secondaryActions.isNotEmpty()
                                val groupCount = if (hasSecondaryActions) 2 else 1
                                if (secondaryActions.isNotEmpty()) {
                                    DropdownMenuGroup(
                                        shapes = MenuDefaults.groupShape(index = 0, count = groupCount),
                                        modifier = Modifier
                                            .heightIn(max = 200.dp)
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        secondaryActions.forEachIndexed { index, action ->
                                            SelectableDropdownMenuItem(
                                                text = { Text(action.label) },
                                                selected = false,
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    showMoreMenu = false
                                                    onProcessTextAction(action)
                                                },
                                                shapes = MenuDefaults.itemShape(
                                                    index = index,
                                                    count = secondaryActions.size
                                                ),
                                                leadingIcon = {
                                                    ProcessTextActionIcon(
                                                        action = action,
                                                        contentDescription = null,
                                                        bitmapSize = 22.dp,
                                                        fallbackIconSize = 24.dp
                                                    )
                                                },
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                                }

                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(
                                        index = if (hasSecondaryActions) 1 else 0,
                                        count = groupCount
                                    )
                                ) {
                                    SelectableDropdownMenuItem(
                                        text = { Text(stringResource(R.string.reader_selection_web_search)) },
                                        selected = false,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMoreMenu = false
                                            onWebSearch()
                                        },
                                        shapes = MenuDefaults.itemShape(index = 0, count = 2),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AperireIcons.TravelExplore,
                                                contentDescription = null
                                            )
                                        },
                                    )

                                    SelectableDropdownMenuItem(
                                        text = { Text(stringResource(R.string.reader_selection_share)) },
                                        selected = false,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMoreMenu = false
                                            onShare()
                                        },
                                        shapes = MenuDefaults.itemShape(index = 1, count = 2),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AperireIcons.Share,
                                                contentDescription = null
                                            )
                                        },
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
private fun SelectionToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ProcessTextActionIcon(
    action: ProcessTextAction,
    contentDescription: String?,
    bitmapSize: Dp,
    fallbackIconSize: Dp
) {
    if (action.icon != null) {
        Image(
            bitmap = action.icon,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(bitmapSize)
                .clip(CircleShape)
        )
    } else {
        Icon(
            imageVector = AperireIcons.OpenInNew,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(fallbackIconSize)
        )
    }
}

data class ProcessTextAction(
    val id: String,
    val label: String,
    val icon: ImageBitmap?,
    val component: ComponentName
)

object ProcessTextHelper {

    @Volatile
    private var cachedActions: List<ProcessTextAction>? = null

    fun peekCachedActions(): List<ProcessTextAction>? = cachedActions

    fun queryProcessTextActions(context: Context): List<ProcessTextAction> {
        cachedActions?.let { return it }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val resolvedList = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        val selfPackage = context.packageName

        val actions = resolvedList.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            if (activityInfo.packageName == selfPackage) return@mapNotNull null

            val label = info.loadLabel(pm).toString().takeIf { it.isNotBlank() }
                ?: activityInfo.name.substringAfterLast('.')
            val iconBitmap = runCatching {
                info.loadIcon(pm)?.toBitmap(48, 48)?.asImageBitmap()
            }.getOrNull()

            ProcessTextAction(
                id = "${activityInfo.packageName}/${activityInfo.name}",
                label = label,
                icon = iconBitmap,
                component = ComponentName(activityInfo.packageName, activityInfo.name)
            )
        }
        cachedActions = actions
        return actions
    }

    fun executeProcessText(context: Context, text: String, component: ComponentName) {
        runCatching {
            val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                this.component = component
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun executeWebSearch(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, text)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun executeShare(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                type = "text/plain"
            }
            val chooser = Intent.createChooser(intent, null).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(chooser)
        }
    }
}
