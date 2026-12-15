package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * [CookieJar] backed by Android WebView's [CookieManager] so cookies acquired during manual
 * verification in `InAppBrowserScreen` are shared seamlessly with extension OkHttp requests.
 *
 * Falls back to an in-memory map in headless JVM unit tests where [CookieManager] is unavailable.
 */
class AndroidCookieJar(
    private val cookieManagerProvider: () -> CookieManager? = {
        runCatching { CookieManager.getInstance() }.getOrNull()
    }
) : CookieJar {

    private val fallbackCookies = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val manager = cookieManagerProvider()
        if (manager != null) {
            val urlString = url.toString()
            runCatching {
                cookies.forEach { cookie ->
                    manager.setCookie(urlString, cookie.toString())
                }
            }
            return
        }
        val host = url.host
        fallbackCookies.compute(host) { _, existing ->
            val updated = existing?.filterNot { old ->
                cookies.any { it.name == old.name && it.domain == old.domain && it.path == old.path }
            }?.toMutableList() ?: mutableListOf()
            updated.addAll(cookies)
            updated
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = get(url)

    fun get(url: HttpUrl): List<Cookie> {
        val manager = cookieManagerProvider()
        if (manager != null) {
            val rawCookies = runCatching { manager.getCookie(url.toString()) }.getOrNull()
            return if (!rawCookies.isNullOrEmpty()) {
                rawCookies.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
            } else {
                emptyList()
            }
        }
        val now = System.currentTimeMillis()
        return fallbackCookies[url.host]
            ?.filter { it.expiresAt >= now && it.matches(url) }
            .orEmpty()
    }

    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val manager = cookieManagerProvider()
        if (manager != null) {
            val urlString = url.toString()
            val cookies = runCatching { manager.getCookie(urlString) }.getOrNull() ?: return 0
            fun List<String>.filterNames(): List<String> {
                return if (cookieNames != null) {
                    filter { it in cookieNames }
                } else {
                    this
                }
            }
            return cookies.split(";")
                .map { it.substringBefore("=").trim() }
                .filter { it.isNotEmpty() }
                .filterNames()
                .onEach { name ->
                    runCatching {
                        manager.setCookie(urlString, "$name=;Max-Age=$maxAge")
                    }
                }
                .count()
        }
        val list = fallbackCookies[url.host] ?: return 0
        val before = list.size
        if (cookieNames == null) {
            fallbackCookies.remove(url.host)
            return before
        }
        list.removeAll { it.name in cookieNames }
        return before - list.size
    }

    fun removeAll() {
        val manager = cookieManagerProvider()
        if (manager != null) {
            runCatching { manager.removeAllCookies {} }
        }
        fallbackCookies.clear()
    }

    fun flush() {
        val manager = cookieManagerProvider()
        if (manager != null) {
            runCatching { manager.flush() }
        }
    }
}
