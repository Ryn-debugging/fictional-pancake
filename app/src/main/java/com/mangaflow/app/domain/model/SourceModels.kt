package com.mangaflow.app.domain.model

/**
 * Classification of manga content origins.
 */
enum class SourceKind {
    LOCAL,
    AUTHORIZED_REMOTE
}

/**
 * Domain model representing a registered local or authorized online manga source.
 */
data class MangaSource(
    val sourceId: String,
    val name: String,
    val kind: SourceKind,
    val languageCode: String = "multi",
    val baseUrl: String? = null,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L
) {
    companion object {
        const val LOCAL_SOURCE_ID: String = "LOCAL"

        fun defaultLocalSource(createdAt: Long = 0L): MangaSource = MangaSource(
            sourceId = LOCAL_SOURCE_ID,
            name = "Local Storage",
            kind = SourceKind.LOCAL,
            languageCode = "multi",
            baseUrl = null,
            isEnabled = true,
            sortOrder = 0,
            createdAt = createdAt
        )
    }
}
