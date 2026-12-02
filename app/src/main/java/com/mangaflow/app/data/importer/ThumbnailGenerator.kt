package com.mangaflow.app.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Generates downsampled local cover thumbnails inside `context.filesDir/thumbnails/`
 * without decoding full-resolution comic pages into memory when avoidable.
 */
class ThumbnailGenerator(
    private val context: Context,
    private val thumbnailsDirOverride: File? = null
) {
    private val thumbnailsDir: File
        get() = (thumbnailsDirOverride ?: File(context.filesDir, "thumbnails")).apply { mkdirs() }

    /**
     * Generates a cached thumbnail from a direct image stream and returns a `file://` URI string,
     * or `null` if the stream cannot be decoded as a bitmap.
     */
    fun generateFromImageStream(
        cacheKey: String,
        openStream: () -> InputStream?
    ): String? = runCatching {
        val rawBytes = openStream()?.use { stream ->
            readBoundedBytes(stream, MAX_COVER_SOURCE_BYTES)
        } ?: return null

        decodeAndWriteThumbnail(cacheKey = cacheKey, imageBytes = rawBytes)
    }.getOrNull()

    /**
     * Extracts [entryPath] from a `.cbz` archive using O(1) random access when [archiveUri] is
     * seekable, falling back cleanly to [openArchiveStream].
     */
    fun generateFromCbzEntry(
        cacheKey: String,
        entryPath: String,
        openArchiveStream: () -> InputStream?,
        archiveUri: Uri? = null
    ): String? = runCatching {
        val entryBytes = if (archiveUri != null) {
            runCatching {
                CbzRandomAccess.readEntryBytes(
                    context = context,
                    archiveUri = archiveUri,
                    entryPath = entryPath,
                    maxBytes = MAX_COVER_SOURCE_BYTES,
                    openFallbackStream = openArchiveStream
                )
            }.getOrNull()
        } else {
            null
        } ?: openArchiveStream()?.use { archiveStream ->
            ZipInputStream(archiveStream).use { zip ->
                var entry = zip.nextEntry
                var matchedBytes: ByteArray? = null
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == entryPath) {
                        matchedBytes = readBoundedBytes(zip, MAX_COVER_SOURCE_BYTES)
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
                matchedBytes
            }
        } ?: return null

        decodeAndWriteThumbnail(cacheKey = cacheKey, imageBytes = entryBytes)
    }.getOrNull()

    /**
     * Renders page 0 of a local `.pdf` document at cover dimensions and writes a cached WebP thumbnail.
     */
    fun generateFromPdfFirstPage(
        cacheKey: String,
        pdfUri: Uri,
        openFallbackStream: (() -> InputStream?)? = null
    ): String? = runCatching {
        val rendered = PdfDocumentHelper.renderPage(
            context = context,
            pdfUri = pdfUri,
            pageIndex = 0,
            requestedWidthPx = TARGET_WIDTH_PX,
            requestedHeightPx = TARGET_HEIGHT_PX,
            openFallbackStream = openFallbackStream
        )
        writeThumbnailBitmap(cacheKey = cacheKey, bitmap = rendered)
    }.getOrNull()

    private fun writeThumbnailBitmap(cacheKey: String, bitmap: Bitmap): String {
        val scaled = scaleDownIfNeeded(bitmap, TARGET_WIDTH_PX, TARGET_HEIGHT_PX)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }

        val outputFile = File(thumbnailsDir, "cover_${sha256Short(cacheKey)}.webp")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        FileOutputStream(outputFile).use { out ->
            scaled.compress(format, 82, out)
        }
        scaled.recycle()

        return Uri.fromFile(outputFile).toString()
    }

    private fun decodeAndWriteThumbnail(cacheKey: String, imageBytes: ByteArray): String? {
        if (imageBytes.isEmpty()) return null

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, boundsOptions)
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return null
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                width = boundsOptions.outWidth,
                height = boundsOptions.outHeight,
                reqWidth = TARGET_WIDTH_PX,
                reqHeight = TARGET_HEIGHT_PX
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, decodeOptions)
            ?: return null

        val scaled = scaleDownIfNeeded(decoded, TARGET_WIDTH_PX, TARGET_HEIGHT_PX)
        if (scaled !== decoded) {
            decoded.recycle()
        }

        val outputFile = File(thumbnailsDir, "cover_${sha256Short(cacheKey)}.webp")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        FileOutputStream(outputFile).use { out ->
            scaled.compress(format, 82, out)
        }
        scaled.recycle()

        return Uri.fromFile(outputFile).toString()
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxWidth && height <= maxHeight) return source

        val ratio = minOf(
            maxWidth.toFloat() / width.toFloat(),
            maxHeight.toFloat() / height.toFloat()
        )
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (total < maxBytes) {
            val toRead = buffer.size.coerceAtMost(maxBytes - total)
            val count = stream.read(buffer, 0, toRead)
            if (count <= 0) break
            out.write(buffer, 0, count)
            total += count
        }
        return out.toByteArray()
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TARGET_WIDTH_PX = 420
        private const val TARGET_HEIGHT_PX = 630
        private const val MAX_COVER_SOURCE_BYTES = 24 * 1024 * 1024 // 24 MiB safety ceiling
    }
}
