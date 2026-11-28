package com.mangaflow.app.domain.model

/**
 * Persistent SAF folder watched for local `.cbz` / `.zip` / image chapter additions.
 */
data class WatchedFolder(
    val id: Long = 0L,
    val treeUri: String,
    val displayName: String,
    val isEnabled: Boolean = true,
    val lastScannedAt: Long = 0L,
    val lastImportedCount: Int = 0,
    val lastError: String? = null
)
