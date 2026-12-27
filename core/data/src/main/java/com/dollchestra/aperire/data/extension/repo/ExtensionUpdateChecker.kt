package com.dollchestra.aperire.data.extension.repo

import android.util.Log
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.RemoteBookBindingEntity
import com.dollchestra.aperire.data.db.RemoteBookDao
import com.dollchestra.aperire.data.db.RemoteChapterCacheEntity
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionRateLimitException
import com.dollchestra.aperire.domain.extension.OnlineTocMapper
import com.dollchestra.aperire.domain.extension.RemoteBookBinding
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteUpdateBatchResult
import com.dollchestra.aperire.domain.extension.RemoteUpdateCheckResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal class ExtensionUpdateChecker(
    private val extensionRepository: ExtensionRepositoryManager,
    private val bookRepository: BookRepository,
    private val bookDao: BookDao,
    private val remoteBookDao: RemoteBookDao,
) {
    private sealed interface SingleCheckOutcome {
        data class Checked(val hasChanges: Boolean) : SingleCheckOutcome
        data object RateLimited : SingleCheckOutcome
        data object AuthRequired : SingleCheckOutcome
        data object Failed : SingleCheckOutcome
    }

    fun observeHasCheckableOnlineBooks(): Flow<Boolean> = combine(
        remoteBookDao.observeCheckableOnlineExtensionIds(),
        extensionRepository.installedExtensions,
    ) { bindingExtIds, installed ->
        if (bindingExtIds.isEmpty() || installed.isEmpty()) {
            false
        } else {
            val enabledIds = installed.asSequence()
                .filter { it.enabled }
                .map { it.manifest.id }
                .toHashSet()
            bindingExtIds.any { it in enabledIds }
        }
    }.distinctUntilChanged()

    suspend fun checkForUpdates(bookUuid: String): RemoteUpdateCheckResult? = withContext(Dispatchers.IO) {
        val binding = remoteBookDao.getBindingByBookUuid(bookUuid)?.toDomain() ?: return@withContext null
        val toc = extensionRepository.getToc(binding.extensionId, binding.remoteWorkId)
        val book = bookRepository.getBookByUuid(bookUuid)
        val knownChapterIds = if (book != null) {
            bookRepository.getChapters(book.id).mapNotNullTo(HashSet()) { OnlineTocMapper.extractRemoteChapterId(it) }
        } else {
            emptySet()
        }
        val cachedById = remoteBookDao.getChaptersForBook(bookUuid).associateBy { it.chapterId }
        val result = evaluateUpdateResult(
            binding = binding,
            toc = toc,
            knownChapterIds = knownChapterIds,
            cachedById = cachedById,
        )
        remoteBookDao.updateRemoteUpdateFlag(
            bookUuid = bookUuid,
            hasUpdate = result.hasChanges,
            chapterCount = result.latestTotalChapters,
            syncedAt = System.currentTimeMillis(),
        )
        result
    }

    suspend fun checkAllOnShelfForUpdates(
        cooldownMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): RemoteUpdateBatchResult = withContext(Dispatchers.IO) {
        val enabledIds = extensionRepository.listInstalledExtensions()
            .asSequence()
            .filter { it.enabled }
            .map { it.manifest.id }
            .toHashSet()
        if (enabledIds.isEmpty()) return@withContext RemoteUpdateBatchResult()

        val cutoff = (nowMs - cooldownMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        val candidates = remoteBookDao.getCheckableOnShelfBindings(cutoff)
            .filter { it.extensionId in enabledIds }
        if (candidates.isEmpty()) return@withContext RemoteUpdateBatchResult()

        val uuids = candidates.map { it.bookUuid }
        val knownChapterIdsByUuid = HashMap<String, MutableSet<String>>(uuids.size)
        val cachedByBookUuid = HashMap<String, MutableMap<String, RemoteChapterCacheEntity>>(uuids.size)
        for (chunk in uuids.chunked(SQLITE_IN_CHUNK_SIZE)) {
            for (ref in bookDao.getRemoteChapterIdsByBookUuids(chunk)) {
                knownChapterIdsByUuid.getOrPut(ref.bookUuid) { HashSet() }.add(ref.remoteChapterId)
            }
            for (row in remoteBookDao.getChaptersForBooks(chunk)) {
                cachedByBookUuid.getOrPut(row.bookUuid) { HashMap() }[row.chapterId] = row
            }
        }

        val semaphore = Semaphore(BATCH_EXTENSION_CONCURRENCY)
        val bucketResults = coroutineScope {
            candidates.groupBy { it.extensionId }.values.map { bucket ->
                async {
                    semaphore.withPermit {
                        checkExtensionBucket(
                            bucket = bucket,
                            knownChapterIdsByUuid = knownChapterIdsByUuid,
                            cachedByBookUuid = cachedByBookUuid,
                        )
                    }
                }
            }.awaitAll()
        }

        RemoteUpdateBatchResult(
            checkedCount = bucketResults.sumOf { it.checkedCount },
            updatedBookCount = bucketResults.sumOf { it.updatedBookCount },
            failedCount = bucketResults.sumOf { it.failedCount },
            rateLimitedCount = bucketResults.sumOf { it.rateLimitedCount },
        )
    }

    private suspend fun checkExtensionBucket(
        bucket: List<RemoteBookBindingEntity>,
        knownChapterIdsByUuid: Map<String, Set<String>>,
        cachedByBookUuid: Map<String, Map<String, RemoteChapterCacheEntity>>,
    ): RemoteUpdateBatchResult {
        var checked = 0
        var updated = 0
        var failed = 0
        var rateLimited = 0
        var consecutiveFailures = 0

        for (entity in bucket) {
            currentCoroutineContext().ensureActive()
            val binding = entity.toDomain()
            val outcome = checkSingleBinding(
                binding = binding,
                knownChapterIds = knownChapterIdsByUuid[binding.bookUuid].orEmpty(),
                cachedById = cachedByBookUuid[binding.bookUuid].orEmpty(),
            )
            var shouldShortCircuit = false
            when (outcome) {
                is SingleCheckOutcome.Checked -> {
                    checked++
                    if (outcome.hasChanges) updated++
                    consecutiveFailures = 0
                }
                SingleCheckOutcome.RateLimited -> {
                    rateLimited++
                    shouldShortCircuit = true
                }
                SingleCheckOutcome.AuthRequired -> {
                    failed++
                    shouldShortCircuit = true
                }
                SingleCheckOutcome.Failed -> {
                    failed++
                    consecutiveFailures++
                    shouldShortCircuit = consecutiveFailures >= MAX_CONSECUTIVE_FAILURES_PER_EXTENSION
                }
            }
            if (shouldShortCircuit) break
        }

        return RemoteUpdateBatchResult(
            checkedCount = checked,
            updatedBookCount = updated,
            failedCount = failed,
            rateLimitedCount = rateLimited,
        )
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun checkSingleBinding(
        binding: RemoteBookBinding,
        knownChapterIds: Set<String>,
        cachedById: Map<String, RemoteChapterCacheEntity>,
    ): SingleCheckOutcome {
        return try {
            val toc = withTimeout(SINGLE_TOC_CHECK_TIMEOUT_MS) {
                extensionRepository.getToc(binding.extensionId, binding.remoteWorkId)
            }
            val result = evaluateUpdateResult(
                binding = binding,
                toc = toc,
                knownChapterIds = knownChapterIds,
                cachedById = cachedById,
            )
            remoteBookDao.updateRemoteUpdateFlag(
                bookUuid = binding.bookUuid,
                hasUpdate = result.hasChanges,
                chapterCount = result.latestTotalChapters,
                syncedAt = System.currentTimeMillis(),
            )
            SingleCheckOutcome.Checked(result.hasChanges)
        } catch (timeout: TimeoutCancellationException) {
            Log.w(TAG, "Update check timed out for ${binding.extensionId}/${binding.remoteWorkId}", timeout)
            SingleCheckOutcome.Failed
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            classifyException(binding, e)
        }
    }

    private fun classifyException(binding: RemoteBookBinding, error: Exception): SingleCheckOutcome {
        val root = unwrapCause(error)
        return when {
            error is ExtensionRateLimitException || root is ExtensionRateLimitException -> {
                Log.w(TAG, "Rate-limited while checking updates for ${binding.extensionId}; short-circuiting bucket")
                SingleCheckOutcome.RateLimited
            }
            error is ExtensionAuthRequiredException || root is ExtensionAuthRequiredException -> {
                Log.w(TAG, "Auth required while checking updates for ${binding.extensionId}; short-circuiting bucket")
                SingleCheckOutcome.AuthRequired
            }
            else -> {
                Log.w(TAG, "Update check failed for ${binding.extensionId}/${binding.remoteWorkId}", error)
                SingleCheckOutcome.Failed
            }
        }
    }

    private fun evaluateUpdateResult(
        binding: RemoteBookBinding,
        toc: List<RemoteTocNode>,
        knownChapterIds: Set<String>,
        cachedById: Map<String, RemoteChapterCacheEntity>,
    ): RemoteUpdateCheckResult {
        val episodes = toc.filter { !it.isGroup }
        val newCount = if (knownChapterIds.isNotEmpty()) {
            episodes.count { it.id !in knownChapterIds }
        } else {
            (episodes.size - binding.latestKnownChapterCount).coerceAtLeast(0)
        }
        val updatedCount = episodes.count { ep ->
            val cached = cachedById[ep.id] ?: return@count false
            val remoteUpdated = ep.updatedAt
            !remoteUpdated.isNullOrBlank() && remoteUpdated != cached.remoteUpdatedAt
        }
        return RemoteUpdateCheckResult(
            bookUuid = binding.bookUuid,
            newChapterCount = newCount,
            updatedChapterCount = updatedCount,
            latestTotalChapters = episodes.size,
        )
    }

    private fun unwrapCause(t: Throwable): Throwable {
        var current = t
        val visited = HashSet<Throwable>()
        while (current.cause != null && visited.add(current)) {
            current = current.cause!!
        }
        return current
    }

    private companion object {
        private const val TAG = "ExtensionUpdateChecker"
        private const val BATCH_EXTENSION_CONCURRENCY = 4
        private const val SINGLE_TOC_CHECK_TIMEOUT_MS = 15_000L
        private const val MAX_CONSECUTIVE_FAILURES_PER_EXTENSION = 2
        private const val SQLITE_IN_CHUNK_SIZE = 500
    }
}
