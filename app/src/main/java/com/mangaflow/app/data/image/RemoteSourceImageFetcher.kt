package com.mangaflow.app.data.image

import android.content.Context
import android.net.Uri
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.source.SourceConfiguration
import java.net.URL
import okio.Buffer

/**
 * Custom Coil [Fetcher] for `http`/`https` covers and reader pages so remote media inherits
 * MangaFlow's [SourceHttpTransport] SSRF protections, per-source API Authorization headers,
 * opt-in LAN cleartext permissions, and origin-scoped WebView session cookies.
 */
@OptIn(ExperimentalCoilApi::class)
class RemoteSourceImageFetcher(
    private val context: Context,
    private val uri: Uri,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val httpTransport: SourceHttpTransport,
    private val resolveMatchingConfig: suspend (String) -> SourceConfiguration?
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val urlString = uri.toString()
        val cacheKey = options.diskCacheKey ?: urlString
        val diskCache = imageLoader.diskCache

        if (options.diskCachePolicy.readEnabled && diskCache != null) {
            diskCache.openSnapshot(cacheKey)?.let { snapshot ->
                return SourceResult(
                    source = ImageSource(
                        file = snapshot.data,
                        diskCacheKey = cacheKey,
                        closeable = snapshot
                    ),
                    mimeType = mimeTypeForUri(uri),
                    dataSource = DataSource.DISK
                )
            }
        }

        val config = runCatching { resolveMatchingConfig(urlString) }.getOrNull()
        val targetUrl = URL(urlString)
        val baseUrl = config?.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }?.let { rawBase ->
            runCatching { URL(rawBase) }.getOrNull()
        }
        val sameOriginAsSource = baseUrl == null ||
            UrlSecurityPolicy.shouldAttachAuthorizationHeader(targetUrl, baseUrl)

        val headers = buildMap {
            val rawKey = config?.apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() }
            if (sameOriginAsSource && rawKey != null && baseUrl != null) {
                val authValue = if (
                    rawKey.startsWith("Bearer ", ignoreCase = true) ||
                    rawKey.startsWith("Basic ", ignoreCase = true)
                ) {
                    rawKey
                } else {
                    "Bearer $rawKey"
                }
                put("Authorization", authValue)
            }
        }
        val attachWebCookies = (baseUrl != null) && sameOriginAsSource && (config?.useWebViewCookies == true)
        val allowLocalHttp = config?.allowLocalCleartextHttp == true
        val timeoutMillis = (config?.timeoutMillis ?: DEFAULT_IMAGE_TIMEOUT_MS).coerceAtLeast(1_000L)

        val bytes = httpTransport.getBytes(
            url = urlString,
            headers = headers,
            timeoutMillis = timeoutMillis,
            allowLocalCleartextHttp = allowLocalHttp,
            attachWebCookies = attachWebCookies,
            acceptHeader = "image/*, */*"
        )

        if (options.diskCachePolicy.writeEnabled && diskCache != null) {
            runCatching {
                val editor = diskCache.openEditor(cacheKey)
                if (editor != null) {
                    try {
                        diskCache.fileSystem.write(editor.data) {
                            write(bytes)
                        }
                        editor.commitAndOpenSnapshot()?.let { committed ->
                            return SourceResult(
                                source = ImageSource(
                                    file = committed.data,
                                    diskCacheKey = cacheKey,
                                    closeable = committed
                                ),
                                mimeType = mimeTypeForUri(uri),
                                dataSource = DataSource.NETWORK
                            )
                        }
                    } catch (t: Throwable) {
                        editor.abort()
                        throw t
                    }
                }
            }
        }

        return SourceResult(
            source = ImageSource(source = Buffer().write(bytes), context = context),
            mimeType = mimeTypeForUri(uri),
            dataSource = DataSource.NETWORK
        )
    }

    private fun mimeTypeForUri(uri: Uri): String? {
        val segment = uri.lastPathSegment.orEmpty()
        if (segment.isBlank()) return null
        return FileFormatValidator.mimeTypeForFilename(segment)
    }

    class Factory(
        private val context: Context,
        private val httpTransport: SourceHttpTransport,
        private val resolveMatchingConfig: suspend (String) -> SourceConfiguration?
    ) : Fetcher.Factory<Uri> {
        override fun create(
            data: Uri,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher? {
            val scheme = data.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            return RemoteSourceImageFetcher(
                context = context.applicationContext,
                uri = data,
                options = options,
                imageLoader = imageLoader,
                httpTransport = httpTransport,
                resolveMatchingConfig = resolveMatchingConfig
            )
        }
    }

    private companion object {
        const val DEFAULT_IMAGE_TIMEOUT_MS: Long = 15_000L
    }
}
