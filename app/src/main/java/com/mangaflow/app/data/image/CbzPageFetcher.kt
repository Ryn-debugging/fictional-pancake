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
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.data.importer.CbzRandomAccess
import com.mangaflow.app.domain.model.ReaderPageSource
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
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
 * Custom Coil [Fetcher] reading a single requested `ZipEntry` from a `.cbz` archive using
 * O(1) Central Directory random access on seekable files/SAF FileDescriptors (with safe
 * sequential `ZipInputStream` fallback for non-seekable streams), enforcing entry & byte limits.
 */
class CbzPageFetcher(
    private val context: Context,
    private val data: ReaderPageSource.CbzEntry
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val archiveUri = Uri.parse(data.archiveUri)
        val pageBytes = CbzRandomAccess.readEntryBytes(
            context = context,
            archiveUri = archiveUri,
            entryPath = data.entryPath,
            maxBytes = MAX_PAGE_BYTES
        )

        val pageBuffer = Buffer().write(pageBytes)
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
        private const val MAX_PAGE_BYTES = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES // 32 MiB per page cap

        internal fun openUriStream(context: Context, uri: Uri): InputStream? = when (uri.scheme) {
            "file" -> {
                if (!UrlSecurityPolicy.isLocalFileUriAllowed(
                        uri = uri,
                        context = context,
                        allowExternalLocalFiles = true
                    )
                ) {
                    null
                } else {
                    uri.path?.let { path ->
                        val file = File(path)
                        if (file.isFile && file.canRead()) FileInputStream(file) else null
                    }
                }
            }
            "content" -> context.contentResolver.openInputStream(uri)
            else -> null
        }
    }
}
