package com.mangaflow.app.data.reader

import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.importer.CbzRandomAccess
import com.mangaflow.app.data.importer.SafDocumentScanner
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Resolves ordered [ReaderPageSource] descriptors for locally imported chapters
 * (`CBZ`, `IMAGE_FOLDER`, `SINGLE_IMAGE`), checks completed offline downloads within the sandbox
 * first, and validates `REMOTE` page URLs via [UrlSecurityPolicy] without eagerly decoding bitmaps.
 */
class LocalChapterPageLoader(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val sourceEngineProvider: (() -> MangaSourceEngine)? = null,
    private val downloadRepository: DownloadRepository? = null,
    private val downloadsRootDir: File = File(context.filesDir, "downloads")
) {

    suspend fun loadPages(
        chapter: ChapterItem,
        sourceId: String = MangaSource.LOCAL_SOURCE_ID
    ): AppResult<List<ReaderPageSource>> =
        withContext(dispatchers.io) {
            val offlinePages = resolveCompletedOfflinePages(chapter.id)
            if (offlinePages != null) {
                return@withContext AppResult.Success(offlinePages)
            }

            if (chapter.sourceUri.isBlank() && chapter.sourceFormat != ChapterSourceFormat.REMOTE) {
                return@withContext AppResult.Success(emptyList())
            }

            when (chapter.sourceFormat) {
                ChapterSourceFormat.CBZ -> resolveCbzPages(chapter.sourceUri)
                ChapterSourceFormat.PDF -> resolvePdfPages(chapter.sourceUri)
                ChapterSourceFormat.IMAGE_FOLDER -> resolveFolderPages(chapter.sourceUri)
                ChapterSourceFormat.SINGLE_IMAGE -> resolveSingleOrBatchImagePages(chapter.sourceUri)
                ChapterSourceFormat.REMOTE -> resolveRemotePages(chapter, sourceId)
            }
        }

    suspend fun resolveCompletedOfflinePages(chapterId: Long): List<ReaderPageSource>? {
        val downloadRepo = downloadRepository ?: return null
        val download = downloadRepo.getDownloadForChapter(chapterId) ?: return null
        if (download.status != DownloadStatus.COMPLETED) return null
        val uriStr = download.destinationUri?.takeIf { it.isNotBlank() } ?: return null
        val dir = DefaultOfflineDownloadManager.uriToFile(uriStr) ?: return null
        if (!UrlSecurityPolicy.isFileInsideDirectory(dir, downloadsRootDir)) {
            return null
        }
        val pageFiles = DefaultOfflineDownloadManager.listValidPageFiles(dir)
        if (pageFiles.isEmpty()) return null
        return pageFiles.map { file ->
            ReaderPageSource.DirectUri(Uri.fromFile(file).toString())
        }
    }

    private suspend fun resolveRemotePages(
        chapter: ChapterItem,
        sourceId: String
    ): AppResult<List<ReaderPageSource>> {
        val engine = sourceEngineProvider?.invoke()
            ?: return AppResult.Success(emptyList())
        val chapterKey = chapter.sourceChapterKey.ifBlank { chapter.sourceUri }
        if (chapterKey.isBlank()) {
            return AppResult.Error("Remote chapter source key is missing")
        }
        val config = runCatching { engine.getConfiguration(sourceId) }.getOrNull()
        val allowLocalHttp = config?.allowLocalCleartextHttp ?: false

        return when (val pagesResult = engine.getChapterPages(sourceId = sourceId, sourceChapterKey = chapterKey)) {
            is AppResult.Error -> pagesResult
            is AppResult.Success -> {
                val validatedSources = ArrayList<ReaderPageSource>(pagesResult.data.size)
                for (page in pagesResult.data.sortedBy { it.index }) {
                    when (
                        val validated = UrlSecurityPolicy.validateRemoteAssetUrl(
                            rawUrl = page.imageUrlOrUri,
                            allowLocalCleartextHttp = allowLocalHttp
                        )
                    ) {
                        is AppResult.Error -> {
                            return AppResult.Error(
                                "Blocked unsafe page URL from '$sourceId': ${validated.message}"
                            )
                        }
                        is AppResult.Success -> {
                            validatedSources += ReaderPageSource.DirectUri(validated.data.toExternalForm())
                        }
                    }
                }
                AppResult.Success(validatedSources)
            }
        }
    }

    private fun resolveCbzPages(sourceUriString: String): AppResult<List<ReaderPageSource>> {
        val uri = Uri.parse(sourceUriString)
        if (uri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(uri, context, downloadsRootDir = downloadsRootDir)
        ) {
            return AppResult.Error("Access to restricted local archive path was blocked")
        }
        return when (val inspected = CbzRandomAccess.inspectImagePagesFast(context, uri)) {
            is AppResult.Error -> inspected
            is AppResult.Success -> {
                val pages = inspected.data.map { entryPath ->
                    ReaderPageSource.CbzEntry(
                        archiveUri = sourceUriString,
                        entryPath = entryPath
                    )
                }
                AppResult.Success(pages)
            }
        }
    }

    private fun resolvePdfPages(sourceUriString: String): AppResult<List<ReaderPageSource>> {
        val uri = Uri.parse(sourceUriString)
        if (uri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(uri, context, downloadsRootDir = downloadsRootDir)
        ) {
            return AppResult.Error("Access to restricted local PDF path was blocked")
        }
        return when (val inspected = com.mangaflow.app.data.importer.PdfDocumentHelper.inspectPageCount(context, uri)) {
            is AppResult.Error -> inspected
            is AppResult.Success -> {
                val pages = (0 until inspected.data).map { pageIndex ->
                    ReaderPageSource.PdfPage(
                        pdfUri = sourceUriString,
                        pageIndex = pageIndex
                    )
                }
                AppResult.Success(pages)
            }
        }
    }

    private fun resolveFolderPages(folderUriString: String): AppResult<List<ReaderPageSource>> {
        val folderUri = Uri.parse(folderUriString)
        if (folderUri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(folderUri, context, downloadsRootDir = downloadsRootDir)
        ) {
            return AppResult.Error("Access to restricted local folder path was blocked")
        }
        val dirNode = try {
            SafDocumentScanner.resolveDirectoryTree(context, folderUri)
        } catch (sec: SecurityException) {
            return AppResult.Error("Folder read permission expired or revoked", sec)
        } catch (t: Throwable) {
            return AppResult.Error("Unable to open image folder: ${t.message ?: "I/O error"}", t)
        } ?: return AppResult.Error("Image folder is no longer accessible")

        val imageNodes = dirNode.listChildren()
            .filter { child ->
                child.isFile && FileFormatValidator.isSupportedImageName(child.name)
            }
            .sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }

        if (imageNodes.isEmpty()) {
            return AppResult.Error("No supported JPG, PNG, or WEBP pages found in folder")
        }

        return AppResult.Success(
            imageNodes.map { node -> ReaderPageSource.DirectUri(node.uri.toString()) }
        )
    }

    private fun resolveSingleOrBatchImagePages(rawSourceUri: String): AppResult<List<ReaderPageSource>> {
        val trimmed = rawSourceUri.trim()
        val uriStrings = if (trimmed.startsWith("[")) {
            runCatching { Json.decodeFromString<List<String>>(trimmed) }
                .getOrElse { listOf(trimmed) }
        } else {
            listOf(trimmed)
        }

        val validUris = uriStrings.filter { raw ->
            if (raw.isBlank()) return@filter false
            val parsed = runCatching { Uri.parse(raw) }.getOrNull() ?: return@filter false
            when (parsed.scheme?.lowercase()) {
                "content" -> true
                "file" -> UrlSecurityPolicy.isLocalFileUriAllowed(
                    uri = parsed,
                    context = context,
                    downloadsRootDir = downloadsRootDir
                )
                else -> false
            }
        }
        return if (validUris.isEmpty()) {
            AppResult.Error("Image page source URI is missing or restricted")
        } else {
            AppResult.Success(validUris.map { ReaderPageSource.DirectUri(it) })
        }
    }
}
