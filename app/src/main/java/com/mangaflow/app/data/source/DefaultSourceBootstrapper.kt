package com.mangaflow.app.data.source

import android.content.Context
import android.content.SharedPreferences
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.data.source.connector.MangaDexSourceConnector
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest

/**
 * One-time first-install bootstrapper that pre-registers the official MangaDex public REST API v5
 * connector so new users can browse and read manga immediately after installing MangaFlow.
 *
 * Sets [KEY_DEFAULT_SOURCES_SEEDED_V1] only *after* persistence succeeds (or MangaDex is already
 * present), ensuring:
 * - Failed first-run attempts retry cleanly on the next startup.
 * - If the user later disables or deletes MangaDex, it is never re-added against their wishes.
 */
object DefaultSourceBootstrapper {

    const val PREFS_NAME: String = "mangaflow_bootstrap"
    const val KEY_DEFAULT_SOURCES_SEEDED_V1: String = "default_sources_seeded_v1"

    fun defaultMangaDexRequest(): RemoteSourceSaveRequest = RemoteSourceSaveRequest(
        sourceId = MangaDexSourceConnector.DEFAULT_SOURCE_ID,
        name = "MangaDex",
        baseUrl = MangaDexSourceConnector.DEFAULT_BASE_URL,
        connectorType = SourceConnectorType.MANGADEX_API,
        languageCode = "en",
        allowLocalCleartextHttp = false,
        timeoutMillis = 15_000L,
        maxPageSize = 20,
        connectorConfigJson = null,
        useWebViewCookies = false,
        isEnabled = true,
        allowOverwrite = false
    )

    suspend fun seedIfFirstRun(
        context: Context,
        sourceEngine: MangaSourceEngine,
        sourceRepository: MangaSourceRepository,
        prefsOverride: SharedPreferences? = null
    ): Boolean {
        val prefs = prefsOverride ?: context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )
        if (prefs.getBoolean(KEY_DEFAULT_SOURCES_SEEDED_V1, false)) {
            return false
        }

        val existing = sourceRepository.getSourceById(MangaDexSourceConnector.DEFAULT_SOURCE_ID)
        if (existing != null) {
            prefs.edit().putBoolean(KEY_DEFAULT_SOURCES_SEEDED_V1, true).apply()
            return false
        }

        val outcome = sourceEngine.saveRemoteSource(defaultMangaDexRequest())
        return if (outcome is AppResult.Success) {
            prefs.edit().putBoolean(KEY_DEFAULT_SOURCES_SEEDED_V1, true).apply()
            true
        } else {
            false
        }
    }
}
