package com.mangaflow.app.data.sync

import android.content.Context
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import com.mangaflow.app.domain.repository.WatchedFolderRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.sourceErrorOrNull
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
    val postNotification: (Context, Int, List<String>) -> Unit = UpdateNotifications::notifyNewChapters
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
            themePreferencesRepository = container.themePreferencesRepository
        )
    }

    internal companion object {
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

            val remoteLibrary = libraryManga.filter {
                it.inLibrary && it.sourceId != MangaSource.LOCAL_SOURCE_ID
            }

            var attemptedRemote = 0
            var transientFailures = 0

            for (manga in remoteLibrary) {
                val sourceConfig = runCatching {
                    deps.mangaSourceEngine.getConfiguration(manga.sourceId)
                }.getOrNull()
                if (sourceConfig != null && !sourceConfig.isEnabled) continue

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
                        val err = refreshed.sourceErrorOrNull()
                        if (err is SourceError.NetworkError || err is SourceError.Timeout) {
                            transientFailures++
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

            return if (
                watchedFolders.isEmpty() &&
                attemptedRemote > 0 &&
                transientFailures == attemptedRemote &&
                runAttemptCount < 2
            ) {
                Result.retry()
            } else {
                Result.success()
            }
        }
    }
}
