package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.input.TextFieldLineLimits
import com.dollchestra.aperire.ui.designsystem.kit.AperireTextField
import com.dollchestra.aperire.ui.designsystem.kit.AperireTextFieldOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDismissStyle
import com.dollchestra.aperire.ui.designsystem.kit.LocalSheetDismissAction
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.flow.first

@Composable
fun FootnoteEditorSheet(
    request: FootnoteEditorRequest,
    onSave: (content: String, pinned: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEdit = request !is FootnoteEditorRequest.NewCustom
    val supportsPin = request !is FootnoteEditorRequest.EditNative
    val quotePreview = when (request) {
        is FootnoteEditorRequest.NewCustom -> request.quote
        is FootnoteEditorRequest.EditCustom -> request.quote
        is FootnoteEditorRequest.EditNative -> request.quote
    }.trim()
    val initialText = when (request) {
        is FootnoteEditorRequest.NewCustom -> ""
        is FootnoteEditorRequest.EditCustom -> request.initialContent
        is FootnoteEditorRequest.EditNative -> request.initialContent
    }
    val initialPinned = (request as? FootnoteEditorRequest.EditCustom)?.isPinned ?: false

    var content by remember(request) { mutableStateOf(initialText) }
    var pinned by remember(request) { mutableStateOf(initialPinned) }

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.85f,
        expectImeOnShow = true,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
        modifier = modifier,
    ) {
        val sheetDismissAction = LocalSheetDismissAction.current
        val focusRequester = remember { FocusRequester() }
        val dismissSheet = {
            sheetDismissAction?.invoke(AperireSheetDismissStyle.Slide) ?: onDismiss()
        }

        SheetAutoFocusEffect(key = request, focusRequester = focusRequester)

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        if (isEdit) R.string.reader_footnote_editor_title_edit else R.string.reader_footnote_editor_title_new
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (supportsPin) {
                    PinToggleButton(
                        pinned = pinned,
                        onCheckedChange = { pinned = it }
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                if (quotePreview.isNotEmpty()) {
                    Surface(
                        shape = ExpressiveShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = quotePreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                AperireTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = stringResource(R.string.reader_footnote_content_placeholder),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8),
                    options = AperireTextFieldOptions(
                        showClearButton = false,
                        fieldModifier = Modifier.focusRequester(focusRequester),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = dismissSheet) {
                    Text(stringResource(R.string.reader_notes_cancel))
                }
                Button(
                    onClick = {
                        val trimmed = content.trim()
                        if (trimmed.isNotEmpty()) {
                            onSave(trimmed, pinned)
                            dismissSheet()
                        }
                    },
                    enabled = content.isNotBlank(),
                    shape = PillShape
                ) {
                    Text(stringResource(R.string.reader_notes_save))
                }
            }
        }
    }
}

@Composable
fun BookmarkNoteEditorSheet(
    chapterLabel: String,
    editingBookmark: Bookmark?,
    onSave: (content: String, title: String, pinned: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAddingToPlainBookmark = editingBookmark != null && editingBookmark.isPlainBookmark
    val isEditingExistingNote = editingBookmark != null && editingBookmark.hasNote
    val initialTitle = remember(editingBookmark) {
        val rawTitle = editingBookmark?.title.orEmpty()
        if (editingBookmark != null && rawTitle == editingBookmark.chapterTitle.orEmpty()) "" else rawTitle
    }
    var titleText by remember(editingBookmark) { mutableStateOf(initialTitle) }
    var contentText by remember(editingBookmark) { mutableStateOf(editingBookmark?.content.orEmpty()) }
    var pinned by remember(editingBookmark) { mutableStateOf(editingBookmark?.isPinned ?: false) }

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.85f,
        expectImeOnShow = true,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
        modifier = modifier,
    ) {
        val sheetDismissAction = LocalSheetDismissAction.current
        val focusRequester = remember { FocusRequester() }
        val dismissSheet = {
            sheetDismissAction?.invoke(AperireSheetDismissStyle.Slide) ?: onDismiss()
        }

        SheetAutoFocusEffect(key = editingBookmark, focusRequester = focusRequester)

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            when {
                                isEditingExistingNote -> R.string.reader_notes_editor_title_edit
                                isAddingToPlainBookmark -> R.string.reader_bookmark_add_note
                                else -> R.string.reader_notes_editor_title_new
                            }
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (chapterLabel.isNotBlank()) {
                        Text(
                            text = chapterLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                PinToggleButton(
                    pinned = pinned,
                    onCheckedChange = { pinned = it }
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                AperireTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    placeholder = stringResource(R.string.reader_notes_title_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )

                AperireTextField(
                    value = contentText,
                    onValueChange = { contentText = it },
                    placeholder = stringResource(R.string.reader_notes_content_placeholder),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 10),
                    options = AperireTextFieldOptions(
                        showClearButton = false,
                        fieldModifier = Modifier.focusRequester(focusRequester),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = dismissSheet) {
                    Text(stringResource(R.string.reader_notes_cancel))
                }
                Button(
                    onClick = {
                        val trimmed = contentText.trim()
                        if (trimmed.isNotEmpty() || editingBookmark != null) {
                            onSave(trimmed, titleText.trim(), pinned)
                            dismissSheet()
                        }
                    },
                    enabled = contentText.isNotBlank() || editingBookmark != null,
                    shape = PillShape
                ) {
                    Text(stringResource(R.string.reader_notes_save))
                }
            }
        }
    }
}

@Composable
private fun SheetAutoFocusEffect(
    key: Any?,
    focusRequester: FocusRequester,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    // Wait until the ModalBottomSheet dialog window gains focus; otherwise Android drops showSoftInput.
    LaunchedEffect(key, windowInfo) {
        if (!windowInfo.isWindowFocused) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
        }
        try {
            focusRequester.requestFocus()
        } catch (_: IllegalStateException) {
        }
        keyboardController?.show()
    }
}

@Composable
private fun PinToggleButton(
    pinned: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    IconToggleButton(
        checked = pinned,
        onCheckedChange = onCheckedChange,
        modifier = modifier.size(38.dp)
    ) {
        Icon(
            imageVector = if (pinned) AperireIcons.KeepFilled else AperireIcons.Keep,
            contentDescription = stringResource(
                if (pinned) R.string.reader_bookmark_unpin else R.string.reader_bookmark_pin
            ),
            tint = if (pinned) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp)
        )
    }
}
