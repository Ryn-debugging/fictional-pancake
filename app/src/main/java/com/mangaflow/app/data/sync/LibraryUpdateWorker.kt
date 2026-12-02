package com.mangaflow.app.data.sync

import android.content.Context
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import com.mangaflow.app.domain.repository.WatchedFolderRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.sourceErrorOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Dependencies consumed by [LibraryUpdateWorker] during background sync execution.
 */
internal data class LibrarySyncDependencies(
    val mangaRepository: MangaRepository,
    val chapterRepository: ChapterRepository,
    val mangaSourceEngine: MangaSourceEngine,
    val watchedFolderRepository: WatchedFolderRepository,
    val localImportRepository: LocalImportRepository,
    val themePreferencesRepository: ThemePreferencesRepository,
    val postNotification: (Context, Int, List<String>) -> Unit = UpdateNotifications::notifyNewChapters,
    val mangaSourceRepository: MangaSourceRepository? = null,
    val requestDelayMillis: Long = LibraryUpdateWorker.DEFAULT_REQUEST_DELAY_MILLIS,
    val maxRemoteMangaPerRun: Int = LibraryUpdateWorker.DEFAULT_MAX_REMOTE_MANGA_PER_RUN,
    val postSourceWarning: (Context, List<String>, String) -> Unit = UpdateNotifications::notifySourceActionRequired
)

/**
 * Periodic / manual background [CoroutineWorker] synchronizing:
 * 1. Enabled watched local SAF folders (incremental scan without duplicating existing chapters)
 * 2. Library-saved remote manga chapter metadata (non-destructive cache update ONLY — zero auto-download)
 *
 * When newly added chapters are detected, posts a grouped update notification via [UpdateNotifications].
 */
class LibraryUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val deps = resolveDependencies() ?: return Result.failure()
        return executeSync(
            context = applicationContext,
            deps = deps,
            runAttemptCount = runAttemptCount
        )
    }

    private fun resolveDependencies(): LibrarySyncDependencies? {
        testDependenciesProvider?.invoke(applicationContext)?.let { return it }
        val app = applicationContext as? MangaFlowApplication ?: return null
        val container = app.container
        return LibrarySyncDependencies(
            mangaRepository = container.mangaRepository,
            chapterRepository = container.chapterRepository,
            mangaSourceEngine = container.sourceEngine,
            watchedFolderRepository = container.watchedFolderRepository,
            localImportRepository = container.localImportRepository,
            themePreferencesRepository = container.themePreferencesRepository,
            mangaSourceRepository = container.mangaSourceRepository
        )
    }

    internal companion object {
        const val DEFAULT_REQUEST_DELAY_MILLIS: Long = 500L
        const val DEFAULT_MAX_REMOTE_MANGA_PER_RUN: Int = 30
        const val KEY_ATTEMPTED_REMOTE: String = "attempted_remote"
        const val KEY_NEW_CHAPTERS: String = "new_chapters"
        const val KEY_AUTH_BLOCKED_SOURCES: String = "auth_blocked_sources"
        const val KEY_RATE_LIMITED_SOURCES: String = "rate_limited_sources"
        const val KEY_LAST_SYNC_ERROR: String = "last_sync_error"

        @Volatile
        @VisibleForTesting
        internal var testDependenciesProvider: ((Context) -> LibrarySyncDependencies?)? = null

        internal suspend fun executeSync(
            context: Context,
            deps: LibrarySyncDependencies,
            runAttemptCount: Int = 0
        ): Result {
            runCatching { deps.mangaSourceEngine.restorePersistedSources() }
            val nowMillis = System.currentTimeMillis()
            var totalNewChapters = 0
            val updatedTitles = mutableListOf<String>()

            // 1. Incremental sync across enabled watched SAF folders
            val watchedFolders = runCatching {
                deps.watchedFolderRepository.getAllWatchedFolders().filter { it.isEnabled }
            }.getOrDefault(emptyList())

            for (folder in watchedFolders) {
                val scanTime = System.currentTimeMillis()
                val res = runCatching {
                    deps.localImportRepository.syncWatchedFolder(Uri.parse(folder.treeUri))
                }.getOrElse { err ->
                    AppResult.Error(err.message ?: "Unable to scan watched folder", err)
                }
                when (res) {
                    is AppResult.Success -> {
                        val added = res.data.importedChapterCount.coerceAtLeast(0)
                        totalNewChapters += added
                        runCatching {
                            deps.watchedFolderRepository.recordScanResult(
                                folderId = folder.id,
                                scannedAtMillis = scanTime,
                                importedCount = added,
                                errorMessage = res.data.warnings.firstOrNull()
                            )
                        }
                        if (added > 0) {
                            for (mangaId in res.data.importedMangaIds.distinct()) {
                                val title = runCatching {
                                    deps.mangaRepository.getMangaById(mangaId)?.title
                                }.getOrNull()
                                if (!title.isNullOrBlank()) {
                                    updatedTitles += title
                                }
                            }
                        }
                    }
                    is AppResult.Error -> {
                        runCatching {
                            deps.watchedFolderRepository.recordScanResult(
                                folderId = folder.id,
                                scannedAtMillis = scanTime,
                                importedCount = 0,
                                errorMessage = res.message
                            )
                        }
                    }
                }
            }

            // 2. Non-destructive remote library check (notification-only, no auto-download)
            val libraryManga = runCatching {
                deps.mangaRepository.observeLibraryManga().first()
            }.getOrDefault(emptyList())

            val registeredSourceIds = runCatching {
                deps.mangaSourceEngine.getRegisteredConnectors()
                    .mapTo(HashSet()) { it.metadata.sourceId }
            }.getOrDefault(emptySet())

            val persistedSourcesById: Map<String, MangaSource>? = deps.mangaSourceRepository?.let { repo ->
                runCatching {
                    repo.getAllSources().associateBy { it.sourceId }
                }.getOrNull()
            }

            val remoteLibraryCandidates = libraryManga.filter { manga ->
                manga.inLibrary && manga.sourceId != MangaSource.LOCAL_SOURCE_ID
            }

            val eligibleRemoteManga = ArrayList<com.mangaflow.app.domain.model.MangaItem>()
            for (manga in remoteLibraryCandidates) {
                if (manga.sourceId !in registeredSourceIds) continue
                val persisted = persistedSourcesById?.get(manga.sourceId)
                    ?: deps.mangaSourceRepository?.let { repo ->
                        runCatching { repo.getSourceById(manga.sourceId) }.getOrNull()
                    }
                if (persisted != null && (persisted.isArchived || !persisted.isEnabled)) {
                    continue
                }
                val sourceConfig = runCatching {
                    deps.mangaSourceEngine.getConfiguration(manga.sourceId)
                }.getOrNull()
                if (sourceConfig == null || !sourceConfig.isEnabled) continue
                eligibleRemoteManga += manga
            }

            val batchLimit = deps.maxRemoteMangaPerRun.coerceAtLeast(1)
            val remoteBatch = eligibleRemoteManga.take(batchLimit)

            var attemptedRemote = 0
            var transientFailures = 0
            val circuitBrokenSourceIds = HashSet<String>()
            val authBlockedSources = LinkedHashMap<String, String>()
            val rateLimitedSources = LinkedHashMap<String, String>()
            val pacingDelayMs = deps.requestDelayMillis.coerceAtLeast(0L)

            for (manga in remoteBatch) {
                if (manga.sourceId in circuitBrokenSourceIds) continue
                if (attemptedRemote > 0 && pacingDelayMs > 0L) {
                    delay(pacingDelayMs)
                }

                attemptedRemote++
                val existingKeys = runCatching {
                    deps.chapterRepository.observeChaptersForManga(manga.id)
                        .first()
                        .map { it.sourceChapterKey }
                        .toHashSet()
                }.getOrDefault(emptySet())

                when (
                    val refreshed = deps.mangaSourceEngine.fetchAndCacheMangaDetails(
                        sourceId = manga.sourceId,
                        sourceMangaKey = manga.sourceMangaKey,
                        addToLibrary = true
                    )
                ) {
                    is AppResult.Success -> {
                        val newCount = refreshed.data.chapters.count { it.sourceChapterKey !in existingKeys }
                        if (newCount > 0) {
                            totalNewChapters += newCount
                            updatedTitles += manga.title
                        }
                    }
                    is AppResult.Error -> {
                        when (refreshed.sourceErrorOrNull()) {
                            is SourceError.Unauthorized,
                            is SourceError.AccessBlocked -> {
                                circuitBrokenSourceIds += manga.sourceId
                                authBlockedSources[manga.sourceId] = refreshed.message
                            }
                            is SourceError.RateLimited -> {
                                circuitBrokenSourceIds += manga.sourceId
                                rateLimitedSources[manga.sourceId] = refreshed.message
                                transientFailures++
                            }
                            is SourceError.NetworkError,
                            is SourceError.Timeout -> {
                                transientFailures++
                            }
                            else -> Unit
                        }
                    }
                }
            }

            runCatching {
                deps.themePreferencesRepository.recordUpdateCheckResult(
                    checkedAtMillis = nowMillis,
                    newChaptersCount = totalNewChapters
                )
            }

            if (totalNewChapters > 0) {
                deps.postNotification(
                    context,
                    totalNewChapters,
                    updatedTitles.distinct()
                )
            }

            if (authBlockedSources.isNotEmpty()) {
                deps.postSourceWarning(
                    context,
                    authBlockedSources.keys.toList(),
                    authBlockedSources.values.first()
                )
            }

            val hasNonTransientOrRateIssues =
                authBlockedSources.isNotEmpty() || rateLimitedSources.isNotEmpty()

            if (
                watchedFolders.isEmpty() &&
                attemptedRemote > 0 &&
                transientFailures == attemptedRemote &&
                runAttemptCount < 2
            ) {
                return Result.retry()
            }

            if (!hasNonTransientOrRateIssues) {
                return Result.success()
            }

            val outputData = workDataOf(
                KEY_ATTEMPTED_REMOTE to attemptedRemote,
                KEY_NEW_CHAPTERS to totalNewChapters,
                KEY_AUTH_BLOCKED_SOURCES to authBlockedSources.keys.toTypedArray(),
                KEY_RATE_LIMITED_SOURCES to rateLimitedSources.keys.toTypedArray(),
                KEY_LAST_SYNC_ERROR to (
                    authBlockedSources.values.firstOrNull()
                        ?: rateLimitedSources.values.firstOrNull()
                    )
            )

            return if (
                watchedFolders.isEmpty() &&
                totalNewChapters == 0 &&
                authBlockedSources.isNotEmpty() &&
                transientFailures + authBlockedSources.size >= attemptedRemote
            ) {
                Result.failure(outputData)
            } else {
                Result.success(outputData)
            }
        }
    }
}
