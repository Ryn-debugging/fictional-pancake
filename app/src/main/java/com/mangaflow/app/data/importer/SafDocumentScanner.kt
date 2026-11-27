package com.mangaflow.app.data.importer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Unified read-only representation of a SAF `DocumentFile` or local `file://` node.
 */
interface LocalDocumentNode {
    val uri: Uri
    val name: String
    val isDirectory: Boolean
    val isFile: Boolean
    fun listChildren(): List<LocalDocumentNode>
    fun openInputStream(): InputStream?
}

/**
 * Resolves SAF `content://` documents/trees and `file://` URIs into [LocalDocumentNode] instances
 * and preserves persistable read URI grants where supported by the provider.
 */
object SafDocumentScanner {

    fun takePersistableReadPermissionIfSupported(context: Context, uri: Uri) {
        if (uri.scheme != "content") return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun resolveSingleDocument(context: Context, uri: Uri): LocalDocumentNode? {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return null
            return if (file.exists() && file.canRead()) FileDocumentNode(file) else null
        }

        val docFile = DocumentFile.fromSingleUri(context, uri)
        if (docFile != null && docFile.exists()) {
            val resolvedName = docFile.name
                ?: queryDisplayName(context, uri)
                ?: uri.lastPathSegment
                ?: "imported_file"
            return SafSingleNode(context, uri, resolvedName, docFile)
        }

        // Fallback for custom ContentProviders where DocumentFile.fromSingleUri returns null
        val fallbackName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: return null
        return RawContentUriNode(context, uri, fallbackName)
    }

    fun resolveDirectoryTree(context: Context, treeUri: Uri): LocalDocumentNode? {
        if (treeUri.scheme == "file") {
            val dir = treeUri.path?.let(::File) ?: return null
            return if (dir.exists() && dir.isDirectory && dir.canRead()) {
                FileDocumentNode(dir)
            } else {
                null
            }
        }

        val treeDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        if (!treeDoc.exists() || !treeDoc.isDirectory) return null
        return SafTreeNode(context, treeDoc)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private class FileDocumentNode(
        private val file: File
    ) : LocalDocumentNode {
        override val uri: Uri = Uri.fromFile(file)
        override val name: String = file.name
        override val isDirectory: Boolean = file.isDirectory
        override val isFile: Boolean = file.isFile

        override fun listChildren(): List<LocalDocumentNode> =
            file.listFiles()
                ?.filter { it.canRead() }
                ?.map(::FileDocumentNode)
                .orEmpty()

        override fun openInputStream(): InputStream? =
            if (file.isFile && file.canRead()) FileInputStream(file) else null
    }

    private class SafSingleNode(
        private val context: Context,
        override val uri: Uri,
        override val name: String,
        private val docFile: DocumentFile
    ) : LocalDocumentNode {
        override val isDirectory: Boolean get() = docFile.isDirectory
        override val isFile: Boolean get() = docFile.isFile
        override fun listChildren(): List<LocalDocumentNode> = emptyList()
        override fun openInputStream(): InputStream? =
            context.contentResolver.openInputStream(uri)
    }

    private class SafTreeNode(
        private val context: Context,
        private val docFile: DocumentFile
    ) : LocalDocumentNode {
        override val uri: Uri get() = docFile.uri
        override val name: String get() = docFile.name ?: docFile.uri.lastPathSegment ?: "Folder"
        override val isDirectory: Boolean get() = docFile.isDirectory
        override val isFile: Boolean get() = docFile.isFile

        override fun listChildren(): List<LocalDocumentNode> =
            docFile.listFiles().map { SafTreeNode(context, it) }

        override fun openInputStream(): InputStream? =
            if (docFile.isFile) context.contentResolver.openInputStream(docFile.uri) else null
    }

    private class RawContentUriNode(
        private val context: Context,
        override val uri: Uri,
        override val name: String
    ) : LocalDocumentNode {
        override val isDirectory: Boolean = false
        override val isFile: Boolean = true
        override fun listChildren(): List<LocalDocumentNode> = emptyList()
        override fun openInputStream(): InputStream? =
            context.contentResolver.openInputStream(uri)
    }
}
