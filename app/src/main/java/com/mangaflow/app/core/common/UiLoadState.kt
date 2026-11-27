package com.mangaflow.app.core.common

/**
 * Represents the asynchronous visual state of a screen or section so Loading, Empty,
 * Populated, and Error states are handled explicitly and consistently across the UI.
 */
sealed interface UiLoadState<out T> {
    data object Loading : UiLoadState<Nothing>
    data class Success<T>(val data: T) : UiLoadState<T>
    data class Error(val message: String) : UiLoadState<Nothing>
}
