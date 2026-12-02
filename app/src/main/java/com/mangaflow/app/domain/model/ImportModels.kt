package com.mangaflow.app.domain.model

/**
 * Outcome summary of a local SAF import batch.
 */
data class ImportSummary(
    val importedMangaIds: List<Long>,
    val importedMangaCount: Int,
    val importedChapterCount: Int,
    val skippedCount: Int = 0,
    val warnings: List<String> = emptyList()
)

/**
 * Descriptor locating a single comic/manga page image for memory-safe streaming in the Reader.
 */
sealed interface ReaderPageSource {
    /**
     * Streams a single image entry ([entryPath]) inside a `.cbz` archive ([archiveUri]).
     */
    data class CbzEntry(
        val archiveUri: String,
        val entryPath: String
    ) : ReaderPageSource

    /**
     * Renders a single 0-indexed page ([pageIndex]) from a local `.pdf` document ([pdfUri]).
     */
    data class PdfPage(
        val pdfUri: String,
        val pageIndex: Int
    ) : ReaderPageSource

    /**
     * Loads a direct SAF document or local file image URI ([uri]).
     */
    data class DirectUri(
        val uri: String
    ) : ReaderPageSource
}
