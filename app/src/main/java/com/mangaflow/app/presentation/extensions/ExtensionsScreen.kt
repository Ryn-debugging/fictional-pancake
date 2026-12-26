package com.mangaflow.app.presentation.extensions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiGlassSurface
import com.mangaflow.app.core.designsystem.component.PokachiPillButton
import com.mangaflow.app.core.designsystem.component.PokachiPillStyle
import com.mangaflow.app.core.designsystem.component.PokachiSegmentedRow
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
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
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_extensions"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Extensions",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 10.dp)) {
                        PokachiGlassIconButton(
                            onClick = onNavigateBack,
                            icon = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            size = 34.dp,
                            modifier = Modifier.testTag("extensions_back_button")
                        )
                    }
                },
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        PokachiGlassIconButton(
                            onClick = onRefresh,
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "Refresh extensions",
                            size = 34.dp,
                            modifier = Modifier.testTag("extensions_refresh_button")
                        )
                        // Platinum Silver "+ Repo" pill preserving ManageExtensionReposDialog flow & testTag
                        PokachiPillButton(
                            text = "Repo",
                            onClick = { showManageReposDialog = true },
                            style = PokachiPillStyle.PRIMARY_SILVER,
                            leadingIcon = Icons.Outlined.Add,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("extensions_manage_repos_button")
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
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // FigCraft 05: 3-Tab Pill Switcher (Installed / Available / Repos)
            PokachiSegmentedRow(
                items = listOf(
                    Triple("Installed (${uiState.installed.size})", selectedTab == 0, "extensions_tab_installed"),
                    Triple("Available (${uiState.available.size})", selectedTab == 1, "extensions_tab_available"),
                    Triple("Repos (${uiState.repos.size})", selectedTab == 2, "extensions_tab_repos")
                ),
                onSelectIndex = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Extension Runtime v1.5.0 • Cloudflare Safe & Global Safe Mode / NSFW Controls
            ExtensionControlsBar(
                safeModeEnabled = uiState.safeModeEnabled,
                showNsfw = uiState.showNsfw,
                onToggleSafeMode = onToggleSafeMode,
                onToggleShowNsfw = onToggleShowNsfw
            )

            // Status / Error Banner
            val bannerText = uiState.statusMessage ?: uiState.repoError
            if (!bannerText.isNullOrBlank()) {
                PokachiGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    accentBorder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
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
                            color = MaterialTheme.colorScheme.onSurface,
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

            when (selectedTab) {
                0 -> InstalledExtensionsTab(
                    installed = uiState.installed,
                    installStates = uiState.installStates,
                    onRequestTrust = { ext -> pendingTrustExtension = ext.pkgName },
                    onRevokeTrust = onRevokeTrust,
                    onToggleEnabled = onToggleExtensionEnabled,
                    onBrowseSource = onBrowseSource,
                    onInstallUpdate = onInstallExtension,
                    onUninstall = onUninstallExtension
                )

                1 -> AvailableExtensionsTab(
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

                else -> ExtensionReposTab(
                    repos = uiState.repos,
                    onOpenAddRepoDialog = { showManageReposDialog = true },
                    onRemoveRepo = onRemoveRepo
                )
            }
        }
    }
}

@Composable
private fun ExtensionControlsBar(
    safeModeEnabled: Boolean,
    showNsfw: Boolean,
    onToggleSafeMode: (Boolean) -> Unit,
    onToggleShowNsfw: (Boolean) -> Unit
) {
    PokachiGlassSurface(
        shape = RoundedCornerShape(16.dp),
        accentBorder = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .testTag("extensions_runtime_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = if (safeModeEnabled) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "v1.5 • CF Safe",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Safe",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (safeModeEnabled) Color(0xFF66BB6A) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = safeModeEnabled,
                        onCheckedChange = onToggleSafeMode,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF4CAF50),
                            checkedBorderColor = Color(0xFF4CAF50)
                        ),
                        modifier = Modifier
                            .scale(0.78f)
                            .testTag("extensions_safe_mode_switch")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "18+",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showNsfw) Color(0xFFFF7043) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = showNsfw,
                        onCheckedChange = onToggleShowNsfw,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFFEF5350),
                            checkedBorderColor = Color(0xFFEF5350)
                        ),
                        modifier = Modifier
                            .scale(0.78f)
                            .testTag("extensions_nsfw_switch")
                    )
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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
                text = "Tambahkan URL repositori index.min.json milik Anda di tab Repos atau pasang APK ekstensi secara manual.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(installed, key = { it.pkgName }) { ext ->
            val installState = installStates[ext.pkgName] ?: ExtensionInstallState.IDLE
            var showMoreMenu by androidx.compose.runtime.remember(ext.pkgName) { mutableStateOf(false) }

            PokachiGlassSurface(
                shape = RoundedCornerShape(22.dp),
                accentBorder = ext.hasUpdate,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("installed_ext_card_${ext.pkgName}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 48x48dp rounded-square glass icon tile (FigCraft 05 — Extensions)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isDark) Color(0xFF242830) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(
                                    BorderStroke(1.dp, if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                                    RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ext.name.take(2).uppercase(),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = ext.name,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${ext.lang.uppercase()} • v${ext.versionName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                TrustStatusBadge(state = ext.trustState)
                                if (ext.isNsfw) {
                                    PokachiGlassBadge(text = "18+", highlighted = false)
                                }
                            }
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

                        Box {
                            PokachiGlassIconButton(
                                onClick = { showMoreMenu = true },
                                icon = Icons.Outlined.MoreVert,
                                contentDescription = "More options for ${ext.name}",
                                size = 32.dp,
                                modifier = Modifier.testTag("installed_ext_more_${ext.pkgName}")
                            )
                            androidx.compose.material3.DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                if (ext.trustState == ExtensionTrustState.TRUSTED) {
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text("Revoke Trust") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Security,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onRevokeTrust(ext.pkgName)
                                        },
                                        modifier = Modifier.testTag("installed_ext_revoke_${ext.pkgName}")
                                    )
                                }
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("Uninstall", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onUninstall(ext.pkgName)
                                    },
                                    modifier = Modifier.testTag("installed_ext_uninstall_button_${ext.pkgName}")
                                )
                            }
                        }
                    }

                    if (!ext.incompatibilityReason.isNullOrBlank()) {
                        Text(
                            text = ext.incompatibilityReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    // Clean primary action footer: focused strictly on Trust / Browse (Silver) / Update (Periwinkle)
                    val hasPrimaryActions = ext.trustState == ExtensionTrustState.UNTRUSTED ||
                        (ext.trustState == ExtensionTrustState.TRUSTED && ext.sources.isNotEmpty()) ||
                        (ext.hasUpdate && ext.availableUpdate != null)
                    if (hasPrimaryActions) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (ext.trustState == ExtensionTrustState.UNTRUSTED) {
                                PokachiPillButton(
                                    text = "Trust",
                                    onClick = { onRequestTrust(ext) },
                                    style = PokachiPillStyle.PRIMARY_SILVER,
                                    leadingIcon = Icons.Outlined.Security,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                    modifier = Modifier.testTag("installed_ext_trust_button_${ext.pkgName}")
                                )
                            }

                            if (ext.trustState == ExtensionTrustState.TRUSTED && ext.sources.isNotEmpty()) {
                                PokachiPillButton(
                                    text = "Browse",
                                    onClick = { onBrowseSource(ext.sources.first().sourceId) },
                                    style = PokachiPillStyle.PRIMARY_SILVER,
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 7.dp),
                                    modifier = Modifier.testTag("installed_ext_browse_button_${ext.pkgName}")
                                )
                            }

                            if (ext.hasUpdate && ext.availableUpdate != null) {
                                PokachiPillButton(
                                    text = "Update",
                                    onClick = { onInstallUpdate(ext.availableUpdate) },
                                    enabled = installState == ExtensionInstallState.IDLE ||
                                        installState == ExtensionInstallState.ERROR,
                                    style = PokachiPillStyle.UPDATE_PERIWINKLE,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                                    modifier = Modifier.testTag("installed_ext_update_button_${ext.pkgName}")
                                )
                            }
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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
                text = "Pokachi bersifat netral dan tidak menyertakan URL repositori pihak ketiga. Tambahkan URL HTTPS index.min.json atau index.pb milik Anda sendiri.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            PokachiPillButton(
                text = "Tambah Repositori",
                onClick = onOpenRepos,
                style = PokachiPillStyle.PRIMARY_SILVER,
                leadingIcon = Icons.Outlined.Add,
                modifier = Modifier.testTag("extensions_empty_add_repo_button")
            )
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
            shape = RoundedCornerShape(20.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = if (isDark) Color(0xD91B1E24) else MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = if (isDark) Color(0xC415181E) else MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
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
                PokachiGlassChip(
                    label = "Semua",
                    selected = selectedLanguage == null,
                    onClick = { onSelectLanguage(null) },
                    modifier = Modifier.testTag("extensions_lang_chip_all")
                )
                languages.forEach { lang ->
                    PokachiGlassChip(
                        label = lang.uppercase(),
                        selected = selectedLanguage.equals(lang, ignoreCase = true),
                        onClick = { onSelectLanguage(lang) },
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
                    PokachiPillButton(
                        text = "Muat Ulang",
                        onClick = onRefresh,
                        style = PokachiPillStyle.SECONDARY_GLASS,
                        leadingIcon = Icons.Outlined.Refresh,
                        modifier = Modifier.testTag("extensions_empty_refresh_button")
                    )
                }
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(available, key = { "${it.pkgName}@${it.versionCode}@${it.repoBaseUrl}" }) { ext ->
                val installed = installedByPkg[ext.pkgName]
                val installState = installStates[ext.pkgName] ?: ExtensionInstallState.IDLE
                val isBusy = installState == ExtensionInstallState.DOWNLOADING ||
                    installState == ExtensionInstallState.VERIFYING ||
                    installState == ExtensionInstallState.INSTALLING

                PokachiGlassSurface(
                    shape = RoundedCornerShape(20.dp),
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
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF242830) else MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!ext.iconUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = ext.iconUrl,
                                    contentDescription = ext.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = ext.name.take(2).uppercase(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ext.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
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
                            val isUpdate = installed != null && ext.versionCode > installed.versionCode
                            val label = when {
                                installed == null -> "Install"
                                isUpdate -> "Update"
                                else -> "Installed"
                            }
                            PokachiPillButton(
                                text = label,
                                onClick = { onInstall(ext) },
                                enabled = installed == null || isUpdate,
                                style = when {
                                    isUpdate -> PokachiPillStyle.UPDATE_PERIWINKLE
                                    installed == null -> PokachiPillStyle.PRIMARY_SILVER
                                    else -> PokachiPillStyle.SECONDARY_GLASS
                                },
                                leadingIcon = if (installed == null) Icons.Outlined.Download else null,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                modifier = Modifier.testTag("available_ext_install_${ext.pkgName}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionReposTab(
    repos: List<ExtensionRepo>,
    onOpenAddRepoDialog: () -> Unit,
    onRemoveRepo: (baseUrl: String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("extensions_repos_tab_list")
    ) {
        if (repos.isEmpty()) {
            item {
                PokachiGlassSurface(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderSpecial,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Belum ada repositori aktif",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tambahkan URL HTTPS index.min.json atau index.pb melalui tombol + Repo di kanan atas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PokachiPillButton(
                            text = "Add Repository",
                            onClick = onOpenAddRepoDialog,
                            style = PokachiPillStyle.PRIMARY_SILVER,
                            leadingIcon = Icons.Outlined.Add,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                            modifier = Modifier.testTag("repos_tab_add_repo_button")
                        )
                    }
                }
            }
        } else {
            items(repos, key = { it.baseUrl }) { repo ->
                PokachiGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("repo_tab_card_${repo.baseUrl}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = repo.name.ifBlank { "Custom Repository" },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = repo.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        PokachiGlassIconButton(
                            onClick = { onRemoveRepo(repo.baseUrl) },
                            icon = Icons.Outlined.Delete,
                            contentDescription = "Remove repository",
                            size = 34.dp,
                            modifier = Modifier.testTag("repo_tab_remove_${repo.baseUrl}")
                        )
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
