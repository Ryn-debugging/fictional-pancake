package com.mangaflow.app.presentation.sourcemanager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [SourceManagerScreen].
 */
data class SourceManagerUiState(
    val entries: List<SourceCatalogEntry> = emptyList(),
    val checkingSourceIds: Set<String> = emptySet(),
    val isRefreshingAll: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel managing registered manga sources, enable/disable toggles, live availability checks,
 * and registration of authorized JSON catalog feeds via [MangaSourceEngine] and [MangaSourceRepository].
 */
class SourceManagerViewModel(
    private val sourceEngine: MangaSourceEngine,
    private val sourceRepository: MangaSourceRepository,
    private val httpTransport: SourceHttpTransport
) : ViewModel() {

    private val checkingIds = MutableStateFlow<Set<String>>(emptySet())
    private val isRefreshingAll = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching { sourceEngine.syncRegisteredSources() }
                .onFailure { err ->
                    errorMessage.value = err.message ?: "Failed to sync registered sources"
                }
        }
    }

    val uiState: StateFlow<UiLoadState<SourceManagerUiState>> = combine(
        sourceEngine.observeSourceCatalogEntries(),
        checkingIds,
        isRefreshingAll,
        statusMessage,
        errorMessage
    ) { entries, busyIds, refreshing, notice, err ->
        UiLoadState.Success(
            SourceManagerUiState(
                entries = entries,
                checkingSourceIds = busyIds,
                isRefreshingAll = refreshing,
                statusMessage = notice,
                errorMessage = err
            )
        ) as UiLoadState<SourceManagerUiState>
    }.catch { error ->
        emit(UiLoadState.Error(error.message ?: "Unable to load sources"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiLoadState.Loading
    )

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        val normalized = sourceId.trim()
        if (normalized.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            return
        }
        viewModelScope.launch {
            errorMessage.value = null
            val existing = sourceEngine.getConfiguration(normalized)
                ?: SourceConfiguration(sourceId = normalized)
            sourceEngine.updateConfiguration(existing.copy(isEnabled = enabled))
            sourceRepository.setSourceEnabled(normalized, enabled)
            statusMessage.value = if (enabled) {
                "Enabled source \"$normalized\""
            } else {
                "Disabled source \"$normalized\""
            }
        }
    }

    fun checkSourceStatus(sourceId: String) {
        val normalized = sourceId.trim()
        if (normalized in checkingIds.value) return
        viewModelScope.launch {
            checkingIds.update { it + normalized }
            errorMessage.value = null
            try {
                val availability = sourceEngine.checkSourceAvailability(normalized)
                statusMessage.value = "$normalized: ${availability.state.name} — ${availability.message}"
            } catch (t: Throwable) {
                errorMessage.value = t.message ?: "Failed to check source '$normalized'"
            } finally {
                checkingIds.update { it - normalized }
            }
        }
    }

    fun refreshAllSources() {
        if (isRefreshingAll.value) return
        viewModelScope.launch {
            isRefreshingAll.value = true
            errorMessage.value = null
            try {
                sourceEngine.syncRegisteredSources()
                val connectors = sourceEngine.getRegisteredConnectors()
                connectors.forEach { connector ->
                    val id = connector.metadata.sourceId
                    checkingIds.update { it + id }
                    try {
                        sourceEngine.checkSourceAvailability(id)
                    } finally {
                        checkingIds.update { it - id }
                    }
                }
                statusMessage.value = "Refreshed ${connectors.size} registered source(s)"
            } catch (t: Throwable) {
                errorMessage.value = t.message ?: "Failed to refresh sources"
            } finally {
                isRefreshingAll.value = false
            }
        }
    }

    fun addAuthorizedJsonSource(
        sourceId: String,
        name: String,
        baseUrl: String,
        languageCode: String = "multi"
    ): Boolean {
        val cleanId = sourceId.trim()
        val cleanName = name.trim()
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val cleanLang = languageCode.trim().ifBlank { "multi" }

        if (cleanId.isEmpty() || cleanName.isEmpty()) {
            errorMessage.value = "Source ID and Name are required"
            return false
        }
        if (cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            errorMessage.value = "'LOCAL' is reserved for built-in Local Storage"
            return false
        }
        val lowerUrl = cleanUrl.lowercase()
        if (!lowerUrl.startsWith("https://") && !lowerUrl.startsWith("http://")) {
            errorMessage.value = "Base URL must start with https:// or http://"
            return false
        }

        val metadata = SourceMetadata(
            sourceId = cleanId,
            name = cleanName,
            kind = SourceKind.AUTHORIZED_REMOTE,
            languageCode = cleanLang,
            baseUrl = cleanUrl,
            version = "1.0.0",
            description = "Authorized JSON catalog endpoint ($cleanUrl)",
            supportsSearch = true,
            supportsFilters = true,
            isBuiltIn = false
        )
        val connector = AuthorizedJsonSourceConnector(
            metadata = metadata,
            httpTransport = httpTransport
        )
        sourceEngine.registerConnector(connector)
        viewModelScope.launch {
            errorMessage.value = null
            sourceEngine.syncRegisteredSources()
            sourceEngine.checkSourceAvailability(cleanId)
            statusMessage.value = "Added authorized JSON source \"$cleanName\""
        }
        return true
    }

    fun dismissBanner() {
        statusMessage.value = null
        errorMessage.value = null
    }
}
