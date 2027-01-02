package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.selectableCardGesture
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.navigation.coverAnchor
import kotlin.math.roundToInt

// region 1. 公共配置与核心卡片入口 (Layer 1 - Public Entry Points)

object BookCardDefaults {
    val ListCardHeight: Dp = 140.dp
    val CompactListCardHeight: Dp = 96.dp
    val FlatListCardHeight: Dp = 148.dp
    val FlatCompactListCardHeight: Dp = 104.dp
    val CardCornerRadius: Dp = 16.dp
    val ListCardContentPadding: Dp = 6.dp
    val FlatListContentPadding: Dp = 4.dp
    val StandardCoverGap: Dp = 12.dp
    val CompactCoverGap: Dp = 10.dp

    private val FlatListItemOuterVertical: Dp = 4.dp
    private val FlatListItemOuterPadding: PaddingValues = PaddingValues(vertical = FlatListItemOuterVertical)
    private val DarkCutEdgeColor = Color.White.copy(alpha = 0.08f)
    private val LightCutEdgeColor = Color.Black.copy(alpha = 0.05f)

    fun listCardHeight(
        listDensity: BookshelfListDensity,
        listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    ): Dp = when (listStyle) {
        BookshelfListStyle.Card -> when (listDensity) {
            BookshelfListDensity.Standard -> ListCardHeight
            BookshelfListDensity.Compact -> CompactListCardHeight
        }
        BookshelfListStyle.Flat -> when (listDensity) {
            BookshelfListDensity.Standard -> FlatListCardHeight
            BookshelfListDensity.Compact -> FlatCompactListCardHeight
        }
    }

    fun listContentPadding(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> ListCardContentPadding
        BookshelfListStyle.Flat -> FlatListContentPadding
    }

    fun listCoverGap(listDensity: BookshelfListDensity): Dp = when (listDensity) {
        BookshelfListDensity.Standard -> StandardCoverGap
        BookshelfListDensity.Compact -> CompactCoverGap
    }

    fun listItemOuterPadding(listStyle: BookshelfListStyle): PaddingValues = when (listStyle) {
        BookshelfListStyle.Card -> AperireShadowLevel.Card.bleedInsets
        BookshelfListStyle.Flat -> FlatListItemOuterPadding
    }

    fun listItemOuterHorizontal(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> AperireShadowLevel.Card.bleedHorizontal
        BookshelfListStyle.Flat -> 0.dp
    }

    fun listItemOuterTop(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> AperireShadowLevel.Card.bleedTop
        BookshelfListStyle.Flat -> FlatListItemOuterVertical
    }

    fun listItemOuterBottom(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> AperireShadowLevel.Card.bleedBottom
        BookshelfListStyle.Flat -> FlatListItemOuterVertical
    }

    fun resolveListCoverSizePx(
        density: Density,
        listDensity: BookshelfListDensity = BookshelfListDensity.Standard,
        listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    ): IntSize {
        val cardHeight = listCardHeight(listDensity, listStyle)
        val verticalPadding = listContentPadding(listStyle) * 2
        val heightPx = with(density) { (cardHeight - verticalPadding).toPx() }
            .roundToInt()
            .coerceAtLeast(1)
        val widthPx = (heightPx * BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        return IntSize(widthPx, heightPx)
    }

    @Composable
    @ReadOnlyComposable
    fun rememberCutEdgeColor(): Color =
        if (MaterialTheme.colorScheme.isDark) DarkCutEdgeColor else LightCutEdgeColor
}

@Immutable
data class BookCardStyle(
    val skeuomorphicCover: Boolean = false,
    val gridProgressStyle: BookshelfGridProgressStyle = BookshelfGridProgressStyle.Ring,
    val listProgressStyle: BookshelfListProgressStyle = BookshelfListProgressStyle.LinearBar,
    val showImportOriginBadge: Boolean = false,
    val gridTitleDisplay: BookshelfGridTitleDisplay = BookshelfGridTitleDisplay.SingleLine,
    val listDensity: BookshelfListDensity = BookshelfListDensity.Standard,
    val listStyle: BookshelfListStyle = BookshelfListStyle.Card,
) {
    companion object {
        val Default = BookCardStyle()
    }
}

enum class BookCardSelectionState {
    None,
    Partial,
    Selected;

    val isActive: Boolean
        get() = this != None

    companion object {
        fun fromBoolean(isSelected: Boolean): BookCardSelectionState =
            if (isSelected) Selected else None
    }
}

@Immutable
data class BookGroupSelection(
    val state: BookCardSelectionState = BookCardSelectionState.None,
    val selectedBookIds: Set<Long> = emptySet(),
) {
    companion object {
        val None = BookGroupSelection()

        fun resolve(group: BookGroup, selectedBookIds: Set<Long>): BookGroupSelection {
            if (group.books.isEmpty() || selectedBookIds.isEmpty()) return None
            var matched: MutableSet<Long>? = null
            for (book in group.books) {
                if (book.id in selectedBookIds) {
                    if (matched == null) matched = HashSet(group.books.size)
                    matched.add(book.id)
                }
            }
            if (matched == null) return None
            val state = if (matched.size == group.books.size) {
                BookCardSelectionState.Selected
            } else {
                BookCardSelectionState.Partial
            }
            return BookGroupSelection(state = state, selectedBookIds = matched)
        }
    }
}

@Immutable
data class BookGroupOverlayState(
    val hasRemoteUpdate: Boolean = false,
    val uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    val unreadUpdateBookUuids: Set<String> = emptySet(),
    val soloBookProgressPercent: Float = 0f,
) {
    companion object {
        val Empty = BookGroupOverlayState()

        fun resolve(
            group: BookGroup,
            uploadingBookProgressMap: Map<Long, Float?>,
            unreadUpdateBookUuids: Set<String>,
            includePerBookDetails: Boolean,
            soloBookProgressPercent: Float = 0f,
        ): BookGroupOverlayState {
            val soloProgress = resolveSoloBookProgress(group, soloBookProgressPercent)
            val hasOverlays = group.books.isNotEmpty() &&
                (uploadingBookProgressMap.isNotEmpty() || unreadUpdateBookUuids.isNotEmpty())
            if (!hasOverlays) return emptyOrSoloProgress(soloProgress)
            if (!includePerBookDetails) {
                val hasUpdate = unreadUpdateBookUuids.isNotEmpty() &&
                    group.books.any { it.bookUuid in unreadUpdateBookUuids }
                return if (hasUpdate) {
                    BookGroupOverlayState(hasRemoteUpdate = true, soloBookProgressPercent = soloProgress)
                } else {
                    emptyOrSoloProgress(soloProgress)
                }
            }
            return resolvePerBookDetails(
                group = group,
                uploadingBookProgressMap = uploadingBookProgressMap,
                unreadUpdateBookUuids = unreadUpdateBookUuids,
                soloProgress = soloProgress,
            )
        }

        private fun resolveSoloBookProgress(group: BookGroup, rawProgress: Float): Float =
            if (group.bookCount == 1) rawProgress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f else 0f

        private fun emptyOrSoloProgress(soloProgress: Float): BookGroupOverlayState =
            if (soloProgress == 0f) Empty else BookGroupOverlayState(soloBookProgressPercent = soloProgress)

        private fun resolvePerBookDetails(
            group: BookGroup,
            uploadingBookProgressMap: Map<Long, Float?>,
            unreadUpdateBookUuids: Set<String>,
            soloProgress: Float,
        ): BookGroupOverlayState {
            var matchedUploads: MutableMap<Long, Float?>? = null
            var matchedUpdates: MutableSet<String>? = null
            for (book in group.books) {
                if (uploadingBookProgressMap.containsKey(book.id)) {
                    if (matchedUploads == null) matchedUploads = HashMap()
                    matchedUploads[book.id] = uploadingBookProgressMap[book.id]
                }
                if (book.bookUuid in unreadUpdateBookUuids) {
                    if (matchedUpdates == null) matchedUpdates = HashSet()
                    matchedUpdates.add(book.bookUuid)
                }
            }
            if (matchedUploads == null && matchedUpdates == null) return emptyOrSoloProgress(soloProgress)
            return BookGroupOverlayState(
                hasRemoteUpdate = matchedUpdates != null,
                uploadingBookProgressMap = matchedUploads ?: emptyMap(),
                unreadUpdateBookUuids = matchedUpdates ?: emptySet(),
                soloBookProgressPercent = soloProgress,
            )
        }
    }
}

/**
 * 通用书籍卡片容器，支持网格与列表视图模式切换及共享元素转场。
 */
@Composable
fun BookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
    hasRemoteUpdate: Boolean = false,
    isOpeningAsCover: Boolean = false,
    isPinned: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    coverTargetSizePx: IntSize? = null
) {
    when (viewMode) {
        BookshelfViewMode.Grid,
        BookshelfViewMode.Roam -> GridBookCard(
            book = book,
            onClick = onClick,
            modifier = modifier,
            style = style,
            isOpeningAsCover = isOpeningAsCover,
            isPinned = isPinned,
            progressPercent = progressPercent,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            hasRemoteUpdate = hasRemoteUpdate,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            coverTargetSizePx = coverTargetSizePx
        )
        BookshelfViewMode.List -> ListBookCard(
            book = book,
            onClick = onClick,
            modifier = modifier,
            style = style,
            progressPercent = progressPercent,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            hasRemoteUpdate = hasRemoteUpdate,
            isOpeningAsCover = isOpeningAsCover,
            isPinned = isPinned,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            coverTargetSizePx = coverTargetSizePx
        )
    }
}

/**
 * 书架作者/系列聚合分组卡片，支持网格与列表双模呈现及整组长按多选。
 * 仅含单本书的分组保持分组名为主标、书名为副标，同时以单书形态渲染（含完整阅读进度与直达阅读体验）。
 */
@Composable
fun BookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onBookClick: ((Book) -> Unit)? = null,
    onBookLongClick: ((Book) -> Unit)? = null,
    isBookOpeningAsCover: ((Book) -> Boolean)? = null,
    isPinned: Boolean = false,
    selection: BookGroupSelection = BookGroupSelection.None,
    isInSelectionMode: Boolean = false,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    overlayState: BookGroupOverlayState = BookGroupOverlayState.Empty,
    coverTargetSizePx: IntSize? = null
) {
    val soloBook = group.books.singleOrNull()
    if (soloBook != null) {
        SoloBookGroupCard(
            group = group,
            book = soloBook,
            onClick = onClick,
            onLongClick = onLongClick,
            isOpeningAsCover = isBookOpeningAsCover?.invoke(soloBook) ?: false,
            isPinned = isPinned,
            isSelected = selection.state == BookCardSelectionState.Selected,
            isInSelectionMode = isInSelectionMode,
            viewMode = viewMode,
            style = style,
            overlayState = overlayState,
            coverTargetSizePx = coverTargetSizePx,
            modifier = modifier,
        )
        return
    }
    when (viewMode) {
        BookshelfViewMode.Grid,
        BookshelfViewMode.Roam -> GridBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            isPinned = isPinned,
            selectionState = selection.state,
            isInSelectionMode = isInSelectionMode,
            style = style,
            hasRemoteUpdate = overlayState.hasRemoteUpdate,
            coverTargetSizePx = coverTargetSizePx
        )
        BookshelfViewMode.List -> ListBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            onBookClick = onBookClick,
            onBookLongClick = onBookLongClick,
            isBookOpeningAsCover = isBookOpeningAsCover,
            isPinned = isPinned,
            selection = selection,
            isInSelectionMode = isInSelectionMode,
            style = style,
            overlayState = overlayState,
        )
    }
}

internal fun resolveSoloGroupSubtitleText(
    groupDisplayName: String,
    bookTitle: String,
    formattedAuthors: String?,
    formattedSeriesPosition: String?,
    fallbackFormat: String,
): String {
    val normalizedGroup = groupDisplayName.trim()
    val normalizedTitle = bookTitle.trim()
    if (normalizedTitle.isNotEmpty() && !normalizedTitle.equals(normalizedGroup, ignoreCase = true)) {
        return bookTitle
    }
    val normalizedAuthor = formattedAuthors?.trim().orEmpty()
    if (normalizedAuthor.isNotEmpty() && !normalizedAuthor.equals(normalizedGroup, ignoreCase = true)) {
        return normalizedAuthor
    }
    val normalizedPosition = formattedSeriesPosition?.trim().orEmpty()
    if (normalizedPosition.isNotEmpty()) {
        return normalizedPosition
    }
    return bookTitle.ifBlank { fallbackFormat.uppercase() }
}

private data class BookCardTextOverride(
    val title: String,
    val subtitle: String,
    val titleFontWeight: FontWeight = FontWeight.SemiBold,
    val preserveVolumeSuffix: Boolean = false,
    val hideFooterSeries: Boolean = false,
    val hideFooterSeriesPosition: Boolean = false,
)

@Composable
private fun SoloBookGroupCard(
    group: BookGroup,
    book: Book,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isOpeningAsCover: Boolean,
    isPinned: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    viewMode: BookshelfViewMode,
    style: BookCardStyle,
    overlayState: BookGroupOverlayState,
    coverTargetSizePx: IntSize?,
    modifier: Modifier = Modifier,
) {
    val groupDisplayName = group.resolveDisplayName()
    val formattedAuthors = rememberFormattedCreatorList(book.authors)
    val formattedPosition = book.seriesPosition?.takeIf { it.isFinite() }?.let { formatSeriesPosition(it) }
    val subtitle = resolveSoloGroupSubtitleText(
        groupDisplayName = groupDisplayName,
        bookTitle = book.title,
        formattedAuthors = formattedAuthors,
        formattedSeriesPosition = formattedPosition,
        fallbackFormat = book.format,
    )
    val usedPositionAsSubtitle = formattedPosition != null &&
        subtitle == formattedPosition &&
        !book.title.trim().equals(formattedPosition, ignoreCase = true)
    val textOverride = BookCardTextOverride(
        title = groupDisplayName,
        subtitle = subtitle,
        hideFooterSeries = group.type == BookshelfGroupBy.Series,
        hideFooterSeriesPosition = usedPositionAsSubtitle,
    )
    val isUploading = overlayState.uploadingBookProgressMap.containsKey(book.id)
    val uploadProgress = if (isUploading) overlayState.uploadingBookProgressMap[book.id] else null
    val hasRemoteUpdate = overlayState.hasRemoteUpdate || book.bookUuid in overlayState.unreadUpdateBookUuids
    when (viewMode) {
        BookshelfViewMode.Grid,
        BookshelfViewMode.Roam -> GridBookCard(
            book = book,
            onClick = onClick,
            style = style,
            isOpeningAsCover = isOpeningAsCover,
            isPinned = isPinned,
            progressPercent = overlayState.soloBookProgressPercent,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            hasRemoteUpdate = hasRemoteUpdate,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            coverTargetSizePx = coverTargetSizePx,
            modifier = modifier,
            textOverride = textOverride,
        )
        BookshelfViewMode.List -> ListBookCard(
            book = book,
            onClick = onClick,
            style = style,
            progressPercent = overlayState.soloBookProgressPercent,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            hasRemoteUpdate = hasRemoteUpdate,
            isOpeningAsCover = isOpeningAsCover,
            isPinned = isPinned,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            coverTargetSizePx = coverTargetSizePx,
            modifier = modifier,
            textOverride = textOverride,
        )
    }
}

// endregion

// region 2. 网格与列表变体实现 (Layer 2 - View Mode Variants)

private object BookCardTokens {
    val CardShape = RoundedCornerShape(BookCardDefaults.CardCornerRadius)
    val GalleryItemWidth: Dp = 76.dp
    val CompactGalleryItemWidth: Dp = 60.dp
    val SeriesHeadShape = RoundedCornerShape(
        topStart = CornerSize(50),
        bottomStart = CornerSize(50),
        topEnd = CornerSize(2.dp),
        bottomEnd = CornerSize(2.dp)
    )
    val SeriesTailShape = RoundedCornerShape(
        topStart = CornerSize(2.dp),
        bottomStart = CornerSize(2.dp),
        topEnd = CornerSize(50),
        bottomEnd = CornerSize(50)
    )
    val PinRibbonWidth: Dp = 18.dp
    val PinRibbonHeight: Dp = 23.dp
    val PinRibbonIconSize: Dp = 10.dp
    val PinRibbonIconTopPadding: Dp = 4.dp
    val PinRibbonGridEndPadding: Dp = 7.dp
    val PinRibbonListCardEndPadding: Dp = 14.dp
    val PinRibbonListFlatEndPadding: Dp = 8.dp
    const val PIN_RIBBON_ICON_ROTATION: Float = 35f

    // Swallowtail bookmark ribbon hanging flush from the top edge of a book cover or list card.
    val PinRibbonShape: Shape = GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w, h * 0.930f)
        cubicTo(
            w, h * 0.970f,
            w * 0.944f, h * 0.991f,
            w * 0.906f, h * 0.965f,
        )
        lineTo(w * 0.539f, h * 0.757f)
        cubicTo(
            w * 0.517f, h * 0.743f,
            w * 0.483f, h * 0.743f,
            w * 0.461f, h * 0.757f,
        )
        lineTo(w * 0.094f, h * 0.965f)
        cubicTo(
            w * 0.056f, h * 0.991f,
            0f, h * 0.970f,
            0f, h * 0.930f,
        )
        close()
    }

    val ListTitleStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.titleSmall.copy(
            fontSize = 14.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    val ListAuthorStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        )
    val ListDescStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.bodySmall.copy(
            fontSize = 10.sp,
            lineHeight = 12.sp
        )
    val GroupCountStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    val ProgressPercentStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
        )
    val CoverBadgePercentStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
        )
}

@Composable
private fun GridBookCard(
    book: Book,
    onClick: () -> Unit,
    style: BookCardStyle,
    isOpeningAsCover: Boolean,
    isPinned: Boolean,
    progressPercent: Float,
    isUploading: Boolean,
    uploadProgress: Float?,
    hasRemoteUpdate: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    onLongClick: (() -> Unit)?,
    coverTargetSizePx: IntSize?,
    modifier: Modifier = Modifier,
    textOverride: BookCardTextOverride? = null,
) {
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val showOriginBadge = style.showImportOriginBadge || isUploading
    val showUpdateDot = hasRemoteUpdate && !isInSelectionMode
    val progressStyle = style.gridProgressStyle
    val isCoverOnly = style.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly
    val showCoverProgressOverlay = when (progressStyle) {
        BookshelfGridProgressStyle.Hidden -> false
        BookshelfGridProgressStyle.Ring -> isCoverOnly
        BookshelfGridProgressStyle.BottomBar,
        BookshelfGridProgressStyle.Badge -> true
    }

    GridCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = BookCardSelectionState.fromBoolean(isSelected),
        isInSelectionMode = isInSelectionMode,
        style = style,
        title = textOverride?.title ?: book.title,
        preserveVolumeSuffix = textOverride?.preserveVolumeSuffix ?: true,
        modifier = modifier,
        titleFontWeight = textOverride?.titleFontWeight ?: FontWeight.Medium,
        coverTransitionState = transitionState,
        coverContent = {
            BookCover(
                book = book,
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                targetSizePx = coverTargetSizePx
            )
        },
        coverFaceOverlay = if (showOriginBadge || showUpdateDot || showCoverProgressOverlay) {
            {
                BookCoverStatusOverlays(
                    showUpdateDot = showUpdateDot,
                    showOriginBadge = showOriginBadge,
                    importOrigin = importOrigin,
                    isUploading = isUploading,
                    uploadProgress = uploadProgress,
                    compactOriginBadge = false,
                    dotPadding = 6.dp,
                    badgeEndPadding = 6.dp,
                    badgeBottomPadding = if (progressStyle == BookshelfGridProgressStyle.BottomBar) 9.dp else 6.dp,
                )
                GridBookCoverProgressOverlay(
                    progressStyle = progressStyle,
                    progressPercent = progressPercent,
                    isCoverOnly = isCoverOnly,
                )
            }
        } else {
            null
        },
        subtitleContent = {
            val subtitleText = textOverride?.subtitle
                ?: rememberFormattedCreatorList(book.authors)
                ?: book.format.uppercase()
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (progressStyle == BookshelfGridProgressStyle.Ring) {
                Spacer(modifier = Modifier.width(6.dp))
                CompactCircularProgressIndicator(
                    progress = progressPercent,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    )
}

@Composable
private fun BoxScope.GridBookCoverProgressOverlay(
    progressStyle: BookshelfGridProgressStyle,
    progressPercent: Float,
    isCoverOnly: Boolean,
) {
    when (progressStyle) {
        BookshelfGridProgressStyle.BottomBar -> {
            CompactLinearProgressBar(
                progress = progressPercent,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.36f),
                height = 3.dp,
                rounded = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            )
        }
        BookshelfGridProgressStyle.Badge -> {
            CoverProgressBadge(
                progress = progressPercent,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            )
        }
        BookshelfGridProgressStyle.Ring -> {
            if (isCoverOnly) {
                CoverProgressRingBadge(
                    progress = progressPercent,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }
        }
        BookshelfGridProgressStyle.Hidden -> Unit
    }
}

@Composable
private fun ListBookCard(
    book: Book,
    onClick: () -> Unit,
    style: BookCardStyle,
    progressPercent: Float,
    isUploading: Boolean,
    uploadProgress: Float?,
    hasRemoteUpdate: Boolean,
    isOpeningAsCover: Boolean,
    isPinned: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    onLongClick: (() -> Unit)?,
    coverTargetSizePx: IntSize?,
    modifier: Modifier = Modifier,
    textOverride: BookCardTextOverride? = null,
) {
    val selectionState = BookCardSelectionState.fromBoolean(isSelected)
    val badgeEndInset = when {
        isInSelectionMode || selectionState.isActive -> 32.dp
        isPinned -> 32.dp
        else -> 0.dp
    }
    val isCompact = style.listDensity == BookshelfListDensity.Compact
    val isFlat = style.listStyle == BookshelfListStyle.Flat
    val cardHeight = BookCardDefaults.listCardHeight(style.listDensity, style.listStyle)
    val contentPadding = BookCardDefaults.listContentPadding(style.listStyle)
    val density = LocalDensity.current
    val resolvedCoverSizePx = coverTargetSizePx ?: remember(density, style.listDensity, style.listStyle) {
        BookCardDefaults.resolveListCoverSizePx(density, style.listDensity, style.listStyle)
    }
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val faceInset = if (style.skeuomorphicCover) PageBlockDepth else 0.dp

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        listStyle = style.listStyle,
        modifier = modifier,
        cardModifier = Modifier.height(cardHeight)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            Box(modifier = Modifier.fillMaxHeight()) {
                BookCover(
                    book = book,
                    modifier = Modifier.fillMaxHeight(),
                    skeuomorphic = style.skeuomorphicCover,
                    isOpeningAsCover = isOpeningAsCover,
                    targetSizePx = resolvedCoverSizePx
                )
                val overlayAlphaModifier = if (transitionState.isActive) {
                    Modifier.graphicsLayer {
                        alpha = if (transitionState.hideSourceFaceProvider()) 0f else 1f
                    }
                } else {
                    Modifier
                }
                Box(modifier = Modifier.matchParentSize().then(overlayAlphaModifier)) {
                    BookCoverStatusOverlays(
                        showUpdateDot = hasRemoteUpdate && !isInSelectionMode,
                        showOriginBadge = style.showImportOriginBadge || isUploading,
                        importOrigin = importOrigin,
                        isUploading = isUploading,
                        uploadProgress = uploadProgress,
                        compactOriginBadge = true,
                        dotPadding = 4.dp,
                        badgeEndPadding = faceInset + 4.dp,
                        badgeBottomPadding = faceInset + 4.dp,
                    )
                }
            }

            Spacer(modifier = Modifier.width(BookCardDefaults.listCoverGap(style.listDensity)))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = badgeEndInset)
                ) {
                    BookTitleText(
                        title = textOverride?.title ?: book.title,
                        style = BookCardTokens.ListTitleStyle,
                        maxLines = if (isCompact) 1 else 2,
                        preserveVolumeSuffix = textOverride?.preserveVolumeSuffix ?: true,
                    )

                    val subtitle = textOverride?.subtitle ?: rememberFormattedCreatorList(book.authors)
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = BookCardTokens.ListAuthorStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val description = book.description
                    if (!isCompact && !description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = description,
                            style = BookCardTokens.ListDescStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                ListBookFooterSection(
                    series = if (textOverride?.hideFooterSeries == true) null else book.series,
                    seriesPosition = if (textOverride?.hideFooterSeriesPosition == true) null else book.seriesPosition,
                    progressPercent = progressPercent,
                    progressStyle = style.listProgressStyle,
                    isCompact = isCompact,
                    isFlat = isFlat,
                )
            }
        }
    }
}

@Composable
private fun ListBookFooterSection(
    series: String?,
    seriesPosition: Float?,
    progressPercent: Float,
    progressStyle: BookshelfListProgressStyle,
    isCompact: Boolean,
    isFlat: Boolean,
) {
    val hasSeries = !series.isNullOrBlank() || seriesPosition != null
    val topPadding = if (isCompact) 2.dp else 4.dp
    val progressTrackColor = if (isFlat) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }

    when (progressStyle) {
        BookshelfListProgressStyle.LinearBar -> {
            Column(
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPadding),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CompactLinearProgressBar(
                        progress = progressPercent,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = progressTrackColor,
                        height = 4.dp,
                        rounded = true,
                        modifier = Modifier.weight(1f),
                    )
                    ProgressPercentText(
                        progress = progressPercent,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (hasSeries) {
                    ListBookSeriesSection(
                        series = series,
                        seriesPosition = seriesPosition,
                        modifier = Modifier.padding(top = if (isCompact) 3.dp else 4.dp),
                    )
                }
            }
        }

        BookshelfListProgressStyle.Ring,
        BookshelfListProgressStyle.Badge -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPadding),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f),
                ) {
                    if (hasSeries) {
                        ListBookSeriesSection(
                            series = series,
                            seriesPosition = seriesPosition,
                        )
                    }
                }
                if (progressStyle == BookshelfListProgressStyle.Ring) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        CompactCircularProgressIndicator(
                            progress = progressPercent,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = progressTrackColor,
                            modifier = Modifier.size(14.dp),
                        )
                        ProgressPercentText(
                            progress = progressPercent,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(PillShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        ProgressPercentText(
                            progress = progressPercent,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        BookshelfListProgressStyle.Hidden -> {
            if (hasSeries) {
                ListBookSeriesSection(
                    series = series,
                    seriesPosition = seriesPosition,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topPadding),
                )
            }
        }
    }
}

@Composable
private fun ListBookSeriesSection(
    series: String?,
    seriesPosition: Float?,
    modifier: Modifier = Modifier,
) {
    val hasSeries = !series.isNullOrBlank()
    val hasPosition = seriesPosition != null
    if (!hasSeries && !hasPosition) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        if (hasSeries) {
            val seriesShape = if (hasPosition) BookCardTokens.SeriesHeadShape else PillShape
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(seriesShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .padding(
                        start = 8.dp,
                        end = if (hasPosition) 6.dp else 8.dp,
                        top = 2.dp,
                        bottom = 2.dp
                    )
            ) {
                Text(
                    text = series,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (hasPosition) {
            val positionShape = if (hasSeries) BookCardTokens.SeriesTailShape else PillShape
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(positionShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer)
                    .padding(
                        start = if (hasSeries) 6.dp else 8.dp,
                        end = 8.dp,
                        top = 2.dp,
                        bottom = 2.dp
                    )
            ) {
                Text(
                    text = formatSeriesPosition(seriesPosition),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GridBookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isPinned: Boolean,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    style: BookCardStyle,
    hasRemoteUpdate: Boolean,
    coverTargetSizePx: IntSize?,
    modifier: Modifier = Modifier,
) {
    GridCardShell(
        title = group.resolveDisplayName(),
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        style = style,
        modifier = modifier,
        titleFontWeight = FontWeight.SemiBold,
        coverContent = {
            BookCoverCollage(
                books = group.books,
                skeuomorphic = style.skeuomorphicCover,
                coverTargetSizePx = coverTargetSizePx,
                modifier = Modifier.fillMaxWidth()
            )
        },
        coverFaceOverlay = if (hasRemoteUpdate && !isInSelectionMode) {
            {
                RemoteUpdateIndicatorDot(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }
        } else {
            null
        },
        subtitleContent = {
            Text(
                text = pluralStringResource(R.plurals.bookshelf_group_book_count, group.bookCount, group.bookCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

private data class ListBookGroupMetrics(
    val horizontalPadding: Dp,
    val headerTopPadding: Dp,
    val headerBottomPadding: Dp,
    val galleryBottomPadding: Dp,
    val galleryItemSpacing: Dp,
    val galleryItemWidth: Dp,
)

private fun resolveListBookGroupMetrics(
    listDensity: BookshelfListDensity,
    listStyle: BookshelfListStyle,
): ListBookGroupMetrics {
    val isCompact = listDensity == BookshelfListDensity.Compact
    val isFlat = listStyle == BookshelfListStyle.Flat
    val verticalEdgePadding = when {
        isFlat && isCompact -> 4.dp
        isFlat -> 6.dp
        isCompact -> 10.dp
        else -> 12.dp
    }
    return ListBookGroupMetrics(
        horizontalPadding = if (isFlat) 4.dp else 16.dp,
        headerTopPadding = verticalEdgePadding,
        headerBottomPadding = if (isCompact) 6.dp else 8.dp,
        galleryBottomPadding = verticalEdgePadding,
        galleryItemSpacing = if (isCompact) 8.dp else 10.dp,
        galleryItemWidth = if (isCompact) BookCardTokens.CompactGalleryItemWidth else BookCardTokens.GalleryItemWidth,
    )
}

@Composable
private fun ListBookGroupHeader(
    group: BookGroup,
    metrics: ListBookGroupMetrics,
    reserveTrailingBadgeSpace: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = metrics.horizontalPadding,
                end = metrics.horizontalPadding,
                top = metrics.headerTopPadding,
                bottom = metrics.headerBottomPadding,
            )
    ) {
        Text(
            text = group.resolveDisplayName(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = if (reserveTrailingBadgeSpace) 28.dp else 0.dp)
        )

        Spacer(modifier = Modifier.height(3.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            val groupAuthors = remember(group.type, group.books) {
                if (group.type == BookshelfGroupBy.Series) {
                    group.books.firstOrNull { it.authors.isNotEmpty() }?.authors.orEmpty()
                } else {
                    emptyList()
                }
            }
            val authorText = rememberFormattedCreatorList(groupAuthors)

            if (!authorText.isNullOrBlank()) {
                Text(
                    text = authorText,
                    style = BookCardTokens.ListAuthorStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.bookshelf_group_book_count, group.bookCount, group.bookCount),
                    style = BookCardTokens.GroupCountStyle,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun ListBookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onBookClick: ((Book) -> Unit)?,
    onBookLongClick: ((Book) -> Unit)?,
    isBookOpeningAsCover: ((Book) -> Boolean)?,
    isPinned: Boolean,
    selection: BookGroupSelection,
    isInSelectionMode: Boolean,
    style: BookCardStyle,
    overlayState: BookGroupOverlayState,
    modifier: Modifier = Modifier,
) {
    val selectionState = selection.state
    val selectedBookIds = selection.selectedBookIds
    val uploadingMap = overlayState.uploadingBookProgressMap
    val unreadUpdateUuids = overlayState.unreadUpdateBookUuids
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)

    val metrics = remember(style.listDensity, style.listStyle) {
        resolveListBookGroupMetrics(style.listDensity, style.listStyle)
    }
    val density = LocalDensity.current
    val galleryTargetSizePx = remember(density, metrics.galleryItemWidth) {
        resolveCoverTargetSizePx(metrics.galleryItemWidth, density)
    }

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        listStyle = style.listStyle,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ListBookGroupHeader(
                group = group,
                metrics = metrics,
                reserveTrailingBadgeSpace = isInSelectionMode || selectionState.isActive || isPinned,
            )

            LazyRow(
                contentPadding = PaddingValues(
                    start = metrics.horizontalPadding,
                    end = metrics.horizontalPadding,
                    bottom = metrics.galleryBottomPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(metrics.galleryItemSpacing),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(group.books, key = { it.id }, contentType = { "gallery_book" }) { book ->
                    val isOpeningAsCover = isBookOpeningAsCover?.invoke(book) ?: false
                    val hasLongClick = onBookLongClick != null
                    val itemOnClick = remember(book) {
                        {
                            val handler = currentOnBookClick
                            if (handler != null) handler(book) else currentOnClick()
                        }
                    }
                    val itemOnLongClick = remember(book, hasLongClick) {
                        if (hasLongClick) ({ currentOnBookLongClick?.invoke(book); Unit }) else null
                    }
                    val isBookUploading = uploadingMap.isNotEmpty() && uploadingMap.containsKey(book.id)
                    GalleryBookItem(
                        book = book,
                        onClick = itemOnClick,
                        onLongClick = itemOnLongClick,
                        isOpeningAsCover = isOpeningAsCover,
                        isSelected = book.id in selectedBookIds,
                        isInSelectionMode = isInSelectionMode,
                        skeuomorphic = style.skeuomorphicCover,
                        showImportOriginBadge = style.showImportOriginBadge,
                        isUploading = isBookUploading,
                        uploadProgress = if (isBookUploading) uploadingMap[book.id] else null,
                        hasRemoteUpdate = unreadUpdateUuids.isNotEmpty() && book.bookUuid in unreadUpdateUuids,
                        targetSizePx = galleryTargetSizePx,
                        itemWidth = metrics.galleryItemWidth,
                        modifier = Modifier.aperireAnimateItem(this),
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 交互外壳与卡片骨架 (Layer 3 - Shells & Skeletons)

private const val GRID_CARD_PRESSED_SCALE = 0.94f
private const val LIST_CARD_PRESSED_SCALE = 0.972f
private const val GALLERY_BOOK_PRESSED_SCALE = 0.925f

@Composable
private fun GridCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    style: BookCardStyle,
    title: String,
    coverContent: @Composable BoxScope.() -> Unit,
    isPinned: Boolean,
    titleFontWeight: FontWeight,
    coverFaceOverlay: (@Composable BoxScope.() -> Unit)?,
    modifier: Modifier = Modifier,
    preserveVolumeSuffix: Boolean = false,
    coverTransitionState: CoverTransitionVisualState = CoverTransitionVisualState.Inactive,
    subtitleContent: @Composable RowScope.() -> Unit
) {
    val coverShape = bookCoverShape(style.skeuomorphicCover)
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableCardGesture(
                interactionSource = interactionSource,
                onClick = onClick,
                onLongClick = onLongClick,
                pressedScale = GRID_CARD_PRESSED_SCALE,
                useLongPressCharge = !isInSelectionMode && onLongClick != null,
            )
    ) {
        GridCardCoverSlot(
            skeuomorphicCover = style.skeuomorphicCover,
            isPinned = isPinned,
            selectionState = selectionState,
            isInSelectionMode = isInSelectionMode,
            coverShape = coverShape,
            interactionSource = interactionSource,
            coverContent = coverContent,
            coverFaceOverlay = coverFaceOverlay,
            coverTransitionState = coverTransitionState,
        )

        if (style.gridTitleDisplay != BookshelfGridTitleDisplay.CoverOnly) {
            Spacer(modifier = Modifier.height(6.dp))

            Column(modifier = Modifier.padding(horizontal = 2.dp)) {
                BookTitleText(
                    title = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = titleFontWeight,
                    maxLines = if (style.gridTitleDisplay == BookshelfGridTitleDisplay.TwoLines) 2 else 1,
                    preserveVolumeSuffix = preserveVolumeSuffix,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    subtitleContent()
                }
            }
        }
    }
}

@Composable
private fun GridCardCoverSlot(
    skeuomorphicCover: Boolean,
    isPinned: Boolean,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    coverShape: Shape,
    interactionSource: MutableInteractionSource,
    coverContent: @Composable BoxScope.() -> Unit,
    coverFaceOverlay: (@Composable BoxScope.() -> Unit)?,
    coverTransitionState: CoverTransitionVisualState = CoverTransitionVisualState.Inactive,
) {
    val colors = MaterialTheme.colorScheme
    val selectionProgress = rememberCardSelectionProgress(
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
    )
    val overlayVisibilityModifier = if (coverTransitionState.isActive) {
        Modifier.graphicsLayer {
            alpha = if (coverTransitionState.hideSourceFaceProvider()) 0f else 1f
        }
    } else {
        Modifier
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        coverContent()

        val faceInset = if (skeuomorphicCover) PageBlockDepth else 0.dp
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = faceInset, bottom = faceInset)
                .then(overlayVisibilityModifier)
                .clip(coverShape)
                .indication(interactionSource, LocalIndication.current)
                .drawCardSelectionOverlay(
                    progress = selectionProgress,
                    colors = colors,
                    shape = coverShape,
                    badgePadding = 6.dp,
                    showScrim = true,
                )
        ) {
            coverFaceOverlay?.invoke(this)

            CardPinOverlay(
                isPinned = isPinned,
                isSelectionActive = isInSelectionMode || selectionState.isActive,
                endPadding = BookCardTokens.PinRibbonGridEndPadding,
            )
        }
    }
}

@Composable
private fun ListCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    isPinned: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val cardShape = BookCardTokens.CardShape
    val isFlat = listStyle == BookshelfListStyle.Flat
    val outerPadding = BookCardDefaults.listItemOuterPadding(listStyle)
    val badgePadding = if (isFlat) 4.dp else 8.dp
    val interactionSource = remember { MutableInteractionSource() }
    val selectionProgress = rememberCardSelectionProgress(
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
    )
    val colors = MaterialTheme.colorScheme
    val baseBgColor = remember(listStyle, colors.primary, colors.surfaceBright) {
        if (listStyle == BookshelfListStyle.Card) {
            colors.primary.copy(alpha = 0.035f).compositeOver(colors.surfaceBright)
        } else {
            Color.Transparent
        }
    }
    val selectedBgColor = remember(listStyle, baseBgColor, colors.primaryContainer) {
        if (listStyle == BookshelfListStyle.Card) {
            colors.primaryContainer.copy(alpha = 0.35f).compositeOver(baseBgColor)
        } else {
            colors.primaryContainer.copy(alpha = 0.32f)
        }
    }
    val partialBgColor = remember(listStyle, baseBgColor, colors.primaryContainer) {
        if (listStyle == BookshelfListStyle.Card) {
            colors.primaryContainer.copy(alpha = 0.16f).compositeOver(baseBgColor)
        } else {
            colors.primaryContainer.copy(alpha = 0.16f)
        }
    }

    // 外层承载 animateItem 等布局动画修饰符并预留卡片阴影或平铺项间距，避免离屏 alpha 合成裁切外扩阴影。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(outerPadding)
    ) {
        Box(
            modifier = cardModifier
                .fillMaxWidth()
                .selectableCardGesture(
                    interactionSource = interactionSource,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    pressedScale = LIST_CARD_PRESSED_SCALE,
                    useLongPressCharge = !isInSelectionMode && onLongClick != null,
                )
                .then(
                    if (isFlat) {
                        Modifier
                    } else {
                        Modifier.aperireDropShadow(shape = cardShape, level = AperireShadowLevel.Card)
                    }
                )
                .clip(cardShape)
                .drawBehind {
                    val p = selectionProgress.selection.value().coerceIn(0f, 1f)
                    val bgColor = if (p <= 0.001f) {
                        baseBgColor
                    } else {
                        val activeColor = if (selectionProgress.activeSelectionKind == BookCardSelectionState.Partial) {
                            partialBgColor
                        } else {
                            selectedBgColor
                        }
                        lerp(baseBgColor, activeColor, p)
                    }
                    if (bgColor.alpha > 0f) {
                        drawRect(bgColor)
                    }
                }
                .indication(interactionSource, LocalIndication.current)
                .drawCardSelectionOverlay(
                    progress = selectionProgress,
                    colors = colors,
                    shape = cardShape,
                    badgePadding = badgePadding,
                    showScrim = false,
                )
        ) {
            content()

            CardPinOverlay(
                isPinned = isPinned,
                isSelectionActive = isInSelectionMode || selectionState.isActive,
                endPadding = if (isFlat) {
                    BookCardTokens.PinRibbonListFlatEndPadding
                } else {
                    BookCardTokens.PinRibbonListCardEndPadding
                },
            )
        }
    }
}

@Composable
private fun GalleryBookItem(
    book: Book,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isOpeningAsCover: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    skeuomorphic: Boolean,
    showImportOriginBadge: Boolean,
    isUploading: Boolean,
    uploadProgress: Float?,
    targetSizePx: IntSize,
    itemWidth: Dp,
    hasRemoteUpdate: Boolean,
    modifier: Modifier = Modifier,
) {
    val coverShape = bookCoverShape(skeuomorphic)
    val selectionState = BookCardSelectionState.fromBoolean(isSelected)
    val interactionSource = remember { MutableInteractionSource() }
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val colors = MaterialTheme.colorScheme
    val selectionProgress = rememberCardSelectionProgress(
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
    )

    Box(
        modifier = modifier
            .width(itemWidth)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .selectableCardGesture(
                interactionSource = interactionSource,
                onClick = onClick,
                onLongClick = onLongClick,
                pressedScale = GALLERY_BOOK_PRESSED_SCALE,
                useLongPressCharge = !isInSelectionMode && onLongClick != null,
            )
            .coverAnchor(book.id)
            .clip(coverShape)
            .indication(interactionSource, LocalIndication.current)
            .drawCardSelectionOverlay(
                progress = selectionProgress,
                colors = colors,
                shape = coverShape,
                badgePadding = 4.dp,
                showScrim = true,
            )
    ) {
        val formattedAuthor = rememberFormattedCreatorList(book.authors)
        BookCoverArtwork(
            title = book.title,
            author = formattedAuthor,
            bookId = book.id,
            coverPath = book.coverPath,
            shape = coverShape,
            showSpineLine = skeuomorphic,
            targetSizePx = targetSizePx,
            enforceAspectRatio = false,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (transitionState.isActive) {
                        Modifier.graphicsLayer {
                            alpha = if (transitionState.hideSourceFaceProvider()) {
                                0f
                            } else {
                                transitionState.baseAlphaProvider()
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        )

        val overlayAlphaModifier = if (transitionState.isActive) {
            Modifier.graphicsLayer {
                alpha = if (transitionState.hideSourceFaceProvider()) 0f else 1f
            }
        } else {
            Modifier
        }
        Box(modifier = Modifier.fillMaxSize().then(overlayAlphaModifier)) {
            BookCoverStatusOverlays(
                showUpdateDot = hasRemoteUpdate && !isInSelectionMode,
                showOriginBadge = showImportOriginBadge || isUploading,
                importOrigin = importOrigin,
                isUploading = isUploading,
                uploadProgress = uploadProgress,
                compactOriginBadge = true,
                dotPadding = 4.dp,
                badgeEndPadding = 4.dp,
                badgeBottomPadding = 4.dp,
            )
        }
    }
}

// endregion

// region 4. 原子指示器与多选叠加层 (Layer 4 - Atomic Overlays & Utilities)

@Composable
private fun BoxScope.BookCoverStatusOverlays(
    showUpdateDot: Boolean,
    showOriginBadge: Boolean,
    importOrigin: BookImportOrigin,
    isUploading: Boolean,
    uploadProgress: Float?,
    compactOriginBadge: Boolean,
    dotPadding: Dp,
    badgeEndPadding: Dp,
    badgeBottomPadding: Dp,
) {
    if (showUpdateDot) {
        RemoteUpdateIndicatorDot(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(dotPadding)
        )
    }
    if (showOriginBadge) {
        BookCoverOriginBadge(
            origin = importOrigin,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            compact = compactOriginBadge,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = badgeEndPadding, bottom = badgeBottomPadding)
        )
    }
}

@Composable
private fun RemoteUpdateIndicatorDot(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.bookshelf_remote_update_indicator)
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiary)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .semantics { contentDescription = label }
    )
}

@Composable
private fun BoxScope.LazyPopBadgeOverlay(
    visible: Boolean,
    endPadding: Dp,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    var everShown by remember { mutableStateOf(visible) }
    if (visible) everShown = true
    if (!everShown) return

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleIn(
                initialScale = 0.65f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = MotionTokens.SnappyToggleFloat,
            ),
        exit = fadeOut(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleOut(
                targetScale = 0.65f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = MotionTokens.SnappyPlacementFloat,
            ),
        modifier = modifier
            .align(Alignment.TopEnd)
            .padding(top = topPadding, end = endPadding)
    ) {
        content()
    }
}

@Composable
private fun BoxScope.CardPinOverlay(
    isPinned: Boolean,
    isSelectionActive: Boolean,
    endPadding: Dp,
    modifier: Modifier = Modifier
) {
    LazyPopBadgeOverlay(
        visible = isPinned && !isSelectionActive,
        endPadding = endPadding,
        modifier = modifier,
    ) {
        val colors = MaterialTheme.colorScheme
        val ribbonColor = colors.primary
        val highlightColor = Color.White.copy(alpha = if (colors.isDark) 0.24f else 0.18f)
        val outlineColor = colors.scrim.copy(alpha = 0.14f)
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .width(BookCardTokens.PinRibbonWidth)
                .height(BookCardTokens.PinRibbonHeight)
                .aperireDropShadow(
                    shape = BookCardTokens.PinRibbonShape,
                    level = AperireShadowLevel.Subtle,
                )
                .drawWithCache {
                    val outline = BookCardTokens.PinRibbonShape.createOutline(
                        size = size,
                        layoutDirection = layoutDirection,
                        density = this,
                    )
                    val topHighlightHeight = 1.2.dp.toPx()
                    val strokePx = 0.6.dp.toPx()
                    onDrawBehind {
                        drawOutline(outline = outline, color = ribbonColor)
                        drawRect(
                            color = highlightColor,
                            size = Size(size.width, topHighlightHeight),
                        )
                        drawOutline(
                            outline = outline,
                            color = outlineColor,
                            style = Stroke(width = strokePx),
                        )
                    }
                }
        ) {
            Icon(
                imageVector = AperireIcons.KeepFilled,
                contentDescription = stringResource(R.string.bookshelf_pinned_badge_cd),
                tint = colors.onPrimary,
                modifier = Modifier
                    .padding(top = BookCardTokens.PinRibbonIconTopPadding)
                    .size(BookCardTokens.PinRibbonIconSize)
                    .graphicsLayer { rotationZ = BookCardTokens.PIN_RIBBON_ICON_ROTATION }
            )
        }
    }
}

@Stable
private class LazyProgressChannel(initialActive: Boolean) {
    private var anim by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    private var settled = if (initialActive) 1f else 0f
    var lastTarget: Boolean = initialActive

    val isAnimating: Boolean get() = anim != null

    fun value(): Float = anim?.value ?: settled

    suspend fun animateTo(active: Boolean) {
        if (lastTarget == active && anim == null) return
        val target = if (active) 1f else 0f
        val activeAnim = anim ?: Animatable(settled).also { anim = it }
        lastTarget = active
        val spec = if (active) MotionTokens.SnappyToggleFloat else MotionTokens.SnappyPlacementFloat
        activeAnim.animateTo(targetValue = target, animationSpec = spec)
        settled = target
        anim = null
    }
}

@Stable
private class CardSelectionProgressState(
    initialModeActive: Boolean,
    initialSelected: Boolean,
    initialState: BookCardSelectionState,
) {
    val mode = LazyProgressChannel(initialModeActive)
    val selection = LazyProgressChannel(initialSelected)
    var activeSelectionKind by mutableStateOf(
        if (initialState.isActive) initialState else BookCardSelectionState.Selected
    )
}

@Composable
private fun rememberCardSelectionProgress(
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
): CardSelectionProgressState {
    val isModeActive = isInSelectionMode || selectionState.isActive
    val isSelected = selectionState.isActive
    val progress = remember {
        CardSelectionProgressState(isModeActive, isSelected, selectionState)
    }
    if (selectionState.isActive && progress.activeSelectionKind != selectionState) {
        progress.activeSelectionKind = selectionState
    }
    if (isModeActive != progress.mode.lastTarget || progress.mode.isAnimating) {
        LaunchedEffect(progress, isModeActive) { progress.mode.animateTo(isModeActive) }
    }
    if (isSelected != progress.selection.lastTarget || progress.selection.isAnimating) {
        LaunchedEffect(progress, isSelected) { progress.selection.animateTo(isSelected) }
    }
    return progress
}

private fun Modifier.drawCardSelectionOverlay(
    progress: CardSelectionProgressState,
    colors: androidx.compose.material3.ColorScheme,
    shape: Shape,
    badgePadding: Dp,
    showScrim: Boolean,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val badgeRadiusPx = 12.dp.toPx()
    val badgePadPx = badgePadding.toPx()
    val badgeCenterX = if (layoutDirection == LayoutDirection.Rtl) {
        badgePadPx + badgeRadiusPx
    } else {
        size.width - badgePadPx - badgeRadiusPx
    }
    val badgeCenter = Offset(badgeCenterX, badgePadPx + badgeRadiusPx)
    val badgeShadowOffsetY = 1.dp.toPx()
    val badgeBorderWidthPx = 1.5.dp.toPx()
    val badgeBorderStroke = Stroke(width = badgeBorderWidthPx)
    // 卡片外层已按 shape 裁剪，双倍线宽描边恰好在形状内侧留下精确的 1x 宽度内边框。
    val selectedBorderStroke = Stroke(width = 4.dp.toPx())
    val partialBorderStroke = Stroke(width = 3.dp.toPx())
    val iconStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val checkPath = Path().apply {
        moveTo(badgeCenter.x - 4.4.dp.toPx(), badgeCenter.y + 0.2.dp.toPx())
        lineTo(badgeCenter.x - 1.2.dp.toPx(), badgeCenter.y + 3.4.dp.toPx())
        lineTo(badgeCenter.x + 4.6.dp.toPx(), badgeCenter.y - 3.0.dp.toPx())
    }
    val partialHalfWidthPx = 4.2.dp.toPx()
    val unselectedBg = colors.surface.copy(alpha = 0.75f)
    val unselectedBorder = colors.outline.copy(alpha = 0.8f)

    onDrawWithContent {
        drawContent()
        val modeP = progress.mode.value()
        val selP = progress.selection.value()
        if (modeP <= 0.001f && selP <= 0.001f) return@onDrawWithContent

        val isPartial = progress.activeSelectionKind == BookCardSelectionState.Partial

        if (selP > 0.001f) {
            val selAlpha = selP.coerceIn(0f, 1f)
            if (showScrim) {
                val scrimAlpha = (if (isPartial) 0.08f else 0.14f) * selAlpha
                drawOutline(outline = outline, color = colors.primary.copy(alpha = scrimAlpha))
            }
            val borderAlpha = (if (isPartial) 0.7f else 1f) * selAlpha
            drawOutline(
                outline = outline,
                color = colors.primary.copy(alpha = borderAlpha),
                style = if (isPartial) partialBorderStroke else selectedBorderStroke,
            )
        }

        if (modeP > 0.001f) {
            val clampedMode = modeP.coerceIn(0f, 1f)
            val clampedSel = selP.coerceIn(0f, 1f)
            val badgeScale = 0.55f + 0.45f * modeP
            val activeBg = if (isPartial) colors.primaryContainer else colors.primary
            val bgColor = lerp(unselectedBg, activeBg, clampedSel)
            val borderColor = lerp(unselectedBorder, colors.primary, clampedSel)

            withTransform({
                scale(scaleX = badgeScale, scaleY = badgeScale, pivot = badgeCenter)
            }) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.14f * clampedMode),
                    radius = badgeRadiusPx + 0.5f,
                    center = Offset(badgeCenter.x, badgeCenter.y + badgeShadowOffsetY),
                )
                drawCircle(
                    color = bgColor.copy(alpha = bgColor.alpha * clampedMode),
                    radius = badgeRadiusPx,
                    center = badgeCenter,
                )
                drawCircle(
                    color = borderColor.copy(alpha = borderColor.alpha * clampedMode),
                    radius = badgeRadiusPx - badgeBorderWidthPx * 0.5f,
                    center = badgeCenter,
                    style = badgeBorderStroke,
                )
                if (clampedSel > 0.001f) {
                    val iconScale = 0.5f + 0.5f * clampedSel
                    val iconTint = (if (isPartial) colors.onPrimaryContainer else colors.onPrimary)
                        .copy(alpha = clampedSel * clampedMode)
                    withTransform({
                        scale(scaleX = iconScale, scaleY = iconScale, pivot = badgeCenter)
                    }) {
                        if (isPartial) {
                            drawLine(
                                color = iconTint,
                                start = Offset(badgeCenter.x - partialHalfWidthPx, badgeCenter.y),
                                end = Offset(badgeCenter.x + partialHalfWidthPx, badgeCenter.y),
                                strokeWidth = iconStroke.width,
                                cap = StrokeCap.Round,
                            )
                        } else {
                            drawPath(
                                path = checkPath,
                                color = iconTint,
                                style = iconStroke,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressPercentText(
    progress: Float,
    color: Color,
    style: TextStyle = BookCardTokens.ProgressPercentStyle,
) {
    val percentInt = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
    Text(
        text = stringResource(R.string.stats_progress_percent, percentInt),
        style = style,
        color = color,
        maxLines = 1,
    )
}

@Composable
private fun CoverProgressBadge(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        ProgressPercentText(
            progress = progress,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = BookCardTokens.CoverBadgePercentStyle,
        )
    }
}

@Composable
private fun CoverProgressRingBadge(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.80f))
    ) {
        CompactCircularProgressIndicator(
            progress = progress,
            color = MaterialTheme.colorScheme.inversePrimary,
            trackColor = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.28f),
            strokeWidth = 2.dp,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun CompactCircularProgressIndicator(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Spacer(
        modifier = modifier.drawWithCache {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(
                width = (size.width - strokePx).coerceAtLeast(0f),
                height = (size.height - strokePx).coerceAtLeast(0f)
            )
            val topLeft = Offset(inset, inset)
            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            onDrawBehind {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                val sweepAngle = 360f * clampedProgress
                if (sweepAngle > 0f) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke
                    )
                }
            }
        }
    )
}

@Composable
private fun CompactLinearProgressBar(
    progress: Float,
    color: Color,
    trackColor: Color,
    height: Dp,
    rounded: Boolean,
    modifier: Modifier = Modifier,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Spacer(
        modifier = modifier
            .height(height)
            .drawWithCache {
                val fillWidth = size.width * clampedProgress
                val radius = if (rounded) CornerRadius(size.height / 2f, size.height / 2f) else CornerRadius.Zero
                onDrawBehind {
                    if (rounded) {
                        drawRoundRect(color = trackColor, cornerRadius = radius, size = size)
                        if (fillWidth > 0f) {
                            drawRoundRect(
                                color = color,
                                cornerRadius = radius,
                                size = Size(width = fillWidth, height = size.height)
                            )
                        }
                    } else {
                        drawRect(color = trackColor, size = size)
                        if (fillWidth > 0f) {
                            drawRect(color = color, size = Size(width = fillWidth, height = size.height))
                        }
                    }
                }
            }
    )
}

@Composable
private fun formatSeriesPosition(position: Float): String {
    val formatted = if (position % 1.0f == 0f) {
        position.toInt().toString()
    } else {
        position.toString()
    }
    return stringResource(R.string.book_series_volume_format, formatted)
}

// endregion

// region 5. 预览与模拟数据 (Previews)

private val previewMockBook = Book(
    id = 1L,
    title = "雪国",
    author = "川端康成",
    totalChapters = 12,
    series = "川端康成文集",
    seriesPosition = 1f,
    source = com.dollchestra.aperire.domain.book.BookSource(
        bookId = 1L,
        localFileUri = "/fake/path/yukiguni.epub",
        fileSize = 1024L * 512L,
        format = "epub",
        charset = "UTF-8"
    )
)

@Preview(name = "Grid Book Card - Normal", showBackground = true, widthDp = 160)
@Composable
private fun GridBookCardPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            BookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                viewMode = BookshelfViewMode.Grid,
                onClick = {}
            )
        }
    }
}

@Preview(name = "Grid Book Card - Selected", showBackground = true, widthDp = 160)
@Composable
private fun GridBookCardSelectedPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            BookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                isSelected = true,
                isInSelectionMode = true,
                viewMode = BookshelfViewMode.Grid,
                onClick = {}
            )
        }
    }
}

@Preview(name = "List Book Card - Normal", showBackground = true, widthDp = 360)
@Composable
private fun ListBookCardPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            BookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                viewMode = BookshelfViewMode.List,
                onClick = {}
            )
        }
    }
}

@Preview(name = "Book Card - Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookCardDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Box(modifier = Modifier.padding(16.dp)) {
            BookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                isSelected = true,
                isInSelectionMode = true,
                viewMode = BookshelfViewMode.List,
                onClick = {}
            )
        }
    }
}

// endregion
