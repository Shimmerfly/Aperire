package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.resolveActiveTocNode
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.ReadingAnchor

data class AutoTurnSessionState(
    val isRunning: Boolean = false,
    val stopMode: AutoTurnStopMode = AutoTurnStopMode.Off,
)

enum class BookSwitchLanding {
    Start,
    End,
    Resume
}

data class ReaderAdjacentBooksState(
    val books: List<Book> = emptyList(),
    val currentIndex: Int = -1,
    val prevBook: Book? = null,
    val nextBook: Book? = null
)

sealed interface ReaderNavigationPhase {
    val confirmedChapterIndex: Int

    data class Idle(
        override val confirmedChapterIndex: Int
    ) : ReaderNavigationPhase

    data class Seeking(
        override val confirmedChapterIndex: Int,
        val targetChapterIndex: Int,
        val epoch: Long,
        val isResync: Boolean = false
    ) : ReaderNavigationPhase
}

enum class ReaderOnlineErrorKind {
    AUTH_REQUIRED,
    RATE_LIMITED,
    NETWORK_ERROR,
    UNKNOWN
}

sealed interface ReaderChapterLoadStatus {
    data object Idle : ReaderChapterLoadStatus
    data class Loading(val chapterIndex: Int) : ReaderChapterLoadStatus
    data class Error(
        val chapterIndex: Int,
        val kind: ReaderOnlineErrorKind,
        val message: String? = null
    ) : ReaderChapterLoadStatus
}

sealed interface BookContentErrorReason {
    data object NotFound : BookContentErrorReason
    data class LoadFailed(
        val message: String?,
        val onlineErrorKind: ReaderOnlineErrorKind? = null
    ) : BookContentErrorReason
}

sealed interface BookContentState {
    data object Loading : BookContentState
    data object Ready : BookContentState
    data object Empty : BookContentState
    data class Error(val reason: BookContentErrorReason) : BookContentState
}

data class ReaderUiState(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val tocTree: List<TocNode> = emptyList(),
    val illustrations: List<BookIllustration> = emptyList(),
    val chapterByteOffsets: LongArray = LongArray(0),
    val totalBytes: Long = 1L,
    val currentChapterIndex: Int = 0,
    val initialCharOffset: Int = 0,
    val initialChapterProgress: Float = 0f,
    val targetImagePath: String? = null,
    val targetAnchor: String? = null,
    val activeAnchorId: String? = null,
    val navigationPhase: ReaderNavigationPhase = ReaderNavigationPhase.Idle(0),
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val currentProgressPercent: Float = 0f,
    val currentChapterProgress: Float = 0f,
    val currentCharOffset: Int = 0,
    val currentSnippet: String = "",
    val contentState: BookContentState = BookContentState.Loading,
    val chapterBreakpoints: FloatArray = FloatArray(0),
    val visibleDividers: List<Float> = emptyList(),
    val jumpHistory: List<ReadingAnchor> = emptyList(),
    val isEphemeralOnline: Boolean = false,
    val isAddingToShelf: Boolean = false,
    val onlineExtensionId: String? = null,
    val onlineWorkId: String? = null,
    val chapterLoadStatus: ReaderChapterLoadStatus = ReaderChapterLoadStatus.Idle
) {
    val canJumpBack: Boolean
        get() = jumpHistory.isNotEmpty()

    val isOnlineStreaming: Boolean
        get() = book?.let { !it.hasLocalSource && it.isOnlineStreamable } == true ||
            (onlineExtensionId != null && onlineWorkId != null)

    val seekRequestId: Long
        get() = (navigationPhase as? ReaderNavigationPhase.Seeking)?.epoch ?: 0L

    fun isChapterCover(chapterIndex: Int): Boolean {
        val activeBook = book ?: return false
        val chapter = chapters.getOrNull(chapterIndex) ?: return false
        if (activeBook.isOnlineStreamable && !activeBook.hasLocalSource) {
            return chapter.isCover
        }
        return chapter.isCover || (chapterIndex == 0 && activeBook.coverPath != null)
    }

    val isCurrentChapterCover: Boolean
        get() = isChapterCover(currentChapterIndex)

    val currentDisplayChapterTitle: String
        get() {
            val activeTocTitle = if (!activeAnchorId.isNullOrBlank()) {
                tocTree.resolveActiveTocNode(currentChapterIndex, activeAnchorId)?.title?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            return activeTocTitle ?: chapters.getOrNull(currentChapterIndex)?.title.orEmpty()
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ReaderUiState

        if (book != other.book) return false
        if (chapters != other.chapters) return false
        if (tocTree != other.tocTree) return false
        if (illustrations != other.illustrations) return false
        if (!chapterByteOffsets.contentEquals(other.chapterByteOffsets)) return false
        if (totalBytes != other.totalBytes) return false
        if (currentChapterIndex != other.currentChapterIndex) return false
        if (initialCharOffset != other.initialCharOffset) return false
        if (initialChapterProgress != other.initialChapterProgress) return false
        if (targetImagePath != other.targetImagePath) return false
        if (targetAnchor != other.targetAnchor) return false
        if (activeAnchorId != other.activeAnchorId) return false
        if (navigationPhase != other.navigationPhase) return false
        if (currentPage != other.currentPage) return false
        if (totalPages != other.totalPages) return false
        if (currentProgressPercent != other.currentProgressPercent) return false
        if (currentChapterProgress != other.currentChapterProgress) return false
        if (currentCharOffset != other.currentCharOffset) return false
        if (currentSnippet != other.currentSnippet) return false
        if (contentState != other.contentState) return false
        if (!chapterBreakpoints.contentEquals(other.chapterBreakpoints)) return false
        if (visibleDividers != other.visibleDividers) return false
        if (jumpHistory != other.jumpHistory) return false
        if (isEphemeralOnline != other.isEphemeralOnline) return false
        if (isAddingToShelf != other.isAddingToShelf) return false
        if (onlineExtensionId != other.onlineExtensionId) return false
        if (onlineWorkId != other.onlineWorkId) return false
        if (chapterLoadStatus != other.chapterLoadStatus) return false

        return true
    }

    override fun hashCode(): Int {
        var result = book?.hashCode() ?: 0
        result = 31 * result + chapters.hashCode()
        result = 31 * result + tocTree.hashCode()
        result = 31 * result + illustrations.hashCode()
        result = 31 * result + chapterByteOffsets.contentHashCode()
        result = 31 * result + totalBytes.hashCode()
        result = 31 * result + currentChapterIndex
        result = 31 * result + initialCharOffset
        result = 31 * result + initialChapterProgress.hashCode()
        result = 31 * result + (targetImagePath?.hashCode() ?: 0)
        result = 31 * result + (targetAnchor?.hashCode() ?: 0)
        result = 31 * result + (activeAnchorId?.hashCode() ?: 0)
        result = 31 * result + navigationPhase.hashCode()
        result = 31 * result + currentPage
        result = 31 * result + totalPages
        result = 31 * result + currentProgressPercent.hashCode()
        result = 31 * result + currentChapterProgress.hashCode()
        result = 31 * result + currentCharOffset
        result = 31 * result + currentSnippet.hashCode()
        result = 31 * result + contentState.hashCode()
        result = 31 * result + chapterBreakpoints.contentHashCode()
        result = 31 * result + visibleDividers.hashCode()
        result = 31 * result + jumpHistory.hashCode()
        result = 31 * result + isEphemeralOnline.hashCode()
        result = 31 * result + isAddingToShelf.hashCode()
        result = 31 * result + (onlineExtensionId?.hashCode() ?: 0)
        result = 31 * result + (onlineWorkId?.hashCode() ?: 0)
        result = 31 * result + chapterLoadStatus.hashCode()
        return result
    }
}
