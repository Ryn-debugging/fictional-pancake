package com.mangaflow.app.presentation.extensions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionInstallState
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.ExtensionTrustState
import com.mangaflow.app.domain.extension.InstalledExtension

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(
    uiState: ExtensionsUiState,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onToggleShowNsfw: (Boolean) -> Unit,
    onTrustExtension: (pkgName: String, signatureHash: String) -> Unit,
    onRevokeTrust: (pkgName: String) -> Unit,
    onToggleExtensionEnabled: (pkgName: String, enabled: Boolean) -> Unit,
    onInstallExtension: (AvailableExtension) -> Unit,
    onUninstallExtension: (pkgName: String) -> Unit,
    onAddRepo: (url: String, onResult: (AppResult<ExtensionRepo>) -> Unit) -> Unit,
    onRemoveRepo: (baseUrl: String) -> Unit,
    onBrowseSource: (sourceId: String) -> Unit,
    onDismissStatusMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showManageReposDialog by rememberSaveable { mutableStateOf(false) }
    var pendingTrustExtension by rememberSaveable { mutableStateOf<String?>(null) }

    val extensionToTrust = pendingTrustExtension?.let { pkg ->
        uiState.installed.firstOrNull { it.pkgName == pkg }
    }

    if (extensionToTrust != null) {
        TrustExtensionWarningDialog(
            extension = extensionToTrust,
            onConfirmTrust = {
                onTrustExtension(extensionToTrust.pkgName, extensionToTrust.signatureHash)
                pendingTrustExtension = null
            },
            onDismiss = { pendingTrustExtension = null }
        )
    }

    if (showManageReposDialog) {
        ManageExtensionReposDialog(
            repos = uiState.repos,
            onAddRepo = onAddRepo,
            onRemoveRepo = onRemoveRepo,
            onDismiss = { showManageReposDialog = false }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "Extensions") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("extensions_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showManageReposDialog = true },
                        modifier = Modifier.testTag("extensions_manage_repos_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderSpecial,
                            contentDescription = "Manage extension repositories"
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("extensions_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh extensions"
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Global Safe Mode & NSFW Controls
            ExtensionControlsBar(
                safeModeEnabled = uiState.safeModeEnabled,
                showNsfw = uiState.showNsfw,
                repoCount = uiState.repos.size,
                onToggleSafeMode = onToggleSafeMode,
                onToggleShowNsfw = onToggleShowNsfw,
                onOpenRepos = { showManageReposDialog = true }
            )

            // Status / Error Banner
            val bannerText = uiState.statusMessage ?: uiState.repoError
            if (!bannerText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("extensions_status_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissStatusMessage,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Installed / Available Tabs
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Installed (${uiState.installed.size})") },
                    modifier = Modifier.testTag("extensions_tab_installed")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Available (${uiState.available.size})") },
                    modifier = Modifier.testTag("extensions_tab_available")
                )
            }

            if (selectedTab == 0) {
                InstalledExtensionsTab(
                    installed = uiState.installed,
                    installStates = uiState.installStates,
                    onRequestTrust = { ext -> pendingTrustExtension = ext.pkgName },
                    onRevokeTrust = onRevokeTrust,
                    onToggleEnabled = onToggleExtensionEnabled,
                    onBrowseSource = onBrowseSource,
                    onInstallUpdate = onInstallExtension,
                    onUninstall = onUninstallExtension
                )
            } else {
                AvailableExtensionsTab(
                    available = uiState.available,
                    installedByPkg = uiState.installed.associateBy { it.pkgName },
                    installStates = uiState.installStates,
                    reposEmpty = uiState.repos.isEmpty(),
                    isRefreshing = uiState.isRefreshing,
                    searchQuery = uiState.searchQuery,
                    selectedLanguage = uiState.selectedLanguage,
                    languages = uiState.availableLanguages,
                    onSearchQueryChange = onSearchQueryChange,
                    onSelectLanguage = onSelectLanguage,
                    onInstall = onInstallExtension,
                    onOpenRepos = { showManageReposDialog = true },
                    onRefresh = onRefresh
                )
            }
        }
    }
}

@Composable
private fun ExtensionControlsBar(
    safeModeEnabled: Boolean,
    showNsfw: Boolean,
    repoCount: Int,
    onToggleSafeMode: (Boolean) -> Unit,
    onToggleShowNsfw: (Boolean) -> Unit,
    onOpenRepos: () -> Unit
) {
    Surface(
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (safeModeEnabled) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Safe Mode",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Switch(
                        checked = safeModeEnabled,
                        onCheckedChange = onToggleSafeMode,
                        modifier = Modifier.testTag("extensions_safe_mode_switch")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "NSFW",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Switch(
                        checked = showNsfw,
                        onCheckedChange = onToggleShowNsfw,
                        modifier = Modifier.testTag("extensions_nsfw_switch")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (repoCount == 0) {
                        "Repositori: 0 (kosong secara default)"
                    } else {
                        "Repositori aktif: $repoCount"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = onOpenRepos,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("extensions_open_repos_text_button")
                ) {
                    Text("Kelola Repo")
                }
            }
        }
    }
}

@Composable
private fun InstalledExtensionsTab(
    installed: List<InstalledExtension>,
    installStates: Map<String, ExtensionInstallState>,
    onRequestTrust: (InstalledExtension) -> Unit,
    onRevokeTrust: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onBrowseSource: (String) -> Unit,
    onInstallUpdate: (AvailableExtension) -> Unit,
    onUninstall: (String) -> Unit
) {
    if (installed.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.Extension,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Belum ada ekstensi terpasang",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tambahkan URL repositori index.min.json milik Anda di tab Available atau pasang APK ekstensi secara manual.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(installed, key = { it.pkgName }) { ext ->
            val installState = installStates[ext.pkgName] ?: ExtensionInstallState.IDLE
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("installed_ext_card_${ext.pkgName}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ext.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${ext.lang.uppercase()} • v${ext.versionName} • ${ext.pkgName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (ext.trustState == ExtensionTrustState.TRUSTED ||
                            ext.trustState == ExtensionTrustState.DISABLED
                        ) {
                            Switch(
                                checked = ext.isEnabled && ext.trustState == ExtensionTrustState.TRUSTED,
                                onCheckedChange = { enabled -> onToggleEnabled(ext.pkgName, enabled) },
                                modifier = Modifier.testTag("installed_ext_toggle_${ext.pkgName}")
                            )
                        }
                    }

                    // Status chip row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrustStatusBadge(state = ext.trustState)
                        if (ext.isNsfw) {
                            AssistChip(
                                onClick = {},
                                label = { Text("18+", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (!ext.incompatibilityReason.isNullOrBlank()) {
                        Text(
                            text = ext.incompatibilityReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (ext.trustState == ExtensionTrustState.UNTRUSTED) {
                            Button(
                                onClick = { onRequestTrust(ext) },
                                modifier = Modifier.testTag("installed_ext_trust_button_${ext.pkgName}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Trust")
                            }
                        }

                        if (ext.trustState == ExtensionTrustState.TRUSTED && ext.sources.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = { onBrowseSource(ext.sources.first().sourceId) },
                                modifier = Modifier.testTag("installed_ext_browse_button_${ext.pkgName}")
                            ) {
                                Text("Browse")
                            }
                        }

                        if (ext.hasUpdate && ext.availableUpdate != null) {
                            FilledTonalButton(
                                onClick = { onInstallUpdate(ext.availableUpdate) },
                                enabled = installState == ExtensionInstallState.IDLE ||
                                    installState == ExtensionInstallState.ERROR
                            ) {
                                Text("Update")
                            }
                        }

                        if (ext.trustState == ExtensionTrustState.TRUSTED) {
                            TextButton(onClick = { onRevokeTrust(ext.pkgName) }) {
                                Text("Revoke")
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        IconButton(
                            onClick = { onUninstall(ext.pkgName) },
                            modifier = Modifier.testTag("installed_ext_uninstall_button_${ext.pkgName}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Uninstall ${ext.name}"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AvailableExtensionsTab(
    available: List<AvailableExtension>,
    installedByPkg: Map<String, InstalledExtension>,
    installStates: Map<String, ExtensionInstallState>,
    reposEmpty: Boolean,
    isRefreshing: Boolean,
    searchQuery: String,
    selectedLanguage: String?,
    languages: List<String>,
    onSearchQueryChange: (String) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onInstall: (AvailableExtension) -> Unit,
    onOpenRepos: () -> Unit,
    onRefresh: () -> Unit
) {
    if (reposEmpty) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderSpecial,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Belum ada repositori ekstensi",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "MangaFlow bersifat netral dan tidak menyertakan URL repositori pihak ketiga. Tambahkan URL HTTPS index.min.json atau index.pb milik Anda sendiri.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onOpenRepos,
                modifier = Modifier.testTag("extensions_empty_add_repo_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tambah Repositori")
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Cari ekstensi…") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("extensions_search_input")
        )

        if (languages.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedLanguage == null,
                    onClick = { onSelectLanguage(null) },
                    label = { Text("Semua") },
                    modifier = Modifier.testTag("extensions_lang_chip_all")
                )
                languages.forEach { lang ->
                    FilterChip(
                        selected = selectedLanguage.equals(lang, ignoreCase = true),
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang.uppercase()) },
                        modifier = Modifier.testTag("extensions_lang_chip_$lang")
                    )
                }
            }
        }

        if (available.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = when {
                        isRefreshing -> "Memuat daftar ekstensi…"
                        searchQuery.isNotBlank() || selectedLanguage != null ->
                            "Tidak ada ekstensi yang cocok dengan filter."
                        else -> "Belum ada ekstensi dari repositori ini."
                    },
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (!isRefreshing && searchQuery.isBlank() && selectedLanguage == null) {
                    Text(
                        text = "Tekan Muat Ulang atau periksa apakah URL repositori mengarah ke index.min.json / index.pb yang valid.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("extensions_empty_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Muat Ulang")
                    }
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(available, key = { "${it.pkgName}@${it.versionCode}@${it.repoBaseUrl}" }) { ext ->
                val installed = installedByPkg[ext.pkgName]
                val installState = installStates[ext.pkgName] ?: ExtensionInstallState.IDLE
                val isBusy = installState == ExtensionInstallState.DOWNLOADING ||
                    installState == ExtensionInstallState.VERIFYING ||
                    installState == ExtensionInstallState.INSTALLING

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("available_ext_card_${ext.pkgName}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = ext.iconUrl,
                            contentDescription = ext.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ext.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${ext.lang.uppercase()} • v${ext.versionName}" +
                                    if (ext.isNsfw) " • 18+" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            val label = when {
                                installed == null -> "Install"
                                ext.versionCode > installed.versionCode -> "Update"
                                else -> "Installed"
                            }
                            FilledTonalButton(
                                onClick = { onInstall(ext) },
                                enabled = installed == null || ext.versionCode > installed.versionCode,
                                modifier = Modifier.testTag("available_ext_install_${ext.pkgName}")
                            ) {
                                if (installed == null) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(label)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrustStatusBadge(state: ExtensionTrustState) {
    val (label, containerColor, contentColor) = when (state) {
        ExtensionTrustState.TRUSTED -> Triple(
            "Trusted",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        ExtensionTrustState.UNTRUSTED -> Triple(
            "Untrusted",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        ExtensionTrustState.INCOMPATIBLE -> Triple(
            "Incompatible",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        ExtensionTrustState.DISABLED -> Triple(
            "Disabled",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun TrustExtensionWarningDialog(
    extension: InstalledExtension,
    onConfirmTrust: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Percayai Ekstensi?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Ekstensi berjalan di dalam proses yang sama dengan MangaFlow tanpa sandbox terpisah. Artinya, ekstensi memiliki akses jaringan dan memori yang sama dengan aplikasi ini. Hanya percayai APK dari sumber yang Anda verifikasi sendiri.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Text(
                    text = "Paket: ${extension.pkgName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Versi: ${extension.versionName} (${extension.versionCode})",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Sidik jari sertifikat SHA-256:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = extension.signatureHash.ifBlank { "(tidak tersedia)" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmTrust,
                modifier = Modifier.testTag("trust_dialog_confirm_button")
            ) {
                Text("Percayai & Muat")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("trust_dialog_cancel_button")
            ) {
                Text("Batal")
            }
        },
        modifier = Modifier.testTag("trust_warning_dialog")
    )
}

@Composable
internal fun ManageExtensionReposDialog(
    repos: List<ExtensionRepo>,
    onAddRepo: (url: String, onResult: (AppResult<ExtensionRepo>) -> Unit) -> Unit,
    onRemoveRepo: (baseUrl: String) -> Unit,
    onDismiss: () -> Unit
) {
    var urlInput by rememberSaveable { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var isSubmitting by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repositori Ekstensi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Daftar repositori kosong secara default. Masukkan URL HTTPS index.min.json milik Anda sendiri.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        errorMessage = null
                    },
                    label = { Text("URL HTTPS index.min.json") },
                    placeholder = { Text("https://example.org/repo/index.min.json") },
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("repo_dialog_url_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Button(
                    onClick = {
                        isSubmitting = true
                        onAddRepo(urlInput) { result ->
                            isSubmitting = false
                            when (result) {
                                is AppResult.Success -> {
                                    urlInput = ""
                                    errorMessage = null
                                }
                                is AppResult.Error -> {
                                    errorMessage = result.message
                                }
                            }
                        }
                    },
                    enabled = urlInput.isNotBlank() && !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("repo_dialog_add_button")
                ) {
                    Text(if (isSubmitting) "Memeriksa…" else "Tambah Repositori")
                }

                if (repos.isNotEmpty()) {
                    HorizontalDivider()
                    repos.forEach { repo ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = repo.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = repo.baseUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveRepo(repo.baseUrl) },
                                modifier = Modifier.testTag("repo_dialog_delete_${repo.baseUrl}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = "Hapus ${repo.name}"
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("repo_dialog_close_button")
            ) {
                Text("Tutup")
            }
        },
        modifier = Modifier.testTag("manage_repos_dialog")
    )
}
