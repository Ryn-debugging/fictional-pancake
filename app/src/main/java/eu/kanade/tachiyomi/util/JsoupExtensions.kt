package eu.kanade.tachiyomi.util

import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Returns a Jsoup [Document] for this [Response] and closes the response body.
 */
fun Response.asJsoup(html: String? = null): Document {
    return use { response ->
        Jsoup.parse(html ?: response.body?.string().orEmpty(), response.request.url.toString())
    }
}
