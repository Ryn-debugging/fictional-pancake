package com.mangaflow.app.data.source.network

import android.net.Uri
import android.webkit.CookieManager
import eu.kanade.tachiyomi.network.AndroidCookieJar
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Abstraction bridging visible interactive In-App Browser session cookies with the app's HTTP transport
 * and extension [AndroidCookieJar].
 *
 * Cookies are strictly scoped by origin and must never be leaked into logs, error messages, or backups.
 */
interface WebCookieBridge {
    fun getCookieHeaderForUrl(url: String): String?
    fun setCookieForUrl(url: String, setCookieHeader: String)
    fun hasCookiesForUrl(url: String): Boolean
    fun clearCookiesForUrl(url: String)
    fun clearAllCookies()
    fun flush()
    fun syncFromWebView(url: String) = flush()
}

/**
 * Android [CookieManager] implementation backed by WebView's encrypted profile cookie store and
 * synchronized with the shared [AndroidCookieJar] so WebView, built-in transports, and Mihon/Keiyoushi
 * extensions share one consistent cookie session.
 */
class AndroidWebCookieBridge(
    private val cookieManagerProvider: () -> CookieManager? = {
        runCatching { CookieManager.getInstance() }.getOrNull()
    },
    private val cookieJarProvider: () -> AndroidCookieJar? = { null }
) : WebCookieBridge {

    override fun getCookieHeaderForUrl(url: String): String? {
        val originUrl = sanitizeHttpUrl(url) ?: return null
        val jar = cookieJarProvider()
        val httpUrl = originUrl.toHttpUrlOrNull()
        if (jar != null && httpUrl != null) {
            val cookies = runCatching { jar.get(httpUrl) }.getOrNull().orEmpty()
            return cookies.takeIf { it.isNotEmpty() }
                ?.joinToString(separator = "; ") { "${it.name}=${it.value}" }
        }
        val manager = cookieManagerProvider() ?: return null
        return runCatching {
            manager.getCookie(originUrl)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    override fun setCookieForUrl(url: String, setCookieHeader: String) {
        val originUrl = sanitizeHttpUrl(url) ?: return
        val sanitizedHeader = setCookieHeader.trim()
        if (sanitizedHeader.isEmpty() || sanitizedHeader.contains('\r') || sanitizedHeader.contains('\n')) return

        val jar = cookieJarProvider()
        val httpUrl = originUrl.toHttpUrlOrNull()
        if (jar != null && httpUrl != null) {
            val parsed = Cookie.parse(httpUrl, sanitizedHeader)
            if (parsed != null) {
                jar.saveFromResponse(httpUrl, listOf(parsed))
                return
            }
        }

        val manager = cookieManagerProvider() ?: return
        runCatching {
            manager.setAcceptCookie(true)
            manager.setCookie(originUrl, sanitizedHeader)
            manager.flush()
        }
    }

    override fun hasCookiesForUrl(url: String): Boolean = !getCookieHeaderForUrl(url).isNullOrBlank()

    override fun clearCookiesForUrl(url: String) {
        val originUrl = sanitizeHttpUrl(url) ?: return
        val jar = cookieJarProvider()
        val httpUrl = originUrl.toHttpUrlOrNull()
        if (jar != null && httpUrl != null) {
            runCatching { jar.remove(httpUrl) }
        }

        val manager = cookieManagerProvider() ?: return
        val host = runCatching { Uri.parse(originUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }
        runCatching {
            val existing = manager.getCookie(originUrl).orEmpty()
            existing.split(';')
                .mapNotNull { pair ->
                    pair.substringBefore('=').trim().takeIf { it.isNotEmpty() }
                }
                .distinct()
                .forEach { cookieName ->
                    manager.setCookie(
                        originUrl,
                        "$cookieName=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                    )
                    if (host != null) {
                        manager.setCookie(
                            originUrl,
                            "$cookieName=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Domain=$host; Path=/"
                        )
                    }
                }
            manager.flush()
        }
    }

    override fun clearAllCookies() {
        val jar = cookieJarProvider()
        if (jar != null) {
            runCatching { jar.removeAll() }
        }
        val manager = cookieManagerProvider() ?: return
        runCatching {
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    override fun flush() {
        val jar = cookieJarProvider()
        if (jar != null) {
            runCatching { jar.flush() }
        }
        val manager = cookieManagerProvider() ?: return
        runCatching { manager.flush() }
    }

    override fun syncFromWebView(url: String) {
        flush()
        val originUrl = sanitizeHttpUrl(url) ?: return
        val jar = cookieJarProvider() ?: return
        val httpUrl = originUrl.toHttpUrlOrNull() ?: return
        runCatching { jar.syncFromWebView(httpUrl) }
    }

    private fun sanitizeHttpUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (parsed.host.isNullOrBlank()) return null
        return trimmed
    }
}

/**
 * Deterministic in-memory [WebCookieBridge] used in unit tests without requiring Chromium WebView.
 */
class InMemoryWebCookieBridge : WebCookieBridge {
    private val cookiesByOrigin = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    override fun getCookieHeaderForUrl(url: String): String? {
        val key = originKey(url) ?: return null
        val cookies = cookiesByOrigin[key] ?: return null
        if (cookies.isEmpty()) return null
        return cookies.entries.joinToString(separator = "; ") { "${it.key}=${it.value}" }
    }

    override fun setCookieForUrl(url: String, setCookieHeader: String) {
        val key = originKey(url) ?: return
        val raw = setCookieHeader.trim()
        if (raw.isEmpty() || raw.contains('\r') || raw.contains('\n')) return
        val firstSegment = raw.substringBefore(';').trim()
        val equalsIdx = firstSegment.indexOf('=')
        if (equalsIdx <= 0) return
        val name = firstSegment.substring(0, equalsIdx).trim()
        val value = firstSegment.substring(equalsIdx + 1).trim()
        if (name.isEmpty()) return

        val originMap = cookiesByOrigin.getOrPut(key) { ConcurrentHashMap() }
        val lowerRaw = raw.lowercase(Locale.ROOT)
        if (value.isEmpty() || lowerRaw.contains("max-age=0")) {
            originMap.remove(name)
        } else {
            originMap[name] = value
        }
    }

    override fun hasCookiesForUrl(url: String): Boolean = !getCookieHeaderForUrl(url).isNullOrBlank()

    override fun clearCookiesForUrl(url: String) {
        val key = originKey(url) ?: return
        cookiesByOrigin.remove(key)
    }

    override fun clearAllCookies() {
        cookiesByOrigin.clear()
    }

    override fun flush() = Unit

    private fun originKey(rawUrl: String): String? {
        val parsed = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = parsed.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        val port = when {
            parsed.port != -1 -> parsed.port
            scheme == "https" -> 443
            else -> 80
        }
        return "$scheme://$host:$port"
    }
}
