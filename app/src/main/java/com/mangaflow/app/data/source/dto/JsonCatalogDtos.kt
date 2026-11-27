package com.mangaflow.app.data.source.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Raw wire JSON DTO for catalog search responses from an authorized JSON catalog API.
 * Strictly isolated inside `data/source/dto/` and mapped into pure domain models before leaving Data.
 */
@Serializable
data class JsonCatalogResponseDto(
    @SerialName("items")
    val items: List<JsonMangaDto>? = null,
    @SerialName("page")
    val page: Int = 1,
    @SerialName("has_next_page")
    val hasNextPage: Boolean = false
)

/**
 * Raw wire JSON DTO representing a manga entry returned by an authorized JSON catalog endpoint.
 */
@Serializable
data class JsonMangaDto(
    @SerialName("key")
    val key: String? = null,
    @SerialName("id")
    val id: String? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("author")
    val author: String? = null,
    @SerialName("description")
    val description: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("genres")
    val genres: List<String> = emptyList(),
    @SerialName("status")
    val status: String? = null
)

/**
 * Raw wire JSON DTO representing a chapter collection response or single chapter item.
 */
@Serializable
data class JsonChapterListResponseDto(
    @SerialName("chapters")
    val chapters: List<JsonChapterDto>? = null
)

@Serializable
data class JsonChapterDto(
    @SerialName("key")
    val key: String? = null,
    @SerialName("id")
    val id: String? = null,
    @SerialName("chapter_number")
    val chapterNumber: Double? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("published_at")
    val publishedAt: Long = 0L,
    @SerialName("page_count")
    val pageCount: Int = 0,
    @SerialName("content_url")
    val contentUrl: String? = null
)

/**
 * Raw wire JSON DTO representing chapter page image URLs returned by an authorized JSON catalog endpoint.
 */
@Serializable
data class JsonPageListDto(
    @SerialName("pages")
    val pages: List<JsonPageItemDto>? = null
)

@Serializable
data class JsonPageItemDto(
    @SerialName("index")
    val index: Int? = null,
    @SerialName("url")
    val url: String? = null
)

/**
 * Raw wire JSON DTO representing a source health check payload.
 */
@Serializable
data class JsonHealthDto(
    @SerialName("status")
    val status: String? = null,
    @SerialName("message")
    val message: String? = null
)
