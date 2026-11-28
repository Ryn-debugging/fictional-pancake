package com.mangaflow.app.data.backup

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class PersistedUserPreferencesDto(
    val themeMode: String = ThemeMode.DARK.name,
    val defaultMode: String = ReaderMode.VERTICAL_SCROLL.name,
    val readingDirection: String = ReadingDirection.RIGHT_TO_LEFT.name,
    val background: String = ReaderBackground.OBSIDIAN.name,
    val scaleType: String = ReaderScaleType.FIT_SCREEN.name,
    val fullscreenByDefault: Boolean = true
)

/**
 * Atomic JSON file-backed [ThemePreferencesRepository] persisting [ThemeMode] and [ReaderPreferences]
 * across cold app restarts under `context.filesDir/user_preferences.json`.
 */
class PersistentUserPreferencesRepository(
    private val storageFile: File,
    private val dispatchers: DispatcherProvider
) : ThemePreferencesRepository {

    private val writeMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val initialSnapshot: PersistedUserPreferencesDto = readFromDiskSafely()

    private val _themeMode = MutableStateFlow(
        enumOrDefault(initialSnapshot.themeMode, ThemeMode.DARK)
    )
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _readerPreferences = MutableStateFlow(
        ReaderPreferences(
            defaultMode = enumOrDefault(initialSnapshot.defaultMode, ReaderMode.VERTICAL_SCROLL),
            readingDirection = enumOrDefault(
                initialSnapshot.readingDirection,
                ReadingDirection.RIGHT_TO_LEFT
            ),
            background = enumOrDefault(initialSnapshot.background, ReaderBackground.OBSIDIAN),
            scaleType = enumOrDefault(initialSnapshot.scaleType, ReaderScaleType.FIT_SCREEN),
            fullscreenByDefault = initialSnapshot.fullscreenByDefault
        )
    )
    override val readerPreferences: StateFlow<ReaderPreferences> = _readerPreferences.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                _themeMode.value = mode
                persistLocked(mode, _readerPreferences.value)
            }
        }
    }

    override suspend fun setReaderPreferences(preferences: ReaderPreferences) {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                _readerPreferences.value = preferences
                persistLocked(_themeMode.value, preferences)
            }
        }
    }

    override suspend fun setDefaultReaderMode(mode: ReaderMode) {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                val updated = _readerPreferences.value.copy(defaultMode = mode)
                _readerPreferences.value = updated
                persistLocked(_themeMode.value, updated)
            }
        }
    }

    override suspend fun setReadingDirection(direction: ReadingDirection) {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                val updated = _readerPreferences.value.copy(readingDirection = direction)
                _readerPreferences.value = updated
                persistLocked(_themeMode.value, updated)
            }
        }
    }

    override suspend fun setReaderBackground(background: ReaderBackground) {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                val updated = _readerPreferences.value.copy(background = background)
                _readerPreferences.value = updated
                persistLocked(_themeMode.value, updated)
            }
        }
    }

    private fun readFromDiskSafely(): PersistedUserPreferencesDto {
        if (!storageFile.exists()) return PersistedUserPreferencesDto()
        return runCatching {
            val raw = storageFile.readText(StandardCharsets.UTF_8).trim()
            if (raw.isEmpty()) {
                PersistedUserPreferencesDto()
            } else {
                json.decodeFromString<PersistedUserPreferencesDto>(raw)
            }
        }.getOrDefault(PersistedUserPreferencesDto())
    }

    private fun persistLocked(mode: ThemeMode, prefs: ReaderPreferences) {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val dto = PersistedUserPreferencesDto(
            themeMode = mode.name,
            defaultMode = prefs.defaultMode.name,
            readingDirection = prefs.readingDirection.name,
            background = prefs.background.name,
            scaleType = prefs.scaleType.name,
            fullscreenByDefault = prefs.fullscreenByDefault
        )
        val encoded = json.encodeToString(dto)
        val tmpFile = File(parent ?: storageFile.absoluteFile.parentFile, "${storageFile.name}.tmp")
        tmpFile.writeText(encoded, StandardCharsets.UTF_8)
        if (!tmpFile.renameTo(storageFile)) {
            storageFile.writeText(encoded, StandardCharsets.UTF_8)
            tmpFile.delete()
        }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(raw: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback

    companion object {
        const val DEFAULT_FILE_NAME: String = "user_preferences.json"
    }
}
