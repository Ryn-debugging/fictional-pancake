package eu.kanade.tachiyomi.network

import android.content.Context
import android.webkit.WebSettings
import com.mangaflow.app.BuildConfig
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
    private val userAgentProvider: () -> String = { resolveDefaultWebViewUserAgent(context) }
) {

    open val cookieJar: AndroidCookieJar = AndroidCookieJar()

    open val client: OkHttpClient by lazy {
        val cacheDir = File(context.cacheDir, "network_cache")
        val cacheSize = 5L * 1024L * 1024L // 5 MiB
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.MINUTES)
            .cache(Cache(cacheDir, cacheSize))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .addInterceptor(BrotliInterceptor)
            .build()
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

    companion object {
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
