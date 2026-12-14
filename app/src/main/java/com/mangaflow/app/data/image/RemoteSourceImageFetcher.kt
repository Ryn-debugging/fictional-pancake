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
import java.util.Locale
import okio.Buffer
import okio.buffer

/**
 * Custom Coil [Fetcher] for `http`/`https` covers and reader pages so remote media inherits
 * MangaFlow's [SourceHttpTransport] SSRF protections, per-source API Authorization headers,
 * opt-in LAN cleartext permissions, anti-hotlink same-site Referer headers, and origin-scoped
 * WebView session cookies.
 */
@OptIn(ExperimentalCoilApi::class)
class RemoteSourceImageFetcher(
    private val context: Context,
    private val uri: Uri,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val httpTransport: SourceHttpTransport,
    private val resolveMatchingConfig: suspend (String) -> SourceConfiguration?,
    private val resolveExtensionImageCall: (suspend (String) -> Pair<okhttp3.OkHttpClient, okhttp3.Request>?)? = null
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

        // If URL belongs to a loaded external extension, execute via source.client.newCall(source.imageRequest(page))
        // so extension-specific OkHttp interceptors (e.g. descramblers, custom headers, CookieJar) run faithfully.
        val extensionCall = runCatching { resolveExtensionImageCall?.invoke(urlString) }.getOrNull()
        if (extensionCall != null) {
            return fetchViaExtensionOkHttp(
                client = extensionCall.first,
                request = extensionCall.second,
                cacheKey = cacheKey,
                diskCache = diskCache
            )
        }

        val config = runCatching { resolveMatchingConfig(urlString) }.getOrNull()
        val targetUrl = URL(urlString)
        val baseUrl = config?.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }?.let { rawBase ->
            runCatching { URL(rawBase) }.getOrNull()
        }
        val allowLocalHttp = config?.allowLocalCleartextHttp == true
        val sameOriginAsSource = baseUrl == null ||
            UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                targetUrl = targetUrl,
                originalUrl = baseUrl,
                allowLocalCleartextHttp = allowLocalHttp
            )
        val isRelatedCdnHost = baseUrl != null && (
            sameOriginAsSource ||
                UrlSecurityPolicy.isSameSiteOrRelatedHost(
                    targetUrl = targetUrl,
                    baseUrl = baseUrl,
                    allowLocalCleartextHttp = allowLocalHttp
                )
            )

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
            if (baseUrl != null && isRelatedCdnHost) {
                val baseIsLocalOnly = UrlSecurityPolicy.isLocalOrPrivateHost(baseUrl.host) &&
                    !UrlSecurityPolicy.isLocalOrPrivateHost(targetUrl.host)
                if (!baseIsLocalOnly) {
                    put("Referer", buildOriginReferer(baseUrl))
                }
            }
        }
        val attachWebCookies = (baseUrl != null) && sameOriginAsSource && (config?.useWebViewCookies == true)
        val timeoutMillis = (config?.timeoutMillis ?: DEFAULT_IMAGE_TIMEOUT_MS).coerceAtLeast(1_000L)

        if (options.diskCachePolicy.writeEnabled && diskCache != null) {
            val editor = runCatching { diskCache.openEditor(cacheKey) }.getOrNull()
            if (editor != null) {
                val sinkResult = runCatching { diskCache.fileSystem.sink(editor.data).buffer() }
                if (sinkResult.isFailure) {
                    runCatching { editor.abort() }
                } else {
                    val bufferedSink = sinkResult.getOrThrow()
                    try {
                        bufferedSink.outputStream().use { out ->
                            httpTransport.downloadToStream(
                                url = urlString,
                                output = out,
                                headers = headers,
                                timeoutMillis = timeoutMillis,
                                allowLocalCleartextHttp = allowLocalHttp,
                                attachWebCookies = attachWebCookies,
                                acceptHeader = "image/*, */*"
                            )
                            out.flush()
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
                        runCatching { bufferedSink.close() }
                        runCatching { editor.abort() }
                        throw t
                    }
                }
            }
        }

        val buffer = Buffer()
        httpTransport.downloadToStream(
            url = urlString,
            output = buffer.outputStream(),
            headers = headers,
            timeoutMillis = timeoutMillis,
            allowLocalCleartextHttp = allowLocalHttp,
            attachWebCookies = attachWebCookies,
            acceptHeader = "image/*, */*"
        )

        return SourceResult(
            source = ImageSource(source = buffer, context = context),
            mimeType = mimeTypeForUri(uri),
            dataSource = DataSource.NETWORK
        )
    }

    private fun buildOriginReferer(baseUrl: URL): String {
        val scheme = baseUrl.protocol.lowercase(Locale.ROOT)
        val host = baseUrl.host
        val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val portSuffix = if (baseUrl.port != -1 && baseUrl.port != baseUrl.defaultPort) {
            ":${baseUrl.port}"
        } else {
            ""
        }
        return "$scheme://$formattedHost$portSuffix/"
    }

    private fun mimeTypeForUri(uri: Uri): String? {
        val segment = uri.lastPathSegment.orEmpty()
        if (segment.isBlank()) return null
        return FileFormatValidator.mimeTypeForFilename(segment)
    }

    private suspend fun fetchViaExtensionOkHttp(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        cacheKey: String,
        diskCache: coil.disk.DiskCache?
    ): FetchResult {
        val response = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.newCall(request).execute()
        }
        response.use { resp ->
            if (!resp.isSuccessful) {
                throw java.io.IOException("Extension image request failed with HTTP ${resp.code}")
            }
            val body = resp.body ?: throw java.io.IOException("Extension image response body is empty")
            val contentType = body.contentType()?.let { "${it.type}/${it.subtype}" } ?: mimeTypeForUri(uri)

            if (options.diskCachePolicy.writeEnabled && diskCache != null) {
                val editor = runCatching { diskCache.openEditor(cacheKey) }.getOrNull()
                if (editor != null) {
                    val sinkResult = runCatching { diskCache.fileSystem.sink(editor.data).buffer() }
                    if (sinkResult.isFailure) {
                        runCatching { editor.abort() }
                    } else {
                        val bufferedSink = sinkResult.getOrThrow()
                        try {
                            bufferedSink.use { sink ->
                                sink.writeAll(body.source())
                                sink.flush()
                            }
                            editor.commitAndOpenSnapshot()?.let { committed ->
                                return SourceResult(
                                    source = ImageSource(
                                        file = committed.data,
                                        diskCacheKey = cacheKey,
                                        closeable = committed
                                    ),
                                    mimeType = contentType,
                                    dataSource = DataSource.NETWORK
                                )
                            }
                        } catch (t: Throwable) {
                            runCatching { bufferedSink.close() }
                            runCatching { editor.abort() }
                            throw t
                        }
                    }
                }
            }

            val buffer = Buffer()
            buffer.writeAll(body.source())
            return SourceResult(
                source = ImageSource(source = buffer, context = context),
                mimeType = contentType,
                dataSource = DataSource.NETWORK
            )
        }
    }

    class Factory(
        private val context: Context,
        private val httpTransport: SourceHttpTransport,
        private val resolveMatchingConfig: suspend (String) -> SourceConfiguration?,
        private val resolveExtensionImageCall: (suspend (String) -> Pair<okhttp3.OkHttpClient, okhttp3.Request>?)? = null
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
                resolveMatchingConfig = resolveMatchingConfig,
                resolveExtensionImageCall = resolveExtensionImageCall
            )
        }
    }

    private companion object {
        const val DEFAULT_IMAGE_TIMEOUT_MS: Long = 15_000L
    }
}
