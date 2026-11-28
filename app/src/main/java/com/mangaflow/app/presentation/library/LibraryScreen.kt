package com.mangaflow.app.presentation.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaGridCard
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSortComparator
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    loadState: UiLoadState<List<MangaItem>> = UiLoadState.Success(emptyList()),
    initialLayoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    importStatus: ImportUiStatus = ImportUiStatus.Idle,
    onImportDocuments: ((List<Uri>) -> Unit)? = null,
    onImportFolderTree: ((Uri?) -> Unit)? = null,
    onDismissImportStatus: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    categories: List<Category> = emptyList(),
    onCreateCategory: ((String) -> Unit)? = null,
    onDeleteCategory: ((Long) -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null
) {
    var layoutMode by rememberSaveable { mutableStateOf(initialLayoutMode) }
    var selectedStatus by rememberSaveable { mutableStateOf<ReadingStatus?>(null) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var sortOption by rememberSaveable { mutableStateOf(LibrarySortOption.LAST_READ) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showCategoryManagerDialog by rememberSaveable { mutableStateOf(false) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportDocuments?.invoke(uris)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onImportFolderTree?.invoke(treeUri)
        }
    }

    if (showImportDialog) {
        LocalImportPickerDialog(
            onPickFiles = {
                showImportDialog = false
                documentPickerLauncher.launch(arrayOf("*/*"))
            },
            onPickFolder = {
                showImportDialog = false
                folderPickerLauncher.launch(null)
            },
            onDismiss = { showImportDialog = false }
        )
    }

    if (showCategoryManagerDialog && onCreateCategory != null) {
        LibraryCategoryManagerDialog(
            categories = categories,
            onCreateCategory = onCreateCategory,
            onDeleteCategory = { id ->
                val deleted = categories.firstOrNull { it.id == id }
                if (deleted != null && selectedCategoryName.equals(deleted.name, ignoreCase = true)) {
                    selectedCategoryName = null
                }
                onDeleteCategory?.invoke(id)
            },
            onDismiss = { showCategoryManagerDialog = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_library"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_library),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (onOpenDownloads != null) {
                        IconButton(
                            onClick = onOpenDownloads,
                            modifier = Modifier.testTag("library_open_downloads_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DownloadForOffline,
                                contentDescription = stringResource(R.string.nav_downloads)
                            )
                        }
                    }

                    if (onCreateCategory != null) {
                        IconButton(
                            onClick = { showCategoryManagerDialog = true },
                            modifier = Modifier.testTag("library_manage_categories_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Label,
                                contentDescription = "Manage categories"
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("library_open_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.library_open_search)
                        )
                    }

                    IconButton(
                        onClick = {
                            layoutMode = if (layoutMode == LibraryLayoutMode.GRID) {
                                LibraryLayoutMode.LIST
                            } else {
                                LibraryLayoutMode.GRID
                            }
                        },
                        modifier = Modifier.testTag("library_layout_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (layoutMode == LibraryLayoutMode.GRID) {
                                Icons.Outlined.ViewAgenda
                            } else {
                                Icons.Outlined.GridView
                            },
                            contentDescription = stringResource(R.string.library_toggle_layout)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("library_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = stringResource(R.string.library_sort_options)
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            LibrarySortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = option.displayName) },
                                    onClick = {
                                        sortOption = option
                                        showSortMenu = false
                                    },
                                    modifier = Modifier.testTag("library_sort_option_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            if (onImportDocuments != null || onImportFolderTree != null) {
                ExtendedFloatingActionButton(
                    onClick = { showImportDialog = true },
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null
                        )
                    },
                    text = { Text(text = "Import") },
                    modifier = Modifier.testTag("library_import_fab")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            StatusFilterChipRow(
                selectedStatus = selectedStatus,
                onlyFavorites = onlyFavorites,
                onSelectAll = {
                    selectedStatus = null
                    onlyFavorites = false
                    selectedCategoryName = null
                },
                onToggleFavorites = { onlyFavorites = !onlyFavorites },
                onSelectStatus = { tapped ->
                    selectedStatus = if (selectedStatus == tapped) null else tapped
                },
                modifier = Modifier.padding(bottom = 4.dp)
            )

            if (categories.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(categories, key = { it.id }) { category ->
                        val selected = selectedCategoryName.equals(category.name, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedCategoryName = if (selected) null else category.name
                            },
                            label = { Text(text = category.name) },
                            modifier = Modifier.testTag(
                                "library_category_chip_${category.name.lowercase()}"
                            )
                        )
                    }
                }
            }

            AnimatedVisibility(visible = importStatus !is ImportUiStatus.Idle) {
                ImportStatusBanner(
                    status = importStatus,
                    onDismiss = onDismissImportStatus,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            AnimatedContent(
                targetState = loadState,
                label = "library_state_transition",
                modifier = Modifier.fillMaxSize()
            ) { state ->
                when (state) {
                    UiLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            LoadingStateView(message = "Scanning local library…")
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
                                title = "Library Unavailable",
                                message = state.message,
                                onRetry = onRetry
                            )
                        }
                    }

                    is UiLoadState.Success -> {
                        val allItems = state.data
                        if (allItems.isEmpty()) {
                            val hasImporter = onImportDocuments != null || onImportFolderTree != null
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyStateView(
                                    icon = Icons.AutoMirrored.Outlined.LibraryBooks,
                                    title = stringResource(R.string.library_empty_title),
                                    description = stringResource(R.string.library_empty_subtitle),
                                    primaryActionLabel = if (hasImporter) {
                                        "Import Local Manga"
                                    } else {
                                        stringResource(R.string.library_open_search)
                                    },
                                    primaryActionTag = if (hasImporter) {
                                        "library_empty_import_button"
                                    } else {
                                        null
                                    },
                                    onPrimaryAction = if (hasImporter) {
                                        { showImportDialog = true }
                                    } else {
                                        onOpenSearch
                                    },
                                    secondaryActionLabel = if (hasImporter) {
                                        stringResource(R.string.library_open_search)
                                    } else {
                                        null
                                    },
                                    onSecondaryAction = if (hasImporter) onOpenSearch else null
                                )
                            }
                        } else {
                            val filtered = remember(
                                allItems,
                                selectedStatus,
                                selectedCategoryName,
                                onlyFavorites,
                                sortOption
                            ) {
                                allItems
                                    .filter { item ->
                                        val matchesStatus = selectedStatus == null || item.status == selectedStatus
                                        val matchesFav = !onlyFavorites || item.isFavorite
                                        val matchesCategory = selectedCategoryName == null ||
                                            item.categories.any {
                                                it.equals(selectedCategoryName, ignoreCase = true)
                                            }
                                        matchesStatus && matchesFav && matchesCategory
                                    }
                                    .sortedWith(MangaSortComparator.forOption(sortOption))
                            }

                            if (filtered.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.FilterAltOff,
                                        title = stringResource(R.string.library_filter_empty_title),
                                        description = stringResource(R.string.library_filter_empty_subtitle),
                                        primaryActionLabel = stringResource(R.string.library_clear_filters),
                                        primaryActionTag = "library_clear_filters_button",
                                        onPrimaryAction = {
                                            selectedStatus = null
                                            onlyFavorites = false
                                            selectedCategoryName = null
                                        }
                                    )
                                }
                            } else if (layoutMode == LibraryLayoutMode.GRID) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 152.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("library_grid_container"),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 12.dp,
                                        bottom = 88.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(filtered, key = { it.id }) { manga ->
                                        MangaGridCard(
                                            manga = manga,
                                            onClick = { onOpenMangaDetail(manga.id) }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("library_list_container"),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 12.dp,
                                        bottom = 88.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(filtered, key = { it.id }) { manga ->
                                        MangaListRowCard(
                                            manga = manga,
                                            onClick = { onOpenMangaDetail(manga.id) }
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
}

@Composable
private fun LocalImportPickerDialog(
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("local_import_dialog"),
        title = { Text(text = "Import Local Content") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Select legally obtained .cbz / .zip comic archives, standalone images (.jpg, .png, .webp), or a local manga folder via Android Storage Access Framework.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onPickFiles,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_pick_files_button")
                ) {
                    Icon(imageVector = Icons.Outlined.Description, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Select CBZ / ZIP or Image Files")
                }
                OutlinedButton(
                    onClick = onPickFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_pick_folder_button")
                ) {
                    Icon(imageVector = Icons.Outlined.CreateNewFolder, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Select Local Folder")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}

@Composable
private fun ImportStatusBanner(
    status: ImportUiStatus,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = when (status) {
        is ImportUiStatus.Error -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (status) {
        is ImportUiStatus.Error -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("library_import_feedback_banner"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (status is ImportUiStatus.Importing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
                Text(
                    text = "Importing local manga…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val message = when (status) {
                    is ImportUiStatus.Success -> status.message
                    is ImportUiStatus.Error -> status.message
                    ImportUiStatus.Idle, ImportUiStatus.Importing -> ""
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("dismiss_import_banner_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss import notice",
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryCategoryManagerDialog(
    categories: List<Category>,
    onCreateCategory: (String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var newCategoryName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("library_category_manager_dialog"),
        title = { Text(text = "Manage Categories") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text(text = "New category") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_category_name_input")
                    )
                    Button(
                        onClick = {
                            val trimmed = newCategoryName.trim()
                            if (trimmed.isNotEmpty()) {
                                onCreateCategory(trimmed)
                                newCategoryName = ""
                            }
                        },
                        enabled = newCategoryName.trim().isNotEmpty(),
                        modifier = Modifier.testTag("library_category_add_button")
                    ) {
                        Text(text = "Add")
                    }
                }

                if (categories.isEmpty()) {
                    Text(
                        text = "No custom categories yet. Create one above to organize titles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { category ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("library_category_row_${category.name.lowercase()}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${category.name} (${category.mangaCount})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteCategory(category.id) },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("library_category_delete_${category.name.lowercase()}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete ${category.name}",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Done")
            }
        }
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LibraryGridDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        LibraryScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialLayoutMode = LibraryLayoutMode.GRID,
            onOpenSearch = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LibraryListLightPreview() {
    MangaFlowTheme(themeMode = ThemeMode.LIGHT) {
        LibraryScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialLayoutMode = LibraryLayoutMode.LIST,
            onOpenSearch = {}
        )
    }
}
