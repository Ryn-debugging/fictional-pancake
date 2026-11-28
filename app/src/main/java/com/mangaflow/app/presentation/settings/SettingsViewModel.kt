package com.mangaflow.app.presentation.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.core.security.UrlSecurityPolicy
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
import kotlinx.coroutines.withContext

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
    val errorMessage: String? = null,
    val updateCheckPreferences: com.mangaflow.app.domain.model.UpdateCheckPreferences =
        com.mangaflow.app.domain.model.UpdateCheckPreferences(),
    val watchedFolders: List<com.mangaflow.app.domain.model.WatchedFolder> = emptyList(),
    val isCheckingUpdates: Boolean = false
)

/**
 * ViewModel supporting [SettingsScreen] Storage Management, Backup & Restore, Background Updates,
 * and Watched SAF Folders operations.
 */
class SettingsViewModel(
    private val offlineDownloadManager: OfflineDownloadManager,
    private val backupRestoreRepository: BackupRestoreRepository,
    private val readUriTextOverride: ((Uri) -> String)? = null,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val maxBackupBytes: Int = UrlSecurityPolicy.MAX_BACKUP_JSON_BYTES,
    private val themePreferencesRepository: com.mangaflow.app.domain.repository.ThemePreferencesRepository? = null,
    private val watchedFolderRepository: com.mangaflow.app.domain.repository.WatchedFolderRepository? = null,
    private val localImportRepository: com.mangaflow.app.domain.repository.LocalImportRepository? = null,
    private val libraryUpdateScheduler: com.mangaflow.app.data.sync.LibraryUpdateScheduler? = null
) : ViewModel() {

    private val isProcessing = MutableStateFlow(false)
    private val isCheckingUpdates = MutableStateFlow(false)
    private val pendingRestore = MutableStateFlow<PendingBackupRestore?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val updatePrefsFlow = themePreferencesRepository?.updateCheckPreferences
        ?: MutableStateFlow(com.mangaflow.app.domain.model.UpdateCheckPreferences())

    private val watchedFoldersFlow = watchedFolderRepository?.observeWatchedFolders()
        ?.catch { emit(emptyList()) }
        ?: MutableStateFlow(emptyList())

    private val syncStateFlow = combine(
        updatePrefsFlow,
        watchedFoldersFlow,
        isCheckingUpdates
    ) { updatePrefs, folders, checking ->
        Triple(updatePrefs, folders, checking)
    }

    val uiState: StateFlow<SettingsActionUiState> = combine(
        offlineDownloadManager.observeStorageUsage().catch { emit(StorageUsageSummary()) },
        isProcessing,
        pendingRestore,
        statusMessage,
        errorMessage,
        syncStateFlow
    ) { values ->
        val storage = values[0] as StorageUsageSummary
        val busy = values[1] as Boolean
        val pending = values[2] as PendingBackupRestore?
        val status = values[3] as String?
        val err = values[4] as String?
        @Suppress("UNCHECKED_CAST")
        val sync = values[5] as Triple<
            com.mangaflow.app.domain.model.UpdateCheckPreferences,
            List<com.mangaflow.app.domain.model.WatchedFolder>,
            Boolean
            >
        SettingsActionUiState(
            storageUsage = storage,
            isProcessingBackup = busy,
            pendingRestore = pending,
            statusMessage = status,
            errorMessage = err,
            updateCheckPreferences = sync.first,
            watchedFolders = sync.second,
            isCheckingUpdates = sync.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsActionUiState()
    )

    fun setUpdateSchedule(intervalHours: Int, wifiOnly: Boolean) {
        viewModelScope.launch {
            errorMessage.value = null
            themePreferencesRepository?.setUpdateSchedule(intervalHours = intervalHours, wifiOnly = wifiOnly)
            libraryUpdateScheduler?.applySchedule(intervalHours = intervalHours, wifiOnly = wifiOnly)
            statusMessage.value = when (intervalHours) {
                12 -> "Scheduled automatic library checks every 12 hours"
                24 -> "Scheduled automatic library checks every 24 hours"
                else -> "Automatic background update checks turned off"
            }
        }
    }

    fun checkUpdatesNow() {
        if (isCheckingUpdates.value) return
        viewModelScope.launch {
            isCheckingUpdates.value = true
            errorMessage.value = null
            try {
                var syncedNewChapters = 0
                val folders = watchedFolderRepository?.getAllWatchedFolders().orEmpty()
                    .filter { it.isEnabled }
                val importer = localImportRepository
                if (importer != null) {
                    val now = System.currentTimeMillis()
                    for (folder in folders) {
                        when (val res = importer.syncWatchedFolder(Uri.parse(folder.treeUri))) {
                            is AppResult.Success -> {
                                syncedNewChapters += res.data.importedChapterCount
                                watchedFolderRepository?.recordScanResult(
                                    folderId = folder.id,
                                    scannedAtMillis = now,
                                    importedCount = res.data.importedChapterCount,
                                    errorMessage = res.data.warnings.firstOrNull()
                                )
                            }
                            is AppResult.Error -> {
                                watchedFolderRepository?.recordScanResult(
                                    folderId = folder.id,
                                    scannedAtMillis = now,
                                    importedCount = 0,
                                    errorMessage = res.message
                                )
                            }
                        }
                    }
                }
                libraryUpdateScheduler?.triggerImmediateCheck(wifiOnly = false)
                themePreferencesRepository?.recordUpdateCheckResult(
                    checkedAtMillis = System.currentTimeMillis(),
                    newChaptersCount = syncedNewChapters
                )
                statusMessage.value = if (syncedNewChapters > 0) {
                    "Synced $syncedNewChapters new local chapter(s) & queued remote update check."
                } else {
                    "Update check queued; watched folders scanned."
                }
            } finally {
                isCheckingUpdates.value = false
            }
        }
    }

    fun addWatchedFolder(treeUri: Uri, displayName: String? = null) {
        val repo = watchedFolderRepository ?: return
        viewModelScope.launch {
            isCheckingUpdates.value = true
            errorMessage.value = null
            try {
                val resolvedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                    ?: "Watched Folder"
                val folder = repo.addOrUpdateWatchedFolder(
                    treeUri = treeUri.toString(),
                    displayName = resolvedName
                )
                val importer = localImportRepository
                if (importer != null) {
                    val now = System.currentTimeMillis()
                    when (val res = importer.syncWatchedFolder(treeUri)) {
                        is AppResult.Success -> {
                            repo.recordScanResult(
                                folderId = folder.id,
                                scannedAtMillis = now,
                                importedCount = res.data.importedChapterCount,
                                errorMessage = res.data.warnings.firstOrNull()
                            )
                            statusMessage.value =
                                "Watching \"${folder.displayName}\" (${res.data.importedChapterCount} new chapter(s))."
                        }
                        is AppResult.Error -> {
                            repo.recordScanResult(
                                folderId = folder.id,
                                scannedAtMillis = now,
                                importedCount = 0,
                                errorMessage = res.message
                            )
                            errorMessage.value = res.message
                        }
                    }
                } else {
                    statusMessage.value = "Watching \"${folder.displayName}\""
                }
            } finally {
                isCheckingUpdates.value = false
            }
        }
    }

    fun setWatchedFolderEnabled(folderId: Long, enabled: Boolean) {
        viewModelScope.launch {
            watchedFolderRepository?.setWatchedFolderEnabled(folderId, enabled)
        }
    }

    fun syncWatchedFolder(folderId: Long) {
        val repo = watchedFolderRepository ?: return
        val importer = localImportRepository ?: return
        viewModelScope.launch {
            isCheckingUpdates.value = true
            errorMessage.value = null
            try {
                val target = repo.getAllWatchedFolders().firstOrNull { it.id == folderId } ?: return@launch
                val now = System.currentTimeMillis()
                when (val res = importer.syncWatchedFolder(Uri.parse(target.treeUri))) {
                    is AppResult.Success -> {
                        repo.recordScanResult(
                            folderId = target.id,
                            scannedAtMillis = now,
                            importedCount = res.data.importedChapterCount,
                            errorMessage = res.data.warnings.firstOrNull()
                        )
                        statusMessage.value =
                            "Scanned \"${target.displayName}\": ${res.data.importedChapterCount} new chapter(s)."
                    }
                    is AppResult.Error -> {
                        repo.recordScanResult(
                            folderId = target.id,
                            scannedAtMillis = now,
                            importedCount = 0,
                            errorMessage = res.message
                        )
                        errorMessage.value = res.message
                    }
                }
            } finally {
                isCheckingUpdates.value = false
            }
        }
    }

    fun removeWatchedFolder(folderId: Long) {
        viewModelScope.launch {
            watchedFolderRepository?.removeWatchedFolder(folderId)
            statusMessage.value = "Removed watched folder"
        }
    }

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
                        errorMessage.value = friendlyBackupError(res.message)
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
                val rawJson = try {
                    withContext(dispatchers.io) {
                        val content = readUriTextOverride?.invoke(uri) ?: readTextFromUri(context, uri)
                        if (content.toByteArray(StandardCharsets.UTF_8).size > maxBackupBytes) {
                            throw PayloadTooLargeException(
                                message = "Backup file exceeds maximum allowed size (25 MiB)",
                                maxBytes = maxBackupBytes.toLong()
                            )
                        }
                        content
                    }
                } catch (err: Throwable) {
                    errorMessage.value = friendlyBackupError(err.message, err)
                    return@launch
                }

                when (val inspected = backupRestoreRepository.inspectBackupJson(rawJson)) {
                    is AppResult.Error -> {
                        errorMessage.value = friendlyBackupError(inspected.message)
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
                        errorMessage.value = friendlyBackupError(restored.message)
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

    fun clearImageCache() {
        viewModelScope.launch {
            errorMessage.value = null
            when (val res = offlineDownloadManager.clearImageCache()) {
                is AppResult.Success -> {
                    statusMessage.value =
                        "Cleared image cache (${formatStorageBytes(res.data)} freed)."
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
        return when (uri.scheme?.lowercase()) {
            "file" -> {
                if (!UrlSecurityPolicy.isLocalFileUriAllowed(uri, context)) {
                    throw SecurityException("Access to restricted backup file path was blocked")
                }
                val file = uri.path?.let(::File) ?: error("Invalid backup file path")
                FileInputStream(file).use { stream ->
                    BoundedIo.readBoundedUtf8(
                        input = stream,
                        maxBytes = maxBackupBytes,
                        resourceLabel = "Backup file"
                    )
                }
            }
            "content" -> {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BoundedIo.readBoundedUtf8(
                        input = stream,
                        maxBytes = maxBackupBytes,
                        resourceLabel = "Backup file"
                    )
                } ?: error("Unable to open selected backup document")
            }
            else -> throw SecurityException("Unsupported backup URI scheme")
        }
    }

    private fun friendlyBackupError(rawMessage: String?, cause: Throwable? = null): String {
        if (cause is PayloadTooLargeException) {
            return cause.message ?: "Backup file exceeds maximum safe size limit (25 MiB)"
        }
        if (cause is SecurityException) {
            return cause.message ?: "Selected backup file cannot be accessed due to security policy"
        }
        val msg = rawMessage?.trim().orEmpty()
        return if (msg.isEmpty()) {
            "Unable to process the selected backup file"
        } else {
            msg
        }
    }
}
