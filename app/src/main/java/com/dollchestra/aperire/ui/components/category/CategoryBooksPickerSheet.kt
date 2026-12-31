@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.components.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.matchesBookshelfQuery
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.listItemShape
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private const val PICKER_SHEET_MAX_HEIGHT_FRACTION = 0.85f
private val PickerSearchFieldShape = RoundedCornerShape(14.dp)
private val PickerCoverHeight = 48.dp

@Composable
fun CategoryBooksPickerSheet(
    category: Category,
    books: List<Book>,
    onDismissRequest: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    skeuomorphicCover: Boolean = false,
) {
    val haptics = AperireHaptics.current
    var query by remember { mutableStateOf("") }
    var selectedIds by remember(category.id) { mutableStateOf(emptySet<Long>()) }

    val trimmedQuery = query.trim()
    val filteredBooks = remember(books, trimmedQuery, aliasIndex) {
        if (trimmedQuery.isEmpty()) {
            books
        } else {
            books.filter { it.matchesBookshelfQuery(trimmedQuery, aliasIndex = aliasIndex) }
        }
    }
    val allFilteredSelected = remember(filteredBooks, selectedIds) {
        filteredBooks.isNotEmpty() && filteredBooks.all { it.id in selectedIds }
    }

    val density = LocalDensity.current
    val thumbTargetSizePx = remember(density) {
        val hPx = with(density) { PickerCoverHeight.toPx() }.roundToInt().coerceAtLeast(1)
        val wPx = (hPx * BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(wPx, hPx)
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = PICKER_SHEET_MAX_HEIGHT_FRACTION,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.bookshelf_category_pick_books_title, category.name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (filteredBooks.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            haptics.click()
                            val filteredIds = filteredBooks.mapTo(HashSet(filteredBooks.size)) { it.id }
                            selectedIds = if (allFilteredSelected) {
                                selectedIds - filteredIds
                            } else {
                                selectedIds + filteredIds
                            }
                        },
                        shape = PillShape,
                    ) {
                        Text(
                            text = stringResource(
                                if (allFilteredSelected) {
                                    R.string.bookshelf_action_deselect_all
                                } else {
                                    R.string.bookshelf_action_select_all
                                }
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.bookshelf_category_pick_books_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.bookshelf_category_clear_input),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = PickerSearchFieldShape,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (filteredBooks.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(vertical = 36.dp),
                ) {
                    Text(
                        text = stringResource(R.string.search_not_found, trimmedQuery),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    itemsIndexed(
                        items = filteredBooks,
                        key = { _, book -> book.id },
                        contentType = { _, _ -> "category_book_picker_row" },
                    ) { index, book ->
                        val isSelected = book.id in selectedIds
                        val itemShape = listItemShape(index = index, count = filteredBooks.size)
                        CategoryBookPickerRow(
                            book = book,
                            isSelected = isSelected,
                            skeuomorphicCover = skeuomorphicCover,
                            thumbTargetSizePx = thumbTargetSizePx,
                            shape = itemShape,
                            onToggle = {
                                haptics.click()
                                selectedIds = if (isSelected) selectedIds - book.id else selectedIds + book.id
                            },
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 20.dp),
            ) {
                TextButton(
                    onClick = onDismissRequest,
                    shape = PillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(DesignSystemR.string.action_cancel))
                }
                Button(
                    onClick = { onConfirm(selectedIds) },
                    enabled = selectedIds.isNotEmpty(),
                    shape = PillShape,
                    modifier = Modifier.weight(1.4f),
                ) {
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            stringResource(R.string.bookshelf_category_empty_action_add_books)
                        } else {
                            pluralStringResource(
                                R.plurals.bookshelf_category_pick_books_confirm,
                                selectedIds.size,
                                selectedIds.size,
                            )
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBookPickerRow(
    book: Book,
    isSelected: Boolean,
    skeuomorphicCover: Boolean,
    thumbTargetSizePx: IntSize,
    shape: CornerBasedShape,
    onToggle: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val authorText = rememberFormattedCreatorList(book.authors)
    val containerColor = if (isSelected) {
        colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        colorScheme.surfaceContainerLow
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Checkbox, onClick = onToggle),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            BookCover(
                book = book,
                skeuomorphic = skeuomorphicCover,
                targetSizePx = thumbTargetSizePx,
                modifier = Modifier
                    .height(PickerCoverHeight)
                    .aspectRatio(BUNKOBON_ASPECT_RATIO),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!authorText.isNullOrBlank()) {
                    Text(
                        text = authorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Checkbox(
                checked = isSelected,
                onCheckedChange = null,
            )
        }
    }
}
