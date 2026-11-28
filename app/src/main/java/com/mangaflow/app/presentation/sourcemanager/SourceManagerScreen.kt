package com.mangaflow.app.presentation.sourcemanager

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.source.SourceAvailabilityStatus
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceConfiguration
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
    onAddCustomJsonSource: (sourceId: String, name: String, baseUrl: String, languageCode: String) -> Boolean = { _, _, _, _ -> true },
    onDismissBanner: () -> Unit = {},
    onRetry: (() -> Unit)? = null
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    if (showAddDialog) {
        AddAuthorizedJsonSourceDialog(
            onConfirm = { id, name, baseUrl, lang ->
                if (onAddCustomJsonSource(id, name, baseUrl, lang)) {
                    showAddDialog = false
                }
            },
            onDismiss = { showAddDialog = false }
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
                onClick = { showAddDialog = true },
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null
                    )
                },
                text = { Text(text = "Add JSON Source") },
                modifier = Modifier.testTag("source_add_custom_button")
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = loadState,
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
                                    primaryActionLabel = "Add Authorized JSON Source",
                                    onPrimaryAction = { showAddDialog = true }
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
                                items(ui.entries, key = { it.metadata.sourceId }) { entry ->
                                    val isChecking = entry.metadata.sourceId in ui.checkingSourceIds
                                    SourceCatalogEntryCard(
                                        entry = entry,
                                        isChecking = isChecking,
                                        onToggleEnabled = { enabled ->
                                            onToggleSourceEnabled(entry.metadata.sourceId, enabled)
                                        },
                                        onCheckStatus = {
                                            onCheckStatus(entry.metadata.sourceId)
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
private fun SourceCatalogEntryCard(
    entry: SourceCatalogEntry,
    isChecking: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onCheckStatus: () -> Unit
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
                    modifier = Modifier.weight(1f),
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
                                        "Authorized Catalog"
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun AddAuthorizedJsonSourceDialog(
    onConfirm: (sourceId: String, name: String, baseUrl: String, languageCode: String) -> Unit,
    onDismiss: () -> Unit
) {
    var sourceId by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var baseUrl by rememberSaveable { mutableStateOf("") }
    var languageCode by rememberSaveable { mutableStateOf("en") }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("source_add_dialog"),
        title = { Text(text = "Add Authorized JSON Source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Register an officially permitted JSON catalog API endpoint. No HTML scraping or auth bypass is supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = sourceId,
                    onValueChange = { sourceId = it },
                    label = { Text(text = "Source ID (e.g. OPEN_COMICS)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_add_id_input")
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = "Display Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_add_name_input")
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(text = "Base URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_add_url_input")
                )
                OutlinedTextField(
                    value = languageCode,
                    onValueChange = { languageCode = it },
                    label = { Text(text = "Language Code (e.g. en)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_add_lang_input")
                )
                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanId = sourceId.trim()
                    val cleanName = name.trim()
                    val cleanUrl = baseUrl.trim()
                    when {
                        cleanId.isEmpty() || cleanName.isEmpty() -> {
                            validationError = "Source ID and Name are required"
                        }
                        !cleanUrl.startsWith("https://", ignoreCase = true) &&
                            !cleanUrl.startsWith("http://", ignoreCase = true) -> {
                            validationError = "Base URL must begin with https:// or http://"
                        }
                        else -> {
                            validationError = null
                            onConfirm(cleanId, cleanName, cleanUrl, languageCode.ifBlank { "multi" })
                        }
                    }
                },
                modifier = Modifier.testTag("source_add_confirm_button")
            ) {
                Text(text = "Register")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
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
                            )
                        )
                    )
                )
            )
        )
    }
}
