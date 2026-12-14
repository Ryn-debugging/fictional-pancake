package com.mangaflow.app.presentation.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.data.extension.ExtensionManager
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionInstallState
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.InstalledExtension
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Immutable UI state for [ExtensionsScreen].
 */
data class ExtensionsUiState(
    val installed: List<InstalledExtension> = emptyList(),
    val available: List<AvailableExtension> = emptyList(),
    val availableLanguages: List<String> = emptyList(),
    val repos: List<ExtensionRepo> = emptyList(),
    val installStates: Map<String, ExtensionInstallState> = emptyMap(),
    val safeModeEnabled: Boolean = false,
    val showNsfw: Boolean = false,
    val searchQuery: String = "",
    val selectedLanguage: String? = null,
    val isRefreshing: Boolean = false,
    val repoError: String? = null,
    val statusMessage: String? = null
)

/**
 * Reactive ViewModel driving [ExtensionsScreen] (Installed / Available tabs, Trust confirmation,
 * Manage Repos, NSFW toggle default OFF, and global Safe Mode).
 */
class ExtensionsViewModel(
    private val extensionManager: ExtensionManager
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedLanguage = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val repoError = MutableStateFlow<String?>(null)

    private val filterFlow = combine(
        searchQuery,
        selectedLanguage,
        isRefreshing,
        repoError
    ) { query, lang, refreshing, err ->
        FilterParams(query, lang, refreshing, err)
    }

    private val managerCoreFlow = combine(
        extensionManager.installedExtensions,
        extensionManager.availableExtensions,
        extensionManager.repos,
        extensionManager.installStates
    ) { installed, available, repos, installStates ->
        ManagerCore(installed, available, repos, installStates)
    }

    private val managerSettingsFlow = combine(
        extensionManager.safeModeEnabled,
        extensionManager.showNsfw,
        extensionManager.statusMessage
    ) { safeMode, showNsfw, status ->
        ManagerSettings(safeMode, showNsfw, status)
    }

    val uiState: StateFlow<ExtensionsUiState> = combine(
        managerCoreFlow,
        managerSettingsFlow,
        filterFlow
    ) { core, settings, filter ->
        val nsfwFilteredInstalled = if (settings.showNsfw) {
            core.installed
        } else {
            core.installed.filterNot { it.isNsfw }
        }
        val nsfwFilteredAvailable = if (settings.showNsfw) {
            core.available
        } else {
            core.available.filterNot { it.isNsfw }
        }
        val languages = nsfwFilteredAvailable
            .map { it.lang }
            .distinct()
            .sorted()

        val q = filter.query.trim()
        val filteredAvailable = nsfwFilteredAvailable.filter { ext ->
            val matchesLang = filter.selectedLanguage == null ||
                ext.lang.equals(filter.selectedLanguage, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                ext.name.contains(q, ignoreCase = true) ||
                ext.pkgName.contains(q, ignoreCase = true) ||
                ext.sources.any { it.name.contains(q, ignoreCase = true) }
            matchesLang && matchesQuery
        }

        ExtensionsUiState(
            installed = nsfwFilteredInstalled,
            available = filteredAvailable,
            availableLanguages = languages,
            repos = core.repos,
            installStates = core.installStates,
            safeModeEnabled = settings.safeMode,
            showNsfw = settings.showNsfw,
            searchQuery = filter.query,
            selectedLanguage = filter.selectedLanguage,
            isRefreshing = filter.isRefreshing,
            repoError = filter.repoError,
            statusMessage = settings.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ExtensionsUiState(
            safeModeEnabled = extensionManager.safeModeEnabled.value,
            showNsfw = extensionManager.showNsfw.value
        )
    )

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            isRefreshing.value = true
            repoError.value = null
            try {
                extensionManager.refreshInstalledExtensions()
                when (val res = extensionManager.refreshAvailableExtensions()) {
                    is AppResult.Error -> repoError.value = res.message
                    is AppResult.Success -> Unit
                }
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onSelectLanguage(lang: String?) {
        selectedLanguage.value = lang
    }

    fun onToggleSafeMode(enabled: Boolean) {
        viewModelScope.launch {
            extensionManager.setSafeModeEnabled(enabled)
        }
    }

    fun onToggleShowNsfw(enabled: Boolean) {
        extensionManager.setShowNsfw(enabled)
    }

    fun onTrustExtension(pkgName: String, signatureHash: String) {
        viewModelScope.launch {
            extensionManager.trustExtension(pkgName, signatureHash)
        }
    }

    fun onRevokeTrust(pkgName: String) {
        viewModelScope.launch {
            extensionManager.revokeExtensionTrust(pkgName)
        }
    }

    fun onToggleExtensionEnabled(pkgName: String, enabled: Boolean) {
        viewModelScope.launch {
            extensionManager.setExtensionEnabled(pkgName, enabled)
        }
    }

    fun onInstallExtension(extension: AvailableExtension) {
        viewModelScope.launch {
            extensionManager.installExtension(extension)
        }
    }

    fun onUninstallExtension(pkgName: String) {
        extensionManager.uninstallExtension(pkgName)
    }

    fun onAddRepo(rawUrl: String, onResult: (AppResult<ExtensionRepo>) -> Unit = {}) {
        viewModelScope.launch {
            repoError.value = null
            val result = extensionManager.addRepo(rawUrl)
            if (result is AppResult.Error) {
                repoError.value = result.message
            }
            onResult(result)
        }
    }

    fun onRemoveRepo(baseUrl: String) {
        viewModelScope.launch {
            extensionManager.removeRepo(baseUrl)
        }
    }

    fun onDismissStatusMessage() {
        extensionManager.clearStatusMessage()
        repoError.value = null
    }

    private data class FilterParams(
        val query: String,
        val selectedLanguage: String?,
        val isRefreshing: Boolean,
        val repoError: String?
    )

    private data class ManagerCore(
        val installed: List<InstalledExtension>,
        val available: List<AvailableExtension>,
        val repos: List<ExtensionRepo>,
        val installStates: Map<String, ExtensionInstallState>
    )

    private data class ManagerSettings(
        val safeMode: Boolean,
        val showNsfw: Boolean,
        val statusMessage: String?
    )
}
