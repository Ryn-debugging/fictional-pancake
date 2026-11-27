package com.mangaflow.app.core.common

/**
 * Explicit outcome wrapper for fallible domain and data operations such as SAF imports,
 * CBZ archive reads, and backup/restore flows.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(
        val message: String,
        val cause: Throwable? = null
    ) : AppResult<Nothing>
}
