package com.mangaflow.app.data.extension

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionInstallState
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.ExtensionTrustState
import com.mangaflow.app.domain.extension.InstalledExtension
import com.mangaflow.app.domain.source.MangaSourceEngine
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Central orchestrator for external Mihon/Tachiyomi-compatible extensions:
 * - Scans installed extension packages on startup and on `ACTION_PACKAGE_*` broadcasts
 *   (handling `EXTRA_REPLACING` to avoid redundant reloads during updates)
 * - Enforces explicit user SHA-256 certificate trust via [ExtensionTrustStore]
 * - Manages global Safe Mode and per-extension enable/auto-disable toggles
 * - Registers/unregisters [ExtensionConnectorAdapter] instances in [MangaSourceEngine]
 * - Resolves OkHttp image calls (`source.client.newCall(source.imageRequest(page))`) for Coil
 */
class ExtensionManager(
    private val context: Context,
    private val sourceEngine: MangaSourceEngine,
    private val trustStore: ExtensionTrustStore,
    private val loader: ExtensionLoader,
    val repoRepository: ExtensionRepoRepository,
    val apkInstaller: ExtensionApkInstaller,
    private val dispatchers: DispatcherProvider
) {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val reloadMutex = Mutex()
    private val registeredAdaptersByPkg = ConcurrentHashMap<String, List<ExtensionConnectorAdapter>>()

    private val _installedExtensions = MutableStateFlow<List<InstalledExtension>>(emptyList())
    val installedExtensions: StateFlow<List<InstalledExtension>> = _installedExtensions.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<AvailableExtension>>(emptyList())
    val availableExtensions: StateFlow<List<AvailableExtension>> = _availableExtensions.asStateFlow()

    val repos: StateFlow<List<ExtensionRepo>> = repoRepository.repos

    private val _safeModeEnabled = MutableStateFlow(trustStore.isSafeModeEnabled())
    val safeModeEnabled: StateFlow<Boolean> = _safeModeEnabled.asStateFlow()

    private val _showNsfw = MutableStateFlow(trustStore.isShowNsfwEnabled())
    val showNsfw: StateFlow<Boolean> = _showNsfw.asStateFlow()

    private val _installStates = MutableStateFlow<Map<String, ExtensionInstallState>>(emptyMap())
    val installStates: StateFlow<Map<String, ExtensionInstallState>> = _installStates.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    @Volatile
    private var receiverRegistered = false

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == ExtensionApkInstaller.ACTION_INSTALL_RESULT) {
                handleInstallSessionResult(intent)
                return
            }
            val pkgName = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
            val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            when (action) {
                Intent.ACTION_PACKAGE_REMOVED -> {
                    // Ignore intermediate removal during an in-place package upgrade
                    if (!isReplacing) {
                        scope.launch { onPackageRemoved(pkgName) }
                    }
                }
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REPLACED -> {
                    scope.launch { refreshSinglePackage(pkgName) }
                }
            }
        }
    }

    fun start() {
        registerPackageReceiversIfNeeded()
        scope.launch {
            runCatching { repoRepository.loadRepos() }
            runCatching { apkInstaller.cleanupStaleCachedApks() }
            refreshInstalledExtensions()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    suspend fun refreshInstalledExtensions() {
        reloadMutex.withLock {
            val safeMode = trustStore.isSafeModeEnabled()
            _safeModeEnabled.value = safeMode
            val results = loader.scanInstalledExtensions(safeMode = safeMode)

            // Unregister any previously loaded adapters no longer present or no longer trusted/enabled
            val activePkgs = results
                .filter { it.extension.trustState == ExtensionTrustState.TRUSTED }
                .map { it.extension.pkgName }
                .toSet()

            var adaptersChanged = false
            for (pkg in registeredAdaptersByPkg.keys.toList()) {
                if (pkg !in activePkgs) {
                    unregisterAdaptersForPackage(pkg)
                    adaptersChanged = true
                }
            }

            // Register trusted & enabled adapters
            for (loaded in results) {
                if (loaded.extension.trustState == ExtensionTrustState.TRUSTED && loaded.loadedSources.isNotEmpty()) {
                    registerLoadedSources(loaded)
                    adaptersChanged = true
                }
            }

            val withUpdates = ExtensionRepoRepository.attachUpdateMetadata(
                installed = results.map { it.extension },
                available = _availableExtensions.value
            )
            _installedExtensions.value = withUpdates
            if (adaptersChanged) {
                runCatching { sourceEngine.syncRegisteredSources() }
            }
        }
    }

    suspend fun refreshSinglePackage(pkgName: String) {
        reloadMutex.withLock {
            val safeMode = trustStore.isSafeModeEnabled()
            val loaded = loader.loadSinglePackage(pkgName, safeMode = safeMode)
            unregisterAdaptersForPackage(pkgName)

            val updatedList = _installedExtensions.value.filterNot { it.pkgName == pkgName }.toMutableList()
            if (loaded != null) {
                if (loaded.extension.trustState == ExtensionTrustState.TRUSTED && loaded.loadedSources.isNotEmpty()) {
                    registerLoadedSources(loaded)
                }
                updatedList.add(loaded.extension)
            }
            val sorted = ExtensionRepoRepository.attachUpdateMetadata(
                installed = updatedList.sortedBy { it.name.lowercase() },
                available = _availableExtensions.value
            )
            _installedExtensions.value = sorted
            _installStates.update { it - pkgName }
            runCatching { sourceEngine.syncRegisteredSources() }
        }
    }

    private suspend fun onPackageRemoved(pkgName: String) {
        reloadMutex.withLock {
            unregisterAdaptersForPackage(pkgName)
            _installedExtensions.update { list -> list.filterNot { it.pkgName == pkgName } }
            _installStates.update { it - pkgName }
        }
    }

    suspend fun trustExtension(pkgName: String, signatureHash: String) {
        trustStore.trust(pkgName, signatureHash)
        refreshSinglePackage(pkgName)
    }

    suspend fun revokeExtensionTrust(pkgName: String) {
        trustStore.revoke(pkgName)
        refreshSinglePackage(pkgName)
    }

    suspend fun setExtensionEnabled(pkgName: String, enabled: Boolean) {
        trustStore.setExtensionEnabled(pkgName, enabled)
        refreshSinglePackage(pkgName)
    }

    suspend fun setSafeModeEnabled(enabled: Boolean) {
        trustStore.setSafeModeEnabled(enabled)
        _safeModeEnabled.value = enabled
        if (enabled) {
            reloadMutex.withLock {
                for (pkg in registeredAdaptersByPkg.keys.toList()) {
                    unregisterAdaptersForPackage(pkg)
                }
            }
            _statusMessage.value = "Safe Mode aktif: semua ekstensi eksternal dinonaktifkan."
        } else {
            _statusMessage.value = "Safe Mode dinonaktifkan: memuat ulang ekstensi terpercaya."
        }
        refreshInstalledExtensions()
    }

    fun setShowNsfw(enabled: Boolean) {
        trustStore.setShowNsfwEnabled(enabled)
        _showNsfw.value = enabled
    }

    suspend fun addRepo(rawUrl: String): AppResult<ExtensionRepo> {
        val result = repoRepository.addRepo(rawUrl)
        if (result is AppResult.Success) {
            when (val refreshRes = refreshAvailableExtensions()) {
                is AppResult.Error -> {
                    _statusMessage.value = "Repositori tersimpan, tetapi gagal memuat daftar ekstensi: ${refreshRes.message}"
                }
                is AppResult.Success -> Unit
            }
        }
        return result
    }

    suspend fun removeRepo(baseUrl: String) {
        if (repoRepository.removeRepo(baseUrl)) {
            refreshAvailableExtensions()
        }
    }

    suspend fun refreshAvailableExtensions(): AppResult<List<AvailableExtension>> {
        val result = repoRepository.fetchAllAvailableExtensions()
        if (result is AppResult.Success) {
            _availableExtensions.value = result.data
            _installedExtensions.update { current ->
                ExtensionRepoRepository.attachUpdateMetadata(current, result.data)
            }
        }
        return result
    }

    suspend fun installExtension(extension: AvailableExtension): AppResult<Unit> {
        val existingInstalled = _installedExtensions.value.firstOrNull { it.pkgName == extension.pkgName }
        return apkInstaller.downloadAndInstall(
            extension = extension,
            installedSignatureHash = existingInstalled?.signatureHash?.takeIf { it.isNotBlank() },
            onStateChanged = { state ->
                _installStates.update { it + (extension.pkgName to state) }
            }
        ).also { result ->
            if (result is AppResult.Error) {
                _statusMessage.value = result.message
            }
        }
    }

    fun uninstallExtension(pkgName: String): AppResult<Unit> = apkInstaller.uninstall(pkgName)

    /**
     * Resolves an OkHttp client + [Request] pair for Coil's `RemoteSourceImageFetcher` when an
     * image URL belongs to a loaded external extension (cover or reader page), ensuring custom
     * extension interceptors (descramblers, headers, cookies) execute faithfully.
     */
    fun resolveExtensionImageCall(rawUrl: String): Pair<OkHttpClient, Request>? {
        val targetHost = runCatching { URL(rawUrl).host.lowercase() }.getOrNull() ?: return null
        val allAdapters = registeredAdaptersByPkg.values.flatten()
        if (allAdapters.isEmpty()) return null

        // 1. Exact host match against extension baseUrl
        for (adapter in allAdapters) {
            val baseHost = adapter.metadata.baseUrl?.let { runCatching { URL(it).host.lowercase() }.getOrNull() }
            if (baseHost != null && baseHost == targetHost) {
                return adapter.buildImageCall(rawUrl, isPageImage = true)
            }
        }
        // 2. Subdomain / same-site CDN match (e.g. cdn.site.com for site.com)
        for (adapter in allAdapters) {
            val baseHost = adapter.metadata.baseUrl?.let { runCatching { URL(it).host.lowercase() }.getOrNull() }
                ?: continue
            val rootDomain = baseHost.removePrefix("www.")
            if (targetHost.endsWith(".$rootDomain") || rootDomain.endsWith(".$targetHost")) {
                return adapter.buildImageCall(rawUrl, isPageImage = true)
            }
        }
        return null
    }

    private fun registerLoadedSources(loaded: LoadedExtensionResult) {
        val pkgName = loaded.extension.pkgName
        val adapters = loaded.loadedSources.map { src ->
            ExtensionConnectorAdapter(
                pkgName = pkgName,
                catalogueSource = src,
                dispatchers = dispatchers,
                onAutoDisable = { failedPkg, reason ->
                    scope.launch { handleAutoDisable(failedPkg, reason) }
                }
            )
        }
        registeredAdaptersByPkg[pkgName] = adapters
        adapters.forEach { adapter ->
            sourceEngine.registerConnector(adapter)
        }
    }

    private fun unregisterAdaptersForPackage(pkgName: String) {
        val removed = registeredAdaptersByPkg.remove(pkgName) ?: return
        removed.forEach { adapter ->
            sourceEngine.unregisterConnector(adapter.metadata.sourceId)
        }
    }

    private suspend fun handleAutoDisable(pkgName: String, reason: String) {
        trustStore.setExtensionEnabled(pkgName, false)
        reloadMutex.withLock {
            unregisterAdaptersForPackage(pkgName)
            _installedExtensions.update { list ->
                list.map { ext ->
                    if (ext.pkgName == pkgName) {
                        ext.copy(
                            trustState = ExtensionTrustState.DISABLED,
                            incompatibilityReason = reason,
                            isEnabled = false,
                            sources = emptyList()
                        )
                    } else {
                        ext
                    }
                }
            }
        }
        _statusMessage.value = reason
    }

    private fun handleInstallSessionResult(intent: Intent) {
        val pkgName = intent.getStringExtra(ExtensionApkInstaller.EXTRA_PACKAGE_NAME) ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                _installStates.update { it + (pkgName to ExtensionInstallState.INSTALLED) }
                scope.launch { refreshSinglePackage(pkgName) }
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                _installStates.update { it + (pkgName to ExtensionInstallState.ERROR) }
                _statusMessage.value = if (msg.isNotBlank()) "Instalasi dibatalkan/gagal: $msg" else "Instalasi ekstensi gagal."
            }
        }
    }

    private fun registerPackageReceiversIfNeeded() {
        if (receiverRegistered) return
        receiverRegistered = true
        runCatching {
            val pkgFilter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                packageReceiver,
                pkgFilter,
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            )

            val installFilter = IntentFilter(ExtensionApkInstaller.ACTION_INSTALL_RESULT)
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                packageReceiver,
                installFilter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }
}
