package com.mangaflow.app.presentation.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.domain.backup.BackupPreview
import com.mangaflow.app.domain.backup.BackupRestoreRepository
import com.mangaflow.app.domain.backup.BackupSummary
import com.mangaflow.app.domain.backup.RestoreSummary
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.StorageUsageSummary
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingBackupRestore(
    val uri: Uri,
    val rawJson: String,
    val preview: BackupPreview
)

data class SettingsActionUiState(
    val storageUsage: StorageUsageSummary = StorageUsageSummary(),
    val isProcessingBackup: Boolean = false,
    val pendingRestore: PendingBackupRestore? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel supporting [SettingsScreen] Storage Management and Backup & Restore operations
 * with explicit user confirmation before applying any restore.
 */
class SettingsViewModel(
    private val offlineDownloadManager: OfflineDownloadManager,
    private val backupRestoreRepository: BackupRestoreRepository,
    private val readUriTextOverride: ((Uri) -> String)? = null
) : ViewModel() {

    private val isProcessing = MutableStateFlow(false)
    private val pendingRestore = MutableStateFlow<PendingBackupRestore?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsActionUiState> = combine(
        offlineDownloadManager.observeStorageUsage().catch { emit(StorageUsageSummary()) },
        isProcessing,
        pendingRestore,
        statusMessage,
        errorMessage
    ) { storage, busy, pending, status, err ->
        SettingsActionUiState(
            storageUsage = storage,
            isProcessingBackup = busy,
            pendingRestore = pending,
            statusMessage = status,
            errorMessage = err
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsActionUiState()
    )

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            isProcessing.value = true
            errorMessage.value = null
            try {
                when (val res = backupRestoreRepository.exportBackupToUri(uri)) {
                    is AppResult.Success -> {
                        val s: BackupSummary = res.data
                        statusMessage.value =
                            "Exported ${s.mangaCount} manga, ${s.chapterCount} chapters, ${s.progressRecordCount} progress entries (${formatStorageBytes(s.bytesWritten)})."
                    }
                    is AppResult.Error -> {
                        errorMessage.value = res.message
                    }
                }
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun inspectBackupFileForRestore(context: android.content.Context, uri: Uri) {
        viewModelScope.launch {
            isProcessing.value = true
            errorMessage.value = null
            try {
                val rawJson = runCatching {
                    readUriTextOverride?.invoke(uri) ?: readTextFromUri(context, uri)
                }.getOrElse { err ->
                    errorMessage.value = err.message ?: "Unable to read selected backup file"
                    return@launch
                }

                when (val inspected = backupRestoreRepository.inspectBackupJson(rawJson)) {
                    is AppResult.Error -> {
                        errorMessage.value = inspected.message
                    }
                    is AppResult.Success -> {
                        pendingRestore.value = PendingBackupRestore(
                            uri = uri,
                            rawJson = rawJson,
                            preview = inspected.data
                        )
                    }
                }
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun confirmPendingRestore() {
        val pending = pendingRestore.value ?: return
        viewModelScope.launch {
            isProcessing.value = true
            errorMessage.value = null
            try {
                when (val restored = backupRestoreRepository.importBackupJson(pending.rawJson)) {
                    is AppResult.Error -> {
                        errorMessage.value = restored.message
                    }
                    is AppResult.Success -> {
                        val s: RestoreSummary = restored.data
                        statusMessage.value =
                            "Restored cleanly (non-destructive merge): ${s.mangaMerged} manga, ${s.chaptersMerged} chapters, ${s.progressRecordsMerged} progress items."
                    }
                }
            } finally {
                pendingRestore.value = null
                isProcessing.value = false
            }
        }
    }

    fun cancelPendingRestore() {
        pendingRestore.value = null
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = offlineDownloadManager.clearThumbnailCache()) {
                is AppResult.Success -> {
                    statusMessage.value =
                        "Cleared thumbnail cache (${formatStorageBytes(res.data)} freed)."
                }
                is AppResult.Error -> {
                    errorMessage.value = res.message
                }
            }
        }
    }

    fun dismissBanner() {
        statusMessage.value = null
        errorMessage.value = null
    }

    private fun readTextFromUri(context: android.content.Context, uri: Uri): String {
        return if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: error("Invalid file URI")
            FileInputStream(file).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } else {
            context.contentResolver.openInputStream(uri)?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }
                ?: error("Unable to open backup document")
        }
    }
}
