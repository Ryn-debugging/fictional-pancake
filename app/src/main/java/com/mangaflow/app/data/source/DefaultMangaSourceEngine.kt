package com.mangaflow.app.data.source

import androidx.room.withTransaction
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.SourceCredentialStore
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.source.connector.AuthorizedJsonSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.source.CachedSourceManga
import com.mangaflow.app.domain.source.CatalogPage
import com.mangaflow.app.domain.source.CatalogSearchPage
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.RemoteSourceSaveRequest
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceDeletionImpact
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata
import com.mangaflow.app.domain.source.SourceSearchOutcome
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import com.mangaflow.app.domain.source.toAppError
import com.mangaflow.app.domain.source.toHealthState
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Thread-safe default implementation of [MangaSourceEngine].
 * Coordinates pluggable [MangaSourceConnector] instances, persistent startup rehydration,
 * encrypted API key resolution via [SourceCredentialStore], runtime [SourceConfiguration],
 * availability probes, catalog queries, and non-destructive caching.
 */
class DefaultMangaSourceEngine(
    private val sourceRepository: MangaSourceRepository,
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository,
    private val dispatchers: DispatcherProvider,
    builtInLocalConnector: MangaSourceConnector? = null,
    private val httpTransport: SourceHttpTransport? = null,
    private val credentialStore: SourceCredentialStore? = null,
    private val downloadRepository: DownloadRepository? = null,
    private val downloadsRootDir: File? = null,
    private val database: MangaFlowDatabase? = null
) : MangaSourceEngine {

    private val connectors = ConcurrentHashMap<String, MangaSourceConnector>()
    private val configurations = ConcurrentHashMap<String, SourceConfiguration>()
    private val availabilityMap = ConcurrentHashMap<String, SourceAvailabilityStatus>()
    private val apiKeyPresenceMap = ConcurrentHashMap<String, Boolean>()
    private val registrationOrder = ConcurrentHashMap<String, Int>()
    private val nextSortOrder = AtomicInteger(1)
    private val syncMutex = Mutex()
    @Volatile
    private var persistedSourcesRestored = false

    private val stateVersion = MutableStateFlow(0L)

    init {
        if (builtInLocalConnector != null) {
            registerConnector(builtInLocalConnector)
        }
    }

    override fun registerConnector(connector: MangaSourceConnector) {
        val sourceId = connector.metadata.sourceId.trim()
        require(sourceId.isNotBlank()) { "Connector sourceId must not be blank" }
        connectors[sourceId] = connector
        configurations.putIfAbsent(
            sourceId,
            SourceConfiguration(
                sourceId = sourceId,
                isEnabled = true
            )
        )
        registrationOrder.putIfAbsent(
            sourceId,
            if (sourceId == MangaSource.LOCAL_SOURCE_ID) 0 else nextSortOrder.getAndIncrement()
        )
        bumpVersion()
    }

    override fun unregisterConnector(sourceId: String): Boolean {
        val normalized = sourceId.trim()
        val connector = connectors[normalized] ?: return false
        if (connector.metadata.isBuiltIn || normalized == MangaSource.LOCAL_SOURCE_ID) {
            return false
        }
        val removed = connectors.remove(normalized) != null
        if (removed) {
            configurations.remove(normalized)
            availabilityMap.remove(normalized)
            apiKeyPresenceMap.remove(normalized)
            registrationOrder.remove(normalized)
            bumpVersion()
        }
        return removed
    }

    override fun getRegisteredConnectors(): List<MangaSourceConnector> =
        connectors.values.sortedWith(
            compareBy<MangaSourceConnector>(
                { registrationOrder[it.metadata.sourceId] ?: Int.MAX_VALUE },
                { it.metadata.name.lowercase() }
            )
        )

    override fun getConnector(sourceId: String): MangaSourceConnector? =
        connectors[sourceId.trim()]

    override suspend fun syncRegisteredSources() {
        withContext(dispatchers.io) {
            syncMutex.withLock {
                sourceRepository.ensureLocalSourceRegistered()
                val snapshot = getRegisteredConnectors()
                for (connector in snapshot) {
                    val sourceId = connector.metadata.sourceId
                    val existing = sourceRepository.getSourceById(sourceId)
                    val currentConfig = configurations[sourceId]
                    val resolvedEnabled = existing?.isEnabled ?: currentConfig?.isEnabled ?: true
                    val effectiveConfig = (currentConfig ?: SourceConfiguration(sourceId = sourceId)).copy(
                        isEnabled = resolvedEnabled,
                        timeoutMillis = existing?.timeoutMillis?.coerceAtLeast(1L)
                            ?: currentConfig?.timeoutMillis
                            ?: 10_000L,
                        maxPageSize = existing?.maxPageSize?.coerceIn(1, 100)
                            ?: currentConfig?.maxPageSize
                            ?: 20,
                        allowLocalCleartextHttp = existing?.allowLocalCleartextHttp
                            ?: currentConfig?.allowLocalCleartextHttp
                            ?: false,
                        connectorConfigJson = existing?.connectorConfigJson
                            ?: currentConfig?.connectorConfigJson,
                        useWebViewCookies = existing?.useWebViewCookies
                            ?: currentConfig?.useWebViewCookies
                            ?: false
                    )
                    configurations[sourceId] = effectiveConfig

                    val order = registrationOrder[sourceId]
                        ?: if (sourceId == MangaSource.LOCAL_SOURCE_ID) 0 else 10
                    sourceRepository.upsertSource(
                        connector.metadata.toDomainSource(
                            isEnabled = resolvedEnabled,
                            sortOrder = existing?.sortOrder ?: order,
                            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                            allowLocalCleartextHttp = effectiveConfig.allowLocalCleartextHttp,
                            timeoutMillis = effectiveConfig.timeoutMillis,
                            maxPageSize = effectiveConfig.maxPageSize,
                            isArchived = false,
                            connectorConfigJson = effectiveConfig.connectorConfigJson,
                            useWebViewCookies = effectiveConfig.useWebViewCookies
                        )
                    )
                }
                bumpVersion()
            }
        }
    }

    override suspend fun restorePersistedSources() {
        withContext(dispatchers.io) {
            syncMutex.withLock {
                sourceRepository.ensureLocalSourceRegistered()
                val persistedSources = sourceRepository.getAllSources()
                for (dbSource in persistedSources) {
                    val sourceId = dbSource.sourceId.trim()
                    if (sourceId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true) ||
                        dbSource.kind == SourceKind.LOCAL ||
                        dbSource.connectorType == SourceConnectorType.EXTERNAL_EXTENSION
                    ) {
                        continue
                    }
                    if (dbSource.isArchived) {
                        connectors.remove(sourceId)
                        configurations.remove(sourceId)
                        availabilityMap.remove(sourceId)
                        apiKeyPresenceMap.remove(sourceId)
                        registrationOrder.remove(sourceId)
                        continue
                    }
                    val rawBaseUrl = dbSource.baseUrl?.trim()?.trimEnd('/')
                    if (rawBaseUrl.isNullOrBlank()) continue
                    val validatedUrl = UrlSecurityPolicy.validateRemoteEndpointUrl(
                        rawUrl = rawBaseUrl,
                        allowLocalCleartextHttp = dbSource.allowLocalCleartextHttp
                    )
                    if (validatedUrl is AppResult.Error) continue

                    val savedKey = runCatching {
                        credentialStore?.getApiKey(sourceId)
                    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

                    val existingInMemConfig = configurations[sourceId]
                    val resolvedKey = savedKey ?: existingInMemConfig?.apiKeyHeader
                    apiKeyPresenceMap[sourceId] = !resolvedKey.isNullOrBlank()

                    if (!connectors.containsKey(sourceId) &&
                        dbSource.kind != SourceKind.LOCAL &&
                        httpTransport != null
                    ) {
                        connectors[sourceId] = buildRemoteConnector(
                            sourceId = sourceId,
                            name = dbSource.name.ifBlank { sourceId },
                            connectorType = dbSource.connectorType,
                            languageCode = dbSource.languageCode.ifBlank { "multi" },
                            baseUrl = rawBaseUrl,
                            transport = httpTransport
                        )
                        registrationOrder.putIfAbsent(
                            sourceId,
                            dbSource.sortOrder.takeIf { it > 0 } ?: nextSortOrder.getAndIncrement()
                        )
                    }

                    configurations[sourceId] = SourceConfiguration(
                        sourceId = sourceId,
                        isEnabled = dbSource.isEnabled,
                        timeoutMillis = dbSource.timeoutMillis.coerceAtLeast(1L),
                        baseUrlOverride = existingInMemConfig?.baseUrlOverride,
                        maxPageSize = dbSource.maxPageSize.coerceIn(1, 100),
                        apiKeyHeader = resolvedKey,
                        allowLocalCleartextHttp = dbSource.allowLocalCleartextHttp,
                        connectorConfigJson = dbSource.connectorConfigJson,
                        useWebViewCookies = dbSource.useWebViewCookies
                    )
                }
                persistedSourcesRestored = true
                bumpVersion()
            }
        }
    }

    override suspend fun saveRemoteSource(request: RemoteSourceSaveRequest): AppResult<MangaSource> =
        withContext(dispatchers.io) {
            val cleanId = request.sourceId.trim()
            if (cleanId.isEmpty()) {
                return@withContext AppResult.Error("Source ID is required")
            }
            if (cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
                return@withContext AppResult.Error("'LOCAL' is reserved for built-in Local Storage")
            }
            if (cleanId.any { it.isWhitespace() || it.code < 0x20 } || cleanId.length > 64) {
                return@withContext AppResult.Error("Source ID must not contain whitespace and must be <= 64 characters")
            }
            val cleanName = request.name.trim()
            if (cleanName.isEmpty()) {
                return@withContext AppResult.Error("Display Name is required")
            }
            val cleanUrl = request.baseUrl.trim().trimEnd('/')
            when (
                val urlValidation = UrlSecurityPolicy.validateRemoteEndpointUrl(
                    rawUrl = cleanUrl,
                    allowLocalCleartextHttp = request.allowLocalCleartextHttp
                )
            ) {
                is AppResult.Error -> return@withContext urlValidation
                is AppResult.Success -> Unit
            }
            val normalizedAuth = when (
                val authValidation = UrlSecurityPolicy.validateAuthorizationHeaderInput(request.apiKeyInput)
            ) {
                is AppResult.Error -> return@withContext authValidation
                is AppResult.Success -> authValidation.data
            }
            val normalizedConfigJson = when (
                val configValidation = com.mangaflow.app.domain.source.ConnectorConfigValidator.validate(
                    connectorType = request.connectorType,
                    rawJson = request.connectorConfigJson
                )
            ) {
                is AppResult.Error -> return@withContext configValidation
                is AppResult.Success -> configValidation.data
            }

            val transport = httpTransport
                ?: return@withContext AppResult.Error("HTTP transport is not configured")

            val cleanLang = request.languageCode.trim().ifBlank { "multi" }
            val safeTimeout = request.timeoutMillis.coerceIn(1L, 60_000L)
            val safePageSize = request.maxPageSize.coerceIn(1, 100)

            syncMutex.withLock {
                sourceRepository.ensureLocalSourceRegistered()
                val existingDb = sourceRepository.getSourceById(cleanId)
                val hasActiveDuplicate = if (!request.allowOverwrite) {
                    (existingDb != null && !existingDb.isArchived) ||
                        connectors.keys.any { it.equals(cleanId, ignoreCase = true) } ||
                        sourceRepository.getAllSources().any {
                            !it.isArchived && it.sourceId.equals(cleanId, ignoreCase = true)
                        }
                } else {
                    false
                }
                if (hasActiveDuplicate) {
                    return@withContext AppResult.Error(
                        "Source ID '$cleanId' already exists. Edit the existing source or choose a different ID."
                    )
                }

                val isUpdatingActiveExisting = existingDb != null && !existingDb.isArchived
                val resolvedApiKey: String? = when {
                    request.clearApiKey -> {
                        val removeResult = runCatching { credentialStore?.removeApiKey(cleanId) }
                        if (removeResult.isFailure) {
                            val err = removeResult.exceptionOrNull()
                            return@withContext AppResult.Error(
                                "Failed to clear saved API key: ${err?.message ?: "credential store error"}"
                            )
                        }
                        null
                    }
                    normalizedAuth != null -> {
                        val saveResult = runCatching { credentialStore?.saveApiKey(cleanId, normalizedAuth) }
                        if (saveResult.isFailure) {
                            val err = saveResult.exceptionOrNull()
                            return@withContext AppResult.Error(
                                "Failed to save API key securely: ${err?.message ?: "credential store error"}"
                            )
                        }
                        normalizedAuth
                    }
                    isUpdatingActiveExisting && !request.replaceApiKey -> {
                        runCatching { credentialStore?.getApiKey(cleanId) }.getOrNull()
                            ?.trim()?.takeIf { it.isNotEmpty() }
                            ?: configurations[cleanId]?.apiKeyHeader
                    }
                    isUpdatingActiveExisting -> {
                        // Editing existing source with blank input keeps stored token unless clearApiKey is set
                        runCatching { credentialStore?.getApiKey(cleanId) }.getOrNull()
                            ?.trim()?.takeIf { it.isNotEmpty() }
                            ?: configurations[cleanId]?.apiKeyHeader
                    }
                    else -> null
                }

                val sortOrder = existingDb?.sortOrder?.takeIf { it > 0 }
                    ?: registrationOrder[cleanId]
                    ?: nextSortOrder.getAndIncrement()
                val createdAt = existingDb?.createdAt?.takeIf { it > 0L } ?: System.currentTimeMillis()
                val persisted = MangaSource(
                    sourceId = cleanId,
                    name = cleanName,
                    kind = SourceKind.AUTHORIZED_REMOTE,
                    languageCode = cleanLang,
                    baseUrl = cleanUrl,
                    isEnabled = request.isEnabled,
                    sortOrder = sortOrder,
                    createdAt = createdAt,
                    connectorType = request.connectorType,
                    allowLocalCleartextHttp = request.allowLocalCleartextHttp,
                    timeoutMillis = safeTimeout,
                    maxPageSize = safePageSize,
                    isArchived = false,
                    connectorConfigJson = normalizedConfigJson,
                    useWebViewCookies = request.useWebViewCookies
                )
                sourceRepository.upsertSource(persisted)

                connectors[cleanId] = buildRemoteConnector(
                    sourceId = cleanId,
                    name = cleanName,
                    connectorType = request.connectorType,
                    languageCode = cleanLang,
                    baseUrl = cleanUrl,
                    transport = transport
                )
                registrationOrder[cleanId] = sortOrder
                configurations[cleanId] = SourceConfiguration(
                    sourceId = cleanId,
                    isEnabled = request.isEnabled,
                    timeoutMillis = safeTimeout,
                    maxPageSize = safePageSize,
                    apiKeyHeader = resolvedApiKey,
                    allowLocalCleartextHttp = request.allowLocalCleartextHttp,
                    connectorConfigJson = normalizedConfigJson,
                    useWebViewCookies = request.useWebViewCookies
                )
                apiKeyPresenceMap[cleanId] = !resolvedApiKey.isNullOrBlank()
                if (request.isEnabled && availabilityMap[cleanId]?.state == SourceHealthState.DISABLED) {
                    availabilityMap.remove(cleanId)
                }
                persistedSourcesRestored = true
                bumpVersion()
                AppResult.Success(persisted)
            }
        }

    override suspend fun testRemoteConnection(request: RemoteSourceSaveRequest): SourceAvailabilityStatus =
        withContext(dispatchers.io) {
            val cleanUrl = request.baseUrl.trim().trimEnd('/')
            when (
                val urlValidation = UrlSecurityPolicy.validateRemoteEndpointUrl(
                    rawUrl = cleanUrl,
                    allowLocalCleartextHttp = request.allowLocalCleartextHttp
                )
            ) {
                is AppResult.Error -> {
                    return@withContext SourceAvailabilityStatus(
                        state = SourceHealthState.ERROR,
                        message = urlValidation.message
                    )
                }
                is AppResult.Success -> Unit
            }
            val normalizedAuth = when (
                val authValidation = UrlSecurityPolicy.validateAuthorizationHeaderInput(request.apiKeyInput)
            ) {
                is AppResult.Error -> {
                    return@withContext SourceAvailabilityStatus(
                        state = SourceHealthState.UNAUTHORIZED,
                        message = authValidation.message
                    )
                }
                is AppResult.Success -> authValidation.data
            }
            val normalizedConfigJson = when (
                val configValidation = com.mangaflow.app.domain.source.ConnectorConfigValidator.validate(
                    connectorType = request.connectorType,
                    rawJson = request.connectorConfigJson
                )
            ) {
                is AppResult.Error -> {
                    return@withContext SourceAvailabilityStatus(
                        state = SourceHealthState.INVALID_RESPONSE,
                        message = configValidation.message
                    )
                }
                is AppResult.Success -> configValidation.data
            }

            val transport = httpTransport ?: return@withContext SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "HTTP transport is not available"
            )
            val cleanId = request.sourceId.trim().ifBlank { "CONNECTION_TEST" }
            val existingSavedKey = if (!request.clearApiKey && normalizedAuth == null && cleanId != "CONNECTION_TEST") {
                configurations[cleanId]?.apiKeyHeader
                    ?: runCatching { credentialStore?.getApiKey(cleanId) }.getOrNull()
                        ?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val effectiveKey = if (request.clearApiKey) null else (normalizedAuth ?: existingSavedKey)

            val tempConnector = buildRemoteConnector(
                sourceId = cleanId,
                name = request.name.trim().ifBlank { cleanId },
                connectorType = request.connectorType,
                languageCode = request.languageCode.trim().ifBlank { "multi" },
                baseUrl = cleanUrl,
                transport = transport
            )
            val tempConfig = SourceConfiguration(
                sourceId = cleanId,
                isEnabled = true,
                timeoutMillis = request.timeoutMillis.coerceIn(1L, 60_000L),
                maxPageSize = request.maxPageSize.coerceIn(1, 100),
                apiKeyHeader = effectiveKey,
                allowLocalCleartextHttp = request.allowLocalCleartextHttp,
                connectorConfigJson = normalizedConfigJson,
                useWebViewCookies = request.useWebViewCookies
            )
            tempConnector.checkAvailability(tempConfig)
        }

    private fun buildRemoteConnector(
        sourceId: String,
        name: String,
        connectorType: SourceConnectorType,
        languageCode: String,
        baseUrl: String?,
        transport: SourceHttpTransport
    ): MangaSourceConnector = when (connectorType) {
        SourceConnectorType.AUTHORIZED_JSON,
        SourceConnectorType.LOCAL -> {
            val metadata = SourceMetadata(
                sourceId = sourceId,
                name = name,
                kind = SourceKind.AUTHORIZED_REMOTE,
                connectorType = SourceConnectorType.AUTHORIZED_JSON,
                languageCode = languageCode,
                baseUrl = baseUrl,
                version = "1.0.0",
                description = "Authorized JSON catalog endpoint (${baseUrl.orEmpty()})",
                supportsSearch = true,
                supportsFilters = true,
                isBuiltIn = false
            )
            AuthorizedJsonSourceConnector(
                metadata = metadata,
                httpTransport = transport
            )
        }
        SourceConnectorType.MANGADEX_API -> com.mangaflow.app.data.source.connector.MangaDexSourceConnector(
            sourceId = sourceId,
            sourceName = name,
            baseUrl = baseUrl,
            languageCode = languageCode,
            httpTransport = transport
        )
        SourceConnectorType.OPDS_CATALOG -> com.mangaflow.app.data.source.connector.OpdsCatalogSourceConnector(
            sourceId = sourceId,
            sourceName = name,
            baseUrl = baseUrl,
            languageCode = languageCode,
            httpTransport = transport
        )
        SourceConnectorType.CUSTOM_JSON -> com.mangaflow.app.data.source.connector.CustomJsonMappingConnector(
            sourceId = sourceId,
            sourceName = name,
            baseUrl = baseUrl,
            languageCode = languageCode,
            httpTransport = transport
        )
        SourceConnectorType.HTML_SELECTOR -> com.mangaflow.app.data.source.connector.HtmlSelectorSourceConnector(
            sourceId = sourceId,
            sourceName = name,
            baseUrl = baseUrl,
            languageCode = languageCode,
            httpTransport = transport
        )
        SourceConnectorType.EXTERNAL_EXTENSION -> throw UnsupportedOperationException(
            "External extensions are managed dynamically by ExtensionManager"
        )
    }

    override suspend fun getSourceDeletionImpact(sourceId: String): SourceDeletionImpact =
        withContext(dispatchers.io) {
            val cleanId = sourceId.trim()
            val mangaIds = mangaRepository.getMangaIdsBySource(cleanId)
            val mangaIdSet = mangaIds.toSet()
            val downloadedCount = if (mangaIdSet.isEmpty() || downloadRepository == null) {
                0
            } else {
                downloadRepository.observeAllDownloads().first().count { dl ->
                    dl.mangaId in mangaIdSet && (
                        dl.status == DownloadStatus.COMPLETED ||
                            dl.status == DownloadStatus.DOWNLOADING ||
                            dl.status == DownloadStatus.PAUSED
                        )
                }
            }
            SourceDeletionImpact(
                sourceId = cleanId,
                savedMangaCount = mangaIds.size,
                downloadedChaptersCount = downloadedCount
            )
        }

    override suspend fun deleteOrDisconnectSource(
        sourceId: String,
        mode: SourceDeleteMode
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val cleanId = sourceId.trim()
        if (cleanId.isEmpty()) {
            return@withContext AppResult.Error("Source ID must not be blank")
        }
        if (cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            return@withContext AppResult.Error("Built-in Local Storage cannot be deleted")
        }

        syncMutex.withLock {
            when (mode) {
                SourceDeleteMode.DISCONNECT_KEEP_OFFLINE -> {
                    val existing = sourceRepository.getSourceById(cleanId)
                    if (existing != null) {
                        sourceRepository.setSourceArchivedAndEnabled(
                            sourceId = cleanId,
                            archived = true,
                            enabled = false
                        )
                    }
                    runCatching { credentialStore?.removeApiKey(cleanId) }
                    connectors.remove(cleanId)
                    configurations.remove(cleanId)
                    availabilityMap.remove(cleanId)
                    apiKeyPresenceMap.remove(cleanId)
                    registrationOrder.remove(cleanId)
                    bumpVersion()
                    AppResult.Success(Unit)
                }
                SourceDeleteMode.PURGE_ALL_DATA -> {
                    val mangaIds = mangaRepository.getMangaIdsBySource(cleanId)
                    val root = downloadsRootDir
                    if (root != null) {
                        for (mangaId in mangaIds) {
                            val dir = File(root, "manga_$mangaId")
                            if (dir.exists() && UrlSecurityPolicy.isFileInsideDirectory(dir, root)) {
                                dir.deleteRecursively()
                            }
                        }
                    }
                    if (database != null) {
                        database.withTransaction {
                            mangaRepository.deleteMangaBySource(cleanId)
                            sourceRepository.deleteSource(cleanId)
                        }
                    } else {
                        mangaRepository.deleteMangaBySource(cleanId)
                        sourceRepository.deleteSource(cleanId)
                    }
                    runCatching { credentialStore?.removeApiKey(cleanId) }
                    connectors.remove(cleanId)
                    configurations.remove(cleanId)
                    availabilityMap.remove(cleanId)
                    apiKeyPresenceMap.remove(cleanId)
                    registrationOrder.remove(cleanId)
                    bumpVersion()
                    AppResult.Success(Unit)
                }
            }
        }
    }

    override suspend fun getConfiguration(sourceId: String): SourceConfiguration? =
        withContext(dispatchers.io) {
            ensurePersistedSourcesRestored()
            val normalized = sourceId.trim()
            val connector = connectors[normalized] ?: return@withContext null
            val existing = configurations[normalized]
            val persisted = sourceRepository.getSourceById(normalized)
            val resolved = (existing ?: SourceConfiguration(sourceId = connector.metadata.sourceId)).let { cfg ->
                if (persisted != null) {
                    cfg.copy(
                        isEnabled = persisted.isEnabled,
                        timeoutMillis = persisted.timeoutMillis.coerceAtLeast(1L),
                        maxPageSize = persisted.maxPageSize.coerceIn(1, 100),
                        allowLocalCleartextHttp = persisted.allowLocalCleartextHttp,
                        connectorConfigJson = persisted.connectorConfigJson,
                        useWebViewCookies = persisted.useWebViewCookies
                    )
                } else {
                    cfg
                }
            }
            configurations[normalized] = resolved
            resolved
        }

    override suspend fun updateConfiguration(configuration: SourceConfiguration) {
        withContext(dispatchers.io) {
            val normalized = configuration.sourceId.trim()
            val normalizedConfigJson = configuration.connectorConfigJson
                ?.trim()
                ?.takeIf {
                    it.isNotEmpty() &&
                        it.length <= com.mangaflow.app.domain.source.ConnectorConfigValidator.MAX_CONFIG_JSON_LENGTH
                }
            val normalizedConfig = configuration.copy(
                sourceId = normalized,
                connectorConfigJson = normalizedConfigJson
            )
            configurations[normalized] = normalizedConfig
            val connector = connectors[normalized]
            if (connector != null) {
                val existing = sourceRepository.getSourceById(normalized)
                if (existing != null) {
                    sourceRepository.upsertSource(
                        existing.copy(
                            isEnabled = normalizedConfig.isEnabled,
                            allowLocalCleartextHttp = normalizedConfig.allowLocalCleartextHttp,
                            timeoutMillis = normalizedConfig.timeoutMillis.coerceAtLeast(1L),
                            maxPageSize = normalizedConfig.maxPageSize.coerceIn(1, 100),
                            connectorConfigJson = normalizedConfigJson,
                            useWebViewCookies = normalizedConfig.useWebViewCookies,
                            isArchived = false
                        )
                    )
                } else {
                    sourceRepository.upsertSource(
                        connector.metadata.toDomainSource(
                            isEnabled = normalizedConfig.isEnabled,
                            sortOrder = registrationOrder[normalized] ?: 10,
                            createdAt = System.currentTimeMillis(),
                            allowLocalCleartextHttp = normalizedConfig.allowLocalCleartextHttp,
                            timeoutMillis = normalizedConfig.timeoutMillis,
                            maxPageSize = normalizedConfig.maxPageSize,
                            isArchived = false,
                            connectorConfigJson = normalizedConfigJson,
                            useWebViewCookies = normalizedConfig.useWebViewCookies
                        )
                    )
                }
            }
            if (!normalizedConfig.isEnabled) {
                availabilityMap[normalized] = SourceAvailabilityStatus(
                    state = SourceHealthState.DISABLED,
                    checkedAtMillis = System.currentTimeMillis(),
                    message = "Source '$normalized' is disabled"
                )
            }
            bumpVersion()
        }
    }

    override fun observeSourceCatalogEntries(): Flow<List<SourceCatalogEntry>> {
        val downloadsFlow = downloadRepository?.observeAllDownloads() ?: flowOf(emptyList())
        return combine(
            sourceRepository.observeSources(onlyEnabled = false),
            stateVersion,
            downloadsFlow
        ) { dbSources, _, downloads ->
            val dbById = dbSources.associateBy { it.sourceId }
            val activeDownloadsByManga = downloads.filter { dl ->
                dl.status == DownloadStatus.COMPLETED ||
                    dl.status == DownloadStatus.DOWNLOADING ||
                    dl.status == DownloadStatus.PAUSED
            }.groupBy { it.mangaId }

            getRegisteredConnectors().map { connector ->
                val id = connector.metadata.sourceId
                val dbSource = dbById[id]
                val config = (configurations[id] ?: SourceConfiguration(sourceId = id)).let { cfg ->
                    if (dbSource != null) {
                        cfg.copy(
                            isEnabled = dbSource.isEnabled,
                            timeoutMillis = dbSource.timeoutMillis.coerceAtLeast(1L),
                            maxPageSize = dbSource.maxPageSize.coerceIn(1, 100),
                            allowLocalCleartextHttp = dbSource.allowLocalCleartextHttp,
                            connectorConfigJson = dbSource.connectorConfigJson,
                            useWebViewCookies = dbSource.useWebViewCookies
                        )
                    } else {
                        cfg
                    }
                }
                val availability = when {
                    !config.isEnabled -> SourceAvailabilityStatus(
                        state = SourceHealthState.DISABLED,
                        checkedAtMillis = System.currentTimeMillis(),
                        message = "Source '$id' is disabled"
                    )
                    availabilityMap[id]?.state == SourceHealthState.DISABLED -> null
                    else -> availabilityMap[id]
                }
                val mangaIds = mangaRepository.getMangaIdsBySource(id)
                val downloadedCount = mangaIds.sumOf { mId -> activeDownloadsByManga[mId]?.size ?: 0 }
                val hasKey = apiKeyPresenceMap[id] ?: !config.apiKeyHeader.isNullOrBlank()
                SourceCatalogEntry(
                    metadata = connector.metadata,
                    configuration = config,
                    availability = availability,
                    hasApiKey = hasKey,
                    savedMangaCount = mangaIds.size,
                    downloadedChaptersCount = downloadedCount
                )
            }
        }.flowOn(dispatchers.io)
    }

    override suspend fun checkSourceAvailability(sourceId: String): SourceAvailabilityStatus {
        ensurePersistedSourcesRestored()
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceAvailabilityStatus(
                state = SourceHealthState.ERROR,
                message = "No connector registered for source '$normalized'"
            )
        val config = resolveEffectiveConfiguration(normalized)
        val status = if (!config.isEnabled) {
            SourceAvailabilityStatus(
                state = SourceHealthState.DISABLED,
                message = "Source '${connector.metadata.name}' is disabled"
            )
        } else {
            connector.checkAvailability(config)
        }
        availabilityMap[normalized] = status
        bumpVersion()
        return status
    }

    override suspend fun getSourceFilterMetadata(sourceId: String): com.mangaflow.app.domain.source.SourceFilterMetadata {
        ensurePersistedSourcesRestored()
        val normalized = sourceId.trim()
        val connector = connectors[normalized] ?: return com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY
        val config = resolveEffectiveConfiguration(normalized)
        if (!config.isEnabled) return com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY
        return runCatching {
            withContext(dispatchers.io) {
                connector.getFilterMetadata(config)
            }
        }.getOrDefault(com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY)
    }

    override suspend fun searchSource(
        sourceId: String,
        query: SourceSearchQuery
    ): AppResult<CatalogSearchPage> {
        ensurePersistedSourcesRestored()
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceError.NotFound("Source connector '$normalized'").toAppError()
        val config = resolveEffectiveConfiguration(normalized)
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(normalized).toAppError()
        }
        val rawResult = connector.searchManga(query, config)
        return applyClientSideFallbackIfNeeded(connector, query, rawResult)
    }

    override suspend fun searchAllEnabledSources(
        query: SourceSearchQuery
    ): List<SourceSearchOutcome> {
        ensurePersistedSourcesRestored()
        return coroutineScope {
            val registered = getRegisteredConnectors()
            registered.mapNotNull { connector ->
                val config = resolveEffectiveConfiguration(connector.metadata.sourceId)
                if (!config.isEnabled || !connector.metadata.supportsSearch) {
                    null
                } else {
                    async(dispatchers.io) {
                        val rawResult = connector.searchManga(query, config)
                        SourceSearchOutcome(
                            metadata = connector.metadata,
                            result = applyClientSideFallbackIfNeeded(connector, query, rawResult)
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private fun applyClientSideFallbackIfNeeded(
        connector: MangaSourceConnector,
        query: SourceSearchQuery,
        result: AppResult<CatalogSearchPage>
    ): AppResult<CatalogSearchPage> {
        if (!query.hasActiveFilters || connector.metadata.supportsFilters) return result
        if (result !is AppResult.Success) return result

        val included = query.includedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val excluded = query.excludedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val statusNeedle = query.statusFilterName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        val filtered = result.data.items.filter { item ->
            val itemGenres = item.genres.map { it.trim().lowercase() }.toSet()
            val matchesIncluded = included.isEmpty() ||
                (itemGenres.isNotEmpty() && included.all { req -> itemGenres.any { it.contains(req) || req.contains(it) } })
            val matchesExcluded = excluded.isEmpty() ||
                itemGenres.none { g -> excluded.any { ex -> g.contains(ex) || ex.contains(g) } }
            val matchesStatus = statusNeedle == null ||
                item.statusLabel.isNullOrBlank() ||
                item.statusLabel.lowercase().contains(statusNeedle)
            matchesIncluded && matchesExcluded && matchesStatus
        }
        return AppResult.Success(result.data.copy(items = filtered))
    }

    override suspend fun fetchAndCacheMangaDetails(
        sourceId: String,
        sourceMangaKey: String,
        addToLibrary: Boolean
    ): AppResult<CachedSourceManga> = withContext(dispatchers.io) {
        ensurePersistedSourcesRestored()
        val normalizedSourceId = sourceId.trim()
        val normalizedMangaKey = sourceMangaKey.trim()
        val connector = connectors[normalizedSourceId]
            ?: return@withContext SourceError.NotFound("Source connector '$normalizedSourceId'")
                .toAppError()
        val config = resolveEffectiveConfiguration(normalizedSourceId)
        if (!config.isEnabled) {
            return@withContext SourceError.SourceDisabled(normalizedSourceId).toAppError()
        }

        val details = when (
            val detailsResult = connector.getMangaDetails(normalizedMangaKey, config)
        ) {
            is AppResult.Error -> {
                recordFailureAvailability(normalizedSourceId, detailsResult)
                return@withContext detailsResult
            }
            is AppResult.Success -> detailsResult.data
        }

        val chapters = when (
            val chaptersResult = connector.getChapterList(normalizedMangaKey, config)
        ) {
            is AppResult.Error -> {
                recordFailureAvailability(normalizedSourceId, chaptersResult)
                return@withContext chaptersResult
            }
            is AppResult.Success -> chaptersResult.data
        }

        // Ensure source exists in Room `manga_sources` before FK insert into `manga`
        val existingDbSource = sourceRepository.getSourceById(normalizedSourceId)
        if (existingDbSource == null) {
            sourceRepository.upsertSource(
                connector.metadata.toDomainSource(
                    isEnabled = config.isEnabled,
                    sortOrder = registrationOrder[normalizedSourceId] ?: 10,
                    createdAt = System.currentTimeMillis(),
                    allowLocalCleartextHttp = config.allowLocalCleartextHttp,
                    timeoutMillis = config.timeoutMillis,
                    maxPageSize = config.maxPageSize,
                    connectorConfigJson = config.connectorConfigJson,
                    useWebViewCookies = config.useWebViewCookies
                )
            )
        }

        val existingManga = mangaRepository.getMangaBySourceKey(
            sourceId = normalizedSourceId,
            sourceMangaKey = details.identity.normalizedMangaKey
        )
        val now = System.currentTimeMillis()
        val formatLabel = if (connector.metadata.kind == SourceKind.LOCAL) {
            existingManga?.formatLabel ?: "CBZ"
        } else {
            "ONLINE"
        }

        val mangaId = mangaRepository.upsertManga(
            MangaUpsertRequest(
                sourceId = normalizedSourceId,
                sourceMangaKey = details.identity.normalizedMangaKey,
                title = details.title,
                author = details.author.ifBlank { existingManga?.author.orEmpty() },
                description = details.description.ifBlank { existingManga?.description.orEmpty() },
                coverUri = details.coverUrl ?: existingManga?.coverUri,
                publicUri = details.coverUrl,
                formatLabel = formatLabel,
                coverPaletteIndex = existingManga?.coverPaletteIndex ?: abs(details.title.hashCode()) % 6,
                inLibrary = addToLibrary || (existingManga?.inLibrary == true),
                readingStatus = existingManga?.status ?: ReadingStatus.PLAN_TO_READ,
                isFavorite = existingManga?.isFavorite ?: false,
                timestampMillis = now
            )
        )

        if (details.genres.isNotEmpty()) {
            val categoryIds = details.genres
                .map { genre -> genre.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .map { genre -> categoryRepository.createCategory(genre) }
                .toSet()
            if (categoryIds.isNotEmpty()) {
                if (existingManga == null) {
                    categoryRepository.setCategoriesForManga(mangaId, categoryIds)
                } else {
                    categoryRepository.addCategoriesToManga(mangaId, categoryIds)
                }
            }
        }

        val existingFormatsByKey = if (connector.metadata.kind == SourceKind.LOCAL) {
            chapterRepository.observeChaptersForManga(mangaId).first()
                .associate { it.sourceChapterKey to it.sourceFormat }
        } else {
            emptyMap()
        }
        val chapterIds = if (chapters.isNotEmpty()) {
            chapterRepository.upsertChapters(
                chapters.map { ch ->
                    val resolvedFormat = if (connector.metadata.kind == SourceKind.LOCAL) {
                        existingFormatsByKey[ch.sourceChapterKey] ?: when {
                            ch.sourceChapterKey.startsWith("pdf:") ||
                                ch.sourceChapterKey.startsWith("folder-pdf:") -> ChapterSourceFormat.PDF
                            ch.sourceChapterKey.startsWith("folder-root:") ||
                                ch.sourceChapterKey.startsWith("subfolder:") -> ChapterSourceFormat.IMAGE_FOLDER
                            ch.sourceChapterKey.startsWith("img:") -> ChapterSourceFormat.SINGLE_IMAGE
                            else -> ChapterSourceFormat.CBZ
                        }
                    } else {
                        ChapterSourceFormat.REMOTE
                    }
                    ChapterUpsertRequest(
                        mangaId = mangaId,
                        sourceChapterKey = ch.sourceChapterKey,
                        chapterNumber = ch.chapterNumber,
                        title = ch.title,
                        sourceUri = ch.contentUrl.ifBlank {
                            "${normalizedSourceId}://chapter/${ch.sourceChapterKey}"
                        },
                        sourceFormat = resolvedFormat,
                        pageCount = ch.pageCount,
                        dateAdded = ch.publishedAt.takeIf { it > 0L } ?: now
                    )
                }
            )
        } else {
            emptyList()
        }

        AppResult.Success(
            CachedSourceManga(
                mangaId = mangaId,
                details = details,
                chapters = chapters,
                chapterIds = chapterIds
            )
        )
    }

    override suspend fun getChapterPages(
        sourceId: String,
        sourceChapterKey: String
    ): AppResult<List<CatalogPage>> {
        ensurePersistedSourcesRestored()
        val normalized = sourceId.trim()
        val connector = connectors[normalized]
            ?: return SourceError.NotFound("Source connector '$normalized'").toAppError()
        val config = resolveEffectiveConfiguration(normalized)
        if (!config.isEnabled) {
            return SourceError.SourceDisabled(normalized).toAppError()
        }
        return connector.getPageList(sourceChapterKey.trim(), config)
    }

    private suspend fun ensurePersistedSourcesRestored() {
        if (!persistedSourcesRestored) {
            restorePersistedSources()
        }
    }

    private suspend fun resolveEffectiveConfiguration(sourceId: String): SourceConfiguration {
        val inMemory = configurations[sourceId] ?: SourceConfiguration(sourceId = sourceId)
        val persisted = sourceRepository.getSourceById(sourceId)
        val effective = if (persisted != null) {
            inMemory.copy(
                isEnabled = persisted.isEnabled,
                timeoutMillis = persisted.timeoutMillis.coerceAtLeast(1L),
                maxPageSize = persisted.maxPageSize.coerceIn(1, 100),
                allowLocalCleartextHttp = persisted.allowLocalCleartextHttp,
                connectorConfigJson = persisted.connectorConfigJson,
                useWebViewCookies = persisted.useWebViewCookies
            )
        } else {
            inMemory
        }
        configurations[sourceId] = effective
        return effective
    }

    private fun recordFailureAvailability(sourceId: String, failure: AppResult.Error) {
        val err = failure.sourceErrorOrNull() ?: return
        if (
            err is SourceError.Unauthorized ||
            err is SourceError.AccessBlocked ||
            err is SourceError.RateLimited ||
            err is SourceError.Timeout ||
            err is SourceError.NetworkError
        ) {
            availabilityMap[sourceId] = SourceAvailabilityStatus(
                state = err.toHealthState(),
                message = failure.message
            )
            bumpVersion()
        }
    }

    private fun bumpVersion() {
        stateVersion.value = stateVersion.value + 1L
    }
}
