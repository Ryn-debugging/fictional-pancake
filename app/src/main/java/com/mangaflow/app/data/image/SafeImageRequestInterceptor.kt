package com.mangaflow.app.data.image

import android.content.Context
import android.net.Uri
import coil.intercept.Interceptor
import coil.request.ImageResult
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.domain.model.ReaderPageSource
import java.io.File
import java.util.Locale

/**
 * Coil [Interceptor] enforcing [UrlSecurityPolicy] across all image loads (Reader pages and
 * cover thumbnails) as defense-in-depth against `file://` access to private app files,
 * unsafe URI schemes, and public cleartext HTTP URLs.
 */
class SafeImageRequestInterceptor(
    private val context: Context,
    private val downloadsRootProvider: () -> File = { File(context.filesDir, "downloads") },
    private val thumbnailsRootProvider: () -> File = { File(context.filesDir, "thumbnails") }
) : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        validateRequestData(chain.request.data)
        return chain.proceed(chain.request)
    }

    internal fun validateRequestData(data: Any?) {
        when (data) {
            is ReaderPageSource.CbzEntry -> {
                if (FileFormatValidator.isSystemJunkEntry(data.entryPath)) {
                    throw SecurityException("Blocked invalid CBZ entry path")
                }
                validateUriString(data.archiveUri)
            }
            is ReaderPageSource.PdfPage -> {
                if (data.pageIndex < 0) {
                    throw SecurityException("Blocked negative PDF page index")
                }
                validateUriString(data.pdfUri)
            }
            is ReaderPageSource.DirectUri -> validateUriString(data.uri)
            is Uri -> validateUri(data)
            is String -> validateUriString(data)
            is File -> validateUri(Uri.fromFile(data))
            else -> Unit
        }
    }

    private fun validateUriString(rawUri: String) {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("Image URI is empty")
        }
        val parsed = Uri.parse(trimmed)
        validateUri(parsed)
    }

    private fun validateUri(uri: Uri) {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: throw SecurityException("Image URI is missing a scheme")

        when (scheme) {
            "content" -> Unit
            "file" -> {
                val allowed = UrlSecurityPolicy.isLocalFileUriAllowed(
                    uri = uri,
                    context = context,
                    downloadsRootDir = downloadsRootProvider(),
                    thumbnailsRootDir = thumbnailsRootProvider(),
                    allowExternalLocalFiles = true
                )
                if (!allowed) {
                    throw SecurityException("Blocked access to restricted local file path")
                }
            }
            "https" -> {
                val res = UrlSecurityPolicy.validateRemoteAssetUrl(
                    rawUrl = uri.toString(),
                    allowLocalCleartextHttp = false
                )
                if (res is AppResult.Error) {
                    throw SecurityException(res.message)
                }
            }
            "http" -> {
                val res = UrlSecurityPolicy.validateRemoteAssetUrl(
                    rawUrl = uri.toString(),
                    allowLocalCleartextHttp = true
                )
                if (res is AppResult.Error) {
                    throw SecurityException(res.message)
                }
            }
            else -> throw SecurityException("Unsupported image URI scheme '$scheme'")
        }
    }
}
