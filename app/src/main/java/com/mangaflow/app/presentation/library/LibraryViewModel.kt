package com.mangaflow.app.presentation.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ImportSummary
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
 * Reactive ViewModel streaming library items and categories from Room and orchestrating
 * SAF document & folder imports via [LocalImportRepository].
 */
class LibraryViewModel(
    mangaRepository: MangaRepository,
    categoryRepository: CategoryRepository,
    private val localImportRepository: LocalImportRepository? = null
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

    private val _importStatus = MutableStateFlow<ImportUiStatus>(ImportUiStatus.Idle)
    val importStatus: StateFlow<ImportUiStatus> = _importStatus.asStateFlow()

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

    private val categoryRepo: CategoryRepository = categoryRepository

    fun createCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            categoryRepo.createCategory(trimmed)
        }
    }

    fun deleteCategory(categoryId: Long) {
        viewModelScope.launch {
            categoryRepo.deleteCategory(categoryId)
        }
    }

    fun dismissImportStatus() {
        _importStatus.value = ImportUiStatus.Idle
    }
}
