package eu.kanade.tachiyomi.network.interceptor

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Catches uncaught non-[IOException] exceptions from downstream interceptors and wraps them as
 * [IOException], matching Mihon/Tachiyomi's default `OkHttpClient` interceptor contract.
 *
 * Must be registered as the first interceptor in `NetworkHelper.client`.
 */
class UncaughtExceptionInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        return try {
            chain.proceed(chain.request())
        } catch (e: Exception) {
            if (e is IOException) {
                throw e
            } else {
                throw IOException(e)
            }
        }
    }
}
