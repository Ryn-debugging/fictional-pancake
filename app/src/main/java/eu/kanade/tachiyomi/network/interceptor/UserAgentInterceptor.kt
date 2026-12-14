package eu.kanade.tachiyomi.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Applies the default host User-Agent header when a request does not specify one, matching
 * Mihon/Tachiyomi's `NetworkHelper` interceptor class name and ordering.
 */
class UserAgentInterceptor(
    private val defaultUserAgentProvider: () -> String
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        return if (original.header("User-Agent").isNullOrBlank()) {
            val withUa = original.newBuilder()
                .header("User-Agent", defaultUserAgentProvider())
                .build()
            chain.proceed(withUa)
        } else {
            chain.proceed(original)
        }
    }
}
