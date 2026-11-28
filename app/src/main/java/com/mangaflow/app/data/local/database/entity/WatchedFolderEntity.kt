package com.mangaflow.app.data.local.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watched_folders",
    indices = [
        Index(value = ["tree_uri"], unique = true)
    ]
)
data class WatchedFolderEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "tree_uri")
    val treeUri: String,

    @ColumnInfo(name = "display_name")
    val displayName: String,

    @ColumnInfo(name = "is_enabled", defaultValue = "1")
    val isEnabled: Boolean = true,

    @ColumnInfo(name = "last_scanned_at", defaultValue = "0")
    val lastScannedAt: Long = 0L,

    @ColumnInfo(name = "last_imported_count", defaultValue = "0")
    val lastImportedCount: Int = 0,

    @ColumnInfo(name = "last_error")
    val lastError: String? = null
)
