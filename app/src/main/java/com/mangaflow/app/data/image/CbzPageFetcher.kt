package com.mangaflow.app.data.image

import android.content.Context
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.map.Mapper
import coil.request.Options
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.domain.model.ReaderPageSource
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import okio.Buffer

/**
 * Maps [ReaderPageSource.DirectUri] to an Android [Uri] so Coil streams local images and SAF URIs.
 */
class DirectPageUriMapper : Mapper<ReaderPageSource.DirectUri, Uri> {
    override fun map(data: ReaderPageSource.DirectUri, options: Options): Uri =
        Uri.parse(data.uri)
}

/**
 * Cache keyer for [ReaderPageSource.CbzEntry] so Coil caches decoded pages per archive + entry.
 */
class CbzPageKeyer : Keyer<ReaderPageSource.CbzEntry> {
    override fun key(data: ReaderPageSource.CbzEntry, options: Options): String =
        "cbz:${data.archiveUri}#${data.entryPath}"
}

/**
 * Custom Coil [Fetcher] streaming a single requested `ZipEntry` from a `.cbz` archive on demand
 * without extracting the entire comic archive to disk or memory.
 */
class CbzPageFetcher(
    private val context: Context,
    private val data: ReaderPageSource.CbzEntry
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val archiveUri = Uri.parse(data.archiveUri)
        val inputStream = openUriStream(context, archiveUri)
            ?: throw IOException("Unable to open CBZ archive URI: ${data.archiveUri}")

        val pageBuffer = Buffer()
        var found = false

        inputStream.use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == data.entryPath) {
                        val chunk = ByteArray(8 * 1024)
                        var totalBytes = 0L
                        while (true) {
                            val read = zip.read(chunk)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_PAGE_BYTES) {
                                throw IOException("CBZ page exceeds maximum safe size")
                            }
                            pageBuffer.write(chunk, 0, read)
                        }
                        found = true
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        if (!found || pageBuffer.size == 0L) {
            throw IOException("Page entry '${data.entryPath}' not found in CBZ archive")
        }

        return SourceResult(
            source = ImageSource(source = pageBuffer, context = context),
            mimeType = FileFormatValidator.mimeTypeForFilename(data.entryPath),
            dataSource = DataSource.DISK
        )
    }

    class Factory(
        private val context: Context
    ) : Fetcher.Factory<ReaderPageSource.CbzEntry> {
        override fun create(
            data: ReaderPageSource.CbzEntry,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = CbzPageFetcher(context = context.applicationContext, data = data)
    }

    companion object {
        private const val MAX_PAGE_BYTES = 48L * 1024L * 1024L // 48 MiB per page cap

        internal fun openUriStream(context: Context, uri: Uri): InputStream? = when (uri.scheme) {
            "file" -> uri.path?.let { path ->
                val file = File(path)
                if (file.isFile && file.canRead()) FileInputStream(file) else null
            }
            else -> context.contentResolver.openInputStream(uri)
        }
    }
}
