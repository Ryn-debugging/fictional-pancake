package eu.kanade.tachiyomi.network

import android.content.Context
import android.webkit.WebSettings
import com.mangaflow.app.BuildConfig
import eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.brotli.BrotliInterceptor

/**
 * Mihon/Tachiyomi-compatible [NetworkHelper] providing a shared [OkHttpClient] and
 * [AndroidCookieJar] bridged to WebView cookies without anti-bot or DRM bypasses.
 *
 * Uses the device's real Android WebView User-Agent by default so session cookies acquired
 * during manual user verification in `InAppBrowserScreen` match subsequent extension requests.
 */
open class NetworkHelper(
    context: Context,
    private val userAgentProvider: () -> String = {
        resolveDefaultWebViewUserAgent(context.applicationContext ?: context)
    }
) {

    private val appContext: Context = context.applicationContext ?: context

    open val cookieJar: AndroidCookieJar = AndroidCookieJar()

    private val lastChallengeByHost = java.util.concurrent.ConcurrentHashMap<String, ChallengeDiagnostic>()

    @Volatile
    private var lastAnyChallenge: ChallengeDiagnostic? = null

    private val diagnosticObserverInterceptor = okhttp3.Interceptor { chain ->
        val request = chain.request()
        val initialHost = request.url.host.lowercase()
        val hadCookies = !request.header("Cookie").isNullOrBlank() ||
            cookieJar.get(request.url).isNotEmpty()
        val response = chain.proceed(request)
        val finalHost = response.request.url.host.lowercase()
        val cfMitigated = response.header("cf-mitigated")
        val serverHeader = response.header("Server")
        if (response.isSuccessful) {
            lastChallengeByHost.remove(initialHost)
            lastChallengeByHost.remove(finalHost)
            val recent = lastAnyChallenge
            if (recent != null && (recent.url.contains(initialHost, ignoreCase = true) || recent.url.contains(finalHost, ignoreCase = true))) {
                lastAnyChallenge = null
            }
        } else if (response.code == 403 || response.code == 503 || CloudflareChallengeInterceptor.isCloudflareChallenge(response)) {
            val diag = ChallengeDiagnostic(
                url = response.request.url.toString(),
                httpCode = response.code,
                serverHeader = serverHeader,
                cfMitigatedHeader = cfMitigated,
                hadRequestCookies = hadCookies,
                timestampMillis = System.currentTimeMillis(),
                isConfirmedCloudflareChallenge = CloudflareChallengeInterceptor.isCloudflareChallenge(response)
            )
            lastChallengeByHost[initialHost] = diag
            lastChallengeByHost[finalHost] = diag
            lastAnyChallenge = diag
        }
        response
    }

    open val client: OkHttpClient by lazy {
        val cacheDir = File(appContext.cacheDir, "network_cache")
        val cacheSize = 5L * 1024L * 1024L // 5 MiB
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.MINUTES)
            .cache(Cache(cacheDir, cacheSize))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .addInterceptor(CloudflareChallengeInterceptor(cookieJar))
            .addInterceptor(diagnosticObserverInterceptor)
            .addInterceptor(BrotliInterceptor)
            .build()
    }

    /**
     * Returns the most recent verification challenge diagnostic observed for [host] within the
     * last 60 seconds (or a very recent 10-second cross-domain redirect fallback).
     */
    fun getLastChallengeForHost(host: String): ChallengeDiagnostic? {
        val now = System.currentTimeMillis()
        val key = host.trim().lowercase()
        if (key.isNotEmpty()) {
            val entry = lastChallengeByHost[key]
            if (entry != null) {
                if (now - entry.timestampMillis <= CHALLENGE_TTL_MILLIS) {
                    return entry
                }
                lastChallengeByHost.remove(key)
            }
        }
        val recent = lastAnyChallenge
        if (recent != null && now - recent.timestampMillis <= 10_000L) {
            return recent
        }
        return null
    }

    /**
     * Exposed for binary compatibility with extensions referencing `network.cloudflareClient`.
     *
     * Intentionally performs no anti-bot or Cloudflare bypass: it shares [client]'s
     * [AndroidCookieJar] so cookies obtained after manual user verification in the
     * in-app browser are sent on subsequent requests.
     */
    open val cloudflareClient: OkHttpClient
        get() = client

    open fun defaultUserAgentProvider(): String = userAgentProvider()

    data class ChallengeDiagnostic(
        val url: String,
        val httpCode: Int,
        val serverHeader: String?,
        val cfMitigatedHeader: String?,
        val hadRequestCookies: Boolean,
        val timestampMillis: Long,
        val isConfirmedCloudflareChallenge: Boolean = false
    )

    companion object {
        private const val CHALLENGE_TTL_MILLIS: Long = 60_000L

        fun resolveDefaultWebViewUserAgent(context: Context): String {
            return runCatching {
                WebSettings.getDefaultUserAgent(context)
            }.getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "MangaFlow/${BuildConfig.VERSION_NAME} (Android)"
        }
    }
}
