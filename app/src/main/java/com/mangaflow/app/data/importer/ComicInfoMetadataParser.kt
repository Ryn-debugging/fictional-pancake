package com.mangaflow.app.data.importer

import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Metadata extracted from a `ComicInfo.xml` descriptor inside a `.cbz` archive.
 */
data class ComicInfoMetadata(
    val series: String? = null,
    val title: String? = null,
    val number: Double? = null,
    val writer: String? = null,
    val summary: String? = null,
    val genres: List<String> = emptyList(),
    val pageCount: Int? = null
)

/**
 * Safe DOM/stream extractor for `ComicInfo.xml` (hardened against external entities and compatible
 * across Android runtime and pure JVM unit tests) plus fallback filename heuristics.
 */
object ComicInfoMetadataParser {

    private val AuthorBracketRegex = Regex("""^\s*\[([^\]]+)]\s*(.+)$""")
    private val ChapterPatternRegex = Regex(
        """(?i)(?:ch(?:apter)?|ep(?:isode)?|vol(?:ume)?|#)\.?\s*0*(\d+(?:\.\d+)?)"""
    )
    private val TrailingNumberRegex = Regex("""(?:^|[\s_-])0*(\d+(?:\.\d+)?)\s*$""")

    /**
     * Parses `ComicInfo.xml` from [inputStream].
     * Malformed XML is caught safely and returns `null` so archive import still succeeds.
     */
    fun parse(inputStream: InputStream): ComicInfoMetadata? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            }
            runCatching {
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
        }
        val document = factory.newDocumentBuilder().parse(inputStream)
        val root = document.documentElement ?: return null

        var series: String? = null
        var title: String? = null
        var number: Double? = null
        var writer: String? = null
        var penciller: String? = null
        var summary: String? = null
        var genres: List<String> = emptyList()
        var pageCount: Int? = null

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val element = node as Element
                val text = element.textContent?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    when (element.tagName.lowercase()) {
                        "series" -> series = text
                        "title" -> title = text
                        "number" -> number = text.toDoubleOrNull()
                        "writer" -> writer = text
                        "penciller" -> penciller = text
                        "summary" -> summary = text
                        "genre" -> {
                            genres = text.split(',', ';')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                        }
                        "pagecount" -> pageCount = text.toIntOrNull()
                    }
                }
            }
        }

        ComicInfoMetadata(
            series = series,
            title = title,
            number = number,
            writer = writer ?: penciller,
            summary = summary,
            genres = genres,
            pageCount = pageCount
        )
    }.getOrNull()

    /**
     * Extracts clean series title, optional bracketed author, and chapter number from a filename
     * or folder name when `ComicInfo.xml` is unavailable.
     */
    fun inferFromDisplayName(rawName: String): InferredNameMetadata {
        val withoutExt = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""(?i)\.(cbz|zip|pdf|jpg|jpeg|png|webp)$"""), "")
            .replace('_', ' ')
            .trim()

        var author = ""
        var workingTitle = withoutExt
        val bracketMatch = AuthorBracketRegex.matchEntire(workingTitle)
        if (bracketMatch != null) {
            author = bracketMatch.groupValues[1].trim()
            workingTitle = bracketMatch.groupValues[2].trim()
        }

        val explicitChapterMatch = ChapterPatternRegex.find(workingTitle)
        val chapterNumber = explicitChapterMatch?.groupValues?.get(1)?.toDoubleOrNull()
            ?: TrailingNumberRegex.find(workingTitle)?.groupValues?.get(1)?.toDoubleOrNull()

        val seriesCandidate = if (explicitChapterMatch != null) {
            workingTitle.substring(0, explicitChapterMatch.range.first)
                .trim(' ', '-', '—', ':', '_', '.')
                .ifBlank { workingTitle }
        } else {
            workingTitle.ifBlank { "Untitled Manga" }
        }

        return InferredNameMetadata(
            seriesTitle = seriesCandidate,
            chapterTitle = workingTitle.ifBlank { "Chapter 1" },
            author = author,
            chapterNumber = chapterNumber
        )
    }
}

data class InferredNameMetadata(
    val seriesTitle: String,
    val chapterTitle: String,
    val author: String,
    val chapterNumber: Double?
)
