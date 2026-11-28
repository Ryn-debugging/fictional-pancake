package com.mangaflow.app.domain.repository

import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.model.ImportSummary

/**
 * Domain contract for importing local CBZ archives, standalone images, and image/series folders
 * via Android Storage Access Framework (SAF) into the unified Room library.
 */
interface LocalImportRepository {
    /**
     * Imports one or more SAF document URIs (`.cbz`, `.jpg`, `.jpeg`, `.png`, `.webp`).
     */
    suspend fun importDocuments(uris: List<Uri>): AppResult<ImportSummary>

    /**
     * Imports a SAF folder tree URI (`OpenDocumentTree` or directory `file://` URI) containing
     * either direct page images or child chapter subfolders / `.cbz` archives.
     */
    suspend fun importFolderTree(treeUri: Uri): AppResult<ImportSummary>

    /**
     * Incrementally synchronizes a persisted watched SAF folder without duplicating already-imported chapters.
     */
    suspend fun syncWatchedFolder(treeUri: Uri): AppResult<ImportSummary> = importFolderTree(treeUri)
}
