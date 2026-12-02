package com.mangaflow.app.core.util

import java.io.InputStream
import java.util.Locale

/**
 * Supported local import file classifications defined in PRD §4.3.
 */
enum class SupportedLocalFileType {
    CBZ,
    PDF,
    JPEG,
    PNG,
    WEBP
}

/**
 * Validates file names, extensions, OS metadata exclusions, and binary magic-byte headers
 * for safe local import handling.
 */
object FileFormatValidator {

    private val SupportedImageExtensions = setOf("jpg", "jpeg", "png", "webp")

    fun isSystemJunkEntry(path: String): Boolean {
        val normalized = path.replace('\\', '/').trim('/')
        if (normalized.isEmpty()) return true
        val segments = normalized.split('/')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) || it == ".." }) {
            return true
        }
        val fileName = segments.last()
        return fileName.startsWith("._") ||
            fileName.startsWith(".") ||
            fileName.equals("Thumbs.db", ignoreCase = true) ||
            fileName.equals("desktop.ini", ignoreCase = true)
    }

    fun extensionOf(fileNameOrPath: String): String =
        fileNameOrPath
            .substringAfterLast('/', fileNameOrPath)
            .substringAfterLast('\\')
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)

    fun isSupportedImageName(fileNameOrPath: String): Boolean {
        if (isSystemJunkEntry(fileNameOrPath)) return false
        return extensionOf(fileNameOrPath) in SupportedImageExtensions
    }

    fun isArchiveName(fileNameOrPath: String): Boolean {
        if (isSystemJunkEntry(fileNameOrPath)) return false
        val ext = extensionOf(fileNameOrPath)
        return ext == "cbz" || ext == "zip"
    }

    fun isCbzName(fileNameOrPath: String): Boolean = isArchiveName(fileNameOrPath)

    fun isPdfName(fileNameOrPath: String): Boolean {
        if (isSystemJunkEntry(fileNameOrPath)) return false
        return extensionOf(fileNameOrPath) == "pdf"
    }

    fun classifyByExtension(fileNameOrPath: String): SupportedLocalFileType? {
        if (isSystemJunkEntry(fileNameOrPath)) return null
        return when (extensionOf(fileNameOrPath)) {
            "cbz", "zip" -> SupportedLocalFileType.CBZ
            "pdf" -> SupportedLocalFileType.PDF
            "jpg", "jpeg" -> SupportedLocalFileType.JPEG
            "png" -> SupportedLocalFileType.PNG
            "webp" -> SupportedLocalFileType.WEBP
            else -> null
        }
    }

    fun mimeTypeForFilename(fileNameOrPath: String): String? = when (extensionOf(fileNameOrPath)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "cbz" -> "application/vnd.comicbook+zip"
        "zip" -> "application/zip"
        "pdf" -> "application/pdf"
        else -> null
    }

    /**
     * Reads up to the first 12 bytes from [inputStream] to detect binary file format
     * regardless of file extension.
     */
    fun sniffBinaryHeader(inputStream: InputStream): SupportedLocalFileType? {
        val header = ByteArray(12)
        var totalRead = 0
        while (totalRead < header.size) {
            val count = inputStream.read(header, totalRead, header.size - totalRead)
            if (count <= 0) break
            totalRead += count
        }
        return sniffBinaryHeader(header, totalRead)
    }

    fun sniffBinaryHeader(bytes: ByteArray, length: Int = bytes.size): SupportedLocalFileType? {
        if (length < 3) return null

        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return SupportedLocalFileType.JPEG
        }

        // ZIP / CBZ local file header: 50 4B 03 04 ("PK\x03\x04")
        if (length >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        ) {
            return SupportedLocalFileType.CBZ
        }

        // PDF magic header: "%PDF-" (25 50 44 46 2D), tolerating optional UTF-8 BOM or leading whitespace
        var pdfStart = 0
        if (length >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            pdfStart = 3
        }
        while (pdfStart < length && (
                bytes[pdfStart] == 0x20.toByte() ||
                    bytes[pdfStart] == 0x09.toByte() ||
                    bytes[pdfStart] == 0x0A.toByte() ||
                    bytes[pdfStart] == 0x0D.toByte()
                )
        ) {
            pdfStart++
        }
        if (length - pdfStart >= 5 &&
            bytes[pdfStart] == 0x25.toByte() &&
            bytes[pdfStart + 1] == 0x50.toByte() &&
            bytes[pdfStart + 2] == 0x44.toByte() &&
            bytes[pdfStart + 3] == 0x46.toByte() &&
            bytes[pdfStart + 4] == 0x2D.toByte()
        ) {
            return SupportedLocalFileType.PDF
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (length >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return SupportedLocalFileType.PNG
        }

        // WEBP: "RIFF" .... "WEBP"
        if (length >= 12 &&
            bytes[0] == 0x52.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() &&
            bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() &&
            bytes[11] == 0x50.toByte()
        ) {
            return SupportedLocalFileType.WEBP
        }

        return null
    }

    fun isImageHeader(type: SupportedLocalFileType?): Boolean =
        type == SupportedLocalFileType.JPEG ||
            type == SupportedLocalFileType.PNG ||
            type == SupportedLocalFileType.WEBP
}
