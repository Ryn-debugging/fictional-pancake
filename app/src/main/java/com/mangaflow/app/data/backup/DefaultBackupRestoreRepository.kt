package com.mangaflow.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.local.database.entity.ChapterEntity
import com.mangaflow.app.data.local.database.entity.MangaEntity
import com.mangaflow.app.data.local.database.entity.MangaSourceEntity
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity
import com.mangaflow.app.domain.backup.BackupCategoryRecord
import com.mangaflow.app.domain.backup.BackupChapterRecord
import com.mangaflow.app.domain.backup.BackupLibraryPreferencesRecord
import com.mangaflow.app.domain.backup.BackupMangaRecord
import com.mangaflow.app.domain.backup.BackupMergeStrategy
import com.mangaflow.app.domain.backup.BackupPreview
import com.mangaflow.app.domain.backup.BackupReaderPreferencesRecord
import com.mangaflow.app.domain.backup.BackupReadingProgressRecord
import com.mangaflow.app.domain.backup.BackupRestoreRepository
import com.mangaflow.app.domain.backup.BackupSourceRecord
import com.mangaflow.app.domain.backup.BackupSummary
import com.mangaflow.app.domain.backup.MangaFlowBackupPayload
import com.mangaflow.app.domain.backup.RestoreSummary
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.SearchHistoryRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Default Room + JSON implementation of [BackupRestoreRepository].
 * Validates backup structure, size limits (`25 MiB`), URI safety, and `schemaVersion` BEFORE
 * mutating Room, and executes [BackupMergeStrategy.NON_DESTRUCTIVE_MERGE] inside a single Room
 * transaction so existing user titles, favorites, categories, and reading progress are preserved.
 */
class DefaultBackupRestoreRepository(
    private val context: Context,
    private val database: MangaFlowDatabase,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val dispatchers: DispatcherProvider,
    private val downloadsRootDir: File = File(context.filesDir, "downloads"),
    private val thumbnailsRootDir: File = File(context.filesDir, "thumbnails"),
    private val maxBackupBytes: Int = UrlSecurityPolicy.MAX_BACKUP_JSON_BYTES,
    private val onSourcesRestored: (suspend () -> Unit)? = null,
    private val watchedFolderDao: com.mangaflow.app.data.local.database.dao.WatchedFolderDao? = null
) : BackupRestoreRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    override suspend fun exportBackupJson(): AppResult<String> = withContext(dispatchers.io) {
        runCatching {
            val payload = buildBackupPayload()
            json.encodeToString(payload)
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { err ->
                AppResult.Error(err.message ?: "Failed to serialize backup payload", err)
            }
        )
    }

    override suspend fun exportBackupToUri(uri: Uri): AppResult<BackupSummary> =
        withContext(dispatchers.io) {
            val payload = try {
                buildBackupPayload()
            } catch (t: Throwable) {
                return@withContext AppResult.Error(
                    t.message ?: "Failed to assemble backup payload",
                    t
                )
            }
            val encoded = try {
                json.encodeToString(payload)
            } catch (t: Throwable) {
                return@withContext AppResult.Error(
                    t.message ?: "Failed to encode backup JSON",
                    t
                )
            }
            val bytes = encoded.toByteArray(StandardCharsets.UTF_8)
            val writeResult = writeUriBytes(uri, bytes)
            if (writeResult.isFailure) {
                val err = writeResult.exceptionOrNull()
                return@withContext AppResult.Error(
                    err?.message ?: "Unable to write backup file to destination URI",
                    err
                )
            }

            AppResult.Success(
                BackupSummary(
                    exportedAtMillis = payload.exportedAtMillis,
                    sourceCount = payload.sources.size,
                    categoryCount = payload.categories.size,
                    mangaCount = payload.manga.size,
                    chapterCount = payload.manga.sumOf { it.chapters.size },
                    progressRecordCount = payload.readingProgress.size,
                    bytesWritten = bytes.size.toLong()
                )
            )
        }

    override suspend fun inspectBackupJson(rawJson: String): AppResult<BackupPreview> =
        withContext(dispatchers.io) {
            when (val parsed = parseAndValidateBackup(rawJson)) {
                is AppResult.Error -> parsed
                is AppResult.Success -> {
                    val payload = parsed.data
                    AppResult.Success(
                        BackupPreview(
                            schemaVersion = payload.schemaVersion,
                            exportedAtMillis = payload.exportedAtMillis,
                            sourceCount = payload.sources.size,
                            categoryCount = payload.categories.size,
                            mangaCount = payload.manga.size,
                            chapterCount = payload.manga.sumOf { it.chapters.size },
                            progressRecordCount = payload.readingProgress.size,
                            searchHistoryCount = payload.searchHistory.size
                        )
                    )
                }
            }
        }

    override suspend fun importBackupJson(
        rawJson: String,
        mergeStrategy: BackupMergeStrategy
    ): AppResult<RestoreSummary> = withContext(dispatchers.io) {
        val payload = when (val parsed = parseAndValidateBackup(rawJson)) {
            is AppResult.Error -> return@withContext parsed
            is AppResult.Success -> parsed.data
        }

        val sourceDao = database.mangaSourceDao()
        val categoryDao = database.categoryDao()
        val mangaDao = database.mangaDao()
        val chapterDao = database.chapterDao()
        val progressDao = database.readingProgressDao()

        var sourcesRestored = 0
        var categoriesMerged = 0
        var mangaMerged = 0
        var chaptersMerged = 0
        var progressRecordsMerged = 0

        try {
            database.withTransaction {
                if (sourceDao.getById(MangaSource.LOCAL_SOURCE_ID) == null) {
                    sourceDao.insertIgnore(
                        MangaSourceEntity(
                            sourceId = MangaSource.LOCAL_SOURCE_ID,
                            name = "Local Storage",
                            kind = SourceKind.LOCAL,
                            languageCode = "multi",
                            baseUrl = null,
                            isEnabled = true,
                            sortOrder = 0,
                            createdAt = 0L
                        )
                    )
                }
                for (src in payload.sources) {
                    val sourceId = src.sourceId.trim()
                    if (sourceId.isEmpty()) continue
                    val existing = sourceDao.getById(sourceId)
                    if (existing == null) {
                        val resolvedKind = enumOrDefault(src.kind, SourceKind.AUTHORIZED_REMOTE)
                        val safeBaseUrl = if (resolvedKind == SourceKind.LOCAL) {
                            null
                        } else {
                            UrlSecurityPolicy.sanitizeBackupRemoteBaseUrl(src.baseUrl)
                        }
                        val resolvedConnectorType = if (resolvedKind == SourceKind.LOCAL) {
                            "LOCAL"
                        } else {
                            src.connectorType.trim().ifBlank { "AUTHORIZED_JSON" }
                        }
                        val isHttpRestored = safeBaseUrl?.startsWith("http://", ignoreCase = true) == true
                        val safeConnectorConfig = src.connectorConfigJson
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && it.length <= 16_384 }
                        sourceDao.saveSource(
                            MangaSourceEntity(
                                sourceId = sourceId,
                                name = src.name.ifBlank { sourceId },
                                kind = resolvedKind,
                                languageCode = src.languageCode.ifBlank { "multi" },
                                baseUrl = safeBaseUrl,
                                isEnabled = src.isEnabled,
                                sortOrder = src.sortOrder,
                                createdAt = src.createdAt,
                                connectorType = resolvedConnectorType,
                                allowLocalCleartextHttp = src.allowLocalCleartextHttp || isHttpRestored,
                                timeoutMillis = src.timeoutMillis.coerceIn(1_000L, 60_000L),
                                maxPageSize = src.maxPageSize.coerceIn(1, 100),
                                connectorConfigJson = safeConnectorConfig,
                                useWebViewCookies = src.useWebViewCookies && (resolvedKind != SourceKind.LOCAL),
                                isArchived = src.isArchived
                            )
                        )
                        sourcesRestored++
                    }
                }

                // 2. Merge categories non-destructively (case-insensitive name deduplication)
                val categoryIdsByLowerName = mutableMapOf<String, Long>()
                categoryDao.getAllCategories().forEach { existingCat ->
                    categoryIdsByLowerName[existingCat.name.trim().lowercase()] = existingCat.id
                }
                for (cat in payload.categories) {
                    val trimmed = cat.name.trim()
                    if (trimmed.isEmpty()) continue
                    val key = trimmed.lowercase()
                    if (key !in categoryIdsByLowerName) {
                        val id = categoryDao.createOrGetCategory(
                            name = trimmed,
                            sortOrder = cat.sortOrder,
                            createdAt = cat.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                        categoryIdsByLowerName[key] = id
                        categoriesMerged++
                    }
                }

                // 3. Merge manga + chapters + category assignments non-destructively
                val mangaIdByCompositeKey = mutableMapOf<Pair<String, String>, Long>()
                val chapterIdByCompositeKey = mutableMapOf<Triple<String, String, String>, Long>()
                val chapterTotalPagesByKey = mutableMapOf<Triple<String, String, String>, Int>()

                // Index existing manga & chapters so progress can attach to existing items too
                mangaDao.getAllEntities().forEach { m ->
                    val mKey = m.sourceId to m.sourceMangaKey
                    mangaIdByCompositeKey[mKey] = m.id
                    chapterDao.getEntitiesForManga(m.id).forEach { ch ->
                        val cKey = Triple(m.sourceId, m.sourceMangaKey, ch.sourceChapterKey)
                        chapterIdByCompositeKey[cKey] = ch.id
                        chapterTotalPagesByKey[cKey] = ch.pageCount
                    }
                }

                val now = System.currentTimeMillis()
                for (backupManga in payload.manga) {
                    val srcId = backupManga.sourceId.trim().ifBlank { MangaSource.LOCAL_SOURCE_ID }
                    val srcMangaKey = backupManga.sourceMangaKey.trim()
                    if (srcMangaKey.isEmpty()) continue

                    // Auto-register source if referenced directly by a manga record
                    val resolvedSource = sourceDao.getById(srcId) ?: run {
                        val createdSource = MangaSourceEntity(
                            sourceId = srcId,
                            name = srcId,
                            kind = if (srcId == MangaSource.LOCAL_SOURCE_ID) {
                                SourceKind.LOCAL
                            } else {
                                SourceKind.AUTHORIZED_REMOTE
                            },
                            languageCode = "multi",
                            baseUrl = null,
                            isEnabled = true,
                            sortOrder = 10,
                            createdAt = now
                        )
                        sourceDao.saveSource(createdSource)
                        sourcesRestored++
                        createdSource
                    }
                    val isRemoteSource = resolvedSource.kind != SourceKind.LOCAL

                    val safeCoverUri = UrlSecurityPolicy.sanitizeBackupAssetUri(
                        rawUri = backupManga.coverUri,
                        isRemoteSource = isRemoteSource,
                        isRemoteChapter = false,
                        context = context,
                        downloadsRootDir = downloadsRootDir,
                        thumbnailsRootDir = thumbnailsRootDir
                    )
                    val safePublicUri = UrlSecurityPolicy.sanitizeBackupAssetUri(
                        rawUri = backupManga.publicUri,
                        isRemoteSource = isRemoteSource,
                        isRemoteChapter = false,
                        context = context,
                        downloadsRootDir = downloadsRootDir,
                        thumbnailsRootDir = thumbnailsRootDir
                    )

                    val existingManga = mangaDao.getEntityBySourceKey(srcId, srcMangaKey)
                    val backupStatus = enumOrDefault(backupManga.status, ReadingStatus.PLAN_TO_READ)
                    val mangaId = if (existingManga == null) {
                        mangaDao.upsertBySourceKey(
                            MangaEntity(
                                sourceId = srcId,
                                sourceMangaKey = srcMangaKey,
                                title = backupManga.title.ifBlank { srcMangaKey },
                                author = backupManga.author,
                                description = backupManga.description,
                                coverUri = safeCoverUri,
                                publicUri = safePublicUri,
                                formatLabel = backupManga.formatLabel.ifBlank { "CBZ" },
                                coverPaletteIndex = backupManga.coverPaletteIndex,
                                inLibrary = backupManga.inLibrary,
                                readingStatus = backupStatus,
                                isFavorite = backupManga.isFavorite,
                                dateAdded = backupManga.dateAdded.takeIf { it > 0L } ?: now,
                                updatedAt = backupManga.updatedAt.takeIf { it > 0L } ?: now
                            )
                        )
                    } else {
                        // Non-destructive merge: preserve existing user flags/metadata, union inLibrary/isFavorite
                        val mergedStatus = mergeReadingStatus(existingManga.readingStatus, backupStatus)
                        mangaDao.upsertBySourceKey(
                            existingManga.copy(
                                title = existingManga.title.ifBlank { backupManga.title },
                                author = existingManga.author.ifBlank { backupManga.author },
                                description = existingManga.description.ifBlank { backupManga.description },
                                coverUri = existingManga.coverUri ?: safeCoverUri,
                                publicUri = existingManga.publicUri ?: safePublicUri,
                                inLibrary = existingManga.inLibrary || backupManga.inLibrary,
                                isFavorite = existingManga.isFavorite || backupManga.isFavorite,
                                readingStatus = mergedStatus,
                                updatedAt = maxOf(existingManga.updatedAt, backupManga.updatedAt)
                            )
                        )
                    }
                    mangaIdByCompositeKey[srcId to srcMangaKey] = mangaId
                    mangaMerged++

                    // Merge category links additively without wiping existing categories
                    val assignedCatIds = mutableSetOf<Long>()
                    for (rawCat in backupManga.categoryNames) {
                        val trimmed = rawCat.trim()
                        if (trimmed.isEmpty()) continue
                        val lower = trimmed.lowercase()
                        val catId = categoryIdsByLowerName[lower] ?: run {
                            val created = categoryDao.createOrGetCategory(
                                name = trimmed,
                                sortOrder = categoryIdsByLowerName.size,
                                createdAt = now
                            )
                            categoryIdsByLowerName[lower] = created
                            categoriesMerged++
                            created
                        }
                        assignedCatIds += catId
                    }
                    categoryDao.addCategoriesToManga(mangaId, assignedCatIds)

                    // Merge chapters non-destructively
                    for (backupCh in backupManga.chapters) {
                        val chKey = backupCh.sourceChapterKey.trim()
                        if (chKey.isEmpty()) continue
                        val resolvedFormat = enumOrDefault(
                            backupCh.sourceFormat,
                            ChapterSourceFormat.CBZ
                        )
                        val safeSourceUri = UrlSecurityPolicy.sanitizeBackupAssetUri(
                            rawUri = backupCh.sourceUri,
                            isRemoteSource = isRemoteSource,
                            isRemoteChapter = (resolvedFormat == ChapterSourceFormat.REMOTE),
                            context = context,
                            downloadsRootDir = downloadsRootDir,
                            thumbnailsRootDir = thumbnailsRootDir
                        ).orEmpty()

                        val existingCh = chapterDao.getEntityBySourceKey(mangaId, chKey)
                        val chId = if (existingCh == null) {
                            chapterDao.upsertBySourceKey(
                                ChapterEntity(
                                    mangaId = mangaId,
                                    sourceChapterKey = chKey,
                                    chapterNumber = backupCh.chapterNumber,
                                    title = backupCh.title.ifBlank { "Chapter ${backupCh.chapterNumber}" },
                                    sourceUri = safeSourceUri,
                                    sourceFormat = resolvedFormat,
                                    pageCount = backupCh.pageCount.coerceAtLeast(0),
                                    dateAdded = backupCh.dateAdded.takeIf { it > 0L } ?: now
                                )
                            )
                        } else {
                            chapterDao.upsertBySourceKey(
                                existingCh.copy(
                                    title = existingCh.title.ifBlank { backupCh.title },
                                    sourceUri = existingCh.sourceUri.ifBlank { safeSourceUri },
                                    pageCount = maxOf(existingCh.pageCount, backupCh.pageCount)
                                )
                            )
                        }
                        val composite = Triple(srcId, srcMangaKey, chKey)
                        chapterIdByCompositeKey[composite] = chId
                        chapterTotalPagesByKey[composite] = maxOf(
                            existingCh?.pageCount ?: 0,
                            backupCh.pageCount
                        )
                        chaptersMerged++
                    }
                }

                // 4. Merge reading progress keyed by (sourceId, sourceMangaKey, sourceChapterKey)
                for (prog in payload.readingProgress) {
                    val srcId = prog.sourceId.trim().ifBlank { MangaSource.LOCAL_SOURCE_ID }
                    val mKey = prog.sourceMangaKey.trim()
                    val cKey = prog.sourceChapterKey.trim()
                    if (mKey.isEmpty() || cKey.isEmpty()) continue

                    val composite = Triple(srcId, mKey, cKey)
                    val mangaId = mangaIdByCompositeKey[srcId to mKey] ?: continue
                    val chapterId = chapterIdByCompositeKey[composite] ?: continue

                    val existingProgress = progressDao.getByChapterId(chapterId)
                    val safeTotal = maxOf(
                        prog.totalPages,
                        existingProgress?.totalPages ?: 0,
                        chapterTotalPagesByKey[composite] ?: 0
                    ).coerceAtLeast(1)

                    if (existingProgress == null) {
                        val safePage = prog.currentPage.coerceIn(0, safeTotal)
                        val completed = prog.isCompleted || (safePage >= safeTotal)
                        progressDao.saveProgress(
                            ReadingProgressEntity(
                                mangaId = mangaId,
                                chapterId = chapterId,
                                currentPage = if (completed) safeTotal else safePage,
                                totalPages = safeTotal,
                                scrollOffset = prog.scrollOffset.coerceAtLeast(0),
                                isCompleted = completed,
                                lastReadAt = prog.lastReadAt.takeIf { it > 0L } ?: now
                            )
                        )
                        progressRecordsMerged++
                    } else {
                        // Keep higher completion/progress or newer timestamp without downgrading existing progress
                        val mergedCompleted = existingProgress.isCompleted || prog.isCompleted
                        val backupIsNewer = prog.lastReadAt > existingProgress.lastReadAt
                        val backupAhead = prog.currentPage > existingProgress.currentPage
                        val chosenPage = when {
                            mergedCompleted -> safeTotal
                            backupIsNewer || backupAhead -> prog.currentPage.coerceIn(0, safeTotal)
                            else -> existingProgress.currentPage.coerceIn(0, safeTotal)
                        }
                        val chosenOffset = when {
                            backupIsNewer -> prog.scrollOffset.coerceAtLeast(0)
                            else -> maxOf(existingProgress.scrollOffset, prog.scrollOffset).coerceAtLeast(0)
                        }
                        progressDao.saveProgress(
                            ReadingProgressEntity(
                                mangaId = mangaId,
                                chapterId = chapterId,
                                currentPage = chosenPage,
                                totalPages = safeTotal,
                                scrollOffset = chosenOffset,
                                isCompleted = mergedCompleted,
                                lastReadAt = maxOf(existingProgress.lastReadAt, prog.lastReadAt)
                            )
                        )
                        progressRecordsMerged++
                    }
                }
            }
        } catch (t: Throwable) {
            return@withContext AppResult.Error(
                t.message ?: "Database restore failed without modifying user data",
                t
            )
        }

        // 5. Merge search history non-destructively (append backup queries if missing)
        var historyMerged = 0
        val existingHistory = runCatching {
            searchHistoryRepository.observeRecentQueries(limit = 50).first()
        }.getOrDefault(emptyList())
        val existingLower = existingHistory.map { it.lowercase() }.toHashSet()
        // Record in reverse so the newest backup items preserve recency without displacing newer local ones
        val missingBackupQueries = payload.searchHistory
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase() !in existingLower }
        missingBackupQueries.reversed().forEach { q ->
            searchHistoryRepository.recordQuery(q)
            historyMerged++
        }
        // Re-record existing newest queries to keep local recency on top if needed
        if (existingHistory.isNotEmpty() && historyMerged > 0) {
            existingHistory.reversed().forEach { q ->
                searchHistoryRepository.recordQuery(q)
            }
        }

        // 6. Restore user theme & reader preferences
        val restoredTheme = enumOrDefault(payload.themeMode, ThemeMode.DARK)
        themePreferencesRepository.setThemeMode(restoredTheme)
        val rp = payload.readerPreferences
        themePreferencesRepository.setReaderPreferences(
            ReaderPreferences(
                defaultMode = enumOrDefault(rp.defaultMode, ReaderMode.VERTICAL_SCROLL),
                readingDirection = enumOrDefault(rp.readingDirection, ReadingDirection.RIGHT_TO_LEFT),
                background = enumOrDefault(rp.background, ReaderBackground.OBSIDIAN),
                scaleType = enumOrDefault(rp.scaleType, ReaderScaleType.FIT_SCREEN),
                fullscreenByDefault = rp.fullscreenByDefault,
                keepScreenOn = rp.keepScreenOn,
                screenDimLevel = rp.screenDimLevel,
                volumeKeysNavigation = rp.volumeKeysNavigation,
                preloadPages = rp.preloadPages,
                webtoonGapless = rp.webtoonGapless,
                doublePageCoverOffset = rp.doublePageCoverOffset
            ).normalized()
        )
        val lp = payload.libraryPreferences
        themePreferencesRepository.setLibraryPreferences(
            LibraryPreferences(
                layoutMode = enumOrDefault(lp.layoutMode, LibraryLayoutMode.GRID),
                sortOption = enumOrDefault(lp.sortOption, LibrarySortOption.LAST_READ),
                chapterSortAscending = lp.chapterSortAscending
            )
        )

        val currentUpdatePrefs = themePreferencesRepository.updateCheckPreferences.value
        themePreferencesRepository.setUpdateCheckPreferences(
            currentUpdatePrefs.copy(
                intervalHours = payload.updateCheckPreferences.intervalHours,
                wifiOnly = payload.updateCheckPreferences.wifiOnly
            ).normalized()
        )

        if (watchedFolderDao != null && payload.watchedFolders.isNotEmpty()) {
            for (folder in payload.watchedFolders) {
                val safeTreeUri = UrlSecurityPolicy.sanitizeBackupAssetUri(
                    rawUri = folder.treeUri,
                    isRemoteSource = false,
                    isRemoteChapter = false,
                    context = context,
                    downloadsRootDir = downloadsRootDir,
                    thumbnailsRootDir = thumbnailsRootDir
                ) ?: continue
                if (watchedFolderDao.getByTreeUri(safeTreeUri) == null) {
                    watchedFolderDao.upsert(
                        com.mangaflow.app.data.local.database.entity.WatchedFolderEntity(
                            treeUri = safeTreeUri,
                            displayName = folder.displayName.trim().ifBlank { "Watched Folder" },
                            isEnabled = folder.isEnabled
                        )
                    )
                }
            }
        }

        runCatching { onSourcesRestored?.invoke() }

        AppResult.Success(
            RestoreSummary(
                sourcesRestored = sourcesRestored,
                categoriesMerged = categoriesMerged,
                mangaMerged = mangaMerged,
                chaptersMerged = chaptersMerged,
                progressRecordsMerged = progressRecordsMerged,
                searchHistoryMerged = historyMerged,
                preferencesRestored = true
            )
        )
    }

    override suspend fun importBackupFromUri(
        uri: Uri,
        mergeStrategy: BackupMergeStrategy
    ): AppResult<RestoreSummary> = withContext(dispatchers.io) {
        val rawJson = readUriText(uri).getOrElse { err ->
            return@withContext AppResult.Error(
                err.message ?: "Unable to read backup file from URI",
                err
            )
        }
        importBackupJson(rawJson = rawJson, mergeStrategy = mergeStrategy)
    }

    private suspend fun buildBackupPayload(): MangaFlowBackupPayload {
        val sourceDao = database.mangaSourceDao()
        val categoryDao = database.categoryDao()
        val mangaDao = database.mangaDao()
        val chapterDao = database.chapterDao()
        val progressDao = database.readingProgressDao()

        val sources = sourceDao.observeAllSources().first().map { src ->
            BackupSourceRecord(
                sourceId = src.sourceId,
                name = src.name,
                kind = src.kind.name,
                languageCode = src.languageCode,
                baseUrl = src.baseUrl,
                isEnabled = src.isEnabled,
                sortOrder = src.sortOrder,
                createdAt = src.createdAt,
                connectorType = src.connectorType,
                allowLocalCleartextHttp = src.allowLocalCleartextHttp,
                timeoutMillis = src.timeoutMillis,
                maxPageSize = src.maxPageSize,
                connectorConfigJson = src.connectorConfigJson,
                useWebViewCookies = src.useWebViewCookies,
                isArchived = src.isArchived
            )
        }

        val categories = categoryDao.getAllCategories().map { cat ->
            BackupCategoryRecord(
                name = cat.name,
                sortOrder = cat.sortOrder,
                createdAt = cat.createdAt
            )
        }

        val allManga = mangaDao.getAllEntities()
        val mangaById = allManga.associateBy { it.id }
        val allChapters = chapterDao.getAllEntities()
        val chaptersById = allChapters.associateBy { it.id }
        val chaptersByMangaId = allChapters.groupBy { it.mangaId }

        val mangaRecords = allManga.map { m ->
            val cats = categoryDao.getCategoriesForMangaSync(m.id).map { it.name }
            val chapters = chaptersByMangaId[m.id].orEmpty().map { ch ->
                BackupChapterRecord(
                    sourceChapterKey = ch.sourceChapterKey,
                    chapterNumber = ch.chapterNumber,
                    title = ch.title,
                    sourceUri = ch.sourceUri,
                    sourceFormat = ch.sourceFormat.name,
                    pageCount = ch.pageCount,
                    dateAdded = ch.dateAdded
                )
            }
            BackupMangaRecord(
                sourceId = m.sourceId,
                sourceMangaKey = m.sourceMangaKey,
                title = m.title,
                author = m.author,
                description = m.description,
                status = m.readingStatus.name,
                isFavorite = m.isFavorite,
                inLibrary = m.inLibrary,
                formatLabel = m.formatLabel,
                coverPaletteIndex = m.coverPaletteIndex,
                coverUri = m.coverUri,
                publicUri = m.publicUri,
                dateAdded = m.dateAdded,
                updatedAt = m.updatedAt,
                categoryNames = cats,
                chapters = chapters
            )
        }

        val progressRecords = progressDao.getAllProgress().mapNotNull { rp ->
            val manga = mangaById[rp.mangaId] ?: return@mapNotNull null
            val chapter = chaptersById[rp.chapterId] ?: return@mapNotNull null
            BackupReadingProgressRecord(
                sourceId = manga.sourceId,
                sourceMangaKey = manga.sourceMangaKey,
                sourceChapterKey = chapter.sourceChapterKey,
                currentPage = rp.currentPage,
                totalPages = rp.totalPages,
                scrollOffset = rp.scrollOffset,
                isCompleted = rp.isCompleted,
                lastReadAt = rp.lastReadAt
            )
        }

        val searchHistory = runCatching {
            searchHistoryRepository.observeRecentQueries(limit = 50).first()
        }.getOrDefault(emptyList())

        val themeMode = themePreferencesRepository.themeMode.value
        val readerPrefs = themePreferencesRepository.readerPreferences.value.normalized()
        val libraryPrefs = themePreferencesRepository.libraryPreferences.value
        val updatePrefs = themePreferencesRepository.updateCheckPreferences.value.normalized()
        val watchedFolderRecords = watchedFolderDao?.getAll().orEmpty().map { folder ->
            com.mangaflow.app.domain.backup.BackupWatchedFolderRecord(
                treeUri = folder.treeUri,
                displayName = folder.displayName,
                isEnabled = folder.isEnabled
            )
        }

        return MangaFlowBackupPayload(
            schemaVersion = MangaFlowBackupPayload.CURRENT_SCHEMA_VERSION,
            appName = MangaFlowBackupPayload.EXPECTED_APP_NAME,
            exportedAtMillis = System.currentTimeMillis(),
            sources = sources,
            categories = categories,
            manga = mangaRecords,
            readingProgress = progressRecords,
            searchHistory = searchHistory,
            themeMode = themeMode.name,
            readerPreferences = BackupReaderPreferencesRecord(
                defaultMode = readerPrefs.defaultMode.name,
                readingDirection = readerPrefs.readingDirection.name,
                background = readerPrefs.background.name,
                scaleType = readerPrefs.scaleType.name,
                fullscreenByDefault = readerPrefs.fullscreenByDefault,
                keepScreenOn = readerPrefs.keepScreenOn,
                screenDimLevel = readerPrefs.screenDimLevel,
                volumeKeysNavigation = readerPrefs.volumeKeysNavigation,
                preloadPages = readerPrefs.preloadPages,
                webtoonGapless = readerPrefs.webtoonGapless,
                doublePageCoverOffset = readerPrefs.doublePageCoverOffset
            ),
            libraryPreferences = BackupLibraryPreferencesRecord(
                layoutMode = libraryPrefs.layoutMode.name,
                sortOption = libraryPrefs.sortOption.name,
                chapterSortAscending = libraryPrefs.chapterSortAscending
            ),
            updateCheckPreferences = com.mangaflow.app.domain.backup.BackupUpdateCheckPreferencesRecord(
                intervalHours = updatePrefs.intervalHours,
                wifiOnly = updatePrefs.wifiOnly
            ),
            watchedFolders = watchedFolderRecords
        )
    }

    private fun parseAndValidateBackup(rawJson: String): AppResult<MangaFlowBackupPayload> {
        if (rawJson.toByteArray(StandardCharsets.UTF_8).size > maxBackupBytes) {
            return AppResult.Error(
                "Backup file exceeds maximum allowed size (${maxBackupBytes / (1024 * 1024)} MiB)"
            )
        }
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Error("Backup file is empty")
        }
        val payload = try {
            json.decodeFromString<MangaFlowBackupPayload>(trimmed)
        } catch (ser: SerializationException) {
            return AppResult.Error("Invalid backup JSON format. Ensure you selected a valid MangaFlow backup.", ser)
        } catch (illegal: IllegalArgumentException) {
            return AppResult.Error("Invalid backup structure: ${illegal.message ?: "bad format"}", illegal)
        }

        if (!payload.appName.equals(MangaFlowBackupPayload.EXPECTED_APP_NAME, ignoreCase = false)) {
            return AppResult.Error(
                "Unsupported backup source '${payload.appName}' (expected '${MangaFlowBackupPayload.EXPECTED_APP_NAME}')"
            )
        }
        if (payload.schemaVersion != MangaFlowBackupPayload.CURRENT_SCHEMA_VERSION) {
            return AppResult.Error(
                "Incompatible backup schemaVersion=${payload.schemaVersion} (supported version is ${MangaFlowBackupPayload.CURRENT_SCHEMA_VERSION})"
            )
        }
        if (payload.exportedAtMillis <= 0L) {
            return AppResult.Error("Backup payload is missing a valid exportedAtMillis timestamp")
        }

        return AppResult.Success(payload)
    }

    private fun mergeReadingStatus(existing: ReadingStatus, backup: ReadingStatus): ReadingStatus =
        when {
            existing == ReadingStatus.COMPLETED || backup == ReadingStatus.COMPLETED -> ReadingStatus.COMPLETED
            existing == ReadingStatus.READING || backup == ReadingStatus.READING -> ReadingStatus.READING
            existing == ReadingStatus.ON_HOLD || backup == ReadingStatus.ON_HOLD -> ReadingStatus.ON_HOLD
            else -> existing
        }

    private fun writeUriBytes(uri: Uri, bytes: ByteArray): Result<Unit> = runCatching {
        if (uri.scheme == "file") {
            if (!UrlSecurityPolicy.isLocalFileUriAllowed(
                    uri = uri,
                    context = context,
                    downloadsRootDir = downloadsRootDir,
                    thumbnailsRootDir = thumbnailsRootDir
                )
            ) {
                throw SecurityException("Cannot write backup to restricted path")
            }
            val file = uri.path?.let(::File) ?: error("Invalid file URI path")
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { out -> out.write(bytes) }
        } else {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            } ?: error("ContentResolver returned null output stream for $uri")
        }
    }

    private fun readUriText(uri: Uri): Result<String> = runCatching {
        when (uri.scheme?.lowercase()) {
            "file" -> {
                if (!UrlSecurityPolicy.isLocalFileUriAllowed(
                        uri = uri,
                        context = context,
                        downloadsRootDir = downloadsRootDir,
                        thumbnailsRootDir = thumbnailsRootDir
                    )
                ) {
                    throw SecurityException("Access to restricted backup file path was blocked")
                }
                val file = uri.path?.let(::File) ?: error("Invalid file URI path")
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
                } ?: error("ContentResolver returned null input stream for $uri")
            }
            else -> throw SecurityException("Unsupported backup URI scheme")
        }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(raw: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: fallback
}
