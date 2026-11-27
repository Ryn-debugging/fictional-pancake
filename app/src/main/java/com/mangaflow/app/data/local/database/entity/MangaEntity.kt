package com.mangaflow.app.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mangaflow.app.domain.model.ReadingStatus

@Entity(
    tableName = "manga",
    foreignKeys = [
        ForeignKey(
            entity = MangaSourceEntity::class,
            parentColumns = ["source_id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["source_id"]),
        Index(value = ["source_id", "source_manga_key"], unique = true),
        Index(value = ["in_library", "reading_status"]),
        Index(value = ["in_library", "is_favorite"]),
        Index(value = ["date_added"]),
        Index(value = ["title"])
    ]
)
data class MangaEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "source_id")
    val sourceId: String,

    @ColumnInfo(name = "source_manga_key")
    val sourceMangaKey: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "author")
    val author: String = "",

    @ColumnInfo(name = "description")
    val description: String = "",

    @ColumnInfo(name = "cover_uri")
    val coverUri: String? = null,

    @ColumnInfo(name = "public_uri")
    val publicUri: String? = null,

    @ColumnInfo(name = "format_label")
    val formatLabel: String = "CBZ",

    @ColumnInfo(name = "cover_palette_index")
    val coverPaletteIndex: Int = 0,

    @ColumnInfo(name = "in_library")
    val inLibrary: Boolean = true,

    @ColumnInfo(name = "reading_status")
    val readingStatus: ReadingStatus = ReadingStatus.PLAN_TO_READ,

    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,

    @ColumnInfo(name = "date_added")
    val dateAdded: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
