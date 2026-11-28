package com.mangaflow.app.domain.backup

import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import kotlinx.serialization.Serializable

enum class BackupMergeStrategy {
    NON_DESTRUCTIVE_MERGE
}

@Serializable
data class MangaFlowBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appName: String = EXPECTED_APP_NAME,
    val exportedAtMillis: Long,
    val sources: List<BackupSourceRecord> = emptyList(),
    val categories: List<BackupCategoryRecord> = emptyList(),
    val manga: List<BackupMangaRecord> = emptyList(),
    val readingProgress: List<BackupReadingProgressRecord> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val themeMode: String = "DARK",
    val readerPreferences: BackupReaderPreferencesRecord = BackupReaderPreferencesRecord(),
    val libraryPreferences: BackupLibraryPreferencesRecord = BackupLibraryPreferencesRecord(),
    val updateCheckPreferences: BackupUpdateCheckPreferencesRecord = BackupUpdateCheckPreferencesRecord(),
    val watchedFolders: List<BackupWatchedFolderRecord> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        const val EXPECTED_APP_NAME: String = "MangaFlow"
    }
}

@Serializable
data class BackupSourceRecord(
    val sourceId: String,
    val name: String,
    val kind: String,
    val languageCode: String = "multi",
    val baseUrl: String? = null,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val connectorType: String = "AUTHORIZED_JSON",
    val allowLocalCleartextHttp: Boolean = false,
    val timeoutMillis: Long = 10_000L,
    val maxPageSize: Int = 20,
    val connectorConfigJson: String? = null,
    val useWebViewCookies: Boolean = false,
    val isArchived: Boolean = false
)

@Serializable
data class BackupCategoryRecord(
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L
)

@Serializable
data class BackupChapterRecord(
    val sourceChapterKey: String,
    val chapterNumber: Double,
    val title: String,
    val sourceUri: String,
    val sourceFormat: String = "CBZ",
    val pageCount: Int = 0,
    val dateAdded: Long = 0L
)

@Serializable
data class BackupMangaRecord(
    val sourceId: String,
    val sourceMangaKey: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val status: String = "PLAN_TO_READ",
    val isFavorite: Boolean = false,
    val inLibrary: Boolean = true,
    val formatLabel: String = "CBZ",
    val coverPaletteIndex: Int = 0,
    val coverUri: String? = null,
    val publicUri: String? = null,
    val dateAdded: Long = 0L,
    val updatedAt: Long = 0L,
    val categoryNames: List<String> = emptyList(),
    val chapters: List<BackupChapterRecord> = emptyList()
)

@Serializable
data class BackupReadingProgressRecord(
    val sourceId: String,
    val sourceMangaKey: String,
    val sourceChapterKey: String,
    val currentPage: Int,
    val totalPages: Int,
    val scrollOffset: Int = 0,
    val isCompleted: Boolean = false,
    val lastReadAt: Long = 0L
)

@Serializable
data class BackupReaderPreferencesRecord(
    val defaultMode: String = "VERTICAL_SCROLL",
    val readingDirection: String = "RIGHT_TO_LEFT",
    val background: String = "OBSIDIAN",
    val scaleType: String = "FIT_SCREEN",
    val fullscreenByDefault: Boolean = false,
    val keepScreenOn: Boolean = true,
    val screenDimLevel: Float = 0f,
    val volumeKeysNavigation: Boolean = false,
    val preloadPages: Int = 2,
    val webtoonGapless: Boolean = false,
    val doublePageCoverOffset: Boolean = true
)

@Serializable
data class BackupLibraryPreferencesRecord(
    val layoutMode: String = "GRID",
    val sortOption: String = "LAST_READ",
    val chapterSortAscending: Boolean = true
)

@Serializable
data class BackupUpdateCheckPreferencesRecord(
    val intervalHours: Int = 0,
    val wifiOnly: Boolean = true
)

@Serializable
data class BackupWatchedFolderRecord(
    val treeUri: String,
    val displayName: String,
    val isEnabled: Boolean = true
)

data class BackupPreview(
    val schemaVersion: Int,
    val exportedAtMillis: Long,
    val sourceCount: Int,
    val categoryCount: Int,
    val mangaCount: Int,
    val chapterCount: Int,
    val progressRecordCount: Int,
    val searchHistoryCount: Int
)

data class BackupSummary(
    val exportedAtMillis: Long,
    val sourceCount: Int,
    val categoryCount: Int,
    val mangaCount: Int,
    val chapterCount: Int,
    val progressRecordCount: Int,
    val bytesWritten: Long
)

data class RestoreSummary(
    val sourcesRestored: Int,
    val categoriesMerged: Int,
    val mangaMerged: Int,
    val chaptersMerged: Int,
    val progressRecordsMerged: Int,
    val searchHistoryMerged: Int,
    val preferencesRestored: Boolean
)

/**
 * Contract for exporting, validating/inspecting, and non-destructively restoring MangaFlow backups.
 */
interface BackupRestoreRepository {
    suspend fun exportBackupJson(): AppResult<String>
    suspend fun exportBackupToUri(uri: Uri): AppResult<BackupSummary>
    suspend fun inspectBackupJson(rawJson: String): AppResult<BackupPreview>
    suspend fun importBackupJson(
        rawJson: String,
        mergeStrategy: BackupMergeStrategy = BackupMergeStrategy.NON_DESTRUCTIVE_MERGE
    ): AppResult<RestoreSummary>

    suspend fun importBackupFromUri(
        uri: Uri,
        mergeStrategy: BackupMergeStrategy = BackupMergeStrategy.NON_DESTRUCTIVE_MERGE
    ): AppResult<RestoreSummary>
}
