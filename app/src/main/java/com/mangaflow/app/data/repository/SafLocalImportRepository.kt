package com.mangaflow.app.data.repository

import kotlinx.coroutines.flow.first

import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.core.util.SupportedLocalFileType
import com.mangaflow.app.data.importer.CbzArchiveInspector
import com.mangaflow.app.data.importer.ComicInfoMetadataParser
import com.mangaflow.app.data.importer.LocalDocumentNode
import com.mangaflow.app.data.importer.SafDocumentScanner
import com.mangaflow.app.data.importer.ThumbnailGenerator
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.ImportSummary
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Production SAF local importer validating binary formats, extracting `ComicInfo.xml` & filename
 * metadata, generating cached WebP cover thumbnails, and persisting titles into Room.
 */
class SafLocalImportRepository(
    private val context: Context,
    private val sourceRepository: MangaSourceRepository,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val dispatchers: DispatcherProvider
) : LocalImportRepository {

    override suspend fun importDocuments(uris: List<Uri>): AppResult<ImportSummary> =
        withContext(dispatchers.io) {
            if (uris.isEmpty()) {
                return@withContext AppResult.Error("No local files were selected for import")
            }

            sourceRepository.ensureLocalSourceRegistered()

            val importedMangaIds = linkedSetOf<Long>()
            var importedChapterCount = 0
            var skippedCount = 0
            val warnings = mutableListOf<String>()

            val validImageNodes = mutableListOf<LocalDocumentNode>()

            for (uri in uris) {
                SafDocumentScanner.takePersistableReadPermissionIfSupported(context, uri)

                val node = try {
                    SafDocumentScanner.resolveSingleDocument(context, uri)
                } catch (sec: SecurityException) {
                    skippedCount++
                    warnings += "Permission denied for ${uri.lastPathSegment ?: uri}"
                    null
                } catch (t: Throwable) {
                    skippedCount++
                    warnings += "Cannot access ${uri.lastPathSegment ?: uri}: ${t.message ?: "I/O error"}"
                    null
                }

                if (node == null) {
                    if (warnings.isEmpty()) {
                        skippedCount++
                        warnings += "File not found or unreadable: ${uri.lastPathSegment ?: uri}"
                    }
                    continue
                }

                val extClass = FileFormatValidator.classifyByExtension(node.name)
                when (extClass) {
                    SupportedLocalFileType.CBZ -> {
                        when (val outcome = importSingleCbzNode(node)) {
                            is AppResult.Success -> {
                                importedMangaIds += outcome.data
                                importedChapterCount++
                            }
                            is AppResult.Error -> {
                                skippedCount++
                                warnings += "${node.name}: ${outcome.message}"
                            }
                        }
                    }

                    SupportedLocalFileType.JPEG,
                    SupportedLocalFileType.PNG,
                    SupportedLocalFileType.WEBP -> {
                        val headerType = try {
                            node.openInputStream()?.use(FileFormatValidator::sniffBinaryHeader)
                        } catch (sec: SecurityException) {
                            skippedCount++
                            warnings += "${node.name}: Read permission denied"
                            null
                        } catch (t: Throwable) {
                            skippedCount++
                            warnings += "${node.name}: ${t.message ?: "Read failed"}"
                            null
                        }

                        if (FileFormatValidator.isImageHeader(headerType)) {
                            validImageNodes += node
                        } else if (headerType == null && warnings.none { it.startsWith("${node.name}:") }) {
                            skippedCount++
                            warnings += "${node.name}: Corrupted or invalid image header"
                        } else if (!FileFormatValidator.isImageHeader(headerType) && headerType != null) {
                            skippedCount++
                            warnings += "${node.name}: File content does not match supported image format"
                        }
                    }

                    null -> {
                        skippedCount++
                        warnings += "${node.name}: Unsupported file format (supported: CBZ, ZIP, JPG, PNG, WEBP)"
                    }
                }
            }

            // Import selected valid standalone / batch images
            if (validImageNodes.isNotEmpty()) {
                val sortedImages = validImageNodes.sortedWith { a, b ->
                    NaturalOrderComparator.compare(a.name, b.name)
                }
                val firstNode = sortedImages.first()
                val inferred = ComicInfoMetadataParser.inferFromDisplayName(firstNode.name)
                val seriesTitle = if (sortedImages.size > 1) {
                    inferred.seriesTitle
                } else {
                    inferred.chapterTitle
                }
                val sourceKey = "local-img:${firstNode.uri}"
                val coverUri = thumbnailGenerator.generateFromImageStream(
                    cacheKey = sourceKey,
                    openStream = firstNode::openInputStream
                ) ?: firstNode.uri.toString()

                val formatTag = FileFormatValidator.extensionOf(firstNode.name)
                    .uppercase(Locale.ROOT)
                    .ifBlank { "IMG" }

                val now = System.currentTimeMillis()
                val mangaId = mangaRepository.upsertManga(
                    MangaUpsertRequest(
                        sourceId = MangaSource.LOCAL_SOURCE_ID,
                        sourceMangaKey = sourceKey,
                        title = seriesTitle,
                        author = inferred.author,
                        description = "Imported local image publication (${sortedImages.size} page${if (sortedImages.size == 1) "" else "s"}).",
                        coverUri = coverUri,
                        publicUri = firstNode.uri.toString(),
                        formatLabel = formatTag,
                        coverPaletteIndex = paletteForTitle(seriesTitle),
                        inLibrary = true,
                        readingStatus = ReadingStatus.PLAN_TO_READ,
                        timestampMillis = now
                    )
                )

                val encodedSource = if (sortedImages.size == 1) {
                    firstNode.uri.toString()
                } else {
                    Json.encodeToString(sortedImages.map { it.uri.toString() })
                }

                chapterRepository.upsertChapter(
                    ChapterUpsertRequest(
                        mangaId = mangaId,
                        sourceChapterKey = "img-batch:${firstNode.uri}",
                        chapterNumber = inferred.chapterNumber ?: 1.0,
                        title = if (sortedImages.size == 1) "Single Illustration" else "Chapter 1",
                        sourceUri = encodedSource,
                        sourceFormat = ChapterSourceFormat.SINGLE_IMAGE,
                        pageCount = sortedImages.size,
                        dateAdded = now
                    )
                )

                importedMangaIds += mangaId
                importedChapterCount++
            }

            if (importedChapterCount == 0) {
                val primaryReason = warnings.firstOrNull()
                    ?: "No valid CBZ, ZIP, or supported image files could be imported"
                AppResult.Error(primaryReason)
            } else {
                AppResult.Success(
                    ImportSummary(
                        importedMangaIds = importedMangaIds.toList(),
                        importedMangaCount = importedMangaIds.size,
                        importedChapterCount = importedChapterCount,
                        skippedCount = skippedCount,
                        warnings = warnings
                    )
                )
            }
        }

    override suspend fun importFolderTree(treeUri: Uri): AppResult<ImportSummary> =
        withContext(dispatchers.io) {
            SafDocumentScanner.takePersistableReadPermissionIfSupported(context, treeUri)
            sourceRepository.ensureLocalSourceRegistered()

            val rootDir = try {
                SafDocumentScanner.resolveDirectoryTree(context, treeUri)
            } catch (sec: SecurityException) {
                return@withContext AppResult.Error("Permission denied for selected folder", sec)
            } catch (t: Throwable) {
                return@withContext AppResult.Error(
                    "Unable to access selected folder: ${t.message ?: "I/O error"}",
                    t
                )
            } ?: return@withContext AppResult.Error("Selected folder could not be opened")

            val children = try {
                rootDir.listChildren()
            } catch (t: Throwable) {
                return@withContext AppResult.Error(
                    "Failed to list files inside folder '${rootDir.name}'",
                    t
                )
            }

            val warnings = mutableListOf<String>()
            var skippedCount = 0

            val directValidImages = mutableListOf<LocalDocumentNode>()
            val childCbzNodes = mutableListOf<LocalDocumentNode>()
            val childDirectories = mutableListOf<LocalDocumentNode>()

            for (child in children) {
                if (FileFormatValidator.isSystemJunkEntry(child.name)) continue
                when {
                    child.isDirectory -> childDirectories += child
                    child.isFile && FileFormatValidator.isArchiveName(child.name) -> childCbzNodes += child
                    child.isFile && FileFormatValidator.isSupportedImageName(child.name) -> {
                        val header = runCatching {
                            child.openInputStream()?.use(FileFormatValidator::sniffBinaryHeader)
                        }.getOrNull()
                        if (FileFormatValidator.isImageHeader(header)) {
                            directValidImages += child
                        } else {
                            skippedCount++
                            warnings += "${child.name}: Invalid or corrupted image file"
                        }
                    }
                    child.isFile -> {
                        skippedCount++
                    }
                }
            }

            directValidImages.sortWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
            childCbzNodes.sortWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
            childDirectories.sortWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }

            val inferredSeries = ComicInfoMetadataParser.inferFromDisplayName(rootDir.name)
            val mangaTitle = inferredSeries.seriesTitle.ifBlank { rootDir.name }
            val sourceMangaKey = "local-folder:${rootDir.uri}"
            val now = System.currentTimeMillis()

            // Collect valid chapter candidates across direct images, subfolders, and child CBZs
            data class PendingChapter(
                val sourceKey: String,
                val number: Double,
                val title: String,
                val sourceUri: String,
                val format: ChapterSourceFormat,
                val pageCount: Int,
                val coverExtractor: () -> String?
            )

            val pendingChapters = mutableListOf<PendingChapter>()
            var seriesAuthor = inferredSeries.author
            var seriesDescription = ""

            if (directValidImages.isNotEmpty()) {
                val firstPage = directValidImages.first()
                val chapterTitle = if (childDirectories.isEmpty() && childCbzNodes.isEmpty()) {
                    "Chapter 1"
                } else {
                    mangaTitle
                }
                pendingChapters += PendingChapter(
                    sourceKey = "folder-root:${rootDir.uri}",
                    number = inferredSeries.chapterNumber ?: 1.0,
                    title = chapterTitle,
                    sourceUri = rootDir.uri.toString(),
                    format = ChapterSourceFormat.IMAGE_FOLDER,
                    pageCount = directValidImages.size,
                    coverExtractor = {
                        thumbnailGenerator.generateFromImageStream(
                            cacheKey = sourceMangaKey,
                            openStream = firstPage::openInputStream
                        ) ?: firstPage.uri.toString()
                    }
                )
            }

            var nextFallbackNumber = (pendingChapters.size + 1).toDouble()

            for (subDir in childDirectories) {
                val subImages = subDir.listChildren()
                    .filter { img ->
                        img.isFile &&
                            FileFormatValidator.isSupportedImageName(img.name) &&
                            FileFormatValidator.isImageHeader(
                                runCatching {
                                    img.openInputStream()?.use(FileFormatValidator::sniffBinaryHeader)
                                }.getOrNull()
                            )
                    }
                    .sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }

                if (subImages.isNotEmpty()) {
                    val subInferred = ComicInfoMetadataParser.inferFromDisplayName(subDir.name)
                    val chNum = subInferred.chapterNumber ?: nextFallbackNumber
                    nextFallbackNumber = chNum + 1.0
                    val firstImg = subImages.first()
                    pendingChapters += PendingChapter(
                        sourceKey = "subfolder:${subDir.uri}",
                        number = chNum,
                        title = subInferred.chapterTitle,
                        sourceUri = subDir.uri.toString(),
                        format = ChapterSourceFormat.IMAGE_FOLDER,
                        pageCount = subImages.size,
                        coverExtractor = {
                            thumbnailGenerator.generateFromImageStream(
                                cacheKey = sourceMangaKey,
                                openStream = firstImg::openInputStream
                            ) ?: firstImg.uri.toString()
                        }
                    )
                }
            }

            for (cbzNode in childCbzNodes) {
                when (val inspected = CbzArchiveInspector.inspect(cbzNode::openInputStream)) {
                    is AppResult.Error -> {
                        skippedCount++
                        warnings += "${cbzNode.name}: ${inspected.message}"
                    }
                    is AppResult.Success -> {
                        val info = inspected.data.comicInfo
                        val cbzInferred = ComicInfoMetadataParser.inferFromDisplayName(cbzNode.name)
                        if (seriesAuthor.isBlank() && !info?.writer.isNullOrBlank()) {
                            seriesAuthor = info?.writer.orEmpty()
                        }
                        if (seriesDescription.isBlank() && !info?.summary.isNullOrBlank()) {
                            seriesDescription = info?.summary.orEmpty()
                        }
                        val chNum = info?.number ?: cbzInferred.chapterNumber ?: nextFallbackNumber
                        nextFallbackNumber = chNum + 1.0
                        val chTitle = info?.title?.takeIf { it.isNotBlank() }
                            ?: cbzInferred.chapterTitle

                        pendingChapters += PendingChapter(
                            sourceKey = "folder-cbz:${cbzNode.uri}",
                            number = chNum,
                            title = chTitle,
                            sourceUri = cbzNode.uri.toString(),
                            format = ChapterSourceFormat.CBZ,
                            pageCount = inspected.data.pageCount,
                            coverExtractor = {
                                thumbnailGenerator.generateFromCbzEntry(
                                    cacheKey = sourceMangaKey,
                                    entryPath = inspected.data.coverEntryPath,
                                    openArchiveStream = cbzNode::openInputStream,
                                    archiveUri = cbzNode.uri
                                )
                            }
                        )
                    }
                }
            }

            if (pendingChapters.isEmpty()) {
                val msg = warnings.firstOrNull()
                    ?: "Folder '${rootDir.name}' contains no valid CBZ/ZIP archives or JPG, PNG, WEBP images"
                return@withContext AppResult.Error(msg)
            }

            val coverUri = pendingChapters.first().coverExtractor()
            val finalDescription = seriesDescription.ifBlank {
                "Imported local folder '${rootDir.name}' (${pendingChapters.size} chapter${if (pendingChapters.size == 1) "" else "s"})."
            }

            val mangaId = mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = sourceMangaKey,
                    title = mangaTitle,
                    author = seriesAuthor,
                    description = finalDescription,
                    coverUri = coverUri,
                    publicUri = rootDir.uri.toString(),
                    formatLabel = "FOLDER",
                    coverPaletteIndex = paletteForTitle(mangaTitle),
                    inLibrary = true,
                    readingStatus = ReadingStatus.PLAN_TO_READ,
                    timestampMillis = now
                )
            )

            chapterRepository.upsertChapters(
                pendingChapters.map { pending ->
                    ChapterUpsertRequest(
                        mangaId = mangaId,
                        sourceChapterKey = pending.sourceKey,
                        chapterNumber = pending.number,
                        title = pending.title,
                        sourceUri = pending.sourceUri,
                        sourceFormat = pending.format,
                        pageCount = pending.pageCount,
                        dateAdded = now
                    )
                }
            )

            AppResult.Success(
                ImportSummary(
                    importedMangaIds = listOf(mangaId),
                    importedMangaCount = 1,
                    importedChapterCount = pendingChapters.size,
                    skippedCount = skippedCount,
                    warnings = warnings
                )
            )
        }

    private suspend fun importSingleCbzNode(node: LocalDocumentNode): AppResult<Long> {
        val inspection = when (val res = CbzArchiveInspector.inspect(node::openInputStream)) {
            is AppResult.Error -> return res
            is AppResult.Success -> res.data
        }

        val info = inspection.comicInfo
        val inferred = ComicInfoMetadataParser.inferFromDisplayName(node.name)
        val archiveFormatLabel = if (FileFormatValidator.extensionOf(node.name) == "zip") {
            "ZIP"
        } else {
            "CBZ"
        }

        val hasExplicitSeriesGrouping = !info?.series.isNullOrBlank() || inferred.chapterNumber != null
        val seriesTitle = info?.series?.takeIf { it.isNotBlank() } ?: inferred.seriesTitle
        val chapterTitle = info?.title?.takeIf { it.isNotBlank() } ?: inferred.chapterTitle
        val chapterNumber = info?.number ?: inferred.chapterNumber ?: 1.0
        val author = info?.writer?.takeIf { it.isNotBlank() } ?: inferred.author
        val summary = info?.summary?.takeIf { it.isNotBlank() }
            ?: "Imported local $archiveFormatLabel archive (${inspection.pageCount} pages)."

        val sourceMangaKey = if (hasExplicitSeriesGrouping) {
            "local-series:${seriesTitle.trim().lowercase(Locale.ROOT)}"
        } else {
            "local-cbz:${node.uri}"
        }

        val existingMangaId = mangaRepository.getMangaIdBySourceKey(
            sourceId = MangaSource.LOCAL_SOURCE_ID,
            sourceMangaKey = sourceMangaKey
        )
        val existingManga = existingMangaId?.let { mangaRepository.getMangaById(it) }

        val coverUri = existingManga?.coverUri ?: thumbnailGenerator.generateFromCbzEntry(
            cacheKey = sourceMangaKey,
            entryPath = inspection.coverEntryPath,
            openArchiveStream = node::openInputStream,
            archiveUri = node.uri
        )

        val now = System.currentTimeMillis()
        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = MangaSource.LOCAL_SOURCE_ID,
                sourceMangaKey = sourceMangaKey,
                title = seriesTitle,
                author = author.ifBlank { existingManga?.author.orEmpty() },
                description = if (!existingManga?.description.isNullOrBlank() && info?.summary.isNullOrBlank()) {
                    existingManga?.description.orEmpty()
                } else {
                    summary
                },
                coverUri = coverUri,
                publicUri = node.uri.toString(),
                formatLabel = archiveFormatLabel,
                coverPaletteIndex = paletteForTitle(seriesTitle),
                inLibrary = true,
                readingStatus = existingManga?.status ?: ReadingStatus.PLAN_TO_READ,
                isFavorite = existingManga?.isFavorite ?: false,
                timestampMillis = now
            )
        )

        chapterRepository.upsertChapter(
            ChapterUpsertRequest(
                mangaId = mangaId,
                sourceChapterKey = "cbz:${node.uri}",
                chapterNumber = chapterNumber,
                title = chapterTitle,
                sourceUri = node.uri.toString(),
                sourceFormat = ChapterSourceFormat.CBZ,
                pageCount = inspection.pageCount,
                dateAdded = now
            )
        )

        val genres = info?.genres.orEmpty()
        if (genres.isNotEmpty()) {
            val categoryIds = genres.map { genreName ->
                categoryRepository.createCategory(genreName)
            }.toSet()
            categoryRepository.setCategoriesForManga(mangaId, categoryIds)
        }

        return AppResult.Success(mangaId)
    }

    override suspend fun syncWatchedFolder(treeUri: Uri): AppResult<ImportSummary> =
        withContext(dispatchers.io) {
            SafDocumentScanner.takePersistableReadPermissionIfSupported(context, treeUri)
            val rootNode = SafDocumentScanner.resolveDirectoryTree(context, treeUri)
                ?: return@withContext AppResult.Error("Unable to open watched folder")

            val existingLocalManga = mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID)
            val existingChapterUris = HashSet<String>()
            val existingFolderCounts = HashMap<String, Int>()
            for (manga in existingLocalManga) {
                val chapters = chapterRepository.observeChaptersForManga(manga.id).first()
                for (ch in chapters) {
                    if (ch.sourceUri.isNotBlank()) {
                        existingChapterUris += ch.sourceUri
                        existingFolderCounts[ch.sourceUri] = ch.totalPages
                    }
                }
            }

            val children = rootNode.listChildren()
            val directImages = children.filter {
                it.isFile && FileFormatValidator.isSupportedImageName(it.name)
            }
            val rootKeyUri = rootNode.uri.toString()
            if (directImages.isNotEmpty()) {
                val previousCount = existingFolderCounts[rootKeyUri]
                if (previousCount != null && previousCount == directImages.size) {
                    return@withContext AppResult.Success(
                        ImportSummary(
                            importedMangaIds = emptyList(),
                            importedMangaCount = 0,
                            importedChapterCount = 0,
                            skippedCount = 1
                        )
                    )
                }
                return@withContext importFolderTree(treeUri)
            }

            val newDocumentUris = ArrayList<Uri>()
            var hasChangedSubFolder = false
            val changedFileSubFolderUris = ArrayList<Uri>()
            var skippedExisting = 0

            for (child in children) {
                when {
                    child.isFile && FileFormatValidator.isArchiveName(child.name) -> {
                        val childUriStr = child.uri.toString()
                        if (childUriStr in existingChapterUris) {
                            skippedExisting++
                        } else {
                            newDocumentUris += child.uri
                        }
                    }
                    child.isDirectory -> {
                        val subChildren = child.listChildren()
                        val subImages = subChildren.filter {
                            it.isFile && FileFormatValidator.isSupportedImageName(it.name)
                        }
                        val subArchives = subChildren.filter {
                            it.isFile && FileFormatValidator.isArchiveName(it.name)
                        }
                        var subFolderNeedsSync = false
                        if (subImages.isNotEmpty()) {
                            if (existingFolderCounts[child.uri.toString()] != subImages.size) {
                                subFolderNeedsSync = true
                            } else {
                                skippedExisting++
                            }
                        }
                        for (subArch in subArchives) {
                            if (subArch.uri.toString() in existingChapterUris) {
                                skippedExisting++
                            } else {
                                newDocumentUris += subArch.uri
                            }
                        }
                        if (subFolderNeedsSync) {
                            hasChangedSubFolder = true
                            if (child.uri.scheme.equals("file", ignoreCase = true)) {
                                changedFileSubFolderUris += child.uri
                            }
                        }
                    }
                }
            }

            if (newDocumentUris.isEmpty() && !hasChangedSubFolder) {
                return@withContext AppResult.Success(
                    ImportSummary(
                        importedMangaIds = emptyList(),
                        importedMangaCount = 0,
                        importedChapterCount = 0,
                        skippedCount = skippedExisting
                    )
                )
            }

            val aggregatedMangaIds = LinkedHashSet<Long>()
            var aggregatedChapters = 0
            var aggregatedSkipped = skippedExisting
            val aggregatedWarnings = mutableListOf<String>()

            if (newDocumentUris.isNotEmpty()) {
                when (val docSummary = importDocuments(newDocumentUris)) {
                    is AppResult.Success -> {
                        aggregatedMangaIds += docSummary.data.importedMangaIds
                        aggregatedChapters += docSummary.data.importedChapterCount
                        aggregatedSkipped += docSummary.data.skippedCount
                        aggregatedWarnings += docSummary.data.warnings
                    }
                    is AppResult.Error -> aggregatedWarnings += docSummary.message
                }
            }

            if (hasChangedSubFolder) {
                val targets = if (changedFileSubFolderUris.size == children.count { it.isDirectory } ||
                    changedFileSubFolderUris.isNotEmpty() && treeUri.scheme.equals("file", ignoreCase = true)
                ) {
                    changedFileSubFolderUris
                } else {
                    listOf(treeUri)
                }
                val beforeKeys = HashSet<Pair<Long, String>>()
                for (manga in mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID)) {
                    for (ch in chapterRepository.observeChaptersForManga(manga.id).first()) {
                        beforeKeys += manga.id to ch.sourceChapterKey
                    }
                }
                for (target in targets) {
                    when (val folderSummary = importFolderTree(target)) {
                        is AppResult.Success -> {
                            aggregatedMangaIds += folderSummary.data.importedMangaIds
                            aggregatedWarnings += folderSummary.data.warnings
                        }
                        is AppResult.Error -> aggregatedWarnings += folderSummary.message
                    }
                }
                var newlyAddedFolderChapters = 0
                for (manga in mangaRepository.getMangaBySource(MangaSource.LOCAL_SOURCE_ID)) {
                    for (ch in chapterRepository.observeChaptersForManga(manga.id).first()) {
                        if ((manga.id to ch.sourceChapterKey) !in beforeKeys) {
                            newlyAddedFolderChapters++
                            aggregatedMangaIds += manga.id
                        }
                    }
                }
                aggregatedChapters += newlyAddedFolderChapters
            }

            AppResult.Success(
                ImportSummary(
                    importedMangaIds = aggregatedMangaIds.toList(),
                    importedMangaCount = aggregatedMangaIds.size,
                    importedChapterCount = aggregatedChapters,
                    skippedCount = aggregatedSkipped,
                    warnings = aggregatedWarnings
                )
            )
        }

    private fun paletteForTitle(title: String): Int = abs(title.hashCode()) % 6
}
