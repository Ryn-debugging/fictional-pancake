package com.mangaflow.app.data.backup

import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.model.UpdateCheckPreferences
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
    val fullscreenByDefault: Boolean = false,
    val keepScreenOn: Boolean = true,
    val screenDimLevel: Float = 0f,
    val volumeKeysNavigation: Boolean = false,
    val preloadPages: Int = ReaderPreferences.DEFAULT_PRELOAD_PAGES,
    val webtoonGapless: Boolean = false,
    val doublePageCoverOffset: Boolean = true,
    val libraryLayoutMode: String = LibraryLayoutMode.GRID.name,
    val librarySortOption: String = LibrarySortOption.LAST_READ.name,
    val chapterSortAscending: Boolean = true,
    val updateIntervalHours: Int = 0,
    val updateWifiOnly: Boolean = true,
    val updateLastCheckedAtMillis: Long = 0L,
    val updateLastNewChaptersCount: Int = 0
)

/**
 * Atomic JSON file-backed [ThemePreferencesRepository] persisting [ThemeMode], [ReaderPreferences],
 * and [LibraryPreferences] across cold app restarts under `context.filesDir/user_preferences.json`.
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
            fullscreenByDefault = initialSnapshot.fullscreenByDefault,
            keepScreenOn = initialSnapshot.keepScreenOn,
            screenDimLevel = initialSnapshot.screenDimLevel,
            volumeKeysNavigation = initialSnapshot.volumeKeysNavigation,
            preloadPages = initialSnapshot.preloadPages,
            webtoonGapless = initialSnapshot.webtoonGapless,
            doublePageCoverOffset = initialSnapshot.doublePageCoverOffset
        ).normalized()
    )
    override val readerPreferences: StateFlow<ReaderPreferences> = _readerPreferences.asStateFlow()

    private val _libraryPreferences = MutableStateFlow(
        LibraryPreferences(
            layoutMode = enumOrDefault(initialSnapshot.libraryLayoutMode, LibraryLayoutMode.GRID),
            sortOption = enumOrDefault(initialSnapshot.librarySortOption, LibrarySortOption.LAST_READ),
            chapterSortAscending = initialSnapshot.chapterSortAscending
        )
    )
    override val libraryPreferences: StateFlow<LibraryPreferences> = _libraryPreferences.asStateFlow()

    private val _updateCheckPreferences = MutableStateFlow(
        UpdateCheckPreferences(
            intervalHours = initialSnapshot.updateIntervalHours,
            wifiOnly = initialSnapshot.updateWifiOnly,
            lastCheckedAtMillis = initialSnapshot.updateLastCheckedAtMillis,
            lastNewChaptersCount = initialSnapshot.updateLastNewChaptersCount
        ).normalized()
    )
    override val updateCheckPreferences: StateFlow<UpdateCheckPreferences> =
        _updateCheckPreferences.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        flushLatestSnapshot()
    }

    override suspend fun setReaderPreferences(preferences: ReaderPreferences) {
        _readerPreferences.value = preferences.normalized()
        flushLatestSnapshot()
    }

    override suspend fun setDefaultReaderMode(mode: ReaderMode) {
        _readerPreferences.value = _readerPreferences.value.copy(defaultMode = mode)
        flushLatestSnapshot()
    }

    override suspend fun setReadingDirection(direction: ReadingDirection) {
        _readerPreferences.value = _readerPreferences.value.copy(readingDirection = direction)
        flushLatestSnapshot()
    }

    override suspend fun setReaderBackground(background: ReaderBackground) {
        _readerPreferences.value = _readerPreferences.value.copy(background = background)
        flushLatestSnapshot()
    }

    override suspend fun setLibraryPreferences(preferences: LibraryPreferences) {
        _libraryPreferences.value = preferences
        flushLatestSnapshot()
    }

    override suspend fun setLibraryLayoutMode(layoutMode: LibraryLayoutMode) {
        _libraryPreferences.value = _libraryPreferences.value.copy(layoutMode = layoutMode)
        flushLatestSnapshot()
    }

    override suspend fun setLibrarySortOption(sortOption: LibrarySortOption) {
        _libraryPreferences.value = _libraryPreferences.value.copy(sortOption = sortOption)
        flushLatestSnapshot()
    }

    override suspend fun setChapterSortAscending(ascending: Boolean) {
        _libraryPreferences.value = _libraryPreferences.value.copy(chapterSortAscending = ascending)
        flushLatestSnapshot()
    }

    override suspend fun setUpdateCheckPreferences(preferences: UpdateCheckPreferences) {
        _updateCheckPreferences.value = preferences.normalized()
        flushLatestSnapshot()
    }

    override suspend fun setUpdateSchedule(intervalHours: Int, wifiOnly: Boolean) {
        _updateCheckPreferences.value = _updateCheckPreferences.value.copy(
            intervalHours = intervalHours,
            wifiOnly = wifiOnly
        ).normalized()
        flushLatestSnapshot()
    }

    override suspend fun recordUpdateCheckResult(checkedAtMillis: Long, newChaptersCount: Int) {
        _updateCheckPreferences.value = _updateCheckPreferences.value.copy(
            lastCheckedAtMillis = checkedAtMillis.coerceAtLeast(0L),
            lastNewChaptersCount = newChaptersCount.coerceAtLeast(0)
        ).normalized()
        flushLatestSnapshot()
    }

    private suspend fun flushLatestSnapshot() {
        withContext(dispatchers.io) {
            writeMutex.withLock {
                persistLocked(
                    mode = _themeMode.value,
                    prefs = _readerPreferences.value,
                    libPrefs = _libraryPreferences.value,
                    updatePrefs = _updateCheckPreferences.value
                )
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

    private fun persistLocked(
        mode: ThemeMode,
        prefs: ReaderPreferences,
        libPrefs: LibraryPreferences,
        updatePrefs: UpdateCheckPreferences
    ) {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val normalized = prefs.normalized()
        val normalizedUpdate = updatePrefs.normalized()
        val dto = PersistedUserPreferencesDto(
            themeMode = mode.name,
            defaultMode = normalized.defaultMode.name,
            readingDirection = normalized.readingDirection.name,
            background = normalized.background.name,
            scaleType = normalized.scaleType.name,
            fullscreenByDefault = normalized.fullscreenByDefault,
            keepScreenOn = normalized.keepScreenOn,
            screenDimLevel = normalized.screenDimLevel,
            volumeKeysNavigation = normalized.volumeKeysNavigation,
            preloadPages = normalized.preloadPages,
            webtoonGapless = normalized.webtoonGapless,
            doublePageCoverOffset = normalized.doublePageCoverOffset,
            libraryLayoutMode = libPrefs.layoutMode.name,
            librarySortOption = libPrefs.sortOption.name,
            chapterSortAscending = libPrefs.chapterSortAscending,
            updateIntervalHours = normalizedUpdate.intervalHours,
            updateWifiOnly = normalizedUpdate.wifiOnly,
            updateLastCheckedAtMillis = normalizedUpdate.lastCheckedAtMillis,
            updateLastNewChaptersCount = normalizedUpdate.lastNewChaptersCount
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
