package com.mangaflow.app.presentation.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ImportSummary
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Represents the UI feedback state of a user-initiated SAF local import action.
 */
sealed interface ImportUiStatus {
    data object Idle : ImportUiStatus
    data object Importing : ImportUiStatus
    data class Success(val message: String, val summary: ImportSummary) : ImportUiStatus
    data class Error(val message: String) : ImportUiStatus
}

/**
 * Represents the UI feedback state of batch edits or library remote chapter refresh.
 */
sealed interface LibraryActionStatus {
    data object Idle : LibraryActionStatus
    data object Working : LibraryActionStatus
    data class Result(val message: String, val isError: Boolean = false) : LibraryActionStatus
}

/**
 * Reactive ViewModel streaming library items, categories, persistent browsing preferences,
 * SAF imports, multi-select batch edits, and remote library update checks.
 */
class LibraryViewModel(
    private val mangaRepository: MangaRepository,
    private val categoryRepository: CategoryRepository,
    private val localImportRepository: LocalImportRepository? = null,
    private val offlineDownloadManager: OfflineDownloadManager? = null,
    private val sourceEngine: MangaSourceEngine? = null,
    private val themePreferencesRepository: ThemePreferencesRepository? = null,
    private val watchedFolderRepository: com.mangaflow.app.domain.repository.WatchedFolderRepository? = null
) : ViewModel() {

    val libraryState: StateFlow<UiLoadState<List<MangaItem>>> =
        mangaRepository.observeLibraryManga()
            .map<List<MangaItem>, UiLoadState<List<MangaItem>>> { UiLoadState.Success(it) }
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Failed to load library"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiLoadState.Success(emptyList())
            )

    val categories: StateFlow<List<Category>> =
        categoryRepository.observeCategories()
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList()
            )

    private val fallbackLibraryPreferences = MutableStateFlow(LibraryPreferences())
    val libraryPreferences: StateFlow<LibraryPreferences> =
        themePreferencesRepository?.libraryPreferences ?: fallbackLibraryPreferences.asStateFlow()

    private val _importStatus = MutableStateFlow<ImportUiStatus>(ImportUiStatus.Idle)
    val importStatus: StateFlow<ImportUiStatus> = _importStatus.asStateFlow()

    private val _actionStatus = MutableStateFlow<LibraryActionStatus>(LibraryActionStatus.Idle)
    val actionStatus: StateFlow<LibraryActionStatus> = _actionStatus.asStateFlow()

    fun setLayoutMode(layoutMode: LibraryLayoutMode) {
        fallbackLibraryPreferences.update { it.copy(layoutMode = layoutMode) }
        val repo = themePreferencesRepository ?: return
        viewModelScope.launch {
            repo.setLibraryLayoutMode(layoutMode)
        }
    }

    fun setSortOption(sortOption: LibrarySortOption) {
        fallbackLibraryPreferences.update { it.copy(sortOption = sortOption) }
        val repo = themePreferencesRepository ?: return
        viewModelScope.launch {
            repo.setLibrarySortOption(sortOption)
        }
    }

    fun importDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val importer = localImportRepository ?: run {
            _importStatus.value = ImportUiStatus.Error("Local importer is not configured")
            return
        }

        viewModelScope.launch {
            _importStatus.value = ImportUiStatus.Importing
            when (val result = importer.importDocuments(uris)) {
                is AppResult.Success -> {
                    val s = result.data
                    val base = "Imported ${s.importedMangaCount} title(s), ${s.importedChapterCount} chapter(s)"
                    val suffix = if (s.skippedCount > 0) " (${s.skippedCount} skipped)" else ""
                    _importStatus.value = ImportUiStatus.Success(
                        message = base + suffix,
                        summary = s
                    )
                }
                is AppResult.Error -> {
                    _importStatus.value = ImportUiStatus.Error(result.message)
                }
            }
        }
    }

    fun importFolderTree(treeUri: Uri?) {
        if (treeUri == null) return
        val importer = localImportRepository ?: run {
            _importStatus.value = ImportUiStatus.Error("Local importer is not configured")
            return
        }

        viewModelScope.launch {
            _importStatus.value = ImportUiStatus.Importing
            when (val result = importer.importFolderTree(treeUri)) {
                is AppResult.Success -> {
                    val s = result.data
                    val base = "Imported folder (${s.importedChapterCount} chapter${if (s.importedChapterCount == 1) "" else "s"})"
                    val suffix = if (s.skippedCount > 0) " • ${s.skippedCount} skipped" else ""
                    _importStatus.value = ImportUiStatus.Success(
                        message = base + suffix,
                        summary = s
                    )
                }
                is AppResult.Error -> {
                    _importStatus.value = ImportUiStatus.Error(result.message)
                }
            }
        }
    }

    fun createCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.createCategory(trimmed)
        }
    }

    fun deleteCategory(categoryId: Long) {
        viewModelScope.launch {
            categoryRepository.deleteCategory(categoryId)
        }
    }

    fun batchSetReadingStatus(mangaIds: Set<Long>, status: ReadingStatus) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            mangaIds.forEach { mangaId ->
                mangaRepository.updateReadingStatus(mangaId, status)
            }
            _actionStatus.value = LibraryActionStatus.Result(
                "Updated status to ${status.displayName} for ${mangaIds.size} title(s)"
            )
        }
    }

    fun batchSetFavorite(mangaIds: Set<Long>, isFavorite: Boolean) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            mangaIds.forEach { mangaId ->
                mangaRepository.setFavorite(mangaId, isFavorite)
            }
            _actionStatus.value = LibraryActionStatus.Result(
                if (isFavorite) {
                    "Added ${mangaIds.size} title(s) to Favorites"
                } else {
                    "Removed ${mangaIds.size} title(s) from Favorites"
                }
            )
        }
    }

    fun batchAssignCategories(
        mangaIds: Set<Long>,
        categoryIds: Set<Long>,
        replaceExisting: Boolean
    ) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            mangaIds.forEach { mangaId ->
                if (replaceExisting) {
                    categoryRepository.setCategoriesForManga(mangaId, categoryIds)
                } else if (categoryIds.isNotEmpty()) {
                    categoryRepository.addCategoriesToManga(mangaId, categoryIds)
                }
            }
            _actionStatus.value = LibraryActionStatus.Result(
                "Updated categories for ${mangaIds.size} title(s)"
            )
        }
    }

    fun createCategoryAndBatchAdd(name: String, mangaIds: Set<Long>) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = categoryRepository.createCategory(trimmed)
            mangaIds.forEach { mangaId ->
                categoryRepository.addCategoriesToManga(mangaId, setOf(newId))
            }
            if (mangaIds.isNotEmpty()) {
                _actionStatus.value = LibraryActionStatus.Result(
                    "Added category \"$trimmed\" to ${mangaIds.size} title(s)"
                )
            }
        }
    }

    fun batchRemoveFromLibrary(mangaIds: Set<Long>) {
        if (mangaIds.isEmpty()) return
        viewModelScope.launch {
            mangaIds.forEach { mangaId ->
                mangaRepository.setInLibrary(mangaId, false)
            }
            _actionStatus.value = LibraryActionStatus.Result(
                "Removed ${mangaIds.size} title(s) from Library (offline data kept)"
            )
        }
    }

    fun batchDeletePermanently(items: List<MangaItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            items.forEach { item ->
                offlineDownloadManager?.purgeMangaDownloads(item.id, item.coverUri)
                mangaRepository.deleteManga(item.id)
            }
            _actionStatus.value = LibraryActionStatus.Result(
                "Permanently deleted ${items.size} title(s) and offline files"
            )
        }
    }

    fun watchFolderTree(treeUri: Uri?) {
        val importer = localImportRepository ?: return
        if (treeUri == null) return
        viewModelScope.launch {
            _importStatus.value = ImportUiStatus.Importing
            val displayName = treeUri.lastPathSegment
                ?.substringAfterLast(':')
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() }
                ?: "Watched Folder"
            val persistedFolder = runCatching {
                watchedFolderRepository?.addOrUpdateWatchedFolder(
                    treeUri = treeUri.toString(),
                    displayName = displayName
                )
            }.getOrNull()

            val now = System.currentTimeMillis()
            when (val result = importer.syncWatchedFolder(treeUri)) {
                is AppResult.Success -> {
                    val summary = result.data
                    if (persistedFolder != null) {
                        runCatching {
                            watchedFolderRepository?.recordScanResult(
                                folderId = persistedFolder.id,
                                scannedAtMillis = now,
                                importedCount = summary.importedChapterCount,
                                errorMessage = summary.warnings.firstOrNull()
                            )
                        }
                    }
                    _importStatus.value = ImportUiStatus.Success(
                        message = "Watching \"$displayName\": imported ${summary.importedChapterCount} new chapter(s).",
                        summary = summary
                    )
                }
                is AppResult.Error -> {
                    if (persistedFolder != null) {
                        runCatching {
                            watchedFolderRepository?.recordScanResult(
                                folderId = persistedFolder.id,
                                scannedAtMillis = now,
                                importedCount = 0,
                                errorMessage = result.message
                            )
                        }
                    }
                    _importStatus.value = ImportUiStatus.Error(result.message)
                }
            }
        }
    }

    fun refreshLibraryUpdates() {
        viewModelScope.launch {
            _actionStatus.value = LibraryActionStatus.Working

            var localNewChapters = 0
            val watchedFolders = runCatching {
                watchedFolderRepository?.getAllWatchedFolders().orEmpty().filter { it.isEnabled }
            }.getOrDefault(emptyList())
            val importer = localImportRepository
            if (importer != null && watchedFolders.isNotEmpty()) {
                val now = System.currentTimeMillis()
                for (folder in watchedFolders) {
                    when (val syncRes = importer.syncWatchedFolder(Uri.parse(folder.treeUri))) {
                        is AppResult.Success -> {
                            localNewChapters += syncRes.data.importedChapterCount
                            runCatching {
                                watchedFolderRepository?.recordScanResult(
                                    folderId = folder.id,
                                    scannedAtMillis = now,
                                    importedCount = syncRes.data.importedChapterCount,
                                    errorMessage = syncRes.data.warnings.firstOrNull()
                                )
                            }
                        }
                        is AppResult.Error -> {
                            runCatching {
                                watchedFolderRepository?.recordScanResult(
                                    folderId = folder.id,
                                    scannedAtMillis = now,
                                    importedCount = 0,
                                    errorMessage = syncRes.message
                                )
                            }
                        }
                    }
                }
            }

            val engine = sourceEngine
            val libraryItems = runCatching { mangaRepository.observeLibraryManga().first() }
                .getOrDefault(emptyList())
            val remoteItems = libraryItems.filter { item ->
                item.sourceId != MangaSource.LOCAL_SOURCE_ID && item.sourceMangaKey.isNotBlank()
            }
            if (remoteItems.isEmpty() && watchedFolders.isEmpty()) {
                _actionStatus.value = if (engine == null) {
                    LibraryActionStatus.Result(
                        "Remote source engine is not available",
                        isError = true
                    )
                } else {
                    LibraryActionStatus.Result("No watched folders or remote library titles to refresh")
                }
                return@launch
            }

            var updatedCount = 0
            var newChaptersTotal = localNewChapters
            var failedCount = 0
            if (engine != null) {
                remoteItems.forEach { item ->
                    val beforeCount = item.totalChapters
                    when (
                        val res = engine.fetchAndCacheMangaDetails(
                            sourceId = item.sourceId,
                            sourceMangaKey = item.sourceMangaKey,
                            addToLibrary = true
                        )
                    ) {
                        is AppResult.Success -> {
                            updatedCount++
                            val afterCount = res.data.chapters.size
                            if (afterCount > beforeCount) {
                                newChaptersTotal += (afterCount - beforeCount)
                            }
                        }
                        is AppResult.Error -> {
                            failedCount++
                        }
                    }
                }
            }

            val message = when {
                remoteItems.isEmpty() && localNewChapters > 0 ->
                    "Synced watched folders • $localNewChapters new chapter(s) found"
                remoteItems.isEmpty() ->
                    "Watched folders are up to date"
                updatedCount == 0 && failedCount > 0 && localNewChapters == 0 ->
                    "Could not reach remote sources ($failedCount failed)"
                newChaptersTotal > 0 && failedCount > 0 ->
                    "Updated $updatedCount title(s) • $newChaptersTotal new chapter(s) found ($failedCount skipped)"
                newChaptersTotal > 0 ->
                    "Updated $updatedCount title(s) • $newChaptersTotal new chapter(s) found"
                failedCount > 0 ->
                    "Checked $updatedCount title(s) • no new chapters ($failedCount skipped)"
                else ->
                    "All $updatedCount remote title(s) are up to date"
            }
            _actionStatus.value = LibraryActionStatus.Result(
                message = message,
                isError = updatedCount == 0 && failedCount > 0 && localNewChapters == 0
            )
        }
    }

    fun dismissImportStatus() {
        _importStatus.value = ImportUiStatus.Idle
    }

    fun dismissActionStatus() {
        _actionStatus.value = LibraryActionStatus.Idle
    }
}
