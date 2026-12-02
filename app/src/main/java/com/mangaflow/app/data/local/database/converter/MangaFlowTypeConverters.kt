package com.mangaflow.app.data.local.database.converter

import androidx.room.TypeConverter
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind

/**
 * Room [TypeConverter]s storing domain enums as stable string tokens in SQLite.
 */
class MangaFlowTypeConverters {

    @TypeConverter
    fun fromSourceKind(value: SourceKind): String = value.name

    @TypeConverter
    fun toSourceKind(raw: String): SourceKind =
        SourceKind.entries.firstOrNull { it.name == raw } ?: SourceKind.LOCAL

    @TypeConverter
    fun fromReadingStatus(value: ReadingStatus): String = value.name

    @TypeConverter
    fun toReadingStatus(raw: String): ReadingStatus =
        ReadingStatus.entries.firstOrNull { it.name == raw } ?: ReadingStatus.PLAN_TO_READ

    @TypeConverter
    fun fromChapterSourceFormat(value: ChapterSourceFormat): String = value.name

    /**
     * Converts stored format string back to [ChapterSourceFormat].
     * Note: unknown tokens (for example, `PDF` if an APK is manually downgraded to `<= 1.2.0`)
     * fall back to [ChapterSourceFormat.CBZ].
     */
    @TypeConverter
    fun toChapterSourceFormat(raw: String): ChapterSourceFormat =
        ChapterSourceFormat.entries.firstOrNull { it.name == raw } ?: ChapterSourceFormat.CBZ

    @TypeConverter
    fun fromDownloadStatus(value: DownloadStatus): String = value.name

    @TypeConverter
    fun toDownloadStatus(raw: String): DownloadStatus =
        DownloadStatus.entries.firstOrNull { it.name == raw } ?: DownloadStatus.QUEUED
}
