package com.mangaflow.app.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.SupportedLocalFileType
import com.mangaflow.app.data.image.CbzPageFetcher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Abstraction over Android's [PdfRenderer] so JVM/Robolectric tests can deterministically verify
 * multi-page inspection, password errors, corrupted streams, and mid-range memory bounds.
 */
interface PdfDocumentBridge {
    fun inspectPageCount(
        context: Context,
        pdfUri: Uri,
        openFallbackStream: (() -> InputStream?)? = null
    ): AppResult<Int>

    fun renderPage(
        context: Context,
        pdfUri: Uri,
        pageIndex: Int,
        requestedWidthPx: Int,
        requestedHeightPx: Int,
        openFallbackStream: (() -> InputStream?)? = null
    ): Bitmap
}

/**
 * Thread-safe local `.pdf` inspector and page renderer powered by Android's native [PdfRenderer].
 *
 * Follows the same security & I/O pattern as [CbzRandomAccess]:
 * - Enforces [UrlSecurityPolicy.isLocalFileUriAllowed] for `file://` URIs.
 * - Verifies `%PDF-` binary headers before opening the native renderer.
 * - Opens seekable [ParcelFileDescriptor]s directly with zero-copy where supported, falling back
 *   to a bounded, LRU-pruned local cache file under `cacheDir/pdf_cache/` for pipe-backed SAF streams.
 * - Serializes per-document [PdfRenderer] access and caps rendered bitmaps for mid-range devices
 *   (`<= 1440 px` wide, `<= 4096 px` tall, `<= 4.5 MP`).
 */
object PdfDocumentHelper {

    const val MAX_PDF_BYTES: Long = 256L * 1024L * 1024L // 256 MiB hard cap for streamed SAF PDFs
    const val MAX_PDF_RENDER_WIDTH_PX: Int = 1440
    const val MAX_PDF_RENDER_HEIGHT_PX: Int = 4096
    const val MAX_PDF_RENDER_PIXELS: Long = 4_500_000L // ~18 MB ARGB_8888 ceiling
    private const val PDF_CACHE_DIR_NAME: String = "pdf_cache"
    private const val MAX_CACHED_PDF_FILES: Int = 4
    private const val MAX_PDF_CACHE_TOTAL_BYTES: Long = 128L * 1024L * 1024L

    private val documentLocks = ConcurrentHashMap<String, Any>()

    @Volatile
    internal var bridgeOverrideForTests: PdfDocumentBridge? = null

    private val defaultBridge: PdfDocumentBridge = AndroidPdfDocumentBridge()

    private fun activeBridge(): PdfDocumentBridge = bridgeOverrideForTests ?: defaultBridge

    fun inspectPageCount(
        context: Context,
        pdfUri: Uri,
        openFallbackStream: (() -> InputStream?)? = null
    ): AppResult<Int> {
        if (pdfUri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(
                uri = pdfUri,
                context = context,
                allowExternalLocalFiles = true
            )
        ) {
            return AppResult.Error("Access to restricted local PDF path was blocked")
        }
        return activeBridge().inspectPageCount(context, pdfUri, openFallbackStream)
    }

    fun renderPage(
        context: Context,
        pdfUri: Uri,
        pageIndex: Int,
        requestedWidthPx: Int = MAX_PDF_RENDER_WIDTH_PX,
        requestedHeightPx: Int = MAX_PDF_RENDER_HEIGHT_PX,
        openFallbackStream: (() -> InputStream?)? = null
    ): Bitmap {
        if (pageIndex < 0) {
            throw IllegalArgumentException("Invalid PDF page index: $pageIndex")
        }
        if (pdfUri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(
                uri = pdfUri,
                context = context,
                allowExternalLocalFiles = true
            )
        ) {
            throw SecurityException("Access to restricted local PDF path was blocked")
        }
        return activeBridge().renderPage(
            context = context,
            pdfUri = pdfUri,
            pageIndex = pageIndex,
            requestedWidthPx = requestedWidthPx,
            requestedHeightPx = requestedHeightPx,
            openFallbackStream = openFallbackStream
        )
    }

    /**
     * Computes memory-safe render dimensions preserving the PDF page aspect ratio while keeping
     * width `<= 1440 px`, height `<= 4096 px`, and total pixel count `<= 4.5 MP`.
     */
    internal fun computeRenderDimensions(
        pageWidthPt: Int,
        pageHeightPt: Int,
        requestedWidthPx: Int,
        requestedHeightPx: Int
    ): Pair<Int, Int> {
        val safeW = pageWidthPt.coerceAtLeast(1).toDouble()
        val safeH = pageHeightPt.coerceAtLeast(1).toDouble()
        val maxW = requestedWidthPx.coerceIn(64, MAX_PDF_RENDER_WIDTH_PX).toDouble()
        val maxH = requestedHeightPx.coerceIn(64, MAX_PDF_RENDER_HEIGHT_PX).toDouble()

        var scale = min(maxW / safeW, maxH / safeH)
        // Avoid over-upscaling tiny pages beyond 3x point size
        scale = min(scale, 3.0)

        var targetW = (safeW * scale).coerceAtLeast(1.0)
        var targetH = (safeH * scale).coerceAtLeast(1.0)

        val totalPixels = targetW * targetH
        if (totalPixels > MAX_PDF_RENDER_PIXELS.toDouble()) {
            val pixelScale = sqrt(MAX_PDF_RENDER_PIXELS.toDouble() / totalPixels)
            targetW *= pixelScale
            targetH *= pixelScale
        }

        val finalW = targetW.roundToInt().coerceIn(1, MAX_PDF_RENDER_WIDTH_PX)
        val finalH = targetH.roundToInt().coerceIn(1, MAX_PDF_RENDER_HEIGHT_PX)
        return finalW to finalH
    }

    private fun lockFor(uri: Uri): Any = documentLocks.computeIfAbsent(uri.toString()) { Any() }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private class AndroidPdfDocumentBridge : PdfDocumentBridge {

        override fun inspectPageCount(
            context: Context,
            pdfUri: Uri,
            openFallbackStream: (() -> InputStream?)?
        ): AppResult<Int> {
            val headerOk = verifyPdfHeader(context, pdfUri, openFallbackStream)
            if (!headerOk) {
                return AppResult.Error("File content does not have a valid %PDF- header")
            }

            return synchronized(lockFor(pdfUri)) {
                try {
                    withPdfRenderer(context, pdfUri, openFallbackStream) { renderer ->
                        val count = renderer.pageCount
                        if (count <= 0) {
                            AppResult.Error("PDF document contains no renderable pages")
                        } else {
                            AppResult.Success(count)
                        }
                    }
                } catch (sec: SecurityException) {
                    AppResult.Error("Password-protected PDF files are not supported", sec)
                } catch (io: IOException) {
                    AppResult.Error(
                        "Corrupted or unsupported PDF document: ${io.message ?: "I/O error"}",
                        io
                    )
                } catch (t: Throwable) {
                    AppResult.Error(
                        "Unable to open PDF document: ${t.message ?: "renderer error"}",
                        t
                    )
                }
            }
        }

        override fun renderPage(
            context: Context,
            pdfUri: Uri,
            pageIndex: Int,
            requestedWidthPx: Int,
            requestedHeightPx: Int,
            openFallbackStream: (() -> InputStream?)?
        ): Bitmap = synchronized(lockFor(pdfUri)) {
            withPdfRenderer(context, pdfUri, openFallbackStream) { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) {
                    throw IOException(
                        "PDF page index $pageIndex out of bounds (pages=${renderer.pageCount})"
                    )
                }
                renderer.openPage(pageIndex).use { page ->
                    val (targetW, targetH) = computeRenderDimensions(
                        pageWidthPt = page.width,
                        pageHeightPt = page.height,
                        requestedWidthPx = requestedWidthPx,
                        requestedHeightPx = requestedHeightPx
                    )
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(
                        bitmap,
                        null,
                        null,
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )
                    bitmap
                }
            }
        }

        private fun verifyPdfHeader(
            context: Context,
            pdfUri: Uri,
            openFallbackStream: (() -> InputStream?)?
        ): Boolean {
            val stream = runCatching {
                openFallbackStream?.invoke() ?: CbzPageFetcher.openUriStream(context, pdfUri)
            }.getOrNull() ?: return false
            return runCatching {
                stream.use { FileFormatValidator.sniffBinaryHeader(it) == SupportedLocalFileType.PDF }
            }.getOrDefault(false)
        }

        private fun <T> withPdfRenderer(
            context: Context,
            pdfUri: Uri,
            openFallbackStream: (() -> InputStream?)?,
            block: (PdfRenderer) -> T
        ): T {
            val directPfd = openDirectReadOnlyPfd(context, pdfUri)
            if (directPfd != null) {
                try {
                    return directPfd.use { pfd ->
                        PdfRenderer(pfd).use(block)
                    }
                } catch (sec: SecurityException) {
                    throw sec
                } catch (directErr: IOException) {
                    // Non-seekable SAF pipe descriptors throw IOException on PdfRenderer(pfd);
                    // retry via a bounded seekable temp copy in cacheDir/pdf_cache/.
                    val cached = materializeBoundedCacheFile(context, pdfUri, openFallbackStream)
                        ?: throw directErr
                    return ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use(block)
                    }
                }
            }

            val cached = materializeBoundedCacheFile(context, pdfUri, openFallbackStream)
                ?: throw IOException("Unable to open PDF URI: $pdfUri")
            return ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use(block)
            }
        }

        private fun openDirectReadOnlyPfd(context: Context, uri: Uri): ParcelFileDescriptor? = when {
            uri.scheme.equals("file", ignoreCase = true) -> {
                val path = uri.path ?: return null
                val file = File(path)
                if (file.isFile && file.canRead()) {
                    runCatching {
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    }.getOrNull()
                } else {
                    null
                }
            }
            uri.scheme.equals("content", ignoreCase = true) -> {
                runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            }
            else -> null
        }

        private fun materializeBoundedCacheFile(
            context: Context,
            pdfUri: Uri,
            openFallbackStream: (() -> InputStream?)?
        ): File? {
            val cacheDir = File(context.cacheDir, PDF_CACHE_DIR_NAME).apply { mkdirs() }
            val target = File(cacheDir, "doc_${sha256Short(pdfUri.toString())}.pdf")
            if (target.isFile && target.length() > 0L) {
                target.setLastModified(System.currentTimeMillis())
                return target
            }

            val input = (openFallbackStream?.invoke() ?: CbzPageFetcher.openUriStream(context, pdfUri))
                ?: return null
            val temp = File(cacheDir, "${target.name}.tmp")
            var totalBytes = 0L
            try {
                input.use { stream ->
                    FileOutputStream(temp).use { out ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_PDF_BYTES) {
                                throw IOException("PDF exceeds maximum supported size (${MAX_PDF_BYTES / (1024 * 1024)} MiB)")
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                if (totalBytes <= 0L) {
                    temp.delete()
                    return null
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                pruneCacheDir(cacheDir, keepFile = target)
                return target
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }
        }

        private fun pruneCacheDir(cacheDir: File, keepFile: File) {
            val files = cacheDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".pdf") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            var runningBytes = 0L
            files.forEachIndexed { index, file ->
                runningBytes += file.length()
                val exceedsCount = index >= MAX_CACHED_PDF_FILES
                val exceedsBytes = runningBytes > MAX_PDF_CACHE_TOTAL_BYTES
                if ((exceedsCount || exceedsBytes) && file.absolutePath != keepFile.absolutePath) {
                    file.delete()
                }
            }
        }
    }
}
