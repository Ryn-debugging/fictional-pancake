package com.mangaflow.app.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind

@Entity(
    tableName = "manga_sources",
    indices = [
        Index(value = ["is_enabled", "sort_order"])
    ]
)
data class MangaSourceEntity(
    @PrimaryKey
    @ColumnInfo(name = "source_id")
    val sourceId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "kind")
    val kind: SourceKind,

    @ColumnInfo(name = "language_code")
    val languageCode: String = "multi",

    @ColumnInfo(name = "base_url")
    val baseUrl: String? = null,

    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean = true,

    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = 0L,

    @ColumnInfo(name = "connector_type", defaultValue = "AUTHORIZED_JSON")
    val connectorType: String = SourceConnectorType.AUTHORIZED_JSON.name,

    @ColumnInfo(name = "allow_local_cleartext_http", defaultValue = "0")
    val allowLocalCleartextHttp: Boolean = false,

    @ColumnInfo(name = "timeout_millis", defaultValue = "10000")
    val timeoutMillis: Long = 10_000L,

    @ColumnInfo(name = "max_page_size", defaultValue = "20")
    val maxPageSize: Int = 20,

    @ColumnInfo(name = "connector_config_json")
    val connectorConfigJson: String? = null,

    @ColumnInfo(name = "use_webview_cookies", defaultValue = "0")
    val useWebViewCookies: Boolean = false,

    @ColumnInfo(name = "is_archived", defaultValue = "0")
    val isArchived: Boolean = false
)
