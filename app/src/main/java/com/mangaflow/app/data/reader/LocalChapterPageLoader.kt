package com.mangaflow.app.data.reader

import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.importer.CbzArchiveInspector
import com.mangaflow.app.data.importer.SafDocumentScanner
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.source.MangaSourceEngine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Resolves ordered [ReaderPageSource] descriptors for locally imported chapters
 * (`CBZ`, `IMAGE_FOLDER`, `SINGLE_IMAGE`) and delegates `REMOTE` chapters to [MangaSourceEngine]
 * without loading page bitmaps eagerly into RAM.
 */
class LocalChapterPageLoader(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val sourceEngineProvider: (() -> MangaSourceEngine)? = null
) {

    suspend fun loadPages(
        chapter: ChapterItem,
        sourceId: String = MangaSource.LOCAL_SOURCE_ID
    ): AppResult<List<ReaderPageSource>> =
        withContext(dispatchers.io) {
            if (chapter.sourceUri.isBlank() && chapter.sourceFormat != ChapterSourceFormat.REMOTE) {
                return@withContext AppResult.Success(emptyList())
            }

            when (chapter.sourceFormat) {
                ChapterSourceFormat.CBZ -> resolveCbzPages(chapter.sourceUri)
                ChapterSourceFormat.IMAGE_FOLDER -> resolveFolderPages(chapter.sourceUri)
                ChapterSourceFormat.SINGLE_IMAGE -> resolveSingleOrBatchImagePages(chapter.sourceUri)
                ChapterSourceFormat.REMOTE -> resolveRemotePages(chapter, sourceId)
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
        return when (val pagesResult = engine.getChapterPages(sourceId = sourceId, sourceChapterKey = chapterKey)) {
            is AppResult.Error -> pagesResult
            is AppResult.Success -> AppResult.Success(
                pagesResult.data
                    .sortedBy { it.index }
                    .map { page -> ReaderPageSource.DirectUri(page.imageUrlOrUri) }
            )
        }
    }

    private fun resolveCbzPages(sourceUriString: String): AppResult<List<ReaderPageSource>> {
        val uri = Uri.parse(sourceUriString)
        return when (
            val inspected = CbzArchiveInspector.inspect {
                CbzPageFetcher.openUriStream(context, uri)
            }
        ) {
            is AppResult.Error -> inspected
            is AppResult.Success -> {
                val pages = inspected.data.pageEntryPaths.map { entryPath ->
                    ReaderPageSource.CbzEntry(
                        archiveUri = sourceUriString,
                        entryPath = entryPath
                    )
                }
                AppResult.Success(pages)
            }
        }
    }

    private fun resolveFolderPages(folderUriString: String): AppResult<List<ReaderPageSource>> {
        val folderUri = Uri.parse(folderUriString)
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

        val validUris = uriStrings.filter { it.isNotBlank() }
        return if (validUris.isEmpty()) {
            AppResult.Error("Image page source URI is empty")
        } else {
            AppResult.Success(validUris.map { ReaderPageSource.DirectUri(it) })
        }
    }
}
