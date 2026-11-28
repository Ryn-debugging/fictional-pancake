package com.mangaflow.app.presentation.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
    readerPreferences: ReaderPreferences = ReaderPreferences(),
    onSelectReaderMode: (ReaderMode) -> Unit = {},
    onSelectReadingDirection: (ReadingDirection) -> Unit = {},
    onSelectReaderBackground: (ReaderBackground) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {},
    onOpenSourceManager: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    onOpenStatistics: (() -> Unit)? = null,
    settingsActionState: SettingsActionUiState = SettingsActionUiState(),
    onExportBackupToUri: ((Uri) -> Unit)? = null,
    onInspectBackupUri: ((Uri) -> Unit)? = null,
    onConfirmRestoreBackup: (() -> Unit)? = null,
    onCancelRestoreBackup: (() -> Unit)? = null,
    onClearThumbnailCache: (() -> Unit)? = null,
    onDismissActionBanner: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportBackupToUri?.invoke(uri)
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectBackupUri?.invoke(uri)
        }
    }

    settingsActionState.pendingRestore?.let { pending ->
        val p = pending.preview
        AlertDialog(
            onDismissRequest = { onCancelRestoreBackup?.invoke() },
            modifier = Modifier.testTag("settings_restore_confirm_dialog"),
            title = { Text(text = "Restore MangaFlow Backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Non-destructive merge will add missing titles, categories, chapters, and keep newer/higher reading progress without deleting any existing library items.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Schema v${p.schemaVersion} • ${p.mangaCount} manga • ${p.chapterCount} chapters • ${p.progressRecordCount} progress • ${p.categoryCount} categories • ${p.searchHistoryCount} searches",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmRestoreBackup?.invoke() },
                    modifier = Modifier.testTag("settings_restore_confirm_button")
                ) {
                    Text(text = "Restore & Merge")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onCancelRestoreBackup?.invoke() },
                    modifier = Modifier.testTag("settings_restore_cancel_button")
                ) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_settings"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val statusOrError = settingsActionState.errorMessage ?: settingsActionState.statusMessage
            if (statusOrError != null || settingsActionState.isProcessingBackup) {
                item(key = "settings_feedback_banner") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (settingsActionState.isProcessingBackup) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (statusOrError != null) {
                            val isError = settingsActionState.errorMessage != null
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_status_banner"),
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
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val contentColor = if (isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                    Text(
                                        text = statusOrError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDismissActionBanner?.invoke() },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Dismiss",
                                            tint = contentColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. Appearance Theme Card
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.DarkMode,
                    title = stringResource(R.string.settings_theme_section_title),
                    subtitle = stringResource(R.string.settings_theme_section_subtitle)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = currentThemeMode == ThemeMode.DARK,
                            onClick = { onSelectThemeMode(ThemeMode.DARK) },
                            label = { Text(text = stringResource(R.string.theme_mode_dark)) },
                            modifier = Modifier.testTag("theme_chip_dark")
                        )
                        FilterChip(
                            selected = currentThemeMode == ThemeMode.LIGHT,
                            onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                            label = { Text(text = stringResource(R.string.theme_mode_light)) },
                            modifier = Modifier.testTag("theme_chip_light")
                        )
                        FilterChip(
                            selected = currentThemeMode == ThemeMode.SYSTEM,
                            onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                            label = { Text(text = stringResource(R.string.theme_mode_system)) },
                            modifier = Modifier.testTag("theme_chip_system")
                        )
                    }
                }
            }

            // 2. Reader Defaults Card
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.AutoStories,
                    title = stringResource(R.string.settings_reader_section_title),
                    subtitle = stringResource(R.string.settings_reader_section_subtitle)
                ) {
                    Text(
                        text = "Default Reading Mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReaderMode.entries.forEach { mode ->
                            FilterChip(
                                selected = readerPreferences.defaultMode == mode,
                                onClick = { onSelectReaderMode(mode) },
                                label = { Text(text = mode.displayName) },
                                modifier = Modifier.testTag(
                                    "settings_reader_mode_${mode.name.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Reading Direction",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingDirection.entries.forEach { dir ->
                            FilterChip(
                                selected = readerPreferences.readingDirection == dir,
                                onClick = { onSelectReadingDirection(dir) },
                                label = { Text(text = dir.shortLabel) },
                                modifier = Modifier.testTag(
                                    "settings_direction_${dir.shortLabel.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Reader Canvas Tone",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReaderBackground.entries.forEach { bg ->
                            FilterChip(
                                selected = readerPreferences.background == bg,
                                onClick = { onSelectReaderBackground(bg) },
                                label = { Text(text = bg.displayName) },
                                modifier = Modifier.testTag(
                                    "settings_bg_${bg.name.lowercase()}"
                                )
                            )
                        }
                    }
                }
            }

            // 3. Manga Sources Card
            if (onOpenSourceManager != null) {
                item {
                    SettingsGroupCard(
                        icon = Icons.Outlined.Dns,
                        title = stringResource(R.string.settings_sources_title),
                        subtitle = stringResource(R.string.settings_sources_subtitle)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenSourceManager,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_source_manager_button")
                        ) {
                            Text(text = stringResource(R.string.settings_sources_action))
                        }
                    }
                }
            }

            // 4. Storage Management Card
            item {
                val storage = settingsActionState.storageUsage
                SettingsGroupCard(
                    icon = Icons.Outlined.Storage,
                    title = stringResource(R.string.settings_storage_title),
                    subtitle = stringResource(R.string.settings_storage_subtitle),
                    modifier = Modifier.testTag("settings_storage_card")
                ) {
                    Text(
                        text = "Offline chapters: ${storage.downloadedChaptersCount} (${formatStorageBytes(storage.downloadsBytes)}) • Thumbnail cache: ${formatStorageBytes(storage.thumbnailCacheBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onClearThumbnailCache?.invoke() },
                            enabled = onClearThumbnailCache != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_thumbnails_button")
                        ) {
                            Text(text = stringResource(R.string.settings_clear_thumbnails_action))
                        }
                        if (onOpenDownloads != null) {
                            FilledTonalButton(
                                onClick = onOpenDownloads,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_open_downloads_button")
                            ) {
                                Text(text = stringResource(R.string.settings_downloads_action))
                            }
                        }
                    }
                }
            }

            // 5. Backup & Restore Card
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.Backup,
                    title = stringResource(R.string.settings_backup_title),
                    subtitle = stringResource(R.string.settings_backup_subtitle),
                    modifier = Modifier.testTag("settings_backup_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (onExportBackupToUri != null) {
                                    createBackupLauncher.launch("mangaflow-backup.json")
                                }
                            },
                            enabled = !settingsActionState.isProcessingBackup && onExportBackupToUri != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_export_backup_button")
                        ) {
                            Text(text = stringResource(R.string.settings_export_backup_action))
                        }
                        OutlinedButton(
                            onClick = {
                                if (onInspectBackupUri != null) {
                                    openBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                }
                            },
                            enabled = !settingsActionState.isProcessingBackup && onInspectBackupUri != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_import_backup_button")
                        ) {
                            Text(text = stringResource(R.string.settings_import_backup_action))
                        }
                    }
                }
            }

            // 6. Statistics Card
            if (onOpenStatistics != null) {
                item {
                    SettingsGroupCard(
                        icon = Icons.Outlined.BarChart,
                        title = stringResource(R.string.settings_statistics_title),
                        subtitle = stringResource(R.string.settings_statistics_subtitle)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenStatistics,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_statistics_button")
                        ) {
                            Text(text = stringResource(R.string.settings_statistics_action))
                        }
                    }
                }
            }

            // 7. UI Preview Showcase Toggle
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.settings_showcase_title),
                    subtitle = stringResource(R.string.settings_showcase_subtitle)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPreviewShowcaseEnabled) {
                                "Sample preview cards active"
                            } else {
                                "Default empty states active"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = isPreviewShowcaseEnabled,
                            onCheckedChange = onTogglePreviewShowcase,
                            modifier = Modifier.testTag("settings_preview_showcase_switch")
                        )
                    }
                }
            }

            // 8. About & Privacy Card
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_about_title),
                    subtitle = "Version ${BuildConfig.VERSION_NAME} (SDK 35 • Offline-First)"
                ) {
                    Text(
                        text = stringResource(R.string.settings_about_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        SettingsScreen(
            currentThemeMode = ThemeMode.DARK,
            onSelectThemeMode = {},
            onOpenDownloads = {},
            onOpenStatistics = {},
            onOpenSourceManager = {}
        )
    }
}
