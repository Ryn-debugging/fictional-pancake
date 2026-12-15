package eu.kanade.tachiyomi.network.interceptor

import eu.kanade.tachiyomi.network.AndroidCookieJar
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Authoritative [IOException] thrown when an HTTP response carries a confirmed Cloudflare
 * challenge (`cf-mitigated == "challenge"` and `Server in {"cloudflare-nginx", "cloudflare"}`).
 *
 * Extends [IOException] so [UncaughtExceptionInterceptor] and standard OkHttp/extension call
 * pipelines propagate it without altering any public extension API or binary signature.
 *
 * Never contains raw cookie values — only a boolean [hadRequestCookies] indicator.
 */
class CloudflareChallengeException(
    val url: String,
    val httpCode: Int,
    val serverHeader: String?,
    val cfMitigatedHeader: String?,
    val hadRequestCookies: Boolean
) : IOException(
    buildString {
        append("Cloudflare challenge (HTTP $httpCode)")
        if (!serverHeader.isNullOrBlank()) append(" • Server: $serverHeader")
        if (!cfMitigatedHeader.isNullOrBlank()) append(" • cf-mitigated: $cfMitigatedHeader")
        append(if (hadRequestCookies) " • Cookie: terpasang" else " • Cookie: belum ada")
    }
)

/**
 * Detects confirmed Cloudflare challenge responses following Mihon's exact detection criteria
 * (`cf-mitigated == "challenge"` and `Server in {"cloudflare-nginx", "cloudflare"}`), closes
 * the response body to release the connection, and throws [CloudflareChallengeException] so the
 * host UI can direct the user to visible manual WebView verification.
 *
 * Intentionally performs no headless WebView solving, no fingerprint spoofing, and no automatic
 * request replay inside OkHttp (preserving non-idempotent request safety).
 */
class CloudflareChallengeInterceptor(
    private val cookieJar: AndroidCookieJar
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val hadCookies = !request.header("Cookie").isNullOrBlank() ||
            cookieJar.get(request.url).isNotEmpty()
        val response = chain.proceed(request)

        if (isCloudflareChallenge(response)) {
            val challengedUrl = response.request.url.toString()
            val code = response.code
            val serverHeader = response.header("Server")
            val cfMitigatedHeader = response.header("cf-mitigated")
            response.close()
            throw CloudflareChallengeException(
                url = challengedUrl,
                httpCode = code,
                serverHeader = serverHeader,
                cfMitigatedHeader = cfMitigatedHeader,
                hadRequestCookies = hadCookies
            )
        }

        return response
    }

    companion object {
        // Exact server header constants from Mihon's CloudflareInterceptor.kt
        internal val SERVER_CHECK: Array<String> = arrayOf("cloudflare-nginx", "cloudflare")

        /**
         * Official Cloudflare challenge detection matching Mihon's `CloudflareInterceptor.shouldIntercept`:
         * https://developers.cloudflare.com/cloudflare-challenges/challenge-types/challenge-pages/detect-response/
         */
        fun isCloudflareChallenge(response: Response): Boolean {
            return response.header("cf-mitigated") == "challenge" &&
                response.header("Server") in SERVER_CHECK
        }
    }
}
