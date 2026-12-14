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
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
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
    onUpdateReaderPreferences: (ReaderPreferences) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {},
    onOpenSourceManager: (() -> Unit)? = null,
    onOpenExtensions: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    onOpenStatistics: (() -> Unit)? = null,
    settingsActionState: SettingsActionUiState = SettingsActionUiState(),
    onExportBackupToUri: ((Uri) -> Unit)? = null,
    onInspectBackupUri: ((Uri) -> Unit)? = null,
    onConfirmRestoreBackup: (() -> Unit)? = null,
    onCancelRestoreBackup: (() -> Unit)? = null,
    onClearThumbnailCache: (() -> Unit)? = null,
    onClearImageCache: (() -> Unit)? = null,
    onDismissActionBanner: (() -> Unit)? = null,
    onSetUpdateSchedule: ((intervalHours: Int, wifiOnly: Boolean) -> Unit)? = null,
    onCheckUpdatesNow: (() -> Unit)? = null,
    onAddWatchedFolder: ((Uri, String?) -> Unit)? = null,
    onToggleWatchedFolder: ((Long, Boolean) -> Unit)? = null,
    onSyncWatchedFolder: ((Long) -> Unit)? = null,
    onRemoveWatchedFolder: ((Long) -> Unit)? = null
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

    val watchFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onAddWatchedFolder?.invoke(treeUri, null)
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
                        val isWebtoonDefault =
                            readerPreferences.defaultMode == ReaderMode.VERTICAL_SCROLL &&
                                readerPreferences.webtoonGapless
                        FilterChip(
                            selected = isWebtoonDefault,
                            onClick = {
                                onUpdateReaderPreferences(
                                    readerPreferences.copy(
                                        defaultMode = ReaderMode.VERTICAL_SCROLL,
                                        webtoonGapless = true,
                                        scaleType = ReaderScaleType.FIT_WIDTH
                                    )
                                )
                            },
                            label = { Text(text = "Webtoon") },
                            modifier = Modifier.testTag("settings_reader_mode_webtoon")
                        )
                        ReaderMode.entries.forEach { mode ->
                            val isSelected = if (mode == ReaderMode.VERTICAL_SCROLL) {
                                readerPreferences.defaultMode == ReaderMode.VERTICAL_SCROLL &&
                                    !readerPreferences.webtoonGapless
                            } else {
                                readerPreferences.defaultMode == mode
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (mode == ReaderMode.VERTICAL_SCROLL && readerPreferences.webtoonGapless) {
                                        onUpdateReaderPreferences(
                                            readerPreferences.copy(
                                                defaultMode = mode,
                                                webtoonGapless = false
                                            )
                                        )
                                    } else {
                                        onSelectReaderMode(mode)
                                    }
                                },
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
                        text = "Default Image Scaling",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReaderScaleType.entries.forEach { scale ->
                            FilterChip(
                                selected = readerPreferences.scaleType == scale,
                                onClick = {
                                    onUpdateReaderPreferences(readerPreferences.copy(scaleType = scale))
                                },
                                label = { Text(text = scale.displayName) },
                                modifier = Modifier.testTag(
                                    "settings_scale_${scale.name.lowercase()}"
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

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preload upcoming pages: ${readerPreferences.preloadPages}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("settings_preload_label")
                            )
                            Text(
                                text = "Range 1–4 ahead (+1 previous)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateReaderPreferences(
                                        readerPreferences.copy(preloadPages = readerPreferences.preloadPages - 1)
                                    )
                                },
                                enabled = readerPreferences.preloadPages > ReaderPreferences.MIN_PRELOAD_PAGES,
                                modifier = Modifier.testTag("settings_preload_decrease")
                            ) { Text(text = "−") }
                            OutlinedButton(
                                onClick = {
                                    onUpdateReaderPreferences(
                                        readerPreferences.copy(preloadPages = readerPreferences.preloadPages + 1)
                                    )
                                },
                                enabled = readerPreferences.preloadPages < ReaderPreferences.MAX_PRELOAD_PAGES,
                                modifier = Modifier.testTag("settings_preload_increase")
                            ) { Text(text = "+") }
                        }
                    }

                    SettingsToggleRow(
                        title = "Keep screen on while reading",
                        checked = readerPreferences.keepScreenOn,
                        onCheckedChange = { enabled ->
                            onUpdateReaderPreferences(readerPreferences.copy(keepScreenOn = enabled))
                        },
                        testTag = "settings_reader_keep_screen_on_switch"
                    )

                    SettingsToggleRow(
                        title = "Start reader in fullscreen",
                        checked = readerPreferences.fullscreenByDefault,
                        onCheckedChange = { enabled ->
                            onUpdateReaderPreferences(readerPreferences.copy(fullscreenByDefault = enabled))
                        },
                        testTag = "settings_reader_fullscreen_switch"
                    )

                    SettingsToggleRow(
                        title = "Volume keys turn pages",
                        checked = readerPreferences.volumeKeysNavigation,
                        onCheckedChange = { enabled ->
                            onUpdateReaderPreferences(readerPreferences.copy(volumeKeysNavigation = enabled))
                        },
                        testTag = "settings_reader_volume_keys_switch"
                    )

                    SettingsToggleRow(
                        title = "Seamless webtoon (gapless vertical)",
                        checked = readerPreferences.webtoonGapless,
                        onCheckedChange = { enabled ->
                            onUpdateReaderPreferences(readerPreferences.copy(webtoonGapless = enabled))
                        },
                        testTag = "settings_reader_webtoon_gapless_switch"
                    )

                    SettingsToggleRow(
                        title = "Single cover in double-page mode",
                        checked = readerPreferences.doublePageCoverOffset,
                        onCheckedChange = { enabled ->
                            onUpdateReaderPreferences(readerPreferences.copy(doublePageCoverOffset = enabled))
                        },
                        testTag = "settings_reader_double_cover_switch"
                    )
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
                        if (onOpenExtensions != null) {
                            OutlinedButton(
                                onClick = onOpenExtensions,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_open_extensions_button")
                            ) {
                                Text(text = "Extension Repositories & Extensions")
                            }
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
                        text = "Offline chapters: ${storage.downloadedChaptersCount} (${formatStorageBytes(storage.downloadsBytes)}) • Thumbnails: ${formatStorageBytes(storage.thumbnailCacheBytes)} • Image cache: ${formatStorageBytes(storage.imageCacheBytes)}",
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
                        OutlinedButton(
                            onClick = { onClearImageCache?.invoke() },
                            enabled = onClearImageCache != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_image_cache_button")
                        ) {
                            Text(text = "Clear Image Cache")
                        }
                    }
                    if (onOpenDownloads != null) {
                        FilledTonalButton(
                            onClick = onOpenDownloads,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_downloads_button")
                        ) {
                            Text(text = stringResource(R.string.settings_downloads_action))
                        }
                    }
                }
            }

            // 4b. Background Updates & Sync Card
            item {
                val syncPrefs = settingsActionState.updateCheckPreferences
                val syncContext = androidx.compose.ui.platform.LocalContext.current
                val requestNotifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { /* Background sync updates local state even without notification permission */ }
                val requestNotificationsIfMissing: () -> Unit = {
                    if (
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                        !com.mangaflow.app.core.permission.isNotificationPermissionGranted(syncContext)
                    ) {
                        runCatching {
                            requestNotifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
                val lastCheckText = remember(syncPrefs.lastCheckedAtMillis, syncPrefs.lastNewChaptersCount) {
                    if (syncPrefs.lastCheckedAtMillis > 0L) {
                        val fmt = java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.getDefault())
                            .format(java.util.Date(syncPrefs.lastCheckedAtMillis))
                        "Last check: $fmt • ${syncPrefs.lastNewChaptersCount} new chapter(s)"
                    } else {
                        "No automatic check run yet (notifications only, zero auto-download)"
                    }
                }
                SettingsGroupCard(
                    icon = androidx.compose.material.icons.Icons.Outlined.Sync,
                    title = "Background Library Updates",
                    subtitle = "Periodic new chapter alerts & folder sync (no auto-download)",
                    modifier = Modifier.testTag("settings_sync_card")
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            0 to "Off (Manual)",
                            12 to "Every 12h",
                            24 to "Every 24h"
                        ).forEach { (hours, label) ->
                            FilterChip(
                                selected = syncPrefs.intervalHours == hours,
                                onClick = {
                                    onSetUpdateSchedule?.invoke(hours, syncPrefs.wifiOnly)
                                    if (hours > 0) {
                                        requestNotificationsIfMissing()
                                    }
                                },
                                enabled = onSetUpdateSchedule != null,
                                label = { Text(text = label) },
                                modifier = Modifier.testTag("settings_sync_interval_$hours")
                            )
                        }
                    }

                    SettingsToggleRow(
                        title = "Wi-Fi only background checks",
                        checked = syncPrefs.wifiOnly,
                        onCheckedChange = { wifi ->
                            onSetUpdateSchedule?.invoke(syncPrefs.intervalHours, wifi)
                        },
                        testTag = "settings_sync_wifi_only_switch"
                    )

                    Text(
                        text = lastCheckText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("settings_sync_last_checked")
                    )

                    FilledTonalButton(
                        onClick = {
                            onCheckUpdatesNow?.invoke()
                            requestNotificationsIfMissing()
                        },
                        enabled = !settingsActionState.isCheckingUpdates && onCheckUpdatesNow != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_check_updates_now_button")
                    ) {
                        Text(
                            text = if (settingsActionState.isCheckingUpdates) {
                                "Checking Updates…"
                            } else {
                                "Check Updates Now"
                            }
                        )
                    }
                }
            }

            // 4c. Watched Local SAF Folders Card
            item {
                SettingsGroupCard(
                    icon = androidx.compose.material.icons.Icons.Outlined.FolderOpen,
                    title = "Watched Local Folders",
                    subtitle = "Monitor SAF directories incrementally for new .cbz/.zip/.pdf or image-folder chapters",
                    modifier = Modifier.testTag("settings_watched_folders_card")
                ) {
                    if (settingsActionState.watchedFolders.isEmpty()) {
                        Text(
                            text = "No watched folders added yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("settings_watched_folders_empty")
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            settingsActionState.watchedFolders.forEach { folder ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_watched_folder_item_${folder.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = folder.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            val subtitle = when {
                                                !folder.lastError.isNullOrBlank() -> "Error: ${folder.lastError}"
                                                folder.lastScannedAt > 0L ->
                                                    "Last scan: ${folder.lastImportedCount} new chapter(s)"
                                                else -> "Pending first scan"
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (!folder.lastError.isNullOrBlank()) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        IconButton(
                                            onClick = { onSyncWatchedFolder?.invoke(folder.id) },
                                            enabled = !settingsActionState.isCheckingUpdates && onSyncWatchedFolder != null,
                                            modifier = Modifier.testTag("settings_watched_folder_sync_${folder.id}")
                                        ) {
                                            Icon(
                                                imageVector = androidx.compose.material.icons.Icons.Outlined.Refresh,
                                                contentDescription = "Scan folder now"
                                            )
                                        }
                                        Switch(
                                            checked = folder.isEnabled,
                                            onCheckedChange = { enabled ->
                                                onToggleWatchedFolder?.invoke(folder.id, enabled)
                                            },
                                            modifier = Modifier.testTag("settings_watched_folder_toggle_${folder.id}")
                                        )
                                        IconButton(
                                            onClick = { onRemoveWatchedFolder?.invoke(folder.id) },
                                            enabled = onRemoveWatchedFolder != null,
                                            modifier = Modifier.testTag("settings_watched_folder_remove_${folder.id}")
                                        ) {
                                            Icon(
                                                imageVector = androidx.compose.material.icons.Icons.Outlined.DeleteOutline,
                                                contentDescription = "Remove watched folder",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (onAddWatchedFolder != null) {
                                watchFolderLauncher.launch(null)
                            }
                        },
                        enabled = onAddWatchedFolder != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_add_watched_folder_button")
                    ) {
                        Text(text = "Add Watched Local Folder")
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

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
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
