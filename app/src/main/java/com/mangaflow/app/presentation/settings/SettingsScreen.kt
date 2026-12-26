package com.mangaflow.app.presentation.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassSurface
import com.mangaflow.app.core.designsystem.component.PokachiPillButton
import com.mangaflow.app.core.designsystem.component.PokachiPillStyle
import com.mangaflow.app.core.designsystem.component.PokachiSegmentedRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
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
    onUpdateReaderPreferences: (ReaderPreferences) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {},
    showPreviewShowcaseOption: Boolean = BuildConfig.DEBUG,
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
            title = { Text(text = "Restore Pokachi Backup?") },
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

    var showVersionInfoDialog by remember { mutableStateOf(false) }

    if (showVersionInfoDialog) {
        AlertDialog(
            onDismissRequest = { showVersionInfoDialog = false },
            modifier = Modifier.testTag("settings_version_info_dialog"),
            title = { Text(text = "Pokachi v${BuildConfig.VERSION_NAME}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Dark Grey & Silver Frosted Glass redesign with native Genre & Tags filtering, 3-tab Extensions manager, and Floating Frosted Glass Reader HUD.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Offline-first • Room persistence • Mihon/Tachiyomi extension compatible",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showVersionInfoDialog = false }) {
                    Text(text = "Close")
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
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                },
                actions = {
                    Box(modifier = Modifier.padding(end = 14.dp)) {
                        PokachiGlassBadge(
                            text = "Pokachi ${BuildConfig.VERSION_NAME}",
                            highlighted = true,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { showVersionInfoDialog = true }
                                .testTag("settings_version_badge")
                        )
                    }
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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

            // 1. Appearance Theme Card (Segmented Control)
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.DarkMode,
                    title = stringResource(R.string.settings_theme_section_title),
                    subtitle = stringResource(R.string.settings_theme_section_subtitle)
                ) {
                    val themeOptions = listOf(
                        Triple(
                            stringResource(R.string.theme_mode_dark),
                            currentThemeMode == ThemeMode.DARK,
                            "theme_chip_dark"
                        ),
                        Triple(
                            stringResource(R.string.theme_mode_light),
                            currentThemeMode == ThemeMode.LIGHT,
                            "theme_chip_light"
                        ),
                        Triple(
                            stringResource(R.string.theme_mode_system),
                            currentThemeMode == ThemeMode.SYSTEM,
                            "theme_chip_system"
                        )
                    )
                    PokachiSegmentedRow(
                        items = themeOptions,
                        onSelectIndex = { idx ->
                            when (idx) {
                                0 -> onSelectThemeMode(ThemeMode.DARK)
                                1 -> onSelectThemeMode(ThemeMode.LIGHT)
                                2 -> onSelectThemeMode(ThemeMode.SYSTEM)
                            }
                        }
                    )
                }
            }

            // 2. Extensions & Source Manager — Two Side-by-Side Silver Glass Mini-Cards
            if (onOpenExtensions != null || onOpenSourceManager != null) {
                item(key = "settings_sources_extensions_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_sources_mini_cards_row"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onOpenExtensions != null) {
                            SettingsQuickMiniCard(
                                icon = Icons.Outlined.Extension,
                                title = "Extensions",
                                subtitle = "Repos & APKs",
                                onClick = onOpenExtensions,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_open_extensions_button")
                            )
                        }
                        if (onOpenSourceManager != null) {
                            SettingsQuickMiniCard(
                                icon = Icons.Outlined.Dns,
                                title = "Source Manager",
                                subtitle = "Catalogs & Web",
                                onClick = onOpenSourceManager,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_open_source_manager_button")
                            )
                        }
                    }
                }
            }

            // 3. Reader Defaults Card (Glass Pill Controls)
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.AutoStories,
                    title = stringResource(R.string.settings_reader_section_title),
                    subtitle = stringResource(R.string.settings_reader_section_subtitle)
                ) {
                    Text(
                        text = "Default Reading Mode",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isWebtoonDefault =
                            readerPreferences.defaultMode == ReaderMode.VERTICAL_SCROLL &&
                                readerPreferences.webtoonGapless
                        PokachiGlassChip(
                            label = "Webtoon",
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
                            modifier = Modifier.testTag("settings_reader_mode_webtoon")
                        )
                        listOf(
                            ReaderMode.VERTICAL_SCROLL,
                            ReaderMode.HORIZONTAL_PAGER
                        ).forEach { mode ->
                            val isSelected = if (mode == ReaderMode.VERTICAL_SCROLL) {
                                readerPreferences.defaultMode == ReaderMode.VERTICAL_SCROLL &&
                                    !readerPreferences.webtoonGapless
                            } else {
                                readerPreferences.defaultMode == mode
                            }
                            PokachiGlassChip(
                                label = mode.displayName,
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
                                modifier = Modifier.testTag(
                                    "settings_reader_mode_${mode.name.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Page Layout (Horizontal / Paged)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ReaderMode.SINGLE_PAGE,
                            ReaderMode.DOUBLE_PAGE
                        ).forEach { mode ->
                            PokachiGlassChip(
                                label = mode.displayName,
                                selected = readerPreferences.defaultMode == mode,
                                onClick = { onSelectReaderMode(mode) },
                                modifier = Modifier.testTag(
                                    "settings_reader_mode_${mode.name.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Reading Direction",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingDirection.entries.forEach { dir ->
                            PokachiGlassChip(
                                label = dir.shortLabel,
                                selected = readerPreferences.readingDirection == dir,
                                onClick = { onSelectReadingDirection(dir) },
                                modifier = Modifier.testTag(
                                    "settings_direction_${dir.shortLabel.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Default Image Scaling",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReaderScaleType.entries.forEach { scale ->
                            PokachiGlassChip(
                                label = scale.displayName,
                                selected = readerPreferences.scaleType == scale,
                                onClick = {
                                    onUpdateReaderPreferences(readerPreferences.copy(scaleType = scale))
                                },
                                modifier = Modifier.testTag(
                                    "settings_scale_${scale.name.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Reader Canvas Tone",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReaderBackground.entries.forEach { bg ->
                            PokachiGlassChip(
                                label = bg.displayName,
                                selected = readerPreferences.background == bg,
                                onClick = { onSelectReaderBackground(bg) },
                                modifier = Modifier.testTag(
                                    "settings_bg_${bg.name.lowercase()}"
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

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
                            PokachiPillButton(
                                text = "−",
                                onClick = {
                                    onUpdateReaderPreferences(
                                        readerPreferences.copy(preloadPages = readerPreferences.preloadPages - 1)
                                    )
                                },
                                style = PokachiPillStyle.SECONDARY_GLASS,
                                enabled = readerPreferences.preloadPages > ReaderPreferences.MIN_PRELOAD_PAGES,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_preload_decrease")
                            )
                            PokachiPillButton(
                                text = "+",
                                onClick = {
                                    onUpdateReaderPreferences(
                                        readerPreferences.copy(preloadPages = readerPreferences.preloadPages + 1)
                                    )
                                },
                                style = PokachiPillStyle.SECONDARY_GLASS,
                                enabled = readerPreferences.preloadPages < ReaderPreferences.MAX_PRELOAD_PAGES,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("settings_preload_increase")
                            )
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
                        PokachiPillButton(
                            text = stringResource(R.string.settings_clear_thumbnails_action),
                            onClick = { onClearThumbnailCache?.invoke() },
                            style = PokachiPillStyle.SECONDARY_GLASS,
                            enabled = onClearThumbnailCache != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_thumbnails_button")
                        )
                        PokachiPillButton(
                            text = "Clear Image Cache",
                            onClick = { onClearImageCache?.invoke() },
                            style = PokachiPillStyle.SECONDARY_GLASS,
                            enabled = onClearImageCache != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_clear_image_cache_button")
                        )
                    }
                    if (onOpenDownloads != null) {
                        PokachiPillButton(
                            text = stringResource(R.string.settings_downloads_action),
                            onClick = onOpenDownloads,
                            style = PokachiPillStyle.SOFT_TINT,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_downloads_button")
                        )
                    }
                }
            }

            // 4b. Background Updates & Sync Card
            item {
                val syncPrefs = settingsActionState.updateCheckPreferences
                val syncContext = LocalContext.current
                val requestNotifPermission = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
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
                    icon = Icons.Outlined.Sync,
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
                            PokachiGlassChip(
                                label = label,
                                selected = syncPrefs.intervalHours == hours,
                                onClick = {
                                    if (onSetUpdateSchedule != null) {
                                        onSetUpdateSchedule(hours, syncPrefs.wifiOnly)
                                        if (hours > 0) {
                                            requestNotificationsIfMissing()
                                        }
                                    }
                                },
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

                    PokachiPillButton(
                        text = if (settingsActionState.isCheckingUpdates) {
                            "Checking Updates…"
                        } else {
                            "Check Updates Now"
                        },
                        onClick = {
                            onCheckUpdatesNow?.invoke()
                            requestNotificationsIfMissing()
                        },
                        style = PokachiPillStyle.SOFT_TINT,
                        enabled = !settingsActionState.isCheckingUpdates && onCheckUpdatesNow != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_check_updates_now_button")
                    )
                }
            }

            // 4c. Watched Local SAF Folders Card
            item {
                SettingsGroupCard(
                    icon = Icons.Outlined.FolderOpen,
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
                                PokachiGlassSurface(
                                    shape = RoundedCornerShape(16.dp),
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
                                                imageVector = Icons.Outlined.Refresh,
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
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Remove watched folder",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PokachiPillButton(
                        text = "Add Watched Local Folder",
                        onClick = {
                            if (onAddWatchedFolder != null) {
                                watchFolderLauncher.launch(null)
                            }
                        },
                        style = PokachiPillStyle.SECONDARY_GLASS,
                        enabled = onAddWatchedFolder != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_add_watched_folder_button")
                    )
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
                        PokachiPillButton(
                            text = stringResource(R.string.settings_export_backup_action),
                            onClick = {
                                if (onExportBackupToUri != null) {
                                    createBackupLauncher.launch("pokachi-backup.json")
                                }
                            },
                            style = PokachiPillStyle.PRIMARY_SILVER,
                            enabled = !settingsActionState.isProcessingBackup && onExportBackupToUri != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_export_backup_button")
                        )
                        PokachiPillButton(
                            text = stringResource(R.string.settings_import_backup_action),
                            onClick = {
                                if (onInspectBackupUri != null) {
                                    openBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                }
                            },
                            style = PokachiPillStyle.SECONDARY_GLASS,
                            enabled = !settingsActionState.isProcessingBackup && onInspectBackupUri != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_import_backup_button")
                        )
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
                        PokachiPillButton(
                            text = stringResource(R.string.settings_statistics_action),
                            onClick = onOpenStatistics,
                            style = PokachiPillStyle.SOFT_TINT,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_open_statistics_button")
                        )
                    }
                }
            }

            // 7. UI Preview Showcase Toggle (Debug builds only — hidden in Release)
            if (showPreviewShowcaseOption) {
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
                                    "Sample preview cards active (in-memory only)"
                                } else {
                                    "Real user data active"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = isPreviewShowcaseEnabled,
                                onCheckedChange = onTogglePreviewShowcase,
                                modifier = Modifier.testTag("settings_preview_showcase_switch")
                            )
                        }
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
private fun SettingsQuickMiniCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    PokachiGlassSurface(
        shape = shape,
        accentBorder = true,
        modifier = modifier
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
    PokachiGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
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
