package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.BookMetadataSearchService
import com.dollchestra.aperire.data.remote.CoverSearchService
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class MetadataLibrarySuggestions(
    val authors: List<String> = emptyList(),
    val series: List<String> = emptyList(),
    val publishers: List<String> = emptyList(),
    val subjects: List<String> = emptyList(),
)

private const val MAX_AUTHOR_SUGGESTIONS = 40
private const val MAX_SERIES_SUGGESTIONS = 40
private const val MAX_PUBLISHER_SUGGESTIONS = 30
private const val MAX_SUBJECT_SUGGESTIONS = 40

class BookMetadataEditorViewModel(
    application: Application,
    private val bookId: Long,
    initialBook: Book? = null,
    initialAllBooks: List<Book>? = null,
    private val bookRepository: BookRepository = AppDataRegistry.bookRepository(application),
    private val bookLibraryService: BookLibraryService = AppDataRegistry.bookLibraryService(application),
    private val metadataSearchService: BookMetadataSearchService? = AppDataRegistry.bookMetadataSearchService(application),
    private val coverSearchService: CoverSearchService? = AppDataRegistry.coverSearchService(application),
) : AndroidViewModel(application) {

    companion object {
        fun provideFactory(
            application: Application,
            bookId: Long,
            initialBook: Book? = null,
            initialAllBooks: List<Book>? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BookMetadataEditorViewModel(
                    application = application,
                    bookId = bookId,
                    initialBook = initialBook,
                    initialAllBooks = initialAllBooks,
                ) as T
        }
    }

    private val seedBook: Book? = initialBook ?: bookRepository.peekBook(bookId)
    private val seedAllBooks: List<Book> = initialAllBooks ?: bookRepository.peekAllBooks()

    val book: StateFlow<Book?> = bookRepository.observeBook(bookId)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = seedBook,
        )

    val suggestions: StateFlow<MetadataLibrarySuggestions> = bookRepository.getAllBooks()
        .map(::buildLibraryMetadataSuggestions)
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = buildLibraryMetadataSuggestions(seedAllBooks),
        )

    val canSearchRemoteMetadata: Boolean
        get() = metadataSearchService != null

    suspend fun saveMetadata(draft: BookMetadataDraft): Result<Book> =
        bookRepository.updateBookMetadata(bookId, draft)

    suspend fun restoreOriginalMetadata(): Result<Book> =
        bookLibraryService.restoreOriginalBookMetadata(bookId)

    suspend fun searchRemoteMetadata(
        query: String,
        source: MetadataSearchSource,
    ): Result<List<RemoteMetadataCandidate>> {
        val service = metadataSearchService
            ?: return Result.failure(IllegalStateException("Metadata search service unavailable"))
        return service.search(query, source)
    }

    suspend fun enrichRemoteMetadataCandidate(
        candidate: RemoteMetadataCandidate,
    ): RemoteMetadataCandidate {
        val service = metadataSearchService ?: return candidate
        return service.enrichCandidate(candidate)
    }

    suspend fun fetchRemotePreviewBytes(url: String, referer: String? = null): ByteArray? {
        val service = coverSearchService ?: return null
        return service.fetchImageBytes(url, referer).getOrNull()
    }

    suspend fun applyCoverFromRemoteUrl(url: String, referer: String? = null): Result<Book> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        val bytes = service.fetchImageBytes(url, referer).getOrElse { return Result.failure(it) }
        return bookRepository.replaceBookCoverFromBytes(bookId, bytes)
    }
}

private fun buildLibraryMetadataSuggestions(books: List<Book>): MetadataLibrarySuggestions {
    if (books.isEmpty()) return MetadataLibrarySuggestions()
    val authors = LinkedHashMap<String, Int>()
    val series = LinkedHashMap<String, Int>()
    val publishers = LinkedHashMap<String, Int>()
    val subjects = LinkedHashMap<String, Int>()
    for (item in books) {
        BookMetadataSanitizer.splitCreators(item.author).forEach { name ->
            authors[name] = (authors[name] ?: 0) + 1
        }
        BookMetadataSanitizer.splitCreators(item.illustrator).forEach { name ->
            authors[name] = (authors[name] ?: 0) + 1
        }
        BookMetadataSanitizer.splitCreators(item.translator).forEach { name ->
            authors[name] = (authors[name] ?: 0) + 1
        }
        item.extraCreators.forEach { creator ->
            creator.name.trim().takeIf { it.isNotEmpty() }?.let { name ->
                authors[name] = (authors[name] ?: 0) + 1
            }
        }
        item.series?.trim()?.takeIf { it.isNotEmpty() }?.let { s ->
            series[s] = (series[s] ?: 0) + 1
        }
        item.publisher?.trim()?.takeIf { it.isNotEmpty() }?.let { pub ->
            publishers[pub] = (publishers[pub] ?: 0) + 1
        }
        BookMetadataSanitizer.splitSubjects(item.subjects).forEach { tag ->
            subjects[tag] = (subjects[tag] ?: 0) + 1
        }
    }
    fun topKeys(counts: Map<String, Int>, limit: Int): List<String> =
        counts.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    return MetadataLibrarySuggestions(
        authors = topKeys(authors, MAX_AUTHOR_SUGGESTIONS),
        series = topKeys(series, MAX_SERIES_SUGGESTIONS),
        publishers = topKeys(publishers, MAX_PUBLISHER_SUGGESTIONS),
        subjects = topKeys(subjects, MAX_SUBJECT_SUGGESTIONS),
    )
}
