package com.mangaflow.app.data.source.network

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.toAppError
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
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
}

/**
 * Standard [HttpURLConnection]-backed [SourceHttpTransport] for authorized HTTPS/HTTP JSON
 * catalog endpoints and binary page asset downloads with explicit connect/read timeouts and
 * coroutine cancellation support.
 */
class UrlConnectionSourceHttpTransport(
    private val dispatchers: DispatcherProvider
) : SourceHttpTransport {

    override suspend fun get(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long
    ): SourceHttpResponse {
        val safeTimeout = timeoutMillis.coerceAtLeast(100L)
        return withTimeout(safeTimeout) {
            withContext(dispatchers.io) {
                val parsedUrl = URL(url)
                val protocol = parsedUrl.protocol.lowercase()
                require(protocol == "https" || protocol == "http") {
                    "Unsupported URL protocol '$protocol'"
                }
                val connection = (parsedUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = safeTimeout.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    readTimeout = safeTimeout.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json")
                    headers.forEach { (key, value) ->
                        setRequestProperty(key, value)
                    }
                }
                try {
                    val statusCode = connection.responseCode
                    val stream = if (statusCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }
                    val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    val responseHeaders = connection.headerFields
                        .filterKeys { it != null }
                        .mapKeys { it.key.orEmpty() }
                        .mapValues { (_, values) -> values.joinToString(",") }

                    SourceHttpResponse(
                        statusCode = statusCode,
                        body = body,
                        headers = responseHeaders
                    )
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    override suspend fun getBytes(
        url: String,
        headers: Map<String, String>,
        timeoutMillis: Long
    ): ByteArray {
        val safeTimeout = timeoutMillis.coerceAtLeast(100L)
        return withTimeout(safeTimeout) {
            withContext(dispatchers.io) {
                val parsedUrl = URL(url)
                val protocol = parsedUrl.protocol.lowercase()
                when (protocol) {
                    "file" -> {
                        val file = runCatching { java.io.File(parsedUrl.toURI()) }
                            .getOrElse { java.io.File(parsedUrl.path) }
                        if (!file.isFile || !file.canRead()) {
                            throw IOException("Local file not readable: $url")
                        }
                        file.readBytes()
                    }
                    "http", "https" -> {
                        val connection = (parsedUrl.openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = safeTimeout.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            readTimeout = safeTimeout.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                            instanceFollowRedirects = true
                            setRequestProperty("Accept", "image/*, */*")
                            headers.forEach { (key, value) ->
                                setRequestProperty(key, value)
                            }
                        }
                        try {
                            val statusCode = connection.responseCode
                            if (statusCode !in 200..299) {
                                throw IOException("HTTP $statusCode fetching '$url'")
                            }
                            connection.inputStream?.use { stream ->
                                stream.readBytes()
                            } ?: throw IOException("Empty binary stream for '$url'")
                        } finally {
                            connection.disconnect()
                        }
                    }
                    else -> throw IllegalArgumentException("Unsupported URL protocol '$protocol'")
                }
            }
        }
    }
}

/**
 * Executes an HTTP GET via [SourceHttpTransport] under an explicit coroutine [timeoutMillis] budget,
 * mapping timeouts, network exceptions, and non-2xx HTTP status codes into typed [SourceError]s.
 */
internal suspend fun SourceHttpTransport.executeAuthorizedGet(
    sourceId: String,
    url: String,
    headers: Map<String, String>,
    timeoutMillis: Long
): AppResult<SourceHttpResponse> {
    val safeTimeout = timeoutMillis.coerceAtLeast(1L)
    val response = try {
        withTimeout(safeTimeout) {
            get(
                url = url,
                headers = headers,
                timeoutMillis = safeTimeout
            )
        }
    } catch (timeout: TimeoutCancellationException) {
        return SourceError.Timeout(sourceId = sourceId, timeoutMillis = safeTimeout)
            .toAppError(cause = timeout)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (socketTimeout: SocketTimeoutException) {
        return SourceError.Timeout(sourceId = sourceId, timeoutMillis = safeTimeout)
            .toAppError(cause = socketTimeout)
    } catch (unknownHost: UnknownHostException) {
        return SourceError.NetworkError(
            reason = unknownHost.message ?: "Host could not be resolved"
        ).toAppError(cause = unknownHost)
    } catch (connect: ConnectException) {
        return SourceError.NetworkError(
            reason = connect.message ?: "Unable to connect to source host"
        ).toAppError(cause = connect)
    } catch (io: IOException) {
        return SourceError.NetworkError(
            reason = io.message ?: "Network I/O error"
        ).toAppError(cause = io)
    } catch (illegal: IllegalArgumentException) {
        return SourceError.InvalidPayload(
            reason = illegal.message ?: "Invalid request URL"
        ).toAppError(cause = illegal)
    } catch (other: Throwable) {
        return SourceError.Unknown(
            reason = other.message ?: "Unexpected transport failure"
        ).toAppError(cause = other)
    }

    return when (response.statusCode) {
        in 200..299 -> AppResult.Success(response)
        401, 403 -> SourceError.Unauthorized(
            reason = "HTTP ${response.statusCode}: Access requires valid authorization"
        ).toAppError()
        404 -> SourceError.NotFound(resource = url).toAppError()
        else -> SourceError.HttpStatusError(
            code = response.statusCode,
            message = response.body.take(200).ifBlank { "HTTP status ${response.statusCode}" }
        ).toAppError()
    }
}
