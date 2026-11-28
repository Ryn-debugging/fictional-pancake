package com.mangaflow.app.domain.source

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Declarative field-path mapping configuration for [com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON].
 * Supports dot-separated object traversal (e.g. `data.items`) and placeholder templates
 * (`{baseUrl}`, `{query}`, `{page}`, `{limit}`, `{mangaKey}`, `{chapterKey}`).
 */
@Serializable
data class CustomJsonMappingConfig(
    val searchEndpointTemplate: String = "{baseUrl}/catalog/search?q={query}&page={page}&limit={limit}",
    val detailsEndpointTemplate: String = "{baseUrl}/manga/{mangaKey}",
    val chaptersEndpointTemplate: String = "{baseUrl}/manga/{mangaKey}/chapters",
    val pagesEndpointTemplate: String = "{baseUrl}/chapters/{chapterKey}/pages",
    val healthEndpointTemplate: String = "{baseUrl}/health",
    val itemsPath: String = "items",
    val mangaKeyField: String = "key",
    val mangaTitleField: String = "title",
    val mangaAuthorField: String = "author",
    val mangaDescriptionField: String = "description",
    val coverUrlField: String = "cover_url",
    val genresField: String = "genres",
    val chaptersListPath: String = "chapters",
    val chapterKeyField: String = "key",
    val chapterNumberField: String = "chapter_number",
    val chapterTitleField: String = "title",
    val chapterUrlField: String = "content_url",
    val pagesListPath: String = "pages",
    val pageUrlField: String = "url",
    val hasNextPageField: String = "has_next_page"
) {
    fun toJsonString(): String = ConfigJson.encodeToString(this)

    companion object {
        val DEFAULT_PRESET: CustomJsonMappingConfig = CustomJsonMappingConfig()

        private val ConfigJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun fromJsonOrDefault(raw: String?): CustomJsonMappingConfig {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_PRESET
            return runCatching { ConfigJson.decodeFromString<CustomJsonMappingConfig>(trimmed) }
                .getOrDefault(DEFAULT_PRESET)
        }
    }
}

/**
 * Declarative CSS/DOM selector preset for [com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR].
 * Intended exclusively for open, public HTML pages without anti-bot or CAPTCHA gates.
 */
@Serializable
data class HtmlSelectorConfig(
    val searchUrlTemplate: String = "{baseUrl}/search?q={query}&page={page}",
    val searchItemSelector: String = ".manga-item, article",
    val itemTitleSelector: String = "h2, h3, .title, a",
    val itemLinkSelector: String = "a[href]",
    val itemCoverSelector: String = "img",
    val coverAttr: String = "data-src|src",
    val nextPageSelector: String = "a.next, a[rel=next]",
    val detailTitleSelector: String = "h1, .manga-title",
    val detailAuthorSelector: String = ".author, [rel=author]",
    val detailDescriptionSelector: String = ".description, .summary, p",
    val detailGenreSelector: String = ".genres a, .tags a, .genre",
    val detailCoverSelector: String = ".cover img, img.cover, meta[property=og:image]",
    val chapterItemSelector: String = ".chapter-list a, ul.chapters li a",
    val chapterTitleSelector: String = "",
    val chapterLinkSelector: String = "",
    val pageImageSelector: String = ".reader-pages img, .chapter-images img, img",
    val pageImageAttr: String = "data-src|src"
) {
    fun toJsonString(): String = ConfigJson.encodeToString(this)

    companion object {
        val DEFAULT_PRESET: HtmlSelectorConfig = HtmlSelectorConfig()

        private val ConfigJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun fromJsonOrDefault(raw: String?): HtmlSelectorConfig {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_PRESET
            return runCatching { ConfigJson.decodeFromString<HtmlSelectorConfig>(trimmed) }
                .getOrDefault(DEFAULT_PRESET)
        }
    }
}
