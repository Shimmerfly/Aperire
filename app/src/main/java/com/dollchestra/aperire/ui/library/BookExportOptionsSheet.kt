@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookExportOptions
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private enum class ExportTargetKind {
    LocalEpub,
    LocalFb2,
    LocalTxt,
    OnlineEpub,
    OriginalOnly,
}

private fun resolveExportTargetKind(book: Book): ExportTargetKind = when {
    !book.hasLocalSource && book.isOnlineStreamable -> ExportTargetKind.OnlineEpub
    book.hasLocalSource && book.format.equals(BookFormat.EPUB.extension, ignoreCase = true) -> ExportTargetKind.LocalEpub
    book.hasLocalSource && book.format.equals(BookFormat.FB2.extension, ignoreCase = true) -> ExportTargetKind.LocalFb2
    book.hasLocalSource && book.format.equals(BookFormat.TXT.extension, ignoreCase = true) -> ExportTargetKind.LocalTxt
    else -> ExportTargetKind.OriginalOnly
}

private fun resolvePreviewFileName(
    book: Book,
    kind: ExportTargetKind,
    injectMetadata: Boolean,
    convertTxtToEpub: Boolean,
): String {
    val effectiveFormat = when {
        kind == ExportTargetKind.OnlineEpub || (kind == ExportTargetKind.LocalTxt && convertTxtToEpub) ->
            BookFormat.EPUB.extension
        kind == ExportTargetKind.LocalFb2 && book.originalFileName.endsWith(".fb2.zip", ignoreCase = true) ->
            "fb2.zip"
        else -> book.format
    }
    val preferTitle = (injectMetadata || kind == ExportTargetKind.OnlineEpub || convertTxtToEpub) &&
        BookMetadataField.Title.storageKey in book.editedMetadataFields
    return BookStorageHelper.resolveExportFileName(
        title = book.title,
        originalFileName = book.originalFileName,
        format = effectiveFormat,
        preferTitle = preferTitle,
    )
}

private fun buildResolvedExportOptions(
    kind: ExportTargetKind,
    injectMetadata: Boolean,
    injectCover: Boolean,
    convertTxtToEpub: Boolean,
): BookExportOptions = when (kind) {
    ExportTargetKind.LocalEpub -> BookExportOptions(injectMetadata = injectMetadata, injectCover = injectCover)
    ExportTargetKind.LocalFb2 -> BookExportOptions(injectMetadata = injectMetadata)
    ExportTargetKind.LocalTxt -> BookExportOptions(
        injectMetadata = convertTxtToEpub,
        injectCover = convertTxtToEpub && injectCover,
        convertTxtToEpub = convertTxtToEpub,
    )
    ExportTargetKind.OnlineEpub,
    ExportTargetKind.OriginalOnly -> BookExportOptions.ORIGINAL
}

@Composable
internal fun BookExportOptionsSheet(
    book: Book,
    mode: BookExportMode,
    onConfirm: (BookExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val kind = remember(book.id, book.format, book.hasLocalSource, book.isOnlineStreamable) {
        resolveExportTargetKind(book)
    }
    val hasCover = !book.coverPath.isNullOrBlank()
    var injectMetadata by remember(book.id, mode) {
        mutableStateOf((kind == ExportTargetKind.LocalEpub || kind == ExportTargetKind.LocalFb2) && book.isMetadataUserEdited)
    }
    var convertTxtToEpub by remember(book.id, mode) {
        mutableStateOf(kind == ExportTargetKind.LocalTxt && book.isMetadataUserEdited)
    }
    var injectCover by remember(book.id, mode) {
        mutableStateOf(kind == ExportTargetKind.LocalTxt && book.isMetadataUserEdited && hasCover)
    }

    val previewFileName = remember(book.title, book.originalFileName, kind, injectMetadata, convertTxtToEpub) {
        resolvePreviewFileName(book, kind, injectMetadata, convertTxtToEpub)
    }
    val showCoverToggle = hasCover &&
        (kind == ExportTargetKind.LocalEpub || (kind == ExportTargetKind.LocalTxt && convertTxtToEpub))

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.72f,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = stringResource(
                    if (mode == BookExportMode.ExportToUri) {
                        R.string.book_export_sheet_title
                    } else {
                        R.string.book_export_share_sheet_title
                    }
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            ExportOptionsToggleGroup(
                kind = kind,
                previewFileName = previewFileName,
                injectMetadata = injectMetadata,
                convertTxtToEpub = convertTxtToEpub,
                showCoverToggle = showCoverToggle,
                injectCover = injectCover,
                onInjectMetadataChange = { injectMetadata = it },
                onConvertTxtToEpubChange = { next ->
                    convertTxtToEpub = next
                    if (next && hasCover) injectCover = true
                },
                onInjectCoverChange = { injectCover = it },
            )

            if (kind == ExportTargetKind.OnlineEpub || kind == ExportTargetKind.OriginalOnly) {
                ExportFormatNoticeCard(isOnlineBook = kind == ExportTargetKind.OnlineEpub)
            }

            Button(
                onClick = {
                    onConfirm(buildResolvedExportOptions(kind, injectMetadata, injectCover, convertTxtToEpub))
                },
                shape = PillShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = if (mode == BookExportMode.ExportToUri) AperireIcons.Output else AperireIcons.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (mode == BookExportMode.ExportToUri) {
                            R.string.book_export_action_export
                        } else {
                            R.string.book_export_action_share
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun ExportOptionsToggleGroup(
    kind: ExportTargetKind,
    previewFileName: String,
    injectMetadata: Boolean,
    convertTxtToEpub: Boolean,
    showCoverToggle: Boolean,
    injectCover: Boolean,
    onInjectMetadataChange: (Boolean) -> Unit,
    onConvertTxtToEpubChange: (Boolean) -> Unit,
    onInjectCoverChange: (Boolean) -> Unit,
) {
    AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
        item(key = "file_name_preview") {
            AperireSegmentedListItem(
                selected = false,
                leadingContent = {
                    Text(
                        text = stringResource(R.string.book_export_file_name_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                content = {
                    Text(
                        text = previewFileName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        if (kind == ExportTargetKind.LocalEpub || kind == ExportTargetKind.LocalFb2) {
            item(key = "inject_metadata_toggle") {
                ExportSwitchRow(
                    title = stringResource(R.string.book_export_inject_metadata_title),
                    subtitle = stringResource(
                        if (kind == ExportTargetKind.LocalFb2) {
                            R.string.book_export_inject_fb2_metadata_desc
                        } else {
                            R.string.book_export_inject_metadata_desc
                        }
                    ),
                    checked = injectMetadata,
                    onCheckedChange = onInjectMetadataChange,
                )
            }
        }

        if (kind == ExportTargetKind.LocalTxt) {
            item(key = "convert_txt_to_epub_toggle") {
                ExportSwitchRow(
                    title = stringResource(R.string.book_export_txt_as_epub_title),
                    subtitle = stringResource(R.string.book_export_txt_as_epub_desc),
                    checked = convertTxtToEpub,
                    onCheckedChange = onConvertTxtToEpubChange,
                )
            }
        }

        if (showCoverToggle) {
            item(key = "inject_cover_toggle") {
                ExportSwitchRow(
                    title = stringResource(R.string.book_export_inject_cover_title),
                    subtitle = stringResource(R.string.book_export_inject_cover_desc),
                    checked = injectCover,
                    onCheckedChange = onInjectCoverChange,
                )
            }
        }
    }
}

@Composable
private fun ExportSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    AperireSegmentedListItem(
        selected = checked,
        onClick = { onCheckedChange(!checked) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        },
    )
}

@Composable
private fun ExportFormatNoticeCard(isOnlineBook: Boolean) {
    Surface(
        shape = ExpressiveShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(
                    if (isOnlineBook) {
                        R.string.book_export_online_note
                    } else {
                        R.string.book_export_format_unsupported_note
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
