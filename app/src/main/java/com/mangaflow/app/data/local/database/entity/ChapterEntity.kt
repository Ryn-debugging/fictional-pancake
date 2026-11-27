package com.mangaflow.app.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mangaflow.app.domain.model.ChapterSourceFormat

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["id"],
            childColumns = ["manga_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["manga_id"]),
        Index(value = ["manga_id", "source_chapter_key"], unique = true),
        Index(value = ["manga_id", "chapter_number"])
    ]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "manga_id")
    val mangaId: Long,

    @ColumnInfo(name = "source_chapter_key")
    val sourceChapterKey: String,

    @ColumnInfo(name = "chapter_number")
    val chapterNumber: Double,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "source_uri")
    val sourceUri: String,

    @ColumnInfo(name = "source_format")
    val sourceFormat: ChapterSourceFormat = ChapterSourceFormat.CBZ,

    @ColumnInfo(name = "page_count")
    val pageCount: Int = 0,

    @ColumnInfo(name = "date_added")
    val dateAdded: Long
)
