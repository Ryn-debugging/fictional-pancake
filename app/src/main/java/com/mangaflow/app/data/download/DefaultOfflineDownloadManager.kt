package com.mangaflow.app.data.download

import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.core.util.SupportedLocalFileType
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.importer.CbzArchiveInspector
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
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
    thumbnailsRootOverride: File? = null
) : OfflineDownloadManager {

    private val downloadsRootDir: File =
        downloadsRootOverride ?: File(context.filesDir, "downloads")
    private val thumbnailsRootDir: File =
        thumbnailsRootOverride ?: File(context.filesDir, "thumbnails")

    private val managerScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val activeJobs = ConcurrentHashMap<Long, Job>()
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
        val chaptersCount = countOfflineChapterDirectories()
        StorageUsageSummary(
            downloadedChaptersCount = chaptersCount,
            downloadsBytes = downloadsBytes,
            thumbnailCacheBytes = thumbnailsBytes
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
                        if (activeJobs[chapterId]?.isActive == true || existing.status == DownloadStatus.DOWNLOADING) {
                            return@withContext AppResult.Success(existing)
                        }
                        if (existing.status == DownloadStatus.QUEUED) {
                            return@withContext AppResult.Success(existing)
                        }
                    }
                    DownloadStatus.PAUSED,
                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELED -> {
                        // Fall through to re-queue/resume cleanly
                    }
                }
            }

            if (activeJobs[chapterId]?.isActive == true && existing != null) {
                return@withContext AppResult.Success(existing)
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
            val runningJob = activeJobs.remove(chapterId)
            runningJob?.cancel()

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

            if (activeJobs[chapterId]?.isActive == true &&
                (existing.status == DownloadStatus.DOWNLOADING || existing.status == DownloadStatus.QUEUED)
            ) {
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
            val runningJob = activeJobs.remove(chapterId)
            runningJob?.cancel()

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
            activeJobs.remove(chapterId)?.cancel()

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
            activeJobs.remove(chapterId)?.cancel()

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

    override suspend fun deleteAllDownloads(): AppResult<Unit> = withContext(dispatchers.io) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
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
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        managerScope.cancel()
    }

    private fun launchDownloadJob(mangaId: Long, chapterId: Long) {
        val job = managerScope.launch {
            executeDownload(mangaId = mangaId, chapterId = chapterId)
        }
        activeJobs[chapterId] = job
        job.invokeOnCompletion {
            activeJobs.remove(chapterId, job)
        }
    }

    private suspend fun executeDownload(mangaId: Long, chapterId: Long) {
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
            return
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
            return
        }

        val pageSpecsResult = resolvePageSpecs(chapter = chapter, sourceId = sourceId)
        val pageSpecs = when (pageSpecsResult) {
            is AppResult.Error -> {
                if (pauseRequested.contains(chapterId) || cancelRequested.contains(chapterId)) return
                downloadRepository.updateDownloadProgress(
                    chapterId = chapterId,
                    status = DownloadStatus.FAILED,
                    downloadedPages = listValidPageFiles(targetDir).size,
                    totalPages = chapter.totalPages,
                    destinationUri = targetDir.toURI().toString(),
                    errorMessage = pageSpecsResult.message
                )
                storageTick.value += 1L
                return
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
            return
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
                    return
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
                    return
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

            if (cancelRequested.contains(chapterId)) return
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
                return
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
        } catch (cancelled: CancellationException) {
            // Pause or Cancel handler updates DB cleanly
            throw cancelled
        } catch (t: Throwable) {
            if (pauseRequested.contains(chapterId) || cancelRequested.contains(chapterId)) {
                return
            }
            val savedNow = countAlreadyDownloadedPrefix(targetDir, totalPages)
            downloadRepository.updateDownloadProgress(
                chapterId = chapterId,
                status = DownloadStatus.FAILED,
                downloadedPages = savedNow,
                totalPages = totalPages,
                destinationUri = targetDir.toURI().toString(),
                errorMessage = t.message ?: "Failed to download chapter pages"
            )
            storageTick.value += 1L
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
    ): AppResult<List<PageFetchSpec>> = when (chapter.sourceFormat) {
        ChapterSourceFormat.REMOTE -> {
            val chapterKey = chapter.sourceChapterKey.ifBlank { chapter.sourceUri }
            if (chapterKey.isBlank()) {
                AppResult.Error("Remote chapter source key is missing")
            } else {
                when (
                    val res = sourceEngineProvider().getChapterPages(
                        sourceId = sourceId,
                        sourceChapterKey = chapterKey
                    )
                ) {
                    is AppResult.Error -> res
                    is AppResult.Success -> AppResult.Success(
                        res.data.sortedBy { it.index }.map { page ->
                            val targetUrl = page.imageUrlOrUri
                            object : PageFetchSpec {
                                override val sourceHint: String = targetUrl
                                override suspend fun fetchBytes(headers: Map<String, String>): ByteArray {
                                    val parsed = runCatching { Uri.parse(targetUrl) }.getOrNull()
                                    return if (parsed?.scheme == "content") {
                                        context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
                                            ?: throw IOException("Unable to read content URI: $targetUrl")
                                    } else {
                                        httpTransport.getBytes(
                                            url = targetUrl,
                                            headers = headers,
                                            timeoutMillis = 15_000L
                                        )
                                    }
                                }
                            }
                        }
                    )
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

        ChapterSourceFormat.IMAGE_FOLDER -> {
            val folderUri = Uri.parse(chapter.sourceUri)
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
                            node.openInputStream()?.use { it.readBytes() }
                                ?: throw IOException("Unable to read local page ${node.name}")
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
                            return CbzPageFetcher.openUriStream(context, parsed)?.use { it.readBytes() }
                                ?: throw IOException("Unable to read local image $uriStr")
                        }
                    }
                }
            )
        }
    }

    private fun extractCbzEntryBytes(archiveUri: Uri, entryPath: String): ByteArray {
        val stream = CbzPageFetcher.openUriStream(context, archiveUri)
            ?: throw IOException("Unable to open archive URI $archiveUri")
        stream.use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == entryPath) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8 * 1024)
                        while (true) {
                            val count = zip.read(buf)
                            if (count <= 0) break
                            out.write(buf, 0, count)
                        }
                        return out.toByteArray()
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        throw IOException("Entry '$entryPath' missing from archive")
    }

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

    private fun hasOfflineFilesForChapter(
        destinationUri: String?,
        mangaId: Long,
        chapterId: Long
    ): Boolean {
        val resolvedDir = destinationUri?.let(::uriToFile) ?: chapterDir(mangaId, chapterId)
        return listValidPageFiles(resolvedDir).isNotEmpty()
    }

    private fun deleteChapterDirectory(mangaId: Long, chapterId: Long, destinationUri: String?) {
        val target = destinationUri?.let(::uriToFile) ?: chapterDir(mangaId, chapterId)
        if (target.exists()) {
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
        return StorageUsageSummary(
            downloadedChaptersCount = completedCount,
            downloadsBytes = downloadsBytes,
            thumbnailCacheBytes = thumbnailsBytes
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
