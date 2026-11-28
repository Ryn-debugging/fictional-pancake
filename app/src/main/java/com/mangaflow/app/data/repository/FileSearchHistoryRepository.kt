package com.mangaflow.app.data.repository

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.repository.SearchHistoryRepository
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Atomic JSON file-backed [SearchHistoryRepository] persisting trimmed, case-insensitive deduplicated
 * search queries in most-recent-first order across full application restarts.
 */
class FileSearchHistoryRepository(
    private val storageFile: File,
    private val dispatchers: DispatcherProvider,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) : SearchHistoryRepository {

    private val mutex = Mutex()
    private val loaded = AtomicBoolean(false)
    private val queriesFlow = MutableStateFlow<List<String>>(emptyList())

    private val json = Json {
        ignoreUnknownKeys = true
    }

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    override fun observeRecentQueries(limit: Int): Flow<List<String>> {
        val safeLimit = limit.coerceAtLeast(0)
        return queriesFlow
            .map { current ->
                val active = if (loaded.get()) current else loadFromDisk()
                active.take(safeLimit)
            }
            .flowOn(dispatchers.io)
    }

    override suspend fun recordQuery(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return

        withContext(dispatchers.io) {
            mutex.withLock {
                val current = ensureLoaded()
                val updated = buildList {
                    add(normalized)
                    current.forEach { existing ->
                        if (!existing.equals(normalized, ignoreCase = true)) {
                            add(existing)
                        }
                    }
                }.take(maxEntries)
                writeToDiskAtomic(updated)
                queriesFlow.value = updated
            }
        }
    }

    override suspend fun removeQuery(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return

        withContext(dispatchers.io) {
            mutex.withLock {
                val current = ensureLoaded()
                val updated = current.filterNot { it.equals(normalized, ignoreCase = true) }
                if (updated.size != current.size) {
                    writeToDiskAtomic(updated)
                    queriesFlow.value = updated
                }
            }
        }
    }

    override suspend fun clearHistory() {
        withContext(dispatchers.io) {
            mutex.withLock {
                loaded.set(true)
                if (storageFile.exists()) {
                    storageFile.delete()
                }
                queriesFlow.value = emptyList()
            }
        }
    }

    private fun ensureLoaded(): List<String> {
        if (!loaded.get()) {
            val disk = loadFromDisk()
            queriesFlow.value = disk
            loaded.set(true)
            return disk
        }
        return queriesFlow.value
    }

    private fun loadFromDisk(): List<String> {
        if (!storageFile.exists()) {
            loaded.set(true)
            return emptyList()
        }
        return runCatching {
            val raw = storageFile.readText(StandardCharsets.UTF_8).trim()
            if (raw.isEmpty()) {
                emptyList()
            } else {
                json.decodeFromString<List<String>>(raw)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                    .take(maxEntries)
            }
        }.getOrDefault(emptyList()).also { parsed ->
            loaded.set(true)
            queriesFlow.value = parsed
        }
    }

    private fun writeToDiskAtomic(queries: List<String>) {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent ?: storageFile.absoluteFile.parentFile, "${storageFile.name}.tmp")
        val encoded = json.encodeToString(queries)
        tmpFile.writeText(encoded, StandardCharsets.UTF_8)
        if (!tmpFile.renameTo(storageFile)) {
            storageFile.writeText(encoded, StandardCharsets.UTF_8)
            tmpFile.delete()
        }
    }

    companion object {
        const val DEFAULT_FILE_NAME: String = "search_history.json"
        const val DEFAULT_MAX_ENTRIES: Int = 20
    }
}
