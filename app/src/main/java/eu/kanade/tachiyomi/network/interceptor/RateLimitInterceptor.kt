package eu.kanade.tachiyomi.network.interceptor

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration
import kotlin.time.DurationUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Sliding-window rate-limiting [Interceptor] binary-compatible with Mihon/Tachiyomi `extensions-lib`.
 */
class RateLimitInterceptor(
    private val host: String?,
    private val permits: Int,
    private val periodMillis: Long,
    private val clockMillis: () -> Long = { System.nanoTime() / 1_000_000L }
) : Interceptor {

    private val requestQueue = ArrayDeque<Long>(permits.coerceAtLeast(1))
    private val lock = ReentrantLock(true)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (host != null && request.url.host != host) {
            return chain.proceed(request)
        }
        val call = chain.call()
        val effectivePermits = permits.coerceAtLeast(1)
        val effectivePeriod = periodMillis.coerceAtLeast(0L)

        if (effectivePeriod > 0L) {
            lock.withLock {
                while (true) {
                    if (call.isCanceled()) throw IOException("Canceled")
                    val now = clockMillis()
                    while (requestQueue.isNotEmpty() && now - requestQueue.first() >= effectivePeriod) {
                        requestQueue.removeFirst()
                    }
                    if (requestQueue.size < effectivePermits) {
                        requestQueue.addLast(now)
                        break
                    }
                    val waitMillis = (effectivePeriod - (now - requestQueue.first())).coerceAtLeast(1L)
                    try {
                        Thread.sleep(waitMillis)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("Interrupted while waiting for rate limit", e)
                    }
                }
            }
        }

        return chain.proceed(request)
    }
}

fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = addInterceptor(
    RateLimitInterceptor(
        host = null,
        permits = permits,
        periodMillis = unit.toMillis(period),
    )
)

fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Duration,
): OkHttpClient.Builder = addInterceptor(
    RateLimitInterceptor(
        host = null,
        permits = permits,
        periodMillis = period.toLong(DurationUnit.MILLISECONDS),
    )
)

fun OkHttpClient.Builder.rateLimitHost(
    url: HttpUrl,
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = addInterceptor(
    RateLimitInterceptor(
        host = url.host,
        permits = permits,
        periodMillis = unit.toMillis(period),
    )
)

fun OkHttpClient.Builder.rateLimitHost(
    url: HttpUrl,
    permits: Int,
    period: Duration,
): OkHttpClient.Builder = addInterceptor(
    RateLimitInterceptor(
        host = url.host,
        permits = permits,
        periodMillis = period.toLong(DurationUnit.MILLISECONDS),
    )
)

fun OkHttpClient.Builder.rateLimitHost(
    url: String,
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = rateLimitHost(url.toHttpUrl(), permits, period, unit)

fun OkHttpClient.Builder.rateLimitHost(
    url: String,
    permits: Int,
    period: Duration,
): OkHttpClient.Builder = rateLimitHost(url.toHttpUrl(), permits, period)
