package com.mangaflow.app.data.source.network

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.toAppError
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Lightweight immutable HTTP response envelope returned by [SourceHttpTransport].
 */
data class SourceHttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Injectable HTTP GET abstraction enabling deterministic unit testing of timeouts,
 * HTTP error codes, network failures, and malformed responses without live internet calls.
 */
interface SourceHttpTransport {
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 10_000L
    ): SourceHttpResponse

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 10_000L,
        allowLocalCleartextHttp: Boolean
    ): SourceHttpResponse = get(url = url, headers = headers, timeoutMillis = timeoutMillis)

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 10_000L,
        allowLocalCleartextHttp: Boolean,
        attachWebCookies: Boolean,
        acceptHeader: String = "application/json"
    ): SourceHttpResponse = get(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = allowLocalCleartextHttp
    )

    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 15_000L
    ): ByteArray {
        val response = get(url = url, headers = headers, timeoutMillis = timeoutMillis)
        if (response.statusCode !in 200..299) {
            throw IOException("HTTP ${response.statusCode} fetching binary resource")
        }
        return response.body.toByteArray(Charsets.ISO_8859_1)
    }

    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 15_000L,
        allowLocalCleartextHttp: Boolean
    ): ByteArray = getBytes(url = url, headers = headers, timeoutMillis = timeoutMillis)

    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMillis: Long = 15_000L,
        allowLocalCleartextHttp: Boolean,
        attachWebCookies: Boolean,
        acceptHeader: String = "image/*, */*"
    ): ByteArray = getBytes(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = allowLocalCleartextHttp
    )
}

/**
 * Hardened [HttpURLConnection]-backed [SourceHttpTransport] for authorized HTTPS/opt-in local HTTP
 * catalog endpoints and binary page asset downloads with:
 * - Strict `file://` blocking and SSRF protection against private/loopback networks
 * - Manual redirect handling (max 3 hops) blocking `https -> http` downgrades & cross-origin auth leaks
 * - Bounded stream reads (`5 MiB` JSON/HTML/XML / `32 MiB` binary) preventing OOM crashes
 * - Origin-scoped WebView cookie forwarding (no User-Agent spoofing or anti-bot bypass)
 */
class UrlConnectionSourceHttpTransport(
    private val dispatchers: DispatcherProvider,
    private val connectionOpener: (URL) -> HttpURLConnection = { targetUrl ->
        targetUrl.openConnection() as HttpURLConnection
    },
    private val dnsResolver: (String) -> Array<InetAddress> = { host ->
        InetAddress.getAllByName(host)
    },
    private val maxJsonResponseBytes: Int = UrlSecurityPolicy.MAX_JSON_RESPONSE_BYTES,
    private val maxBinaryResponseBytes: Int = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES,
    private val cookieBridge: WebCookieBridge? = null
) : SourceHttpTransport {

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long
    ): SourceHttpResponse = get(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = false,
        attachWebCookies = false,
        acceptHeader = "application/json"
    )

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long,
        allowLocalCleartextHttp: Boolean
    ): SourceHttpResponse = get(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        attachWebCookies = false,
        acceptHeader = "application/json"
    )

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long,
        allowLocalCleartextHttp: Boolean,
        attachWebCookies: Boolean,
        acceptHeader: String
    ): SourceHttpResponse {
        val safeTimeout = timeoutMillis.coerceAtLeast(100L)
        return withTimeout(safeTimeout) {
            withContext(dispatchers.io) {
                executeWithValidatedRedirects(
                    initialUrlString = url,
                    headers = headers,
                    timeoutMillis = safeTimeout,
                    acceptHeader = acceptHeader,
                    allowLocalCleartextHttp = allowLocalCleartextHttp,
                    attachWebCookies = attachWebCookies
                ) { connection, statusCode ->
                    BoundedIo.checkDeclaredContentLength(
                        contentLength = connection.contentLengthLong,
                        maxBytes = maxJsonResponseBytes,
                        resourceLabel = "Response payload"
                    )
                    val stream = if (statusCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }
                    val body = stream?.use { input ->
                        BoundedIo.readBoundedUtf8(
                            input = input,
                            maxBytes = maxJsonResponseBytes,
                            resourceLabel = "Response payload"
                        )
                    }.orEmpty()

                    val responseHeaders = connection.headerFields
                        .filterKeys { it != null }
                        .mapKeys { it.key.orEmpty() }
                        .mapValues { (_, values) -> values.joinToString(",") }

                    SourceHttpResponse(
                        statusCode = statusCode,
                        body = body,
                        headers = responseHeaders
                    )
                }
            }
        }
    }

    override suspend fun getBytes(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long
    ): ByteArray = getBytes(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = false,
        attachWebCookies = false,
        acceptHeader = "image/*, */*"
    )

    override suspend fun getBytes(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long,
        allowLocalCleartextHttp: Boolean
    ): ByteArray = getBytes(
        url = url,
        headers = headers,
        timeoutMillis = timeoutMillis,
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        attachWebCookies = false,
        acceptHeader = "image/*, */*"
    )

    override suspend fun getBytes(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long,
        allowLocalCleartextHttp: Boolean,
        attachWebCookies: Boolean,
        acceptHeader: String
    ): ByteArray {
        val safeTimeout = timeoutMillis.coerceAtLeast(100L)
        return withTimeout(safeTimeout) {
            withContext(dispatchers.io) {
                executeWithValidatedRedirects(
                    initialUrlString = url,
                    headers = headers,
                    timeoutMillis = safeTimeout,
                    acceptHeader = acceptHeader,
                    allowLocalCleartextHttp = allowLocalCleartextHttp,
                    attachWebCookies = attachWebCookies
                ) { connection, statusCode ->
                    if (statusCode !in 200..299) {
                        throw IOException("HTTP $statusCode fetching '$url'")
                    }
                    BoundedIo.checkDeclaredContentLength(
                        contentLength = connection.contentLengthLong,
                        maxBytes = maxBinaryResponseBytes,
                        resourceLabel = "Remote page image"
                    )
                    connection.inputStream?.use { stream ->
                        BoundedIo.readBoundedBytes(
                            input = stream,
                            maxBytes = maxBinaryResponseBytes,
                            resourceLabel = "Remote page image"
                        )
                    } ?: throw IOException("Empty binary stream for '$url'")
                }
            }
        }
    }

    private fun <T> executeWithValidatedRedirects(
        initialUrlString: String,
        headers: Map<String, String>,
        timeoutMillis: Long,
        acceptHeader: String,
        allowLocalCleartextHttp: Boolean,
        attachWebCookies: Boolean,
        readResponse: (HttpURLConnection, Int) -> T
    ): T {
        val initialUrl = when (
            val validated = UrlSecurityPolicy.validateRemoteEndpointUrl(
                rawUrl = initialUrlString,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
        ) {
            is AppResult.Error -> throw SecurityException(validated.message)
            is AppResult.Success -> validated.data
        }

        var currentUrl = initialUrl
        var redirectsFollowed = 0

        while (true) {
            verifyResolvedHostAddresses(currentUrl, allowLocalCleartextHttp)

            val connection = connectionOpener(currentUrl).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                readTimeout = timeoutMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                instanceFollowRedirects = false
                setRequestProperty("Accept", acceptHeader)
                var hasExplicitCookie = false
                headers.forEach { (key, value) ->
                    val isSensitive = key.equals("Authorization", ignoreCase = true) ||
                        key.equals("Cookie", ignoreCase = true)
                    if (!isSensitive || UrlSecurityPolicy.shouldAttachAuthorizationHeader(currentUrl, initialUrl)) {
                        setRequestProperty(key, value)
                        if (key.equals("Cookie", ignoreCase = true)) {
                            hasExplicitCookie = true
                        }
                    }
                }
                if (
                    attachWebCookies &&
                    !hasExplicitCookie &&
                    cookieBridge != null &&
                    UrlSecurityPolicy.shouldAttachAuthorizationHeader(currentUrl, initialUrl)
                ) {
                    val bridgedCookie = cookieBridge.getCookieHeaderForUrl(currentUrl.toExternalForm())
                    if (!bridgedCookie.isNullOrBlank() &&
                        !bridgedCookie.contains('\r') &&
                        !bridgedCookie.contains('\n')
                    ) {
                        setRequestProperty("Cookie", bridgedCookie)
                    }
                }
            }

            try {
                val statusCode = connection.responseCode
                if (statusCode in RedirectStatusCodes) {
                    val location = connection.getHeaderField("Location").orEmpty()
                    if (redirectsFollowed >= UrlSecurityPolicy.MAX_REDIRECT_HOPS) {
                        throw IOException("Too many HTTP redirects (max ${UrlSecurityPolicy.MAX_REDIRECT_HOPS})")
                    }
                    currentUrl = when (
                        val nextUrl = UrlSecurityPolicy.validateRedirectTarget(
                            currentUrl = currentUrl,
                            locationHeader = location,
                            allowLocalCleartextHttp = allowLocalCleartextHttp
                        )
                    ) {
                        is AppResult.Error -> throw SecurityException(nextUrl.message)
                        is AppResult.Success -> nextUrl.data
                    }
                    redirectsFollowed++
                    continue
                }

                return readResponse(connection, statusCode)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun verifyResolvedHostAddresses(url: URL, allowLocalCleartextHttp: Boolean) {
        if (allowLocalCleartextHttp && UrlSecurityPolicy.isLocalOrPrivateHost(url.host)) {
            return
        }
        val addresses = dnsResolver(url.host)
        if (addresses.any { UrlSecurityPolicy.isBlockedResolvedAddress(it) }) {
            throw SecurityException("Blocked connection to private or loopback host '${url.host}'")
        }
    }

    private companion object {
        val RedirectStatusCodes = setOf(301, 302, 303, 307, 308)
    }
}

internal fun detectAntiBotChallengeReason(response: SourceHttpResponse): String? {
    val cfMitigated = response.headers.entries
        .firstOrNull { it.key.equals("cf-mitigated", ignoreCase = true) }
        ?.value
        ?.lowercase()
        .orEmpty()
    if (cfMitigated.contains("challenge")) {
        return "Source blocked by automated anti-bot challenge (HTTP ${response.statusCode})"
    }

    val sample = response.body.take(32_768).lowercase()
    val hasChallengeMarker = AntiBotBodyMarkers.any { marker -> sample.contains(marker) }
    if (hasChallengeMarker) {
        return "Source presents an interactive CAPTCHA or anti-bot gate (HTTP ${response.statusCode}); manual access in browser or API token required"
    }

    if (response.statusCode == 429) {
        return "HTTP 429: Rate limit or anti-bot protection active; retry later"
    }
    return null
}

private val AntiBotBodyMarkers = listOf(
    "cf-turnstile",
    "challenges.cloudflare.com/turnstile",
    "cdn-cgi/challenge-platform",
    "_cf_chl_opt",
    "cf_chl_",
    "g-recaptcha",
    "www.google.com/recaptcha",
    "h-captcha",
    "hcaptcha.com/1/api.js",
    "verify you are human",
    "checking your browser before accessing",
    "attention required! | cloudflare"
)

/**
 * Executes an HTTP GET via [SourceHttpTransport] under an explicit coroutine [timeoutMillis] budget,
 * mapping timeouts, security blocks, anti-bot challenges, size limits, network exceptions, and non-2xx
 * HTTP status codes into typed [SourceError]s.
 */
internal suspend fun SourceHttpTransport.executeAuthorizedGet(
    sourceId: String,
    url: String,
    headers: Map<String, String>,
    timeoutMillis: Long,
    allowLocalCleartextHttp: Boolean = false,
    attachWebCookies: Boolean = false,
    acceptHeader: String = "application/json"
): AppResult<SourceHttpResponse> {
    val safeTimeout = timeoutMillis.coerceAtLeast(1L)
    val response = try {
        withTimeout(safeTimeout) {
            if (!attachWebCookies && acceptHeader == "application/json") {
                get(
                    url = url,
                    headers = headers,
                    timeoutMillis = safeTimeout,
                    allowLocalCleartextHttp = allowLocalCleartextHttp
                )
            } else {
                get(
                    url = url,
                    headers = headers,
                    timeoutMillis = safeTimeout,
                    allowLocalCleartextHttp = allowLocalCleartextHttp,
                    attachWebCookies = attachWebCookies,
                    acceptHeader = acceptHeader
                )
            }
        }
    } catch (timeout: TimeoutCancellationException) {
        return SourceError.Timeout(sourceId = sourceId, timeoutMillis = safeTimeout)
            .toAppError(cause = timeout)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (socketTimeout: SocketTimeoutException) {
        return SourceError.Timeout(sourceId = sourceId, timeoutMillis = safeTimeout)
            .toAppError(cause = socketTimeout)
    } catch (tooLarge: PayloadTooLargeException) {
        return SourceError.InvalidPayload(
            reason = tooLarge.message ?: "Source response exceeds maximum size limit"
        ).toAppError(cause = tooLarge)
    } catch (security: SecurityException) {
        return SourceError.InvalidPayload(
            reason = security.message ?: "Request blocked by security policy"
        ).toAppError(cause = security)
    } catch (unknownHost: UnknownHostException) {
        return SourceError.NetworkError(
            reason = "Unable to resolve source host. Check your network or source URL."
        ).toAppError(cause = unknownHost)
    } catch (connect: ConnectException) {
        return SourceError.NetworkError(
            reason = "Unable to connect to source server"
        ).toAppError(cause = connect)
    } catch (io: IOException) {
        return SourceError.NetworkError(
            reason = UrlSecurityPolicy.friendlyNetworkErrorMessage(io)
        ).toAppError(cause = io)
    } catch (illegal: IllegalArgumentException) {
        return SourceError.InvalidPayload(
            reason = illegal.message ?: "Invalid request URL"
        ).toAppError(cause = illegal)
    } catch (other: Throwable) {
        return SourceError.Unknown(
            reason = UrlSecurityPolicy.friendlyNetworkErrorMessage(other)
        ).toAppError(cause = other)
    }

    detectAntiBotChallengeReason(response)?.let { blockedReason ->
        return SourceError.AccessBlocked(reason = blockedReason).toAppError()
    }

    return when (response.statusCode) {
        in 200..299 -> AppResult.Success(response)
        401, 403 -> SourceError.Unauthorized(
            reason = "HTTP ${response.statusCode}: Access requires valid authorization or browser login"
        ).toAppError()
        404 -> SourceError.NotFound(resource = url).toAppError()
        else -> SourceError.HttpStatusError(
            code = response.statusCode,
            message = response.body.take(200).ifBlank { "HTTP status ${response.statusCode}" }
        ).toAppError()
    }
}
