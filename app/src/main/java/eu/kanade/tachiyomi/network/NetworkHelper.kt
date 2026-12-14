package eu.kanade.tachiyomi.network

import android.content.Context
import com.mangaflow.app.BuildConfig
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.brotli.BrotliInterceptor

/**
 * Mihon/Tachiyomi-compatible [NetworkHelper] providing a shared [OkHttpClient] and
 * [AndroidCookieJar] bridged to WebView cookies without anti-bot or DRM bypasses.
 */
open class NetworkHelper(
    context: Context,
    private val userAgentProvider: () -> String = { "MangaFlow/${BuildConfig.VERSION_NAME} (Android)" }
) {

    open val cookieJar: AndroidCookieJar = AndroidCookieJar()

    private val userAgentInterceptor = Interceptor { chain ->
        val original = chain.request()
        val requestWithUa = if (original.header("User-Agent").isNullOrBlank()) {
            original.newBuilder()
                .header("User-Agent", defaultUserAgentProvider())
                .build()
        } else {
            original
        }
        chain.proceed(requestWithUa)
    }

    open val client: OkHttpClient by lazy {
        val cacheDir = File(context.cacheDir, "network_cache")
        val cacheSize = 5L * 1024L * 1024L // 5 MiB
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.MINUTES)
            .cache(Cache(cacheDir, cacheSize))
            .addInterceptor(BrotliInterceptor)
            .addInterceptor(userAgentInterceptor)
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
}
