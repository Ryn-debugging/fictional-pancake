package com.mangaflow.app.data.importer

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.core.util.SupportedLocalFileType
import java.io.FilterInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Validated metadata and natural-sorted page entry index of a `.cbz` archive.
 */
data class CbzInspectionResult(
    val pageEntryPaths: List<String>,
    val coverEntryPath: String,
    val comicInfo: ComicInfoMetadata?
) {
    val pageCount: Int
        get() = pageEntryPaths.size
}

/**
 * Memory-safe streaming inspector for `.cbz` (ZIP) comic archives.
 * Validates ZIP magic header, guards against zip-slip paths and corrupted streams,
 * extracts optional `ComicInfo.xml`, and indexes natural-sorted image entries without
 * loading page bitmaps into memory.
 */
object CbzArchiveInspector {

    private const val MAX_COMIC_INFO_BYTES = 512 * 1024 // 512 KiB safety bound

    fun inspect(openStream: () -> InputStream?): AppResult<CbzInspectionResult> {
        val rawStream = try {
            openStream()
        } catch (sec: SecurityException) {
            return AppResult.Error("Read permission denied for CBZ archive", sec)
        } catch (t: Throwable) {
            return AppResult.Error("Unable to open CBZ archive: ${t.message ?: "I/O error"}", t)
        } ?: return AppResult.Error("CBZ archive stream could not be opened")

        return rawStream.use { stream ->
            val pushback = PushbackInputStream(stream, 12)
            val header = ByteArray(4)
            val headerRead = try {
                pushback.read(header)
            } catch (t: Throwable) {
                return@use AppResult.Error("Failed to read archive header", t)
            }

            if (headerRead < 4 ||
                FileFormatValidator.sniffBinaryHeader(header, headerRead) != SupportedLocalFileType.CBZ
            ) {
                return@use AppResult.Error("Invalid CBZ file: missing ZIP header signature")
            }
            pushback.unread(header, 0, headerRead)

            val imageEntries = mutableListOf<String>()
            var comicInfo: ComicInfoMetadata? = null
            var verifiedAtLeastOneImageHeader = false

            try {
                ZipInputStream(pushback).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val entryName = entry.name.orEmpty()
                        if (!entry.isDirectory && !FileFormatValidator.isSystemJunkEntry(entryName)) {
                            val baseName = entryName.substringAfterLast('/').substringAfterLast('\\')
                            if (baseName.equals("ComicInfo.xml", ignoreCase = true)) {
                                comicInfo = ComicInfoMetadataParser.parse(
                                    NonClosingBoundedInputStream(zip, MAX_COMIC_INFO_BYTES)
                                )
                            } else if (FileFormatValidator.isSupportedImageName(entryName)) {
                                val probe = ByteArray(12)
                                val probeLen = readUpTo(zip, probe)
                                val sniffed = FileFormatValidator.sniffBinaryHeader(probe, probeLen)
                                if (FileFormatValidator.isImageHeader(sniffed)) {
                                    verifiedAtLeastOneImageHeader = true
                                    imageEntries += entryName
                                }
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } catch (ze: ZipException) {
                return@use AppResult.Error("Corrupted CBZ archive: ${ze.message ?: "invalid ZIP structure"}", ze)
            } catch (t: Throwable) {
                return@use AppResult.Error("Malformed or truncated CBZ archive: ${t.message ?: "read error"}", t)
            }

            if (imageEntries.isEmpty() || !verifiedAtLeastOneImageHeader) {
                return@use AppResult.Error(
                    "CBZ archive contains no valid JPG, JPEG, PNG, or WEBP image pages"
                )
            }

            val sortedPages = imageEntries.sortedWith(NaturalOrderComparator)
            AppResult.Success(
                CbzInspectionResult(
                    pageEntryPaths = sortedPages,
                    coverEntryPath = sortedPages.first(),
                    comicInfo = comicInfo
                )
            )
        }
    }

    private fun readUpTo(stream: InputStream, target: ByteArray): Int {
        var offset = 0
        while (offset < target.size) {
            val read = stream.read(target, offset, target.size - offset)
            if (read <= 0) break
            offset += read
        }
        return offset
    }

    /**
     * Prevents XML parsers from closing the parent [ZipInputStream] while enforcing a byte cap.
     */
    private class NonClosingBoundedInputStream(
        delegate: InputStream,
        private val maxBytes: Int
    ) : FilterInputStream(delegate) {
        private var bytesRead = 0

        override fun read(): Int {
            if (bytesRead >= maxBytes) return -1
            val b = super.read()
            if (b != -1) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (bytesRead >= maxBytes) return -1
            val allowed = len.coerceAtMost(maxBytes - bytesRead)
            val count = super.read(b, off, allowed)
            if (count > 0) bytesRead += count
            return count
        }

        override fun close() {
            // Intentionally keep parent ZipInputStream open for subsequent entries
        }
    }
}
