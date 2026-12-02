package com.mangaflow.app.data.download

import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.core.util.SupportedLocalFileType
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.image.ImageCacheManager
import com.mangaflow.app.data.importer.CbzArchiveInspector
import com.mangaflow.app.data.importer.CbzRandomAccess
import com.mangaflow.app.data.importer.SafDocumentScanner
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.StorageUsageSummary
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceErrorException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Default implementation of [OfflineDownloadManager] storing offline chapter pages under
 * `downloads/manga_<mangaId>/chapter_<chapterId>/page_0001.<ext>` with full duplicate prevention,
 * page-level pause/resume, cancel cleanup, retry, and storage usage computation.
 */
class DefaultOfflineDownloadManager(
    private val context: Context,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val downloadRepository: DownloadRepository,
    private val sourceEngineProvider: () -> MangaSourceEngine,
    private val httpTransport: SourceHttpTransport,
    private val dispatchers: DispatcherProvider,
    downloadsRootOverride: File? = null,
    thumbnailsRootOverride: File? = null,
    scheduler: DownloadScheduler? = null,
    private val settingsStore: DownloadSettingsStore = InMemoryDownloadSettingsStore(),
    inProcessRetryDelayMillis: Long = 0L,
    imageCacheManager: ImageCacheManager? = null
) : OfflineDownloadManager {

    private val downloadsRootDir: File =
        downloadsRootOverride ?: File(context.filesDir, "downloads")
    private val thumbnailsRootDir: File =
        thumbnailsRootOverride ?: File(context.filesDir, "thumbnails")
    private val resolvedImageCacheManager: ImageCacheManager =
        imageCacheManager ?: ImageCacheManager(context = context, dispatchers = dispatchers)

    private val managerScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val queueSettings = MutableStateFlow(settingsStore.load())
    private val gate = ConcurrencyGate { queueSettings.value.maxConcurrent }
    private val downloadScheduler: DownloadScheduler = scheduler
        ?: InProcessDownloadScheduler(
            scope = managerScope,
            retryDelayMillis = inProcessRetryDelayMillis
        ) { mangaId, chapterId -> runQueuedDownload(mangaId, chapterId) }
    private val pauseRequested = ConcurrentHashMap.newKeySet<Long>()
    private val cancelRequested = ConcurrentHashMap.newKeySet<Long>()
    private val enqueueMutex = Mutex()
    private val storageTick = MutableStateFlow(0L)

    override fun observeDownloads(): Flow<List<DownloadItem>> =
        downloadRepository.observeAllDownloads()

    override fun observeDownloadsForManga(mangaId: Long): Flow<List<DownloadItem>> =
        downloadRepository.observeDownloadsForManga(mangaId)

    override fun observeStorageUsage(): Flow<StorageUsageSummary> =
        combine(
            downloadRepository.observeAllDownloads(),
            storageTick
        ) { downloads, _ ->
            computeStorageUsage(downloads)
        }.flowOn(dispatchers.io)

    override suspend fun getStorageUsage(): StorageUsageSummary = withContext(dispatchers.io) {
        // Trigger computation from current files and completed records
        val downloadsBytes = calculateDirectorySize(downloadsRootDir)
        val thumbnailsBytes = calculateDirectorySize(thumbnailsRootDir)
        val imageCacheBytes = resolvedImageCacheManager.getDiskCacheSizeBytes()
        val chaptersCount = countOfflineChapterDirectories()
        StorageUsageSummary(
            downloadedChaptersCount = chaptersCount,
            downloadsBytes = downloadsBytes,
            thumbnailCacheBytes = thumbnailsBytes,
            imageCacheBytes = imageCacheBytes
        )
    }

    override suspend fun enqueueChapterDownload(
        mangaId: Long,
        chapterId: Long
    ): AppResult<DownloadItem> = withContext(dispatchers.io) {
        enqueueMutex.withLock {
            val chapter = chapterRepository.getChapterById(chapterId)
                ?: return@withContext AppResult.Error("Chapter #$chapterId not found")
            val existing = downloadRepository.getDownloadForChapter(chapterId)

            if (existing != null) {
                when (existing.status) {
                    DownloadStatus.COMPLETED -> {
                        if (hasOfflineFilesForChapter(existing.destinationUri, mangaId, chapterId)) {
                            return@withContext AppResult.Success(existing)
                        }
                    }
                    DownloadStatus.QUEUED,
                    DownloadStatus.DOWNLOADING -> {
                        // Unique work (KEEP policy) makes re-scheduling idempotent.
                        downloadScheduler.schedule(
                            mangaId = existing.mangaId,
                            chapterId = chapterId,
                            wifiOnly = queueSettings.value.wifiOnly
                        )
                        return@withContext AppResult.Success(existing)
                    }
                    DownloadStatus.PAUSED,
                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELED -> {
                        // Fall through to re-queue/resume cleanly
                    }
                }
            }

            pauseRequested.remove(chapterId)
            cancelRequested.remove(chapterId)

            val chapterDir = chapterDir(mangaId = chapterDirMangaOrArg(chapter, mangaId), chapterId = chapterId)
            val savedPagesCount = listValidPageFiles(chapterDir).size
            val expectedTotal = (existing?.totalPages?.takeIf { it > 0 } ?: chapter.totalPages).coerceAtLeast(0)

            downloadRepository.enqueueDownload(
                mangaId = chapter.mangaId,
                chapterId = chapterId,
                totalPages = expectedTotal
            )
            if (savedPagesCount > 0 && existing?.status == DownloadStatus.PAUSED) {
                downloadRepository.updateDownloadProgress(
                    chapterId = chapterId,
                    status = DownloadStatus.QUEUED,
                    downloadedPages = savedPagesCount.coerceAtMost(expectedTotal.coerceAtLeast(savedPagesCount)),
                    totalPages = expectedTotal.coerceAtLeast(savedPagesCount),
                    destinationUri = chapterDir.toURI().toString(),
                    errorMessage = null
                )
            }

            launchDownloadJob(mangaId = chapter.mangaId, chapterId = chapterId)

            val created = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Error("Unable to enqueue download for chapter #$chapterId")
            AppResult.Success(created)
        }
    }

    override suspend fun pauseDownload(chapterId: Long): AppResult<DownloadItem?> =
        withContext(dispatchers.io) {
            pauseRequested.add(chapterId)
            downloadScheduler.cancel(chapterId)

            val existing = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Success(null)

            if (existing.status == DownloadStatus.COMPLETED) {
                pauseRequested.remove(chapterId)
                return@withContext AppResult.Success(existing)
            }

            val dir = chapterDir(existing.mangaId, chapterId)
            val savedCount = listValidPageFiles(dir).size
            val totalPages = existing.totalPages.coerceAtLeast(savedCount)
            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.PAUSED,
                downloadedPages = savedCount,
                totalPages = totalPages,
                destinationUri = if (dir.exists()) dir.toURI().toString() else existing.destinationUri,
                errorMessage = null
            )
            storageTick.value += 1L
            AppResult.Success(downloadRepository.getDownloadForChapter(chapterId))
        }

    override suspend fun resumeDownload(chapterId: Long): AppResult<DownloadItem> =
        withContext(dispatchers.io) {
            val existing = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Error("No download record found for chapter #$chapterId")

            if (existing.status == DownloadStatus.COMPLETED &&
                hasOfflineFilesForChapter(existing.destinationUri, existing.mangaId, chapterId)
            ) {
                return@withContext AppResult.Success(existing)
            }

            if (existing.status == DownloadStatus.DOWNLOADING) {
                return@withContext AppResult.Success(existing)
            }

            pauseRequested.remove(chapterId)
            cancelRequested.remove(chapterId)

            val dir = chapterDir(existing.mangaId, chapterId)
            val savedCount = listValidPageFiles(dir).size
            val total = existing.totalPages.coerceAtLeast(savedCount)

            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.QUEUED,
                downloadedPages = savedCount,
                totalPages = total,
                destinationUri = if (dir.exists()) dir.toURI().toString() else existing.destinationUri,
                errorMessage = null
            )

            launchDownloadJob(mangaId = existing.mangaId, chapterId = chapterId)

            val updated = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Error("Unable to resume download for chapter #$chapterId")
            AppResult.Success(updated)
        }

    override suspend fun cancelDownload(chapterId: Long): AppResult<Unit> =
        withContext(dispatchers.io) {
            cancelRequested.add(chapterId)
            pauseRequested.remove(chapterId)
            downloadScheduler.cancel(chapterId)

            val existing = downloadRepository.getDownloadForChapter(chapterId)
            if (existing != null) {
                deleteChapterDirectory(existing.mangaId, chapterId, existing.destinationUri)
                downloadRepository.updateDownloadProgress(
                    chapterId = chapterId,
                    status = DownloadStatus.CANCELED,
                    downloadedPages = 0,
                    totalPages = existing.totalPages,
                    destinationUri = null,
                    errorMessage = null
                )
            }
            storageTick.value += 1L
            AppResult.Success(Unit)
        }

    override suspend fun retryDownload(chapterId: Long): AppResult<DownloadItem> =
        withContext(dispatchers.io) {
            val existing = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Error("No download record found for chapter #$chapterId")

            if (existing.status == DownloadStatus.COMPLETED &&
                hasOfflineFilesForChapter(existing.destinationUri, existing.mangaId, chapterId)
            ) {
                return@withContext AppResult.Success(existing)
            }

            pauseRequested.remove(chapterId)
            cancelRequested.remove(chapterId)
            downloadScheduler.cancel(chapterId)
            downloadRepository.setAttemptCount(chapterId, 0)

            val dir = chapterDir(existing.mangaId, chapterId)
            val savedCount = listValidPageFiles(dir).size
            val total = existing.totalPages.coerceAtLeast(savedCount)

            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.QUEUED,
                downloadedPages = savedCount,
                totalPages = total,
                destinationUri = if (dir.exists()) dir.toURI().toString() else null,
                errorMessage = null
            )

            launchDownloadJob(mangaId = existing.mangaId, chapterId = chapterId)
            val updated = downloadRepository.getDownloadForChapter(chapterId)
                ?: return@withContext AppResult.Error("Unable to retry download for chapter #$chapterId")
            AppResult.Success(updated)
        }

    override suspend fun deleteDownloadedChapter(chapterId: Long): AppResult<Unit> =
        withContext(dispatchers.io) {
            cancelRequested.add(chapterId)
            pauseRequested.remove(chapterId)
            downloadScheduler.cancel(chapterId)

            val existing = downloadRepository.getDownloadForChapter(chapterId)
            if (existing != null) {
                deleteChapterDirectory(existing.mangaId, chapterId, existing.destinationUri)
                downloadRepository.removeDownload(chapterId)
            }
            storageTick.value += 1L
            AppResult.Success(Unit)
        }

    override suspend fun clearThumbnailCache(): AppResult<Long> = withContext(dispatchers.io) {
        val freed = calculateDirectorySize(thumbnailsRootDir)
        if (thumbnailsRootDir.exists()) {
            thumbnailsRootDir.listFiles()?.forEach { child ->
                child.deleteRecursively()
            }
        }
        storageTick.value += 1L
        AppResult.Success(freed)
    }

    override suspend fun clearImageCache(): AppResult<Long> = withContext(dispatchers.io) {
        val result = resolvedImageCacheManager.clearImageCache()
        if (result is AppResult.Success) {
            storageTick.value += 1L
        }
        result
    }

    override suspend fun purgeMangaDownloads(
        mangaId: Long,
        coverUri: String?
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val mangaDownloads = downloadRepository.observeDownloadsForManga(mangaId)
            .firstOrNull()
            .orEmpty()
        mangaDownloads.forEach { item ->
            cancelRequested.add(item.chapterId)
            pauseRequested.remove(item.chapterId)
            downloadScheduler.cancel(item.chapterId)
            downloadRepository.removeDownload(item.chapterId)
        }
        val mangaDir = File(downloadsRootDir, "manga_$mangaId")
        if (mangaDir.exists() && UrlSecurityPolicy.isFileInsideDirectory(mangaDir, downloadsRootDir)) {
            mangaDir.deleteRecursively()
        }
        if (!coverUri.isNullOrBlank()) {
            val parsedCover = runCatching { Uri.parse(coverUri) }.getOrNull()
            if (parsedCover?.scheme.equals("file", ignoreCase = true)) {
                val coverFile = parsedCover?.path?.let(::File)
                if (coverFile != null &&
                    coverFile.isFile &&
                    UrlSecurityPolicy.isFileInsideDirectory(coverFile, thumbnailsRootDir)
                ) {
                    coverFile.delete()
                }
            }
        }
        storageTick.value += 1L
        AppResult.Success(Unit)
    }

    override suspend fun deleteAllDownloads(): AppResult<Unit> = withContext(dispatchers.io) {
        downloadScheduler.cancelAll()
        pauseRequested.clear()
        cancelRequested.clear()

        if (downloadsRootDir.exists()) {
            downloadsRootDir.deleteRecursively()
        }
        val all = downloadRepository.observeAllDownloads().firstOrNull().orEmpty()
        all.forEach { item ->
            downloadRepository.removeDownload(item.chapterId)
        }
        storageTick.value += 1L
        AppResult.Success(Unit)
    }

    fun shutdown() {
        // Background (WorkManager) work must survive container shutdown; only in-process jobs stop.
        (downloadScheduler as? InProcessDownloadScheduler)?.cancelAll()
        managerScope.cancel()
    }

    override fun observeQueueSettings(): Flow<DownloadQueueSettings> = queueSettings

    override suspend fun setMaxConcurrent(maxConcurrent: Int) {
        val clamped = maxConcurrent.coerceIn(
            DownloadQueueSettings.MIN_CONCURRENT,
            DownloadQueueSettings.MAX_CONCURRENT
        )
        val updated = queueSettings.value.copy(maxConcurrent = clamped)
        settingsStore.save(updated)
        queueSettings.value = updated
        gate.refresh()
    }

    override suspend fun setWifiOnly(wifiOnly: Boolean) {
        withContext(dispatchers.io) {
            val updated = queueSettings.value.copy(wifiOnly = wifiOnly)
            settingsStore.save(updated)
            queueSettings.value = updated
            // Re-apply the network constraint to everything still waiting or running.
            downloadRepository.getPendingDownloads().forEach { item ->
                downloadScheduler.schedule(
                    mangaId = item.mangaId,
                    chapterId = item.chapterId,
                    wifiOnly = wifiOnly,
                    replaceExisting = true
                )
            }
        }
    }

    override suspend fun pauseAll(): AppResult<Int> = withContext(dispatchers.io) {
        val targets = downloadRepository.getPendingDownloads()
        targets.forEach { pauseDownload(it.chapterId) }
        AppResult.Success(targets.size)
    }

    override suspend fun resumeAll(): AppResult<Int> = withContext(dispatchers.io) {
        val targets = downloadRepository.getPausedDownloads()
        targets.forEach { resumeDownload(it.chapterId) }
        AppResult.Success(targets.size)
    }

    override suspend fun cancelAll(): AppResult<Int> = withContext(dispatchers.io) {
        val targets = downloadRepository.getPendingDownloads() + downloadRepository.getPausedDownloads()
        targets.forEach { cancelDownload(it.chapterId) }
        AppResult.Success(targets.size)
    }

    /**
     * Startup recovery: downloads left in `DOWNLOADING` by a killed process return to `QUEUED`,
     * then every queued chapter is (idempotently) re-scheduled so it resumes from its last saved page.
     */
    override suspend fun recoverInterruptedDownloads(): Int = withContext(dispatchers.io) {
        downloadRepository.resetStaleDownloading()
        val pending = downloadRepository.getPendingDownloads()
        pending.forEach { item ->
            downloadScheduler.schedule(
                mangaId = item.mangaId,
                chapterId = item.chapterId,
                wifiOnly = queueSettings.value.wifiOnly
            )
        }
        pending.size
    }

    private fun launchDownloadJob(mangaId: Long, chapterId: Long) {
        downloadScheduler.schedule(
            mangaId = mangaId,
            chapterId = chapterId,
            wifiOnly = queueSettings.value.wifiOnly
        )
    }

    /**
     * Entry point used by schedulers (WorkManager worker or in-process runner). Waits for a free
     * parallel slot in FIFO order, then transfers pages. Records that were paused/canceled while
     * waiting are skipped.
     */
    suspend fun runQueuedDownload(mangaId: Long, chapterId: Long): DownloadRunOutcome {
        if (!isRunnable(chapterId)) return DownloadRunOutcome.DONE
        gate.acquire()
        try {
            if (!isRunnable(chapterId)) return DownloadRunOutcome.DONE
            return executeDownload(mangaId = mangaId, chapterId = chapterId)
        } catch (cancelled: CancellationException) {
            // Stopped by the system (not by user pause/cancel): make the record resumable.
            withContext(NonCancellable) {
                if (!pauseRequested.contains(chapterId) && !cancelRequested.contains(chapterId)) {
                    val current = downloadRepository.getDownloadForChapter(chapterId)
                    if (current?.status == DownloadStatus.DOWNLOADING) {
                        downloadRepository.updateDownloadProgress(
                            chapterId = chapterId,
                            status = DownloadStatus.QUEUED,
                            downloadedPages = current.downloadedPages,
                            totalPages = current.totalPages,
                            destinationUri = current.destinationUri,
                            errorMessage = null
                        )
                    }
                }
            }
            throw cancelled
        } finally {
            withContext(NonCancellable) { gate.release() }
        }
    }

    private suspend fun isRunnable(chapterId: Long): Boolean {
        val record = downloadRepository.getDownloadForChapter(chapterId) ?: return false
        return record.status == DownloadStatus.QUEUED || record.status == DownloadStatus.DOWNLOADING
    }

    private suspend fun handleFailure(
        chapterId: Long,
        downloadedPages: Int,
        totalPages: Int,
        destinationUri: String?,
        cause: Throwable?,
        message: String
    ): DownloadRunOutcome {
        if (isTransientFailure(cause)) {
            val attempts = (downloadRepository.getDownloadForChapter(chapterId)?.attemptCount ?: 0) + 1
            downloadRepository.setAttemptCount(chapterId, attempts)
            if (attempts < MAX_ATTEMPTS) {
                downloadRepository.updateDownloadProgress(
                    chapterId = chapterId,
                    status = DownloadStatus.QUEUED,
                    downloadedPages = downloadedPages,
                    totalPages = totalPages,
                    destinationUri = destinationUri,
                    errorMessage = message
                )
                storageTick.value += 1L
                return DownloadRunOutcome.RETRY
            }
        }
        downloadRepository.updateDownloadProgress(
            chapterId = chapterId,
            status = DownloadStatus.FAILED,
            downloadedPages = downloadedPages,
            totalPages = totalPages,
            destinationUri = destinationUri,
            errorMessage = message
        )
        storageTick.value += 1L
        return DownloadRunOutcome.DONE
    }

    private fun isTransientFailure(cause: Throwable?): Boolean = when (cause) {
        null -> false
        is PayloadTooLargeException -> false
        is SecurityException -> false
        is SourceErrorException -> when (val err = cause.error) {
            is SourceError.Timeout,
            is SourceError.NetworkError,
            is SourceError.RateLimited -> true
            is SourceError.HttpStatusError -> err.code == 408 || err.code == 429 || err.code >= 500
            else -> false
        }
        is IOException -> {
            val status = HTTP_STATUS_REGEX.find(cause.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            status == null || status == 408 || status == 429 || status >= 500
        }
        else -> false
    }

    private suspend fun executeDownload(mangaId: Long, chapterId: Long): DownloadRunOutcome {
        val chapter = chapterRepository.getChapterById(chapterId)
        if (chapter == null) {
            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.FAILED,
                downloadedPages = 0,
                totalPages = 0,
                destinationUri = null,
                errorMessage = "Chapter #$chapterId no longer exists"
            )
            return DownloadRunOutcome.DONE
        }
        val manga = mangaRepository.getMangaById(chapter.mangaId)
        val sourceId = manga?.sourceId ?: MangaSource.LOCAL_SOURCE_ID

        val targetDir = chapterDir(chapter.mangaId, chapterId)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.FAILED,
                downloadedPages = 0,
                totalPages = chapter.totalPages,
                destinationUri = null,
                errorMessage = "Unable to create offline download directory"
            )
            return DownloadRunOutcome.DONE
        }

        val pageSpecsResult = resolvePageSpecs(chapter = chapter, sourceId = sourceId)
        val pageSpecs = when (pageSpecsResult) {
            is AppResult.Error -> {
                if (pauseRequested.contains(chapterId) || cancelRequested.contains(chapterId)) return DownloadRunOutcome.DONE
                return handleFailure(
                    chapterId = chapterId,
                    downloadedPages = listValidPageFiles(targetDir).size,
                    totalPages = chapter.totalPages,
                    destinationUri = targetDir.toURI().toString(),
                    cause = pageSpecsResult.cause,
                    message = pageSpecsResult.message
                )
            }
            is AppResult.Success -> pageSpecsResult.data
        }

        if (pageSpecs.isEmpty()) {
            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.FAILED,
                downloadedPages = 0,
                totalPages = 0,
                destinationUri = null,
                errorMessage = "Chapter contains no downloadable pages"
            )
            storageTick.value += 1L
            return DownloadRunOutcome.DONE
        }

        val totalPages = pageSpecs.size
        val alreadySaved = countAlreadyDownloadedPrefix(targetDir, totalPages)
        downloadRepository.updateDownloadProgress(
            chapterId = chapterId,
            status = DownloadStatus.DOWNLOADING,
            downloadedPages = alreadySaved,
            totalPages = totalPages,
            destinationUri = targetDir.toURI().toString(),
            errorMessage = null
        )

        val headers = resolveSourceHeaders(sourceId)
        try {
            var completedCount = 0
            for ((idx, spec) in pageSpecs.withIndex()) {
                if (cancelRequested.contains(chapterId)) {
                    return DownloadRunOutcome.DONE
                }
                if (pauseRequested.contains(chapterId)) {
                    val savedNow = countAlreadyDownloadedPrefix(targetDir, totalPages)
                    downloadRepository.updateDownloadProgress(
                        chapterId = chapterId,
                        status = DownloadStatus.PAUSED,
                        downloadedPages = savedNow,
                        totalPages = totalPages,
                        destinationUri = targetDir.toURI().toString(),
                        errorMessage = null
                    )
                    return DownloadRunOutcome.DONE
                }

                val existingPageFile = findExistingPageFile(targetDir, idx + 1)
                if (existingPageFile != null && existingPageFile.length() > 0L) {
                    completedCount = idx + 1
                    continue
                }

                val pageBytes = spec.fetchBytes(headers)
                if (pageBytes.isEmpty()) {
                    throw IOException("Empty payload for page ${idx + 1}")
                }

                val ext = resolveImageExtension(spec.sourceHint, pageBytes)
                val finalFile = File(targetDir, formatPageFileName(idx + 1, ext))
                val tempFile = File(targetDir, "${finalFile.name}.part")
                tempFile.writeBytes(pageBytes)
                if (!tempFile.renameTo(finalFile)) {
                    finalFile.writeBytes(pageBytes)
                    tempFile.delete()
                }

                completedCount = idx + 1
                if (!pauseRequested.contains(chapterId) && !cancelRequested.contains(chapterId)) {
                    downloadRepository.updateDownloadProgress(
                        chapterId = chapterId,
                        status = DownloadStatus.DOWNLOADING,
                        downloadedPages = completedCount,
                        totalPages = totalPages,
                        destinationUri = targetDir.toURI().toString(),
                        errorMessage = null
                    )
                    storageTick.value += 1L
                }
            }

            if (cancelRequested.contains(chapterId)) return DownloadRunOutcome.DONE
            if (pauseRequested.contains(chapterId)) {
                val savedNow = countAlreadyDownloadedPrefix(targetDir, totalPages)
                downloadRepository.updateDownloadProgress(
                    chapterId = chapterId,
                    status = DownloadStatus.PAUSED,
                    downloadedPages = savedNow,
                    totalPages = totalPages,
                    destinationUri = targetDir.toURI().toString(),
                    errorMessage = null
                )
                return DownloadRunOutcome.DONE
            }

            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.COMPLETED,
                downloadedPages = totalPages,
                totalPages = totalPages,
                destinationUri = targetDir.toURI().toString(),
                errorMessage = null
            )
            storageTick.value += 1L
            return DownloadRunOutcome.DONE
        } catch (cancelled: CancellationException) {
            // Pause or Cancel handler updates DB cleanly
            throw cancelled
        } catch (t: Throwable) {
            if (pauseRequested.contains(chapterId) || cancelRequested.contains(chapterId)) {
                return DownloadRunOutcome.DONE
            }
            val savedNow = countAlreadyDownloadedPrefix(targetDir, totalPages)
            return handleFailure(
                chapterId = chapterId,
                downloadedPages = savedNow,
                totalPages = totalPages,
                destinationUri = targetDir.toURI().toString(),
                cause = t,
                message = UrlSecurityPolicy.friendlyNetworkErrorMessage(t)
            )
        }
    }

    private suspend fun resolveSourceHeaders(sourceId: String): Map<String, String> {
        val config = runCatching { sourceEngineProvider().getConfiguration(sourceId) }.getOrNull()
        val token = config?.apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() }
        return if (token != null) {
            mapOf("Authorization" to token)
        } else {
            emptyMap()
        }
    }

    private interface PageFetchSpec {
        val sourceHint: String
        suspend fun fetchBytes(headers: Map<String, String>): ByteArray
    }

    private suspend fun resolvePageSpecs(
        chapter: ChapterItem,
        sourceId: String
    ): AppResult<List<PageFetchSpec>> {
        return when (chapter.sourceFormat) {
            ChapterSourceFormat.REMOTE -> {
                val chapterKey = chapter.sourceChapterKey.ifBlank { chapter.sourceUri }
                if (chapterKey.isBlank()) {
                    AppResult.Error("Remote chapter source key is missing")
                } else {
                    val engine = sourceEngineProvider()
                    val sourceConfig = runCatching { engine.getConfiguration(sourceId) }.getOrNull()
                    val allowLocalHttp = sourceConfig?.allowLocalCleartextHttp ?: false
                    val attachWebCookies = sourceConfig?.useWebViewCookies ?: false
                    val sourceBaseUrl = (
                        sourceConfig?.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
                            ?: engine.getConnector(sourceId)?.metadata?.baseUrl?.trim()?.takeIf { it.isNotEmpty() }
                        )?.let { raw -> runCatching { java.net.URL(raw) }.getOrNull() }
                    when (
                        val res = engine.getChapterPages(
                            sourceId = sourceId,
                            sourceChapterKey = chapterKey
                        )
                    ) {
                        is AppResult.Error -> res
                        is AppResult.Success -> {
                            val specs = ArrayList<PageFetchSpec>(res.data.size)
                            for (page in res.data.sortedBy { it.index }) {
                                val validatedUrl = when (
                                    val check = UrlSecurityPolicy.validateRemoteAssetUrl(
                                        rawUrl = page.imageUrlOrUri,
                                        allowLocalCleartextHttp = allowLocalHttp
                                    )
                                ) {
                                    is AppResult.Error -> {
                                        return AppResult.Error(
                                            "Blocked unsafe remote page URL: ${check.message}"
                                        )
                                    }
                                    is AppResult.Success -> check.data
                                }
                                val targetUrl = validatedUrl.toExternalForm()
                                specs += object : PageFetchSpec {
                                    override val sourceHint: String = targetUrl
                                    override suspend fun fetchBytes(headers: Map<String, String>): ByteArray {
                                        val canAttachSensitive = UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                                            targetUrl = validatedUrl,
                                            originalUrl = sourceBaseUrl,
                                            allowLocalCleartextHttp = allowLocalHttp
                                        )
                                        val safeHeaders = if (canAttachSensitive) {
                                            headers
                                        } else {
                                            headers.filterKeys {
                                                !it.equals("Authorization", ignoreCase = true) &&
                                                    !it.equals("Cookie", ignoreCase = true)
                                            }
                                        }
                                        return httpTransport.getBytes(
                                            url = targetUrl,
                                            headers = safeHeaders,
                                            timeoutMillis = 15_000L,
                                            allowLocalCleartextHttp = allowLocalHttp,
                                            attachWebCookies = attachWebCookies && canAttachSensitive
                                        )
                                    }
                                }
                            }
                            AppResult.Success(specs)
                        }
                    }
                }
            }

            ChapterSourceFormat.CBZ -> {
                val archiveUri = Uri.parse(chapter.sourceUri)
                when (
                    val inspected = CbzArchiveInspector.inspect {
                        CbzPageFetcher.openUriStream(context, archiveUri)
                    }
                ) {
                    is AppResult.Error -> inspected
                    is AppResult.Success -> AppResult.Success(
                        inspected.data.pageEntryPaths.map { entryPath ->
                            object : PageFetchSpec {
                                override val sourceHint: String = entryPath
                                override suspend fun fetchBytes(headers: Map<String, String>): ByteArray =
                                    extractCbzEntryBytes(archiveUri, entryPath)
                            }
                        }
                    )
                }
            }

            ChapterSourceFormat.PDF -> {
                val pdfUri = Uri.parse(chapter.sourceUri)
                when (
                    val inspected = com.mangaflow.app.data.importer.PdfDocumentHelper.inspectPageCount(
                        context = context,
                        pdfUri = pdfUri
                    )
                ) {
                    is AppResult.Error -> inspected
                    is AppResult.Success -> AppResult.Success(
                        (0 until inspected.data).map { pageIndex ->
                            object : PageFetchSpec {
                                override val sourceHint: String = "page_${pageIndex + 1}.png"
                                override suspend fun fetchBytes(headers: Map<String, String>): ByteArray {
                                    val bitmap = com.mangaflow.app.data.importer.PdfDocumentHelper.renderPage(
                                        context = context,
                                        pdfUri = pdfUri,
                                        pageIndex = pageIndex
                                    )
                                    return try {
                                        val out = java.io.ByteArrayOutputStream()
                                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                                        out.toByteArray()
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                            }
                        }
                    )
                }
            }

            ChapterSourceFormat.IMAGE_FOLDER -> {
                val folderUri = Uri.parse(chapter.sourceUri)
                if (folderUri.scheme.equals("file", ignoreCase = true) &&
                    !UrlSecurityPolicy.isLocalFileUriAllowed(
                        uri = folderUri,
                        context = context,
                        downloadsRootDir = downloadsRootDir,
                        thumbnailsRootDir = thumbnailsRootDir
                    )
                ) {
                    return AppResult.Error("Image folder path is restricted")
                }
                val dir = SafDocumentScanner.resolveDirectoryTree(context, folderUri)
                    ?: return AppResult.Error("Image folder is unavailable")
                val children = dir.listChildren()
                    .filter { it.isFile && FileFormatValidator.isSupportedImageName(it.name) }
                    .sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
                AppResult.Success(
                    children.map { node ->
                        object : PageFetchSpec {
                            override val sourceHint: String = node.name
                            override suspend fun fetchBytes(headers: Map<String, String>): ByteArray =
                                node.openInputStream()?.use { stream ->
                                    BoundedIo.readBoundedBytes(
                                        input = stream,
                                        maxBytes = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES,
                                        resourceLabel = "Local page '${node.name}'"
                                    )
                                } ?: throw IOException("Unable to read local page ${node.name}")
                        }
                    }
                )
            }

            ChapterSourceFormat.SINGLE_IMAGE -> {
                val trimmed = chapter.sourceUri.trim()
                val uris = if (trimmed.startsWith("[")) {
                    runCatching { Json.decodeFromString<List<String>>(trimmed) }.getOrElse { listOf(trimmed) }
                } else {
                    listOf(trimmed)
                }.filter { it.isNotBlank() }

                AppResult.Success(
                    uris.map { uriStr ->
                        object : PageFetchSpec {
                            override val sourceHint: String = uriStr
                            override suspend fun fetchBytes(headers: Map<String, String>): ByteArray {
                                val parsed = Uri.parse(uriStr)
                                return CbzPageFetcher.openUriStream(context, parsed)?.use { stream ->
                                    BoundedIo.readBoundedBytes(
                                        input = stream,
                                        maxBytes = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES,
                                        resourceLabel = "Local image page"
                                    )
                                } ?: throw IOException("Unable to read local image $uriStr")
                            }
                        }
                    }
                )
            }
        }
    }

    private fun extractCbzEntryBytes(archiveUri: Uri, entryPath: String): ByteArray =
        CbzRandomAccess.readEntryBytes(
            context = context,
            archiveUri = archiveUri,
            entryPath = entryPath,
            maxBytes = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES
        )

    private fun chapterDir(mangaId: Long, chapterId: Long): File =
        File(File(downloadsRootDir, "manga_$mangaId"), "chapter_$chapterId")

    private fun chapterDirMangaOrArg(chapter: ChapterItem, fallbackMangaId: Long): Long =
        if (chapter.mangaId > 0L) chapter.mangaId else fallbackMangaId

    private fun formatPageFileName(pageNumber: Int, extension: String): String =
        String.format(Locale.ROOT, "page_%04d.%s", pageNumber, extension)

    private fun findExistingPageFile(dir: File, pageNumber: Int): File? {
        if (!dir.isDirectory) return null
        val prefix = String.format(Locale.ROOT, "page_%04d.", pageNumber)
        return dir.listFiles()?.firstOrNull { file ->
            file.isFile &&
                file.name.startsWith(prefix) &&
                !file.name.endsWith(".part") &&
                file.length() > 0L
        }
    }

    private fun countAlreadyDownloadedPrefix(dir: File, totalPages: Int): Int {
        if (!dir.isDirectory) return 0
        var count = 0
        for (page in 1..totalPages) {
            if (findExistingPageFile(dir, page) != null) {
                count++
            }
        }
        return count
    }

    private fun resolveImageExtension(sourceHint: String, bytes: ByteArray): String {
        val sniffed = FileFormatValidator.sniffBinaryHeader(bytes)
        return when (sniffed) {
            SupportedLocalFileType.PNG -> "png"
            SupportedLocalFileType.JPEG -> "jpg"
            SupportedLocalFileType.WEBP -> "webp"
            else -> {
                val cleanHint = sourceHint.substringBefore('?').substringBefore('#')
                when (FileFormatValidator.extensionOf(cleanHint)) {
                    "jpg", "jpeg" -> "jpg"
                    "webp" -> "webp"
                    else -> "png"
                }
            }
        }
    }

    private fun resolveSandboxedChapterDir(
        destinationUri: String?,
        mangaId: Long,
        chapterId: Long
    ): File {
        val fallback = chapterDir(mangaId, chapterId)
        val parsed = destinationUri?.let(::uriToFile) ?: return fallback
        return if (UrlSecurityPolicy.isFileInsideDirectory(parsed, downloadsRootDir)) {
            parsed
        } else {
            fallback
        }
    }

    private fun hasOfflineFilesForChapter(
        destinationUri: String?,
        mangaId: Long,
        chapterId: Long
    ): Boolean {
        val resolvedDir = resolveSandboxedChapterDir(destinationUri, mangaId, chapterId)
        return listValidPageFiles(resolvedDir).isNotEmpty()
    }

    private fun deleteChapterDirectory(mangaId: Long, chapterId: Long, destinationUri: String?) {
        val target = resolveSandboxedChapterDir(destinationUri, mangaId, chapterId)
        if (target.exists() && UrlSecurityPolicy.isFileInsideDirectory(target, downloadsRootDir)) {
            target.deleteRecursively()
        }
        val mangaDir = File(downloadsRootDir, "manga_$mangaId")
        if (mangaDir.isDirectory && mangaDir.listFiles().isNullOrEmpty()) {
            mangaDir.delete()
        }
    }

    private fun computeStorageUsage(downloads: List<DownloadItem>): StorageUsageSummary {
        val completedCount = downloads.count { item ->
            item.status == DownloadStatus.COMPLETED &&
                hasOfflineFilesForChapter(item.destinationUri, item.mangaId, item.chapterId)
        }.coerceAtLeast(countOfflineChapterDirectories())
        val downloadsBytes = calculateDirectorySize(downloadsRootDir)
        val thumbnailsBytes = calculateDirectorySize(thumbnailsRootDir)
        val imageCacheBytes = resolvedImageCacheManager.getDiskCacheSizeBytes()
        return StorageUsageSummary(
            downloadedChaptersCount = completedCount,
            downloadsBytes = downloadsBytes,
            thumbnailCacheBytes = thumbnailsBytes,
            imageCacheBytes = imageCacheBytes
        )
    }

    private fun countOfflineChapterDirectories(): Int {
        if (!downloadsRootDir.isDirectory) return 0
        var count = 0
        downloadsRootDir.listFiles()?.forEach { mangaFolder ->
            if (mangaFolder.isDirectory) {
                mangaFolder.listFiles()?.forEach { chapterFolder ->
                    if (chapterFolder.isDirectory && listValidPageFiles(chapterFolder).isNotEmpty()) {
                        count++
                    }
                }
            }
        }
        return count
    }

    companion object {
        private const val MAX_ATTEMPTS: Int = 3
        private val HTTP_STATUS_REGEX = Regex("""HTTP (\d{3})""")

        internal fun listValidPageFiles(dir: File): List<File> {
            if (!dir.isDirectory) return emptyList()
            return dir.listFiles()
                ?.filter { file ->
                    file.isFile &&
                        file.length() > 0L &&
                        !file.name.endsWith(".part") &&
                        FileFormatValidator.isSupportedImageName(file.name)
                }
                ?.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
                .orEmpty()
        }

        internal fun uriToFile(uriString: String): File? = runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                uri.path?.let(::File) ?: File(URI(uriString))
            } else {
                File(uriString).takeIf { it.isAbsolute }
            }
        }.getOrNull()

        internal fun calculateDirectorySize(dir: File): Long {
            if (!dir.exists()) return 0L
            if (dir.isFile) return dir.length()
            var total = 0L
            dir.walkTopDown().forEach { entry ->
                if (entry.isFile) {
                    total += entry.length()
                }
            }
            return total
        }
    }
}
