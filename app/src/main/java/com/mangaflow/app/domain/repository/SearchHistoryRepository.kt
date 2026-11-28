package com.mangaflow.app.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Persistent repository storing user-submitted search queries in most-recent-first order.
 */
interface SearchHistoryRepository {
    fun observeRecentQueries(limit: Int = 10): Flow<List<String>>
    suspend fun recordQuery(query: String)
    suspend fun removeQuery(query: String)
    suspend fun clearHistory()
}
