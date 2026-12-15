package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import java.util.Locale
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * [CookieJar] backed by Android WebView's [CookieManager] with a synchronized in-memory cookie
 * overlay so cookies written by OkHttp are immediately visible to subsequent requests even when
 * [CookieManager.setCookie] persists asynchronously.
 *
 * Enforces RFC 6265 domain, path, expiry, and `Secure` matching via OkHttp's [Cookie.matches],
 * and merges WebView cookies with the in-memory overlay on read.
 */
class AndroidCookieJar(
    private val cookieManagerProvider: () -> CookieManager? = {
        runCatching { CookieManager.getInstance() }.getOrNull()
    }
) : CookieJar {

    internal var nowProvider: () -> Long = { System.currentTimeMillis() }

    private data class CookieKey(
        val domain: String,
        val path: String,
        val name: String
    )

    private data class OverlayEntry(
        val cookie: Cookie,
        val removedValue: String? = null
    ) {
        val isRemoved: Boolean get() = removedValue != null
    }

    private val lock = Any()
    private val overlay = LinkedHashMap<CookieKey, OverlayEntry>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = nowProvider()

        synchronized(lock) {
            pruneExpiredLocked(now)
            for (cookie in cookies) {
                val key = cookie.toKey()
                if (cookie.expiresAt <= now) {
                    val previousValue = overlay[key]?.cookie?.value ?: cookie.value
                    overlay[key] = OverlayEntry(cookie = cookie, removedValue = previousValue)
                } else {
                    overlay[key] = OverlayEntry(cookie = cookie, removedValue = null)
                }
            }
        }

        val manager = cookieManagerProvider()
        if (manager != null) {
            val urlString = url.toString()
            runCatching {
                manager.setAcceptCookie(true)
                cookies.forEach { cookie ->
                    manager.setCookie(urlString, cookie.toString())
                }
                manager.flush()
            }
        }
    }

    /**
     * Synchronizes cookies updated directly inside WebView (`InAppBrowserScreen`) into the
     * in-memory overlay so fresh browser session cookies supersede any older cached OkHttp values.
     */
    fun syncFromWebView(url: HttpUrl) {
        flush()
        val now = nowProvider()
        val managerCookies = readManagerCookies(url)

        synchronized(lock) {
            pruneExpiredLocked(now)
            // Clear stale overlay entries (both old live values and tombstones) for names now
            // present in WebView's authoritative CookieManager for this URL.
            val freshByName = managerCookies.associateBy { it.name }
            val it = overlay.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next().value
                if (!entry.cookie.matches(url)) continue
                val webCookie = freshByName[entry.cookie.name]
                if (webCookie != null) {
                    if (entry.isRemoved) {
                        if (webCookie.value.isNotEmpty() && webCookie.value != entry.removedValue) {
                            it.remove()
                        }
                    } else if (webCookie.value != entry.cookie.value) {
                        it.remove()
                    }
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = get(url)

    fun get(url: HttpUrl): List<Cookie> {
        val now = nowProvider()
        val managerCookies = readManagerCookies(url)

        synchronized(lock) {
            pruneExpiredLocked(now)

            // Collect matching overlay entries (live and tombstones) for this URL
            val matchingLive = LinkedHashMap<String, Cookie>()
            val removedValuesByName = HashMap<String, MutableSet<String>>()
            val tombstonesToClear = ArrayList<CookieKey>()

            for ((key, entry) in overlay) {
                if (!entry.cookie.matches(url)) continue
                if (entry.isRemoved) {
                    removedValuesByName
                        .getOrPut(entry.cookie.name) { HashSet() }
                        .add(entry.removedValue.orEmpty())
                } else if (entry.cookie.expiresAt > now) {
                    // Prefer more specific path if multiple live overlay cookies share a name
                    val existing = matchingLive[entry.cookie.name]
                    if (existing == null || entry.cookie.path.length >= existing.path.length) {
                        matchingLive[entry.cookie.name] = entry.cookie
                    }
                }
            }

            val merged = LinkedHashMap<String, Cookie>()

            // 1. Start with WebView CookieManager cookies, filtering out tombstoned old values
            for (cmCookie in managerCookies) {
                val suppressedValues = removedValuesByName[cmCookie.name]
                if (suppressedValues != null) {
                    if (cmCookie.value.isEmpty() || cmCookie.value in suppressedValues || suppressedValues.contains("")) {
                        continue
                    }
                    // WebView wrote a newer value for this cookie -> clear stale tombstones
                    for ((key, entry) in overlay) {
                        if (entry.isRemoved && entry.cookie.name == cmCookie.name && entry.cookie.matches(url)) {
                            tombstonesToClear.add(key)
                        }
                    }
                }
                merged[cmCookie.name] = cmCookie
            }

            for (key in tombstonesToClear) {
                overlay.remove(key)
            }

            // 2. Apply live in-memory overlay (overrides stale async CookieManager values)
            for ((name, liveCookie) in matchingLive) {
                merged[name] = liveCookie
            }

            return merged.values.toList()
        }
    }

    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int {
        val now = nowProvider()
        val nameFilter = cookieNames?.toSet()
        val manager = cookieManagerProvider()
        val managerCookies = readManagerCookies(url)
        val removedNames = LinkedHashSet<String>()

        synchronized(lock) {
            pruneExpiredLocked(now)

            val matchingKeys = overlay.entries
                .filter { (_, entry) ->
                    !entry.isRemoved &&
                        entry.cookie.matches(url) &&
                        (nameFilter == null || entry.cookie.name in nameFilter)
                }
                .map { it.key to it.value.cookie }

            for ((key, cookie) in matchingKeys) {
                removedNames.add(cookie.name)
                if (manager != null) {
                    overlay[key] = OverlayEntry(cookie = cookie, removedValue = cookie.value)
                } else {
                    overlay.remove(key)
                }
            }

            for (cmCookie in managerCookies) {
                if (nameFilter == null || cmCookie.name in nameFilter) {
                    removedNames.add(cmCookie.name)
                    if (manager != null) {
                        val key = cmCookie.toKey()
                        overlay[key] = OverlayEntry(cookie = cmCookie, removedValue = cmCookie.value)
                    }
                }
            }
        }

        if (manager != null && removedNames.isNotEmpty()) {
            val urlString = url.toString()
            for (name in removedNames) {
                runCatching {
                    manager.setCookie(urlString, "$name=;Max-Age=$maxAge")
                }
            }
        }

        return removedNames.size
    }

    fun removeAll() {
        synchronized(lock) {
            overlay.clear()
        }
        val manager = cookieManagerProvider()
        if (manager != null) {
            runCatching {
                manager.removeAllCookies {}
                manager.flush()
            }
        }
    }

    fun flush() {
        val manager = cookieManagerProvider()
        if (manager != null) {
            runCatching { manager.flush() }
        }
    }

    private fun readManagerCookies(url: HttpUrl): List<Cookie> {
        val manager = cookieManagerProvider() ?: return emptyList()
        val rawCookies = runCatching { manager.getCookie(url.toString()) }.getOrNull()
        if (rawCookies.isNullOrEmpty()) return emptyList()
        return rawCookies.split(";").mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) null else Cookie.parse(url, trimmed)
        }
    }

    private fun pruneExpiredLocked(now: Long) {
        val it = overlay.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next().value
            if (!entry.isRemoved && entry.cookie.expiresAt <= now) {
                it.remove()
            }
        }
    }

    private fun Cookie.toKey(): CookieKey = CookieKey(
        domain = domain.lowercase(Locale.ROOT),
        path = path,
        name = name
    )
}
