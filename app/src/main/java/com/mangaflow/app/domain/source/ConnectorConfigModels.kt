package com.mangaflow.app.domain.source

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.SourceConnectorType
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import org.jsoup.select.QueryParser
import org.jsoup.select.Selector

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

        private val StrictConfigJson = Json {
            ignoreUnknownKeys = false
            encodeDefaults = true
            isLenient = false
        }

        fun parse(raw: String?): AppResult<CustomJsonMappingConfig> {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return AppResult.Success(DEFAULT_PRESET)
            if (trimmed.length > ConnectorConfigValidator.MAX_CONFIG_JSON_LENGTH) {
                return SourceError.InvalidPayload(
                    "Custom JSON config exceeds ${ConnectorConfigValidator.MAX_CONFIG_JSON_LENGTH} characters"
                ).toAppError()
            }
            val element = try {
                StrictConfigJson.parseToJsonElement(trimmed)
            } catch (e: SerializationException) {
                return SourceError.InvalidPayload(
                    "Invalid Custom JSON config syntax: ${e.message ?: "malformed JSON"}"
                ).toAppError(cause = e)
            } catch (e: IllegalArgumentException) {
                return SourceError.InvalidPayload(
                    "Invalid Custom JSON config: ${e.message ?: "malformed JSON"}"
                ).toAppError(cause = e)
            }
            if (element !is JsonObject) {
                return SourceError.InvalidPayload(
                    "Custom JSON config must be a JSON object ({...})"
                ).toAppError()
            }
            return try {
                AppResult.Success(StrictConfigJson.decodeFromJsonElement<CustomJsonMappingConfig>(element))
            } catch (e: SerializationException) {
                SourceError.InvalidPayload(
                    "Invalid Custom JSON config field: ${e.message ?: "invalid schema"}"
                ).toAppError(cause = e)
            } catch (e: IllegalArgumentException) {
                SourceError.InvalidPayload(
                    "Invalid Custom JSON config: ${e.message ?: "invalid schema"}"
                ).toAppError(cause = e)
            }
        }

        @Deprecated(
            message = "Use parse() so invalid JSON config is explicitly reported instead of silently falling back to defaults.",
            replaceWith = ReplaceWith("parse(raw)")
        )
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
    val searchUrlTemplate: String = "{baseUrl}/search?q={query}",
    val browseUrlTemplate: String = "{baseUrl}",
    val searchItemSelector: String = ".manga-item, article",
    val itemTitleSelector: String = "h2, h3, .title, a",
    val itemLinkSelector: String = "a[href]",
    val itemCoverSelector: String = "img",
    val coverAttr: String = DEFAULT_LAZY_IMAGE_ATTRS,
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
    val pageImageAttr: String = DEFAULT_LAZY_IMAGE_ATTRS
) {
    fun toJsonString(): String = ConfigJson.encodeToString(this)

    companion object {
        const val DEFAULT_LAZY_IMAGE_ATTRS: String =
            "data-src|data-lazy-src|data-original|data-url|src"

        val DEFAULT_PRESET: HtmlSelectorConfig = HtmlSelectorConfig()

        private val ConfigJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        private val StrictConfigJson = Json {
            ignoreUnknownKeys = false
            encodeDefaults = true
            isLenient = false
        }

        fun parse(raw: String?): AppResult<HtmlSelectorConfig> {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return AppResult.Success(DEFAULT_PRESET)
            if (trimmed.length > ConnectorConfigValidator.MAX_CONFIG_JSON_LENGTH) {
                return SourceError.InvalidPayload(
                    "HTML Selector JSON config exceeds ${ConnectorConfigValidator.MAX_CONFIG_JSON_LENGTH} characters"
                ).toAppError()
            }
            val element = try {
                StrictConfigJson.parseToJsonElement(trimmed)
            } catch (e: SerializationException) {
                return SourceError.InvalidPayload(
                    "Invalid HTML Selector JSON config syntax: ${e.message ?: "malformed JSON"}"
                ).toAppError(cause = e)
            } catch (e: IllegalArgumentException) {
                return SourceError.InvalidPayload(
                    "Invalid HTML Selector JSON config: ${e.message ?: "malformed JSON"}"
                ).toAppError(cause = e)
            }
            if (element !is JsonObject) {
                return SourceError.InvalidPayload(
                    "HTML Selector JSON config must be a JSON object ({...})"
                ).toAppError()
            }
            val decoded = try {
                StrictConfigJson.decodeFromJsonElement<HtmlSelectorConfig>(element)
            } catch (e: SerializationException) {
                return SourceError.InvalidPayload(
                    "Invalid HTML Selector JSON config field: ${e.message ?: "invalid schema"}"
                ).toAppError(cause = e)
            } catch (e: IllegalArgumentException) {
                return SourceError.InvalidPayload(
                    "Invalid HTML Selector JSON config: ${e.message ?: "invalid schema"}"
                ).toAppError(cause = e)
            }
            validateSelectors(decoded)?.let { invalidSelector ->
                return invalidSelector
            }
            return AppResult.Success(decoded)
        }

        private fun validateSelectors(config: HtmlSelectorConfig): AppResult.Error? {
            val selectorFields = listOf(
                "searchItemSelector" to config.searchItemSelector,
                "itemTitleSelector" to config.itemTitleSelector,
                "itemLinkSelector" to config.itemLinkSelector,
                "itemCoverSelector" to config.itemCoverSelector,
                "nextPageSelector" to config.nextPageSelector,
                "detailTitleSelector" to config.detailTitleSelector,
                "detailAuthorSelector" to config.detailAuthorSelector,
                "detailDescriptionSelector" to config.detailDescriptionSelector,
                "detailGenreSelector" to config.detailGenreSelector,
                "detailCoverSelector" to config.detailCoverSelector,
                "chapterItemSelector" to config.chapterItemSelector,
                "chapterTitleSelector" to config.chapterTitleSelector,
                "chapterLinkSelector" to config.chapterLinkSelector,
                "pageImageSelector" to config.pageImageSelector
            )
            for ((fieldName, rawSelector) in selectorFields) {
                val selector = rawSelector.trim()
                if (selector.isEmpty()) continue
                try {
                    QueryParser.parse(selector)
                } catch (parseEx: Selector.SelectorParseException) {
                    return SourceError.InvalidPayload(
                        "Invalid CSS selector in '$fieldName' ('$selector'): ${parseEx.message ?: "syntax error"}"
                    ).toAppError(cause = parseEx)
                } catch (iae: IllegalArgumentException) {
                    return SourceError.InvalidPayload(
                        "Invalid CSS selector in '$fieldName' ('$selector'): ${iae.message ?: "syntax error"}"
                    ).toAppError(cause = iae)
                }
            }
            return null
        }

        @Deprecated(
            message = "Use parse() so invalid JSON config is explicitly reported instead of silently falling back to defaults.",
            replaceWith = ReplaceWith("parse(raw)")
        )
        fun fromJsonOrDefault(raw: String?): HtmlSelectorConfig {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_PRESET
            return runCatching { ConfigJson.decodeFromString<HtmlSelectorConfig>(trimmed) }
                .getOrDefault(DEFAULT_PRESET)
        }
    }
}

/**
 * Validates optional connector JSON config strings against the schema of [connectorType].
 */
object ConnectorConfigValidator {
    const val MAX_CONFIG_JSON_LENGTH: Int = 16_384

    fun validate(connectorType: SourceConnectorType, rawJson: String?): AppResult<String?> {
        val trimmed = rawJson?.trim()?.takeIf { it.isNotEmpty() } ?: return AppResult.Success(null)
        return when (connectorType) {
            SourceConnectorType.CUSTOM_JSON -> when (val res = CustomJsonMappingConfig.parse(trimmed)) {
                is AppResult.Error -> res
                is AppResult.Success -> AppResult.Success(trimmed)
            }
            SourceConnectorType.HTML_SELECTOR -> when (val res = HtmlSelectorConfig.parse(trimmed)) {
                is AppResult.Error -> res
                is AppResult.Success -> AppResult.Success(trimmed)
            }
            else -> AppResult.Success(null)
        }
    }
}
