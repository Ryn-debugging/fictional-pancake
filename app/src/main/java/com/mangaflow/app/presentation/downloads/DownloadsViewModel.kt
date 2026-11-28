package com.mangaflow.app.presentation.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.data.download.DownloadQueueSettings
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.StorageUsageSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DownloadEntryUiModel(
    val download: DownloadItem,
    val mangaTitle: String,
    val chapterTitle: String,
    val sourceName: String
) {
    val progressFraction: Float
        get() = if (download.totalPages > 0) {
            (download.downloadedPages.toFloat() / download.totalPages.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class DownloadsUiState(
    val entries: List<DownloadEntryUiModel> = emptyList(),
    val storageUsage: StorageUsageSummary = StorageUsageSummary(),
    val queueSettings: DownloadQueueSettings = DownloadQueueSettings(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel backing [DownloadsScreen], exposing live download queue progress, per-chapter
 * pause/resume/cancel/retry/delete controls, and offline storage cleanup.
 */
class DownloadsViewModel(
    private val downloadManager: OfflineDownloadManager,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val noticesAndSettings = combine(
        statusMessage,
        errorMessage,
        downloadManager.observeQueueSettings()
    ) { notice, err, settings -> Triple(notice, err, settings) }

    val uiState: StateFlow<UiLoadState<DownloadsUiState>> = combine(
        downloadManager.observeDownloads(),
        downloadManager.observeStorageUsage(),
        mangaRepository.observeLibraryManga(),
        noticesAndSettings
    ) { downloads, storage, libraryManga, noticeBundle ->
        val (notice, err, settings) = noticeBundle
        val mangaById = libraryManga.associateBy { it.id }
        val entries = downloads.map { item ->
            val manga = mangaById[item.mangaId] ?: mangaRepository.getMangaById(item.mangaId)
            val chapter = chapterRepository.getChapterById(item.chapterId)
            DownloadEntryUiModel(
                download = item,
                mangaTitle = manga?.title ?: "Manga #${item.mangaId}",
                chapterTitle = chapter?.title ?: "Chapter #${item.chapterId}",
                sourceName = manga?.sourceName ?: "Authorized Source"
            )
        }
        UiLoadState.Success(
            DownloadsUiState(
                entries = entries,
                storageUsage = storage,
                queueSettings = settings,
                statusMessage = notice,
                errorMessage = err
            )
        ) as UiLoadState<DownloadsUiState>
    }.catch { error ->
        emit(UiLoadState.Error(error.message ?: "Unable to load downloads"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiLoadState.Loading
    )

    fun pauseDownload(chapterId: Long) {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.pauseDownload(chapterId)) {
                is AppResult.Success -> statusMessage.value = "Download paused"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun resumeDownload(chapterId: Long) {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.resumeDownload(chapterId)) {
                is AppResult.Success -> statusMessage.value = "Resuming download"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun cancelDownload(chapterId: Long) {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.cancelDownload(chapterId)) {
                is AppResult.Success -> statusMessage.value = "Download canceled"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun retryDownload(chapterId: Long) {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.retryDownload(chapterId)) {
                is AppResult.Success -> statusMessage.value = "Retrying download"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun deleteDownloadedChapter(chapterId: Long) {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.deleteDownloadedChapter(chapterId)) {
                is AppResult.Success -> statusMessage.value = "Removed offline chapter files"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun pauseAll() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.pauseAll()) {
                is AppResult.Success -> statusMessage.value = "Paused ${res.data} download(s)"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun resumeAll() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.resumeAll()) {
                is AppResult.Success -> statusMessage.value = "Resumed ${res.data} download(s)"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun cancelAll() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.cancelAll()) {
                is AppResult.Success -> statusMessage.value = "Canceled ${res.data} download(s)"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun setMaxConcurrent(value: Int) {
        viewModelScope.launch { downloadManager.setMaxConcurrent(value) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { downloadManager.setWifiOnly(enabled) }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.clearThumbnailCache()) {
                is AppResult.Success -> statusMessage.value = "Cleared thumbnail cache"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = downloadManager.deleteAllDownloads()) {
                is AppResult.Success -> statusMessage.value = "Deleted all offline downloads"
                is AppResult.Error -> errorMessage.value = res.message
            }
        }
    }

    fun dismissBanner() {
        statusMessage.value = null
        errorMessage.value = null
    }
}
