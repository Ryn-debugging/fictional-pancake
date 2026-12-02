package com.mangaflow.app.presentation.sourcemanager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.source.ConnectorConfigValidator
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceDeletionImpact
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RemoteSourceFormDraft(
    val sourceId: String = "",
    val name: String = "",
    val baseUrl: String = "",
    val connectorType: com.mangaflow.app.domain.model.SourceConnectorType =
        com.mangaflow.app.domain.model.SourceConnectorType.AUTHORIZED_JSON,
    val languageCode: String = "en",
    val allowLocalCleartextHttp: Boolean = false,
    val timeoutMillis: Long = 10_000L,
    val maxPageSize: Int = 20,
    val connectorConfigJson: String? = null,
    val useWebViewCookies: Boolean = false,
    val apiKeyInput: String = "",
    val clearSavedApiKey: Boolean = false,
    val hasExistingApiKey: Boolean = false
) {
    fun toSaveRequest(isEnabled: Boolean = true, isEdit: Boolean = false): RemoteSourceSaveRequest =
        RemoteSourceSaveRequest(
            sourceId = sourceId.trim(),
            name = name.trim(),
            baseUrl = baseUrl.trim().trimEnd('/'),
            connectorType = connectorType,
            languageCode = languageCode.trim().ifBlank { "multi" },
            allowLocalCleartextHttp = allowLocalCleartextHttp,
            timeoutMillis = timeoutMillis.coerceIn(1_000L, 60_000L),
            maxPageSize = maxPageSize.coerceIn(1, 100),
            connectorConfigJson = connectorConfigJson?.trim()?.takeIf { it.isNotEmpty() },
            useWebViewCookies = useWebViewCookies,
            apiKeyInput = apiKeyInput.takeIf { it.isNotBlank() },
            replaceApiKey = apiKeyInput.isNotBlank(),
            clearApiKey = clearSavedApiKey,
            isEnabled = isEnabled,
            allowOverwrite = isEdit
        )
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Completed(val status: SourceAvailabilityStatus) : ConnectionTestState
}

sealed interface SaveSourceState {
    data object Idle : SaveSourceState
    data object Saving : SaveSourceState
    data object Saved : SaveSourceState
    data class Error(val message: String) : SaveSourceState
}

/**
 * Immutable UI state for [SourceManagerScreen].
 */
data class SourceManagerUiState(
    val entries: List<SourceCatalogEntry> = emptyList(),
    val checkingSourceIds: Set<String> = emptySet(),
    val isRefreshingAll: Boolean = false,
    val connectionTestState: ConnectionTestState = ConnectionTestState.Idle,
    val saveState: SaveSourceState = SaveSourceState.Idle,
    val pendingDeletionImpact: SourceDeletionImpact? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel managing persistent manga sources, enable/disable toggles, live availability checks,
 * add/edit/delete of open web/JSON catalog feeds, browser cookies, and encrypted API keys.
 */
class SourceManagerViewModel(
    private val sourceEngine: MangaSourceEngine,
    private val sourceRepository: MangaSourceRepository,
    private val httpTransport: SourceHttpTransport,
    private val webCookieBridge: com.mangaflow.app.data.source.network.WebCookieBridge? = null
) : ViewModel() {

    private val checkingIds = MutableStateFlow<Set<String>>(emptySet())
    private val isRefreshingAll = MutableStateFlow(false)
    private val connectionTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    private val saveSourceState = MutableStateFlow<SaveSourceState>(SaveSourceState.Idle)
    private val pendingDeletionImpact = MutableStateFlow<SourceDeletionImpact?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching {
                sourceEngine.restorePersistedSources()
                sourceEngine.syncRegisteredSources()
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Failed to sync registered sources"
            }
        }
    }

    private val dialogActionsFlow = combine(
        connectionTestState,
        saveSourceState,
        pendingDeletionImpact,
        statusMessage,
        errorMessage
    ) { testState, saveState, deleteImpact, notice, err ->
        DialogActionsSnapshot(
            connectionTestState = testState,
            saveState = saveState,
            pendingDeletionImpact = deleteImpact,
            statusMessage = notice,
            errorMessage = err
        )
    }

    val uiState: StateFlow<UiLoadState<SourceManagerUiState>> = combine(
        sourceEngine.observeSourceCatalogEntries(),
        checkingIds,
        isRefreshingAll,
        dialogActionsFlow
    ) { entries, busyIds, refreshing, actions ->
        UiLoadState.Success(
            SourceManagerUiState(
                entries = entries,
                checkingSourceIds = busyIds,
                isRefreshingAll = refreshing,
                connectionTestState = actions.connectionTestState,
                saveState = actions.saveState,
                pendingDeletionImpact = actions.pendingDeletionImpact,
                statusMessage = actions.statusMessage,
                errorMessage = actions.errorMessage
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
                if (t is CancellationException) throw t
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
                sourceEngine.restorePersistedSources()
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
                if (t is CancellationException) throw t
                errorMessage.value = t.message ?: "Failed to refresh sources"
            } finally {
                isRefreshingAll.value = false
            }
        }
    }

    fun testConnection(draft: RemoteSourceFormDraft) {
        connectionTestState.value = ConnectionTestState.Testing
        viewModelScope.launch {
            val status = try {
                sourceEngine.testRemoteConnection(draft.toSaveRequest(isEdit = false))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                com.mangaflow.app.domain.source.SourceAvailabilityStatus(
                    state = com.mangaflow.app.domain.source.SourceHealthState.ERROR,
                    message = err.message ?: "Connection probe failed"
                )
            }
            connectionTestState.value = ConnectionTestState.Completed(status)
        }
    }

    fun resetConnectionTest() {
        connectionTestState.value = ConnectionTestState.Idle
    }

    fun resetSaveState() {
        saveSourceState.value = SaveSourceState.Idle
    }

    fun saveRemoteSource(draft: RemoteSourceFormDraft, isEdit: Boolean): Boolean {
        val validationError = validateDraftForSave(draft = draft, isEdit = isEdit)
        if (validationError != null) {
            errorMessage.value = validationError
            saveSourceState.value = SaveSourceState.Error(validationError)
            return false
        }

        val cleanId = draft.sourceId.trim()
        val cleanName = draft.name.trim()
        val request = draft.toSaveRequest(isEdit = isEdit)
        saveSourceState.value = SaveSourceState.Saving
        errorMessage.value = null
        viewModelScope.launch {
            when (val result = executeRemoteSourceSave(request)) {
                is AppResult.Error -> {
                    errorMessage.value = result.message
                    saveSourceState.value = SaveSourceState.Error(result.message)
                }
                is AppResult.Success -> {
                    connectionTestState.value = ConnectionTestState.Idle
                    statusMessage.value = if (isEdit) {
                        "Updated source \"$cleanName\""
                    } else {
                        "Added ${draft.connectorType.displayName} source \"$cleanName\""
                    }
                    saveSourceState.value = SaveSourceState.Saved
                    checkingIds.update { it + cleanId }
                    try {
                        sourceEngine.checkSourceAvailability(cleanId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Ignore post-save probe exceptions; source is already persisted
                    } finally {
                        checkingIds.update { it - cleanId }
                    }
                }
            }
        }
        return true
    }

    suspend fun saveRemoteSourceAndAwait(
        draft: RemoteSourceFormDraft,
        isEdit: Boolean
    ): AppResult<com.mangaflow.app.domain.model.MangaSource> {
        val validationError = validateDraftForSave(draft = draft, isEdit = isEdit)
        if (validationError != null) {
            errorMessage.value = validationError
            saveSourceState.value = SaveSourceState.Error(validationError)
            return AppResult.Error(validationError)
        }
        val cleanId = draft.sourceId.trim()
        val cleanName = draft.name.trim()
        val request = draft.toSaveRequest(isEdit = isEdit)
        saveSourceState.value = SaveSourceState.Saving
        errorMessage.value = null

        val result = executeRemoteSourceSave(request)
        when (result) {
            is AppResult.Error -> {
                errorMessage.value = result.message
                saveSourceState.value = SaveSourceState.Error(result.message)
            }
            is AppResult.Success -> {
                connectionTestState.value = ConnectionTestState.Idle
                statusMessage.value = if (isEdit) {
                    "Updated source \"$cleanName\""
                } else {
                    "Added ${draft.connectorType.displayName} source \"$cleanName\""
                }
                saveSourceState.value = SaveSourceState.Saved
                checkingIds.update { it + cleanId }
                try {
                    sourceEngine.checkSourceAvailability(cleanId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Ignore post-save probe exceptions; source is already persisted
                } finally {
                    checkingIds.update { it - cleanId }
                }
            }
        }
        return result
    }

    private fun validateDraftForSave(draft: RemoteSourceFormDraft, isEdit: Boolean): String? {
        val cleanId = draft.sourceId.trim()
        val cleanName = draft.name.trim()
        val cleanUrl = draft.baseUrl.trim().trimEnd('/')

        if (cleanId.isEmpty() || cleanName.isEmpty()) {
            return "Source ID and Name are required"
        }
        if (cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            return "'LOCAL' is reserved for built-in Local Storage"
        }
        if (cleanId.any { it.isWhitespace() || it.code < 0x20 } || cleanId.length > 64) {
            return "Source ID must not contain whitespace and must be <= 64 characters"
        }
        if (!isEdit && sourceEngine.getRegisteredConnectors().any {
                it.metadata.sourceId.equals(cleanId, ignoreCase = true)
            }
        ) {
            return "Source ID '$cleanId' already exists. Edit the existing source or choose a different ID."
        }
        val validatedUrl = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = cleanUrl,
            allowLocalCleartextHttp = draft.allowLocalCleartextHttp
        )
        if (validatedUrl is AppResult.Error) {
            return validatedUrl.message
        }
        val validatedAuth = UrlSecurityPolicy.validateAuthorizationHeaderInput(draft.apiKeyInput)
        if (validatedAuth is AppResult.Error) {
            return validatedAuth.message
        }
        val validatedConfig = ConnectorConfigValidator.validate(
            connectorType = draft.connectorType,
            rawJson = draft.connectorConfigJson
        )
        if (validatedConfig is AppResult.Error) {
            return validatedConfig.message
        }
        if (draft.timeoutMillis !in 1_000L..60_000L) {
            return "Timeout must be between 1000 and 60000 ms"
        }
        if (draft.maxPageSize !in 1..100) {
            return "Max page size must be between 1 and 100"
        }
        return null
    }

    private suspend fun executeRemoteSourceSave(
        request: RemoteSourceSaveRequest
    ): AppResult<com.mangaflow.app.domain.model.MangaSource> = try {
        sourceEngine.saveRemoteSource(request)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.Error(t.message ?: "Failed to save source")
    }

    fun clearSourceCookies(sourceId: String, baseUrl: String?) {
        val cleanId = sourceId.trim()
        val url = baseUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (url != null) {
            webCookieBridge?.clearCookiesForUrl(url)
            statusMessage.value = "Cleared browser cookies for \"$cleanId\""
        } else {
            statusMessage.value = "No URL configured for \"$cleanId\""
        }
    }

    fun addAuthorizedJsonSource(
        sourceId: String,
        name: String,
        baseUrl: String,
        languageCode: String = "multi",
        allowLocalCleartextHttp: Boolean = false
    ): Boolean = saveRemoteSource(
        draft = RemoteSourceFormDraft(
            sourceId = sourceId,
            name = name,
            baseUrl = baseUrl,
            languageCode = languageCode,
            allowLocalCleartextHttp = allowLocalCleartextHttp
        ),
        isEdit = false
    )

    fun requestDeleteSource(sourceId: String) {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty() || cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            return
        }
        viewModelScope.launch {
            errorMessage.value = null
            pendingDeletionImpact.value = sourceEngine.getSourceDeletionImpact(cleanId)
        }
    }

    fun dismissDeleteDialog() {
        pendingDeletionImpact.value = null
    }

    fun confirmDeleteSource(mode: SourceDeleteMode) {
        val target = pendingDeletionImpact.value ?: return
        pendingDeletionImpact.value = null
        viewModelScope.launch {
            errorMessage.value = null
            val existingBaseUrl = runCatching {
                sourceRepository.getSourceById(target.sourceId)?.baseUrl
            }.getOrNull()
            when (val res = sourceEngine.deleteOrDisconnectSource(target.sourceId, mode)) {
                is AppResult.Error -> errorMessage.value = res.message
                is AppResult.Success -> {
                    existingBaseUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        runCatching { webCookieBridge?.clearCookiesForUrl(url) }
                    }
                    statusMessage.value = when (mode) {
                        SourceDeleteMode.DISCONNECT_KEEP_OFFLINE ->
                            "Disconnected \"${target.sourceId}\" and erased API key (offline titles kept)"
                        SourceDeleteMode.PURGE_ALL_DATA ->
                            "Deleted source \"${target.sourceId}\" and its saved data"
                    }
                }
            }
        }
    }

    fun dismissBanner() {
        statusMessage.value = null
        errorMessage.value = null
    }

    private data class DialogActionsSnapshot(
        val connectionTestState: ConnectionTestState,
        val saveState: SaveSourceState,
        val pendingDeletionImpact: SourceDeletionImpact?,
        val statusMessage: String?,
        val errorMessage: String?
    )
}
