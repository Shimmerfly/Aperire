package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val SEARCH_HISTORY_PREFS_NAME = "reader_search_history"
private const val KEY_ENTRIES_JSON = "entries_v1"
private const val MAX_QUERIES_PER_BOOK = 10
private const val MAX_TRACKED_BOOKS = 30

@Serializable
private data class BookSearchHistoryRecord(
    val bookKey: String,
    val queries: List<String>
)

class ReaderSearchHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        SEARCH_HISTORY_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val records = LinkedHashMap<String, List<String>>()

    init {
        loadFromPrefsLocked()
    }

    fun getHistory(bookKey: String): List<String> {
        if (bookKey.isBlank()) return emptyList()
        return synchronized(lock) {
            records[bookKey].orEmpty()
        }
    }

    fun recordQuery(bookKey: String, rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (bookKey.isBlank() || trimmed.isEmpty()) return getHistory(bookKey)
        return synchronized(lock) {
            val existing = records.remove(bookKey).orEmpty()
            val updated = buildList(MAX_QUERIES_PER_BOOK) {
                add(trimmed)
                for (item in existing) {
                    if (!item.equals(trimmed, ignoreCase = false)) {
                        add(item)
                        if (size >= MAX_QUERIES_PER_BOOK) break
                    }
                }
            }
            records[bookKey] = updated
            while (records.size > MAX_TRACKED_BOOKS) {
                val eldestKey = records.keys.firstOrNull() ?: break
                records.remove(eldestKey)
            }
            persistLocked()
            updated
        }
    }

    fun removeQuery(bookKey: String, query: String): List<String> {
        if (bookKey.isBlank()) return emptyList()
        return synchronized(lock) {
            val existing = records[bookKey] ?: return@synchronized emptyList()
            val updated = existing.filterNot { it == query }
            if (updated.isEmpty()) {
                records.remove(bookKey)
            } else {
                records[bookKey] = updated
            }
            persistLocked()
            updated
        }
    }

    fun clearHistory(bookKey: String) {
        if (bookKey.isBlank()) return
        synchronized(lock) {
            if (records.remove(bookKey) != null) {
                persistLocked()
            }
        }
    }

    private fun loadFromPrefsLocked() {
        val raw = prefs.getString(KEY_ENTRIES_JSON, null) ?: return
        val decoded = runCatching {
            json.decodeFromString<List<BookSearchHistoryRecord>>(raw)
        }.getOrNull() ?: return
        records.clear()
        for (entry in decoded) {
            if (entry.bookKey.isNotBlank() && entry.queries.isNotEmpty()) {
                records[entry.bookKey] = entry.queries.take(MAX_QUERIES_PER_BOOK)
            }
        }
    }

    private fun persistLocked() {
        val payload = records.entries.map { (key, list) ->
            BookSearchHistoryRecord(bookKey = key, queries = list)
        }
        val encoded = runCatching { json.encodeToString(payload) }.getOrNull() ?: return
        prefs.edit { putString(KEY_ENTRIES_JSON, encoded) }
    }
}
