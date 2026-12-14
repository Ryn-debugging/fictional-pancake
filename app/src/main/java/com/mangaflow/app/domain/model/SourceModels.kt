package com.mangaflow.app.domain.model

/**
 * Classification of manga content origins.
 */
enum class SourceKind {
    LOCAL,
    AUTHORIZED_REMOTE
}

/**
 * Concrete connector implementation family persisted per [MangaSource] so startup rehydration
 * reconstructs the matching connector cleanly without destructive schema resets.
 */
enum class SourceConnectorType(val displayName: String) {
    LOCAL("Local Storage"),
    AUTHORIZED_JSON("Authorized JSON"),
    MANGADEX_API("MangaDex API"),
    OPDS_CATALOG("OPDS 1.2"),
    CUSTOM_JSON("Custom JSON"),
    HTML_SELECTOR("HTML Selector"),
    EXTERNAL_EXTENSION("Extension")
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
    val createdAt: Long = 0L,
    val connectorType: SourceConnectorType = if (kind == SourceKind.LOCAL) {
        SourceConnectorType.LOCAL
    } else {
        SourceConnectorType.AUTHORIZED_JSON
    },
    val allowLocalCleartextHttp: Boolean = false,
    val timeoutMillis: Long = 10_000L,
    val maxPageSize: Int = 20,
    val isArchived: Boolean = false,
    val connectorConfigJson: String? = null,
    val useWebViewCookies: Boolean = false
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
            createdAt = createdAt,
            connectorType = SourceConnectorType.LOCAL,
            allowLocalCleartextHttp = false,
            timeoutMillis = 10_000L,
            maxPageSize = 20,
            isArchived = false,
            connectorConfigJson = null,
            useWebViewCookies = false
        )
    }
}
