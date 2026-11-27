package com.mangaflow.app.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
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
    val createdAt: Long = 0L
)
