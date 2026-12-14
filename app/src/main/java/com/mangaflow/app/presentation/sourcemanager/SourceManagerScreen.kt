package com.mangaflow.app.presentation.sourcemanager

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mangaflow.app.R
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.ConnectorConfigValidator
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
import com.mangaflow.app.domain.source.SourceDeleteMode
import com.mangaflow.app.domain.source.SourceDeletionImpact
import com.mangaflow.app.domain.source.SourceHealthState
import com.mangaflow.app.domain.source.SourceMetadata

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceManagerScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    loadState: UiLoadState<SourceManagerUiState> = UiLoadState.Success(SourceManagerUiState()),
    onToggleSourceEnabled: (sourceId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onCheckStatus: (sourceId: String) -> Unit = {},
    onRefreshAll: () -> Unit = {},
    onAddCustomJsonSource: (
        sourceId: String,
        name: String,
        baseUrl: String,
        languageCode: String,
        allowLocalCleartextHttp: Boolean
    ) -> Boolean = { _, _, _, _, _ -> true },
    onSaveRemoteSource: ((draft: RemoteSourceFormDraft, isEdit: Boolean) -> Boolean)? = null,
    onTestConnection: (RemoteSourceFormDraft) -> Unit = {},
    onResetConnectionTest: () -> Unit = {},
    onResetSaveState: () -> Unit = {},
    onRequestDeleteSource: (sourceId: String) -> Unit = {},
    onConfirmDeleteSource: (SourceDeleteMode) -> Unit = {},
    onDismissDeleteDialog: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onOpenInAppBrowser: ((sourceId: String, url: String, title: String, allowLocalHttp: Boolean) -> Unit)? = null,
    onClearSourceCookies: ((sourceId: String, url: String) -> Unit)? = null,
    onBrowseSource: ((sourceId: String) -> Unit)? = null,
    onOpenLibrary: (() -> Unit)? = null,
    onOpenExtensions: (() -> Unit)? = null
) {
    var showEditorDialog by rememberSaveable { mutableStateOf(false) }
    var editingSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var presetConnectorTypeName by rememberSaveable { mutableStateOf<String?>(null) }

    val successState = (loadState as? UiLoadState.Success)?.data
    val editingEntry = editingSourceId?.let { targetId ->
        successState?.entries?.firstOrNull { it.metadata.sourceId == targetId }
    }
    val existingSourceIds = remember(successState?.entries) {
        successState?.entries?.map { it.metadata.sourceId }?.toSet().orEmpty()
    }
    val hasMangaDexInstalled = remember(existingSourceIds) {
        existingSourceIds.any { it.equals(com.mangaflow.app.data.source.connector.MangaDexSourceConnector.DEFAULT_SOURCE_ID, ignoreCase = true) }
    }
    val saveState = successState?.saveState ?: SaveSourceState.Idle

    LaunchedEffect(saveState, showEditorDialog) {
        if (showEditorDialog && saveState is SaveSourceState.Saved) {
            showEditorDialog = false
            editingSourceId = null
            presetConnectorTypeName = null
            onResetConnectionTest()
            onResetSaveState()
        }
    }

    if (showEditorDialog) {
        val initialPresetType = presetConnectorTypeName?.let { typeName ->
            com.mangaflow.app.domain.model.SourceConnectorType.entries.firstOrNull { it.name == typeName }
        }
        key(editingSourceId ?: ("__NEW__" + (presetConnectorTypeName ?: ""))) {
            RemoteSourceEditorDialog(
                editingEntry = editingEntry,
                initialConnectorType = initialPresetType,
                existingSourceIds = existingSourceIds,
                connectionTestState = successState?.connectionTestState ?: ConnectionTestState.Idle,
                saveState = saveState,
                onTestConnection = { draft ->
                    onResetSaveState()
                    onTestConnection(draft)
                },
                onResetConnectionTest = onResetConnectionTest,
                onResetSaveState = onResetSaveState,
                onConfirm = { draft, isEdit ->
                    if (onSaveRemoteSource != null) {
                        onSaveRemoteSource(draft, isEdit)
                    } else {
                        val saved = onAddCustomJsonSource(
                            draft.sourceId,
                            draft.name,
                            draft.baseUrl,
                            draft.languageCode,
                            draft.allowLocalCleartextHttp
                        )
                        if (saved) {
                            showEditorDialog = false
                            editingSourceId = null
                            presetConnectorTypeName = null
                            onResetConnectionTest()
                            onResetSaveState()
                        }
                    }
                },
                onDismiss = {
                    if (saveState !is SaveSourceState.Saving) {
                        showEditorDialog = false
                        editingSourceId = null
                        presetConnectorTypeName = null
                        onResetConnectionTest()
                        onResetSaveState()
                    }
                }
            )
        }
    }

    val pendingDelete = successState?.pendingDeletionImpact
    if (pendingDelete != null) {
        DeleteSourceConfirmationDialog(
            impact = pendingDelete,
            onConfirmDelete = onConfirmDeleteSource,
            onDismiss = onDismissDeleteDialog
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_source_manager"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_source_manager),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("nav_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                actions = {
                    if (onOpenExtensions != null) {
                        TextButton(
                            onClick = onOpenExtensions,
                            modifier = Modifier.testTag("source_manager_open_extensions_button")
                        ) {
                            Text("Extensions")
                        }
                    }
                    IconButton(
                        onClick = onRefreshAll,
                        modifier = Modifier.testTag("source_refresh_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh all sources"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingSourceId = null
                    presetConnectorTypeName = null
                    onResetConnectionTest()
                    onResetSaveState()
                    showEditorDialog = true
                },
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null
                    )
                },
                text = { Text(text = "Add Source") },
                modifier = Modifier.testTag("source_add_custom_button")
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = loadState,
            contentKey = { it::class },
            transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
            label = "source_manager_state_transition",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { state ->
            when (state) {
                UiLoadState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        LoadingStateView(message = "Inspecting registered manga sources…")
                    }
                }

                is UiLoadState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        ErrorStateView(
                            title = "Sources Unavailable",
                            message = state.message,
                            onRetry = onRetry ?: onRefreshAll
                        )
                    }
                }

                is UiLoadState.Success -> {
                    val ui = state.data
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(visible = ui.isRefreshingAll) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        val bannerMessage = ui.errorMessage ?: ui.statusMessage
                        if (bannerMessage != null) {
                            val isError = ui.errorMessage != null
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag("source_manager_banner"),
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isError) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val contentColor = if (isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                    Text(
                                        text = bannerMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onDismissBanner,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Dismiss",
                                            tint = contentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (ui.entries.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyStateView(
                                    icon = Icons.Outlined.Dns,
                                    title = stringResource(R.string.source_manager_empty_title),
                                    description = stringResource(R.string.source_manager_empty_subtitle),
                                    primaryActionLabel = "Add Source",
                                    onPrimaryAction = {
                                        editingSourceId = null
                                        presetConnectorTypeName = null
                                        onResetConnectionTest()
                                        onResetSaveState()
                                        showEditorDialog = true
                                    }
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("source_manager_list"),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 12.dp,
                                    bottom = 88.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "__quick_setup__") {
                                    QuickSetupSourcesSection(
                                        showMangaDexOneTap = !hasMangaDexInstalled,
                                        onInstallMangaDexOneTap = {
                                            val md = com.mangaflow.app.data.source.DefaultSourceBootstrapper.defaultMangaDexRequest()
                                            val draft = RemoteSourceFormDraft(
                                                sourceId = md.sourceId,
                                                name = md.name,
                                                baseUrl = md.baseUrl,
                                                connectorType = md.connectorType,
                                                languageCode = md.languageCode,
                                                allowLocalCleartextHttp = md.allowLocalCleartextHttp,
                                                timeoutMillis = md.timeoutMillis,
                                                maxPageSize = md.maxPageSize,
                                                connectorConfigJson = md.connectorConfigJson,
                                                useWebViewCookies = md.useWebViewCookies
                                            )
                                            if (onSaveRemoteSource != null) {
                                                onSaveRemoteSource(draft, false)
                                            } else {
                                                onAddCustomJsonSource(
                                                    draft.sourceId,
                                                    draft.name,
                                                    draft.baseUrl,
                                                    draft.languageCode,
                                                    draft.allowLocalCleartextHttp
                                                )
                                            }
                                        },
                                        onSelectTemplate = { templateType ->
                                            editingSourceId = null
                                            presetConnectorTypeName = templateType.name
                                            onResetConnectionTest()
                                            onResetSaveState()
                                            showEditorDialog = true
                                        }
                                    )
                                }

                                items(ui.entries, key = { it.metadata.sourceId }) { entry ->
                                    val isChecking = entry.metadata.sourceId in ui.checkingSourceIds
                                    val sourceUrl = entry.configuration.baseUrlOverride?.takeIf { it.isNotBlank() }
                                        ?: entry.metadata.baseUrl
                                    val isLocal = entry.metadata.isBuiltIn ||
                                        entry.metadata.sourceId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)
                                    val browseAction: (() -> Unit)? = when {
                                        isLocal && onOpenLibrary != null -> onOpenLibrary
                                        !isLocal && entry.configuration.isEnabled && onBrowseSource != null -> {
                                            { onBrowseSource(entry.metadata.sourceId) }
                                        }
                                        else -> null
                                    }
                                    SourceCatalogEntryCard(
                                        entry = entry,
                                        isChecking = isChecking,
                                        onToggleEnabled = { enabled ->
                                            onToggleSourceEnabled(entry.metadata.sourceId, enabled)
                                        },
                                        onCheckStatus = {
                                            onCheckStatus(entry.metadata.sourceId)
                                        },
                                        onBrowseCatalog = browseAction,
                                        onEditSource = {
                                            editingSourceId = entry.metadata.sourceId
                                            presetConnectorTypeName = null
                                            onResetConnectionTest()
                                            onResetSaveState()
                                            showEditorDialog = true
                                        },
                                        onDeleteSource = {
                                            onRequestDeleteSource(entry.metadata.sourceId)
                                        },
                                        onOpenBrowser = if (!sourceUrl.isNullOrBlank() && onOpenInAppBrowser != null) {
                                            {
                                                onOpenInAppBrowser(
                                                    entry.metadata.sourceId,
                                                    sourceUrl,
                                                    entry.metadata.name,
                                                    entry.configuration.allowLocalCleartextHttp
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClearCookies = if (!sourceUrl.isNullOrBlank() && onClearSourceCookies != null) {
                                            {
                                                onClearSourceCookies(entry.metadata.sourceId, sourceUrl)
                                            }
                                        } else {
                                            null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSetupSourcesSection(
    showMangaDexOneTap: Boolean,
    onInstallMangaDexOneTap: () -> Unit,
    onSelectTemplate: (com.mangaflow.app.domain.model.SourceConnectorType) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_quick_setup_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Quick Setup",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Tap a preset to add a source quickly — tap any installed source below to browse its catalog.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showMangaDexOneTap) {
                FilledTonalButton(
                    onClick = onInstallMangaDexOneTap,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("source_quick_add_mangadex")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "MangaDex (1-Tap)")
                }
            }
            OutlinedButton(
                onClick = { onSelectTemplate(com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("source_quick_add_html")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Language,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Website HTML")
            }
            OutlinedButton(
                onClick = { onSelectTemplate(com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("source_quick_add_opds")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Dns,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Komga / Kavita (OPDS)")
            }
            OutlinedButton(
                onClick = { onSelectTemplate(com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("source_quick_add_json")
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudQueue,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Custom JSON")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceCatalogEntryCard(
    entry: SourceCatalogEntry,
    isChecking: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onCheckStatus: () -> Unit,
    onBrowseCatalog: (() -> Unit)? = null,
    onEditSource: () -> Unit,
    onDeleteSource: () -> Unit,
    onOpenBrowser: (() -> Unit)? = null,
    onClearCookies: (() -> Unit)? = null
) {
    val metadata = entry.metadata
    val isBuiltInLocal = metadata.isBuiltIn ||
        metadata.sourceId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)
    val isEnabled = entry.configuration.isEnabled
    val healthState = when {
        !isEnabled -> SourceHealthState.DISABLED
        entry.availability != null -> entry.availability.state
        else -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_card_${metadata.sourceId}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (onBrowseCatalog != null) {
                                Modifier.clickable(onClick = onBrowseCatalog)
                            } else {
                                Modifier
                            }
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (metadata.kind == SourceKind.LOCAL) {
                            Icons.Outlined.FolderSpecial
                        } else {
                            Icons.Outlined.CloudQueue
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = metadata.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(metadata.sourceId)
                                append(" • ")
                                append(metadata.languageCode.uppercase())
                                append(" • ")
                                append(
                                    if (metadata.kind == SourceKind.LOCAL) {
                                        "Built-in Local"
                                    } else {
                                        metadata.connectorType.displayName
                                    }
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = if (isBuiltInLocal) true else isEnabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = !isBuiltInLocal,
                    modifier = Modifier.testTag("source_toggle_${metadata.sourceId}")
                )
            }

            if (!metadata.baseUrl.isNullOrBlank()) {
                Text(
                    text = metadata.baseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (metadata.description.isNotBlank()) {
                Text(
                    text = metadata.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SourceHealthBadge(
                    sourceId = metadata.sourceId,
                    healthState = healthState,
                    latencyMillis = entry.availability?.latencyMillis
                )
                if (isBuiltInLocal) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Core Storage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (entry.hasApiKey) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.testTag("source_api_key_badge_${metadata.sourceId}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "API Key Saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
                if (entry.configuration.useWebViewCookies) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("source_cookies_badge_${metadata.sourceId}")
                    ) {
                        Text(
                            text = "Browser Cookies",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (entry.configuration.allowLocalCleartextHttp) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("source_local_http_badge_${metadata.sourceId}")
                    ) {
                        Text(
                            text = "Local HTTP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (!isBuiltInLocal && entry.savedMangaCount > 0) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.testTag("source_saved_count_${metadata.sourceId}")
                    ) {
                        Text(
                            text = "${entry.savedMangaCount} saved",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBrowseCatalog != null) {
                        FilledTonalButton(
                            onClick = onBrowseCatalog,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("source_browse_${metadata.sourceId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Explore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = if (isBuiltInLocal) "Open Library" else "Browse")
                        }
                    }
                    if (!isBuiltInLocal) {
                        IconButton(
                            onClick = onEditSource,
                            modifier = Modifier.testTag("source_edit_${metadata.sourceId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit source"
                            )
                        }
                        IconButton(
                            onClick = onDeleteSource,
                            modifier = Modifier.testTag("source_delete_${metadata.sourceId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete source",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        if (onOpenBrowser != null) {
                            OutlinedButton(
                                onClick = onOpenBrowser,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("source_open_browser_${metadata.sourceId}")
                            ) {
                                Text(text = "Browser")
                            }
                        }
                        if (entry.configuration.useWebViewCookies && onClearCookies != null) {
                            TextButton(
                                onClick = onClearCookies,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("source_clear_cookies_${metadata.sourceId}")
                            ) {
                                Text(text = "Clear Session")
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onCheckStatus,
                    enabled = !isChecking,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("source_check_status_${metadata.sourceId}")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Checking…")
                    } else {
                        Text(text = "Check Status")
                    }
                }
            }

            entry.availability?.message?.takeIf { it.isNotBlank() }?.let { statusMsg ->
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (healthState == SourceHealthState.BLOCKED || healthState == SourceHealthState.RATE_LIMITED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun SourceHealthBadge(
    sourceId: String,
    healthState: SourceHealthState?,
    latencyMillis: Long?
) {
    val label = when (healthState) {
        null -> "NOT CHECKED"
        else -> healthState.name
    }
    val (bgColor, fgColor) = when (healthState) {
        SourceHealthState.AVAILABLE ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        SourceHealthState.DISABLED ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        SourceHealthState.OFFLINE,
        SourceHealthState.TIMEOUT,
        SourceHealthState.UNAUTHORIZED,
        SourceHealthState.BLOCKED,
        SourceHealthState.RATE_LIMITED,
        SourceHealthState.INVALID_RESPONSE,
        SourceHealthState.ERROR ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        null ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    val textWithLatency = if (latencyMillis != null && healthState == SourceHealthState.AVAILABLE) {
        "$label (${latencyMillis}ms)"
    } else {
        label
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        modifier = Modifier.testTag("source_status_badge_$sourceId")
    ) {
        Text(
            text = textWithLatency,
            style = MaterialTheme.typography.labelSmall,
            color = fgColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun generateSourceIdSlug(displayName: String): String {
    val slug = displayName
        .trim()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
    return slug.take(48)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteSourceEditorDialog(
    editingEntry: SourceCatalogEntry?,
    initialConnectorType: com.mangaflow.app.domain.model.SourceConnectorType? = null,
    existingSourceIds: Set<String> = emptySet(),
    connectionTestState: ConnectionTestState,
    saveState: SaveSourceState = SaveSourceState.Idle,
    onTestConnection: (RemoteSourceFormDraft) -> Unit,
    onResetConnectionTest: () -> Unit = {},
    onResetSaveState: () -> Unit = {},
    onConfirm: (draft: RemoteSourceFormDraft, isEdit: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val isEdit = editingEntry != null
    val hasExistingApiKey = editingEntry?.hasApiKey == true
    val isSaving = saveState is SaveSourceState.Saving

    val resolvedInitialType = editingEntry?.metadata?.connectorType
        ?: initialConnectorType
        ?: com.mangaflow.app.domain.model.SourceConnectorType.AUTHORIZED_JSON

    var sourceId by rememberSaveable {
        mutableStateOf(
            editingEntry?.metadata?.sourceId
                ?: if (resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API) "mangadex" else ""
        )
    }
    var isSourceIdManuallyEdited by rememberSaveable { mutableStateOf(isEdit) }
    var name by rememberSaveable {
        mutableStateOf(
            editingEntry?.metadata?.name
                ?: if (resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API) "MangaDex" else ""
        )
    }
    var baseUrl by rememberSaveable {
        mutableStateOf(
            editingEntry?.metadata?.baseUrl
                ?: if (resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API) "https://api.mangadex.org" else ""
        )
    }
    var connectorTypeName by rememberSaveable {
        mutableStateOf(resolvedInitialType.name)
    }
    var languageCode by rememberSaveable { mutableStateOf(editingEntry?.metadata?.languageCode ?: "en") }
    var allowLocalHttp by rememberSaveable {
        mutableStateOf(
            editingEntry?.configuration?.allowLocalCleartextHttp
                ?: (resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG)
        )
    }
    var useWebViewCookies by rememberSaveable {
        mutableStateOf(
            editingEntry?.configuration?.useWebViewCookies
                ?: (resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR)
        )
    }
    var connectorConfigJson by rememberSaveable {
        mutableStateOf(
            editingEntry?.configuration?.connectorConfigJson
                ?: when (resolvedInitialType) {
                    com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ->
                        com.mangaflow.app.domain.source.HtmlSelectorConfig.DEFAULT_PRESET.toJsonString()
                    com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON ->
                        com.mangaflow.app.domain.source.CustomJsonMappingConfig.DEFAULT_PRESET.toJsonString()
                    else -> ""
                }
        )
    }
    var showAdvancedSettings by rememberSaveable { mutableStateOf(isEdit) }
    var showAdvancedConfig by rememberSaveable {
        mutableStateOf(
            !editingEntry?.configuration?.connectorConfigJson.isNullOrBlank() ||
                resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ||
                resolvedInitialType == com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON
        )
    }
    var timeoutText by rememberSaveable {
        mutableStateOf((editingEntry?.configuration?.timeoutMillis ?: 10_000L).toString())
    }
    var pageSizeText by rememberSaveable {
        mutableStateOf((editingEntry?.configuration?.maxPageSize ?: 20).toString())
    }
    var apiKeyInput by rememberSaveable { mutableStateOf("") }
    var showApiKey by rememberSaveable { mutableStateOf(false) }
    var clearSavedApiKey by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedConnectorType = androidx.compose.runtime.remember(connectorTypeName) {
        com.mangaflow.app.domain.model.SourceConnectorType.entries.firstOrNull {
            it.name == connectorTypeName
        } ?: com.mangaflow.app.domain.model.SourceConnectorType.AUTHORIZED_JSON
    }
    val isCleartextHttpInput = baseUrl.trim().startsWith("http://", ignoreCase = true)

    fun buildValidatedDraftOrError(): Pair<RemoteSourceFormDraft?, String?> {
        val cleanName = name.trim()
        val autoId = if (!isEdit && sourceId.isBlank() && cleanName.isNotEmpty()) {
            generateSourceIdSlug(cleanName)
        } else {
            sourceId.trim()
        }
        val cleanId = autoId
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val effectiveAllowLocalHttp = isCleartextHttpInput && allowLocalHttp

        if (cleanId.isEmpty() || cleanName.isEmpty()) {
            return null to "Source ID and Name are required"
        }
        if (cleanId.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
            showAdvancedSettings = true
            return null to "'LOCAL' is reserved for built-in Local Storage"
        }
        if (cleanId.any { it.isWhitespace() || it.code < 0x20 } || cleanId.length > 64) {
            showAdvancedSettings = true
            return null to "Source ID must not contain whitespace and must be <= 64 characters"
        }
        if (!isEdit && existingSourceIds.any { it.equals(cleanId, ignoreCase = true) }) {
            showAdvancedSettings = true
            return null to "Source ID '$cleanId' already exists. Edit the existing source or use a different ID."
        }
        val urlValidation = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = cleanUrl,
            allowLocalCleartextHttp = effectiveAllowLocalHttp
        )
        if (urlValidation is AppResult.Error) {
            return null to urlValidation.message
        }
        val authValidation = UrlSecurityPolicy.validateAuthorizationHeaderInput(apiKeyInput)
        if (authValidation is AppResult.Error) {
            showAdvancedSettings = true
            return null to authValidation.message
        }
        val effectiveConfigJson = when (
            val configValidation = ConnectorConfigValidator.validate(
                connectorType = selectedConnectorType,
                rawJson = connectorConfigJson
            )
        ) {
            is AppResult.Error -> {
                showAdvancedSettings = true
                showAdvancedConfig = true
                return null to configValidation.message
            }
            is AppResult.Success -> configValidation.data
        }
        val effectiveUseWebViewCookies = when (selectedConnectorType) {
            com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR,
            com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON,
            com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG -> useWebViewCookies
            else -> false
        }
        val parsedTimeout = timeoutText.trim().toLongOrNull()
        if (parsedTimeout == null || parsedTimeout !in 1_000L..60_000L) {
            showAdvancedSettings = true
            return null to "Timeout must be between 1000 and 60000 ms"
        }
        val parsedPageSize = pageSizeText.trim().toIntOrNull()
        if (parsedPageSize == null || parsedPageSize !in 1..100) {
            showAdvancedSettings = true
            return null to "Max page size must be between 1 and 100"
        }

        return RemoteSourceFormDraft(
            sourceId = cleanId,
            name = cleanName,
            baseUrl = cleanUrl,
            connectorType = selectedConnectorType,
            languageCode = languageCode.ifBlank { "multi" },
            allowLocalCleartextHttp = effectiveAllowLocalHttp,
            timeoutMillis = parsedTimeout,
            maxPageSize = parsedPageSize,
            connectorConfigJson = effectiveConfigJson,
            useWebViewCookies = effectiveUseWebViewCookies,
            apiKeyInput = apiKeyInput,
            clearSavedApiKey = clearSavedApiKey && apiKeyInput.isBlank(),
            hasExistingApiKey = hasExistingApiKey
        ) to null
    }

    val connectorGuideText = when (selectedConnectorType) {
        com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API ->
            "Official MangaDex API v5 — pre-filled and ready to browse popular & latest manga right away."
        com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG ->
            "Connect Komga, Kavita, or LANraragi using your OPDS feed URL (e.g. http://192.168.1.10:25600/opds/v1.2/catalog)."
        com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ->
            "Enter the website's homepage URL (e.g. https://example.org). Opening the source loads its homepage; searches use {baseUrl}/search?q={query}."
        com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON ->
            "Connect a custom JSON feed by setting its Base URL and adjusting field paths in Advanced Settings."
        else ->
            "Enter your source name and HTTPS server URL, then tap Test Connection or Register."
    }

    val urlPlaceholder = when (selectedConnectorType) {
        com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API -> "https://api.mangadex.org"
        com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG -> "http://192.168.1.10:25600/opds/v1.2/catalog"
        com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR -> "https://example-manga.org"
        else -> "https://api.example.org"
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .widthIn(max = 420.dp)
            .testTag("source_add_dialog"),
        title = {
            Text(text = if (isEdit) "Edit Manga Source" else "Add Manga Source")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Suppress("DEPRECATION")
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Connector Type",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API,
                            com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG,
                            com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR,
                            com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON,
                            com.mangaflow.app.domain.model.SourceConnectorType.AUTHORIZED_JSON
                        ).forEach { typeOption ->
                            val selected = selectedConnectorType == typeOption
                            androidx.compose.material3.FilterChip(
                                selected = selected,
                                enabled = !isEdit && !isSaving,
                                onClick = {
                                    if (!isEdit && typeOption != selectedConnectorType) {
                                        val previousType = selectedConnectorType
                                        connectorTypeName = typeOption.name
                                        validationError = null
                                        onResetConnectionTest()
                                        onResetSaveState()

                                        if (previousType == com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API) {
                                            if (sourceId.trim() == "mangadex") {
                                                sourceId = ""
                                                isSourceIdManuallyEdited = false
                                            }
                                            if (name.trim() == "MangaDex") name = ""
                                            if (baseUrl.trim() == "https://api.mangadex.org") baseUrl = ""
                                        }

                                        when (typeOption) {
                                            com.mangaflow.app.domain.model.SourceConnectorType.MANGADEX_API -> {
                                                if (sourceId.isBlank()) sourceId = "mangadex"
                                                if (name.isBlank()) name = "MangaDex"
                                                if (baseUrl.isBlank()) {
                                                    baseUrl = "https://api.mangadex.org"
                                                    allowLocalHttp = false
                                                }
                                                connectorConfigJson = ""
                                                showAdvancedConfig = false
                                                useWebViewCookies = false
                                            }
                                            com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR -> {
                                                connectorConfigJson = com.mangaflow.app.domain.source.HtmlSelectorConfig.DEFAULT_PRESET.toJsonString()
                                                showAdvancedConfig = true
                                                useWebViewCookies = true
                                            }
                                            com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON -> {
                                                connectorConfigJson = com.mangaflow.app.domain.source.CustomJsonMappingConfig.DEFAULT_PRESET.toJsonString()
                                                showAdvancedConfig = true
                                                useWebViewCookies = false
                                            }
                                            else -> {
                                                connectorConfigJson = ""
                                                showAdvancedConfig = false
                                                useWebViewCookies = false
                                            }
                                        }
                                    }
                                },
                                label = { Text(text = typeOption.displayName) },
                                modifier = Modifier.testTag("source_type_chip_${typeOption.name.lowercase()}")
                            )
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = connectorGuideText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { updated ->
                            name = updated
                            if (!isEdit && !isSourceIdManuallyEdited) {
                                sourceId = generateSourceIdSlug(updated)
                            }
                            validationError = null
                            onResetSaveState()
                        },
                        enabled = !isSaving,
                        label = { Text(text = "Display Name") },
                        placeholder = { Text(text = "e.g. My Komga, MangaSite") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_add_name_input")
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            baseUrl = it
                            validationError = null
                            onResetSaveState()
                        },
                        enabled = !isSaving,
                        label = { Text(text = "Base URL (https://...)") },
                        placeholder = { Text(text = urlPlaceholder) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_add_url_input")
                    )

                    if (isCleartextHttpInput) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = allowLocalHttp,
                                onCheckedChange = {
                                    allowLocalHttp = it
                                    validationError = null
                                    onResetSaveState()
                                },
                                enabled = !isSaving,
                                modifier = Modifier.testTag("source_add_allow_local_http_checkbox")
                            )
                            Text(
                                text = "Allow local HTTP (localhost/LAN only; sends auth/cookies only on opted-in local network)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isCleartextHttpInput &&
                        (apiKeyInput.isNotBlank() || (isEdit && hasExistingApiKey && !clearSavedApiKey))
                    ) {
                        Text(
                            text = if (allowLocalHttp) {
                                "LAN notice: Credentials and browser cookies will be transmitted over HTTP to your opted-in local/LAN host only."
                            } else {
                                "Security notice: Enable local HTTP opt-in to send credentials or requests to this local/LAN HTTP URL."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag("source_dialog_http_auth_warning")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val (draft, err) = buildValidatedDraftOrError()
                                if (err != null || draft == null) {
                                    validationError = err
                                } else {
                                    validationError = null
                                    onTestConnection(draft)
                                }
                            },
                            enabled = !isSaving && connectionTestState !is ConnectionTestState.Testing,
                            modifier = Modifier.testTag("source_dialog_test_connection_button")
                        ) {
                            if (connectionTestState is ConnectionTestState.Testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Testing…")
                            } else {
                                Text(text = "Test Connection")
                            }
                        }

                        if (connectionTestState is ConnectionTestState.Completed) {
                            val res = connectionTestState.status
                            val statusText = if (res.latencyMillis != null && res.isOperational) {
                                "${res.state.name} (${res.latencyMillis}ms)"
                            } else {
                                "${res.state.name}: ${res.message}"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (res.isOperational) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("source_dialog_test_result")
                            )
                        }
                    }

                    // Collapsible Advanced Settings keeping novice flow clean while preserving full power controls
                    TextButton(
                        onClick = { showAdvancedSettings = !showAdvancedSettings },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_add_advanced_settings_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (showAdvancedSettings) {
                                "Hide Advanced Settings"
                            } else {
                                "Advanced Settings (Optional)"
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showAdvancedSettings) {
                                Icons.Outlined.ExpandLess
                            } else {
                                Icons.Outlined.ExpandMore
                            },
                            contentDescription = null
                        )
                    }

                    if (showAdvancedSettings) {
                        OutlinedTextField(
                            value = sourceId,
                            onValueChange = {
                                if (!isEdit) {
                                    sourceId = it
                                    isSourceIdManuallyEdited = it.isNotBlank()
                                    validationError = null
                                    onResetSaveState()
                                }
                            },
                            enabled = !isEdit && !isSaving,
                            label = { Text(text = "Source ID (auto-filled from Name)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("source_add_id_input")
                        )

                        OutlinedTextField(
                            value = languageCode,
                            onValueChange = {
                                languageCode = it
                                onResetSaveState()
                            },
                            enabled = !isSaving,
                            label = { Text(text = "Language Code (e.g. en)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("source_add_lang_input")
                        )

                        if (selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ||
                            selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON ||
                            selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.OPDS_CATALOG
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = useWebViewCookies,
                                    onCheckedChange = {
                                        useWebViewCookies = it
                                        onResetSaveState()
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.testTag("source_add_use_cookies_checkbox")
                                )
                                Text(
                                    text = "Forward In-App Browser session cookies (same-origin)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ||
                            selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { showAdvancedConfig = !showAdvancedConfig },
                                    modifier = Modifier.testTag("source_add_advanced_config_toggle")
                                ) {
                                    Text(
                                        text = if (showAdvancedConfig) {
                                            "Hide Preset JSON Config"
                                        } else {
                                            "Edit Preset JSON Config"
                                        }
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        connectorConfigJson = when (selectedConnectorType) {
                                            com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR ->
                                                com.mangaflow.app.domain.source.HtmlSelectorConfig.DEFAULT_PRESET.toJsonString()
                                            com.mangaflow.app.domain.model.SourceConnectorType.CUSTOM_JSON ->
                                                com.mangaflow.app.domain.source.CustomJsonMappingConfig.DEFAULT_PRESET.toJsonString()
                                            else -> ""
                                        }
                                        showAdvancedConfig = true
                                        validationError = null
                                        onResetSaveState()
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.testTag("source_add_load_preset_button")
                                ) {
                                    Text(text = "Default Preset")
                                }
                            }

                            if (showAdvancedConfig) {
                                OutlinedTextField(
                                    value = connectorConfigJson,
                                    onValueChange = {
                                        connectorConfigJson = it
                                        validationError = null
                                        onResetSaveState()
                                    },
                                    enabled = !isSaving,
                                    label = {
                                        Text(
                                            text = if (selectedConnectorType == com.mangaflow.app.domain.model.SourceConnectorType.HTML_SELECTOR) {
                                                "HTML CSS Selector Config (JSON)"
                                            } else {
                                                "Custom JSON Mapping Config"
                                            }
                                        )
                                    },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("source_add_config_json_input")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = {
                                apiKeyInput = it
                                if (it.isNotBlank()) {
                                    clearSavedApiKey = false
                                }
                                validationError = null
                                onResetSaveState()
                            },
                            enabled = !isSaving,
                            label = {
                                Text(
                                    text = if (isEdit && hasExistingApiKey) {
                                        "New API Key (leave blank to keep saved)"
                                    } else {
                                        "API Key / Authorization Token (optional)"
                                    }
                                )
                            },
                            supportingText = {
                                Text(
                                    text = "Plain token auto-prefixes Bearer; explicit schemes (e.g. Basic ...) are kept as-is."
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showApiKey = !showApiKey },
                                    modifier = Modifier.testTag("source_add_api_key_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (showApiKey) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("source_add_api_key_input")
                        )

                        if (isEdit && hasExistingApiKey) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = clearSavedApiKey,
                                    onCheckedChange = { checked ->
                                        clearSavedApiKey = checked
                                        if (checked) {
                                            apiKeyInput = ""
                                        }
                                        onResetSaveState()
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.testTag("source_edit_clear_api_key_checkbox")
                                )
                                Text(
                                    text = "Clear saved API key",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = timeoutText,
                                onValueChange = {
                                    timeoutText = it
                                    validationError = null
                                    onResetSaveState()
                                },
                                enabled = !isSaving,
                                label = { Text(text = "Timeout (ms)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("source_add_timeout_input")
                            )
                            OutlinedTextField(
                                value = pageSizeText,
                                onValueChange = {
                                    pageSizeText = it
                                    validationError = null
                                    onResetSaveState()
                                },
                                enabled = !isSaving,
                                label = { Text(text = "Page Size") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("source_add_page_size_input")
                            )
                        }
                    }
                }

                val displayedError = validationError ?: (saveState as? SaveSourceState.Error)?.message
                displayedError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("source_add_validation_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (draft, err) = buildValidatedDraftOrError()
                    if (err != null || draft == null) {
                        validationError = err
                    } else {
                        validationError = null
                        onConfirm(draft, isEdit)
                    }
                },
                enabled = !isSaving,
                modifier = Modifier.testTag("source_add_confirm_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Saving…")
                } else {
                    Text(text = if (isEdit) "Save Changes" else "Register")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) {
                Text(text = "Cancel")
            }
        }
    )
}

@Composable
private fun DeleteSourceConfirmationDialog(
    impact: SourceDeletionImpact,
    onConfirmDelete: (SourceDeleteMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .widthIn(max = 420.dp)
            .testTag("source_delete_dialog"),
        title = { Text(text = "Remove Source \"${impact.sourceId}\"?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (impact.savedMangaCount == 0) {
                    Text(
                        text = "This removes the source configuration and deletes any saved API key. No library titles are attached to this source.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = "This source currently has ${impact.savedMangaCount} saved manga title(s) and ${impact.downloadedChaptersCount} downloaded chapter(s) in your library.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Choose whether to keep saved titles & offline chapters readable without remote access, or permanently delete everything from this source.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (impact.savedMangaCount == 0) {
                    Button(
                        onClick = { onConfirmDelete(SourceDeleteMode.PURGE_ALL_DATA) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_delete_confirm_button")
                    ) {
                        Text(text = "Delete Source")
                    }
                } else {
                    Button(
                        onClick = { onConfirmDelete(SourceDeleteMode.DISCONNECT_KEEP_OFFLINE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_delete_disconnect_button")
                    ) {
                        Text(text = "Disconnect & Keep Offline Library")
                    }
                    OutlinedButton(
                        onClick = { onConfirmDelete(SourceDeleteMode.PURGE_ALL_DATA) },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_delete_purge_button")
                    ) {
                        Text(text = "Delete Everything (Source, Manga & Downloads)")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_delete_cancel_button")
                ) {
                    Text(text = "Cancel")
                }
            }
        }
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SourceManagerScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        SourceManagerScreen(
            onNavigateBack = {},
            loadState = UiLoadState.Success(
                SourceManagerUiState(
                    entries = listOf(
                        SourceCatalogEntry(
                            metadata = SourceMetadata(
                                sourceId = MangaSource.LOCAL_SOURCE_ID,
                                name = "Local Storage",
                                kind = SourceKind.LOCAL,
                                isBuiltIn = true,
                                description = "On-device CBZ, ZIP, and image folders."
                            ),
                            configuration = SourceConfiguration(MangaSource.LOCAL_SOURCE_ID, isEnabled = true),
                            availability = SourceAvailabilityStatus(
                                state = SourceHealthState.AVAILABLE,
                                latencyMillis = 4L,
                                message = "Local repository ready (5 titles)"
                            )
                        ),
                        SourceCatalogEntry(
                            metadata = SourceMetadata(
                                sourceId = "OPEN_COMICS_EN",
                                name = "Open Comics EN",
                                kind = SourceKind.AUTHORIZED_REMOTE,
                                languageCode = "en",
                                baseUrl = "https://catalog.example.org/v1"
                            ),
                            configuration = SourceConfiguration("OPEN_COMICS_EN", isEnabled = true),
                            availability = SourceAvailabilityStatus(
                                state = SourceHealthState.AVAILABLE,
                                latencyMillis = 42L,
                                message = "OK"
                            ),
                            hasApiKey = true,
                            savedMangaCount = 3
                        )
                    )
                )
            )
        )
    }
}
