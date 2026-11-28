package com.mangaflow.app.presentation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Selects the best target chapter for the primary Continue / Start Reading CTA:
 * 1. An active or earliest in-progress chapter (`currentPage > 0 && !isCompleted`)
 * 2. The first unread chapter in ascending order (`!isCompleted`)
 * 3. The latest chapter if every chapter is completed.
 */
fun resolveContinueReadingChapter(
    chapters: List<ChapterItem>,
    activeChapterId: Long? = null
): ChapterItem? {
    if (chapters.isEmpty()) return null
    val ascending = chapters.sortedWith(
        compareBy<ChapterItem> { it.chapterNumber }.thenBy { it.id }
    )
    val inProgress = ascending.filter { it.currentPage > 0 && !it.isCompleted }
    val activeInProgress = activeChapterId?.let { targetId ->
        inProgress.firstOrNull { it.id == targetId }
    }
    if (activeInProgress != null) return activeInProgress
    if (inProgress.isNotEmpty()) return inProgress.first()

    val firstUnread = ascending.firstOrNull { !it.isCompleted }
    if (firstUnread != null) return firstUnread

    return ascending.lastOrNull()
}

private data class DetailUiFeedbackSnapshot(
    val isRefreshing: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null
)

/**
 * ViewModel providing reactive manga metadata & chapter list observation plus persistent
 * Favorite, [ReadingStatus], library membership, category assignment, offline chapter
 * downloads, chapter read/unread batch mutations, remote source refresh, and safe deletion.
 */
class MangaDetailViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository? = null,
    private val offlineDownloadManager: OfflineDownloadManager? = null,
    private val readingProgressRepository: ReadingProgressRepository? = null,
    private val sourceEngine: MangaSourceEngine? = null,
    private val themePreferencesRepository: ThemePreferencesRepository? = null
) : ViewModel() {

    private val feedbackState = MutableStateFlow(DetailUiFeedbackSnapshot())
    private val fallbackChapterSortAscending = MutableStateFlow(true)

    fun observeDetail(mangaId: Long): Flow<UiLoadState<MangaDetailUiModel>?> {
        val allCategoriesFlow = (categoryRepository?.observeCategories() ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
        val assignedCategoriesFlow = (categoryRepository?.observeCategoriesForManga(mangaId) ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
        val downloadsFlow = (offlineDownloadManager?.observeDownloadsForManga(mangaId) ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
        val sortAscFlow = themePreferencesRepository?.libraryPreferences
            ?.let { prefsFlow ->
                combine(prefsFlow, flowOf(Unit)) { prefs, _ -> prefs.chapterSortAscending }
            } ?: fallbackChapterSortAscending

        val coreFlow = combine(
            mangaRepository.observeMangaById(mangaId),
            chapterRepository.observeChaptersForManga(mangaId),
            allCategoriesFlow,
            assignedCategoriesFlow,
            downloadsFlow
        ) { manga, chapters, allCategories, assignedCategories, downloads ->
            manga?.let {
                MangaDetailUiModel(
                    manga = it,
                    chapters = chapters,
                    availableCategories = allCategories,
                    assignedCategoryIds = assignedCategories.map { cat -> cat.id }.toSet(),
                    chapterDownloads = downloads.associateBy { dl -> dl.chapterId }
                )
            }
        }

        return combine(coreFlow, sortAscFlow, feedbackState) { model, sortAsc, feedback ->
            model?.let {
                UiLoadState.Success(
                    it.copy(
                        chapterSortAscending = sortAsc,
                        isRefreshing = feedback.isRefreshing,
                        actionMessage = feedback.actionMessage,
                        actionError = feedback.actionError
                    )
                ) as UiLoadState<MangaDetailUiModel>
            }
        }.catch { error ->
            emit(UiLoadState.Error(error.message ?: "Unable to load manga details"))
        }
    }

    fun setFavorite(mangaId: Long, isFavorite: Boolean) {
        viewModelScope.launch {
            mangaRepository.setFavorite(mangaId = mangaId, isFavorite = isFavorite)
        }
    }

    fun setInLibrary(mangaId: Long, inLibrary: Boolean) {
        viewModelScope.launch {
            mangaRepository.setInLibrary(mangaId = mangaId, inLibrary = inLibrary)
        }
    }

    fun updateReadingStatus(mangaId: Long, status: ReadingStatus) {
        viewModelScope.launch {
            mangaRepository.updateReadingStatus(mangaId = mangaId, status = status)
        }
    }

    fun setCategoriesForManga(mangaId: Long, categoryIds: Set<Long>) {
        val repo = categoryRepository ?: return
        viewModelScope.launch {
            repo.setCategoriesForManga(mangaId = mangaId, categoryIds = categoryIds)
        }
    }

    fun createAndAssignCategory(mangaId: Long, name: String, currentCategoryIds: Set<Long>) {
        val repo = categoryRepository ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = repo.createCategory(trimmed)
            repo.setCategoriesForManga(mangaId, currentCategoryIds + newId)
        }
    }

    fun setChapterSortAscending(ascending: Boolean) {
        fallbackChapterSortAscending.value = ascending
        val repo = themePreferencesRepository ?: return
        viewModelScope.launch {
            repo.setChapterSortAscending(ascending)
        }
    }

    fun refreshFromSource(mangaId: Long) {
        val engine = sourceEngine ?: run {
            feedbackState.update {
                it.copy(actionError = "Remote source engine is not available", actionMessage = null)
            }
            return
        }
        viewModelScope.launch {
            val manga = mangaRepository.getMangaById(mangaId) ?: return@launch
            if (manga.sourceId == MangaSource.LOCAL_SOURCE_ID || manga.sourceMangaKey.isBlank()) {
                feedbackState.update {
                    it.copy(
                        actionMessage = "Local archive chapters are already synced from storage",
                        actionError = null
                    )
                }
                return@launch
            }

            feedbackState.update {
                it.copy(isRefreshing = true, actionMessage = null, actionError = null)
            }
            try {
                val beforeCount = runCatching {
                    chapterRepository.observeChaptersForManga(mangaId).first().size
                }.getOrDefault(manga.totalChapters)

                when (
                    val res = engine.fetchAndCacheMangaDetails(
                        sourceId = manga.sourceId,
                        sourceMangaKey = manga.sourceMangaKey,
                        addToLibrary = manga.inLibrary
                    )
                ) {
                    is AppResult.Success -> {
                        val afterCount = runCatching {
                            chapterRepository.observeChaptersForManga(mangaId).first().size
                        }.getOrDefault(res.data.chapters.size)
                        val added = (afterCount - beforeCount).coerceAtLeast(0)
                        val msg = if (added > 0) {
                            "Refreshed • $added new chapter${if (added == 1) "" else "s"} added"
                        } else {
                            "Metadata & chapters up to date"
                        }
                        feedbackState.update {
                            it.copy(isRefreshing = false, actionMessage = msg, actionError = null)
                        }
                    }
                    is AppResult.Error -> {
                        feedbackState.update {
                            it.copy(isRefreshing = false, actionMessage = null, actionError = res.message)
                        }
                    }
                }
            } catch (t: Throwable) {
                feedbackState.update {
                    it.copy(
                        isRefreshing = false,
                        actionMessage = null,
                        actionError = t.message ?: "Failed to refresh source metadata"
                    )
                }
            }
        }
    }

    fun setChapterCompleted(mangaId: Long, chapter: ChapterItem, completed: Boolean) {
        val repo = readingProgressRepository ?: return
        viewModelScope.launch {
            repo.markChapterCompleted(
                mangaId = mangaId,
                chapterId = chapter.id,
                totalPages = chapter.totalPages,
                completed = completed
            )
        }
    }

    fun setChaptersCompleted(mangaId: Long, chapters: List<ChapterItem>, completed: Boolean) {
        val repo = readingProgressRepository ?: return
        if (chapters.isEmpty()) return
        viewModelScope.launch {
            repo.markChaptersCompleted(
                mangaId = mangaId,
                chapterTotals = chapters.associate { it.id to it.totalPages },
                completed = completed
            )
            feedbackState.update {
                it.copy(
                    actionMessage = if (completed) {
                        "Marked ${chapters.size} chapter(s) as read"
                    } else {
                        "Marked ${chapters.size} chapter(s) as unread"
                    },
                    actionError = null
                )
            }
        }
    }

    fun markPreviousChaptersRead(
        mangaId: Long,
        targetChapter: ChapterItem,
        allChapters: List<ChapterItem>
    ) {
        val ascending = allChapters.sortedWith(
            compareBy<ChapterItem> { it.chapterNumber }.thenBy { it.id }
        )
        val idx = ascending.indexOfFirst { it.id == targetChapter.id }
        if (idx <= 0) return
        val previous = ascending.subList(0, idx)
        setChaptersCompleted(mangaId = mangaId, chapters = previous, completed = true)
    }

    fun downloadChapter(mangaId: Long, chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.enqueueChapterDownload(mangaId = mangaId, chapterId = chapterId)
        }
    }

    fun downloadChapters(mangaId: Long, chapterIds: List<Long>) {
        val manager = offlineDownloadManager ?: return
        if (chapterIds.isEmpty()) return
        viewModelScope.launch {
            var queued = 0
            chapterIds.forEach { chId ->
                if (manager.enqueueChapterDownload(mangaId = mangaId, chapterId = chId) is AppResult.Success) {
                    queued++
                }
            }
            if (queued > 0) {
                feedbackState.update {
                    it.copy(actionMessage = "Queued $queued chapter(s) for offline download", actionError = null)
                }
            }
        }
    }

    fun downloadUnreadChapters(
        mangaId: Long,
        chapters: List<ChapterItem>,
        downloads: Map<Long, DownloadItem>
    ) {
        val manager = offlineDownloadManager ?: return
        val toQueue = chapters.filter { chapter ->
            val status = downloads[chapter.id]?.status
            !chapter.isCompleted &&
                status != DownloadStatus.COMPLETED &&
                status != DownloadStatus.DOWNLOADING &&
                status != DownloadStatus.QUEUED
        }
        if (toQueue.isEmpty()) {
            feedbackState.update {
                it.copy(actionMessage = "No unread chapters left to download", actionError = null)
            }
            return
        }
        viewModelScope.launch {
            var queued = 0
            toQueue.forEach { chapter ->
                if (manager.enqueueChapterDownload(mangaId = mangaId, chapterId = chapter.id) is AppResult.Success) {
                    queued++
                }
            }
            feedbackState.update {
                it.copy(actionMessage = "Queued $queued unread chapter(s) for download", actionError = null)
            }
        }
    }

    fun pauseChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.pauseDownload(chapterId)
        }
    }

    fun resumeChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.resumeDownload(chapterId)
        }
    }

    fun retryChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.retryDownload(chapterId)
        }
    }

    fun deleteChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.deleteDownloadedChapter(chapterId)
        }
    }

    fun deleteDownloadedChapters(chapterIds: List<Long>) {
        val manager = offlineDownloadManager ?: return
        if (chapterIds.isEmpty()) return
        viewModelScope.launch {
            chapterIds.forEach { chId ->
                manager.deleteDownloadedChapter(chId)
            }
            feedbackState.update {
                it.copy(actionMessage = "Removed ${chapterIds.size} offline download(s)", actionError = null)
            }
        }
    }

    fun deleteAllDownloadsForManga(mangaId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.purgeMangaDownloads(mangaId = mangaId, coverUri = null)
            feedbackState.update {
                it.copy(actionMessage = "Removed all offline chapter downloads for this title", actionError = null)
            }
        }
    }

    fun removeFromLibrary(mangaId: Long) {
        viewModelScope.launch {
            mangaRepository.setInLibrary(mangaId = mangaId, inLibrary = false)
            feedbackState.update {
                it.copy(actionMessage = "Removed from Library (offline data kept)", actionError = null)
            }
        }
    }

    fun deleteMangaPermanently(
        mangaId: Long,
        coverUri: String? = null,
        onDeleted: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            offlineDownloadManager?.purgeMangaDownloads(mangaId = mangaId, coverUri = coverUri)
            mangaRepository.deleteManga(mangaId)
            onDeleted?.invoke()
        }
    }

    fun dismissActionFeedback() {
        feedbackState.update { it.copy(actionMessage = null, actionError = null) }
    }
}
