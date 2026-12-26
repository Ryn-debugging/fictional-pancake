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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaGridCard
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiLogoMark
import com.mangaflow.app.core.designsystem.component.PokachiPillButton
import com.mangaflow.app.core.designsystem.component.PokachiPillStyle
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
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
    libraryPreferences: LibraryPreferences? = null,
    onSelectLayoutMode: ((LibraryLayoutMode) -> Unit)? = null,
    onSelectSortOption: ((LibrarySortOption) -> Unit)? = null,
    importStatus: ImportUiStatus = ImportUiStatus.Idle,
    onImportDocuments: ((List<Uri>) -> Unit)? = null,
    onImportFolderTree: ((Uri?) -> Unit)? = null,
    onDismissImportStatus: () -> Unit = {},
    actionStatus: LibraryActionStatus = LibraryActionStatus.Idle,
    onDismissActionStatus: () -> Unit = {},
    onRefreshUpdates: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    categories: List<Category> = emptyList(),
    onCreateCategory: ((String) -> Unit)? = null,
    onDeleteCategory: ((Long) -> Unit)? = null,
    onBatchSetReadingStatus: ((Set<Long>, ReadingStatus) -> Unit)? = null,
    onBatchSetFavorite: ((Set<Long>, Boolean) -> Unit)? = null,
    onBatchAssignCategories: ((Set<Long>, Set<Long>, Boolean) -> Unit)? = null,
    onCreateCategoryAndBatchAdd: ((String, Set<Long>) -> Unit)? = null,
    onBatchRemoveFromLibrary: ((Set<Long>) -> Unit)? = null,
    onBatchDeletePermanently: ((List<MangaItem>) -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    onWatchFolderTree: ((Uri?) -> Unit)? = null
) {
    var localLayoutMode by rememberSaveable {
        mutableStateOf(libraryPreferences?.layoutMode ?: initialLayoutMode)
    }
    var localSortOption by rememberSaveable {
        mutableStateOf(libraryPreferences?.sortOption ?: LibrarySortOption.LAST_READ)
    }
    val layoutMode = if (onSelectLayoutMode != null && libraryPreferences != null) {
        libraryPreferences.layoutMode
    } else {
        localLayoutMode
    }
    val sortOption = if (onSelectSortOption != null && libraryPreferences != null) {
        libraryPreferences.sortOption
    } else {
        localSortOption
    }

    var selectedStatus by rememberSaveable { mutableStateOf<ReadingStatus?>(null) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showCategoryManagerDialog by rememberSaveable { mutableStateOf(false) }

    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedMangaIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchCategoriesDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchStatusDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchDeleteDialog by rememberSaveable { mutableStateOf(false) }

    val allItems = (loadState as? UiLoadState.Success)?.data.orEmpty()
    val filteredItems = remember(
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
                    item.categories.any { it.equals(selectedCategoryName, ignoreCase = true) }
                matchesStatus && matchesFav && matchesCategory
            }
            .sortedWith(MangaSortComparator.forOption(sortOption))
    }

    val hasBatchCapabilities = onBatchSetReadingStatus != null ||
        onBatchSetFavorite != null ||
        onBatchAssignCategories != null ||
        onCreateCategoryAndBatchAdd != null ||
        onBatchRemoveFromLibrary != null ||
        onBatchDeletePermanently != null

    val selectedItems = remember(allItems, selectedMangaIds) {
        allItems.filter { it.id in selectedMangaIds }
    }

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

    val watchFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onWatchFolderTree?.invoke(treeUri)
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
            onWatchFolder = if (onWatchFolderTree != null) {
                {
                    showImportDialog = false
                    watchFolderPickerLauncher.launch(null)
                }
            } else {
                null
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

    if (showBatchCategoriesDialog) {
        BatchCategoriesDialog(
            categories = categories,
            selectedCount = selectedMangaIds.size,
            canReplace = onBatchAssignCategories != null,
            onAssign = { categoryIds, replaceExisting ->
                onBatchAssignCategories?.invoke(selectedMangaIds, categoryIds, replaceExisting)
                showBatchCategoriesDialog = false
                isSelectionMode = false
                selectedMangaIds = emptySet()
            },
            onCreateAndAssign = onCreateCategoryAndBatchAdd?.let { cb ->
                { name -> cb(name, selectedMangaIds) }
            },
            onDismiss = { showBatchCategoriesDialog = false }
        )
    }

    if (showBatchStatusDialog) {
        BatchStatusDialog(
            selectedCount = selectedMangaIds.size,
            onSelectStatus = { status ->
                onBatchSetReadingStatus?.invoke(selectedMangaIds, status)
                showBatchStatusDialog = false
                isSelectionMode = false
                selectedMangaIds = emptySet()
            },
            onDismiss = { showBatchStatusDialog = false }
        )
    }

    if (showBatchDeleteDialog) {
        BatchDeleteDialog(
            selectedCount = selectedMangaIds.size,
            canRemoveFromLibrary = onBatchRemoveFromLibrary != null,
            canDeletePermanently = onBatchDeletePermanently != null,
            onRemoveFromLibrary = {
                onBatchRemoveFromLibrary?.invoke(selectedMangaIds)
                showBatchDeleteDialog = false
                isSelectionMode = false
                selectedMangaIds = emptySet()
            },
            onDeletePermanently = {
                onBatchDeletePermanently?.invoke(selectedItems)
                showBatchDeleteDialog = false
                isSelectionMode = false
                selectedMangaIds = emptySet()
            },
            onDismiss = { showBatchDeleteDialog = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_library"),
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    modifier = Modifier.testTag("library_selection_topbar"),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedMangaIds = emptySet()
                            },
                            modifier = Modifier.testTag("library_selection_close")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Exit selection"
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "${selectedMangaIds.size} selected",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val visibleIds = filteredItems.map { it.id }.toSet()
                                selectedMangaIds = if (
                                    visibleIds.isNotEmpty() && selectedMangaIds.containsAll(visibleIds)
                                ) {
                                    emptySet()
                                } else {
                                    selectedMangaIds + visibleIds
                                }
                            },
                            modifier = Modifier.testTag("library_selection_select_all")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SelectAll,
                                contentDescription = "Select all visible"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PokachiLogoMark(size = 24.dp)
                            Text(
                                text = stringResource(R.string.nav_library),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (filteredItems.isNotEmpty() && !hasBatchCapabilities) {
                                PokachiGlassBadge(
                                    text = filteredItems.size.toString(),
                                    highlighted = true
                                )
                            }
                        }
                    },
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            if (onOpenDownloads != null) {
                                PokachiGlassIconButton(
                                    onClick = onOpenDownloads,
                                    icon = Icons.Outlined.DownloadForOffline,
                                    contentDescription = stringResource(R.string.nav_downloads),
                                    size = 32.dp,
                                    modifier = Modifier.testTag("library_open_downloads_button")
                                )
                            }

                            if (onCreateCategory != null) {
                                PokachiGlassIconButton(
                                    onClick = { showCategoryManagerDialog = true },
                                    icon = Icons.AutoMirrored.Outlined.Label,
                                    contentDescription = "Manage categories",
                                    size = 32.dp,
                                    modifier = Modifier.testTag("library_manage_categories_button")
                                )
                            }

                            if (onRefreshUpdates != null) {
                                PokachiGlassIconButton(
                                    onClick = {
                                        if (actionStatus !is LibraryActionStatus.Working) {
                                            onRefreshUpdates()
                                        }
                                    },
                                    icon = Icons.Outlined.Refresh,
                                    contentDescription = "Check library updates",
                                    size = 32.dp,
                                    modifier = Modifier.testTag("library_refresh_updates_button")
                                )
                            }

                            if (hasBatchCapabilities && allItems.isNotEmpty()) {
                                PokachiGlassIconButton(
                                    onClick = { isSelectionMode = true },
                                    icon = Icons.Outlined.CheckBox,
                                    contentDescription = "Select multiple titles",
                                    size = 32.dp,
                                    modifier = Modifier.testTag("library_select_mode_button")
                                )
                            }

                            PokachiGlassIconButton(
                                onClick = onOpenSearch,
                                icon = Icons.Outlined.Search,
                                contentDescription = stringResource(R.string.library_open_search),
                                size = 32.dp,
                                modifier = Modifier.testTag("library_open_search_button")
                            )

                            PokachiGlassIconButton(
                                onClick = {
                                    val next = if (layoutMode == LibraryLayoutMode.GRID) {
                                        LibraryLayoutMode.LIST
                                    } else {
                                        LibraryLayoutMode.GRID
                                    }
                                    if (onSelectLayoutMode != null) {
                                        onSelectLayoutMode(next)
                                    } else {
                                        localLayoutMode = next
                                    }
                                },
                                icon = if (layoutMode == LibraryLayoutMode.GRID) {
                                    Icons.Outlined.ViewAgenda
                                } else {
                                    Icons.Outlined.GridView
                                },
                                contentDescription = stringResource(R.string.library_toggle_layout),
                                size = 32.dp,
                                modifier = Modifier.testTag("library_layout_toggle_button")
                            )

                            Box {
                                PokachiGlassIconButton(
                                    onClick = { showSortMenu = true },
                                    icon = Icons.AutoMirrored.Outlined.Sort,
                                    contentDescription = stringResource(R.string.library_sort_options),
                                    size = 32.dp,
                                    modifier = Modifier.testTag("library_sort_button")
                                )
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    LibrarySortOption.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(text = option.displayName) },
                                            onClick = {
                                                if (onSelectSortOption != null) {
                                                    onSelectSortOption(option)
                                                } else {
                                                    localSortOption = option
                                                }
                                                showSortMenu = false
                                            },
                                            modifier = Modifier.testTag("library_sort_option_${option.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        floatingActionButton = {
            if (!isSelectionMode && (onImportDocuments != null || onImportFolderTree != null)) {
                PokachiPillButton(
                    text = "Import",
                    onClick = { showImportDialog = true },
                    style = PokachiPillStyle.PRIMARY_SILVER,
                    leadingIcon = Icons.Outlined.Add,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .height(44.dp)
                        .testTag("library_import_fab")
                )
            }
        },
        bottomBar = {
            if (isSelectionMode) {
                LibraryBatchActionBar(
                    selectedCount = selectedMangaIds.size,
                    allSelectedFavorite = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite },
                    canCategories = onBatchAssignCategories != null || onCreateCategoryAndBatchAdd != null,
                    canStatus = onBatchSetReadingStatus != null,
                    canFavorite = onBatchSetFavorite != null,
                    canDelete = onBatchRemoveFromLibrary != null || onBatchDeletePermanently != null,
                    onOpenCategories = { showBatchCategoriesDialog = true },
                    onOpenStatus = { showBatchStatusDialog = true },
                    onToggleFavorite = {
                        val targetFav = !(selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite })
                        onBatchSetFavorite?.invoke(selectedMangaIds, targetFav)
                        isSelectionMode = false
                        selectedMangaIds = emptySet()
                    },
                    onOpenDelete = { showBatchDeleteDialog = true }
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
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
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
                        PokachiGlassChip(
                            label = category.name,
                            selected = selected,
                            onClick = {
                                selectedCategoryName = if (selected) null else category.name
                            },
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

            AnimatedVisibility(visible = actionStatus !is LibraryActionStatus.Idle) {
                LibraryActionStatusBanner(
                    status = actionStatus,
                    onDismiss = onDismissActionStatus,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("library_action_banner")
                )
            }

            val libraryBodyContent: @Composable () -> Unit = {
                AnimatedContent(
                    targetState = loadState,
                    contentKey = { it::class },
                    transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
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
                            val loadedItems = state.data
                            if (loadedItems.isEmpty()) {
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
                            } else if (filteredItems.isEmpty()) {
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
                                    columns = GridCells.Adaptive(minSize = 108.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("library_grid_container"),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 8.dp,
                                        bottom = 104.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(filteredItems, key = { it.id }) { manga ->
                                        val isItemSelected = manga.id in selectedMangaIds
                                        MangaGridCard(
                                            manga = manga,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = isItemSelected,
                                            onClick = {
                                                if (isSelectionMode) {
                                                    selectedMangaIds = if (isItemSelected) {
                                                        selectedMangaIds - manga.id
                                                    } else {
                                                        selectedMangaIds + manga.id
                                                    }
                                                } else {
                                                    onOpenMangaDetail(manga.id)
                                                }
                                            },
                                            onLongClick = if (hasBatchCapabilities) {
                                                {
                                                    isSelectionMode = true
                                                    selectedMangaIds = selectedMangaIds + manga.id
                                                }
                                            } else {
                                                null
                                            }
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
                                    items(filteredItems, key = { it.id }) { manga ->
                                        val isItemSelected = manga.id in selectedMangaIds
                                        MangaListRowCard(
                                            manga = manga,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = isItemSelected,
                                            onClick = {
                                                if (isSelectionMode) {
                                                    selectedMangaIds = if (isItemSelected) {
                                                        selectedMangaIds - manga.id
                                                    } else {
                                                        selectedMangaIds + manga.id
                                                    }
                                                } else {
                                                    onOpenMangaDetail(manga.id)
                                                }
                                            },
                                            onLongClick = if (hasBatchCapabilities) {
                                                {
                                                    isSelectionMode = true
                                                    selectedMangaIds = selectedMangaIds + manga.id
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

            if (onRefreshUpdates != null) {
                PullToRefreshBox(
                    isRefreshing = actionStatus is LibraryActionStatus.Working,
                    onRefresh = onRefreshUpdates,
                    modifier = Modifier.fillMaxSize()
                ) {
                    libraryBodyContent()
                }
            } else {
                libraryBodyContent()
            }
        }
    }
}

@Composable
private fun LibraryActionStatusBanner(
    status: LibraryActionStatus,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isError = (status as? LibraryActionStatus.Result)?.isError == true
    Card(
        modifier = modifier.fillMaxWidth(),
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
            if (status is LibraryActionStatus.Working) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            }
            Text(
                text = when (status) {
                    LibraryActionStatus.Idle -> ""
                    LibraryActionStatus.Working -> "Refreshing remote library updates…"
                    is LibraryActionStatus.Result -> status.message
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (status !is LibraryActionStatus.Working) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("library_action_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss"
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryBatchActionBar(
    selectedCount: Int,
    allSelectedFavorite: Boolean,
    canCategories: Boolean,
    canStatus: Boolean,
    canFavorite: Boolean,
    canDelete: Boolean,
    onOpenCategories: () -> Unit,
    onOpenStatus: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenDelete: () -> Unit
) {
    val hasSelection = selectedCount > 0
    Surface(
        tonalElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("library_batch_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canCategories) {
                IconButton(
                    onClick = onOpenCategories,
                    enabled = hasSelection,
                    modifier = Modifier.testTag("library_batch_categories_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Label,
                        contentDescription = "Assign categories"
                    )
                }
            }
            if (canStatus) {
                IconButton(
                    onClick = onOpenStatus,
                    enabled = hasSelection,
                    modifier = Modifier.testTag("library_batch_status_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapVert,
                        contentDescription = "Set reading status"
                    )
                }
            }
            if (canFavorite) {
                IconButton(
                    onClick = onToggleFavorite,
                    enabled = hasSelection,
                    modifier = Modifier.testTag("library_batch_favorite_button")
                ) {
                    Icon(
                        imageVector = if (allSelectedFavorite) {
                            Icons.Filled.Favorite
                        } else {
                            Icons.Outlined.FavoriteBorder
                        },
                        contentDescription = if (allSelectedFavorite) {
                            "Remove from favorites"
                        } else {
                            "Add to favorites"
                        }
                    )
                }
            }
            if (canDelete) {
                IconButton(
                    onClick = onOpenDelete,
                    enabled = hasSelection,
                    modifier = Modifier.testTag("library_batch_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove or delete selected",
                        tint = if (hasSelection) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchCategoriesDialog(
    categories: List<Category>,
    selectedCount: Int,
    canReplace: Boolean,
    onAssign: (categoryIds: Set<Long>, replaceExisting: Boolean) -> Unit,
    onCreateAndAssign: ((String) -> Unit)?,
    onDismiss: () -> Unit
) {
    var chosenCategoryIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var replaceExisting by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .widthIn(max = 420.dp)
            .testTag("library_batch_categories_dialog"),
        title = { Text(text = "Categories for $selectedCount title(s)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onCreateAndAssign != null) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text(text = "New category") },
                        singleLine = true,
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val trimmed = newCategoryName.trim()
                                    if (trimmed.isNotEmpty()) {
                                        onCreateAndAssign(trimmed)
                                        newCategoryName = ""
                                    }
                                },
                                enabled = newCategoryName.trim().isNotEmpty(),
                                modifier = Modifier.testTag("library_batch_create_category_button")
                            ) {
                                Text(text = "Add")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_batch_new_category_input")
                    )
                }

                if (categories.isEmpty()) {
                    Text(
                        text = "No categories yet. Create one above to tag selected titles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    categories.forEach { category ->
                        val checked = category.id in chosenCategoryIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_batch_category_${category.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    chosenCategoryIds = if (isChecked) {
                                        chosenCategoryIds + category.id
                                    } else {
                                        chosenCategoryIds - category.id
                                    }
                                }
                            )
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (canReplace) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = replaceExisting,
                            onCheckedChange = { replaceExisting = it },
                            modifier = Modifier.testTag("library_batch_replace_categories_checkbox")
                        )
                        Text(
                            text = "Replace existing categories",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAssign(chosenCategoryIds, replaceExisting) },
                enabled = canReplace && (chosenCategoryIds.isNotEmpty() || replaceExisting),
                modifier = Modifier.testTag("library_batch_categories_save_button")
            ) {
                Text(text = "Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}

@Composable
private fun BatchStatusDialog(
    selectedCount: Int,
    onSelectStatus: (ReadingStatus) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("library_batch_status_dialog"),
        title = { Text(text = "Set status for $selectedCount title(s)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingStatus.entries.forEach { status ->
                    FilledTonalButton(
                        onClick = { onSelectStatus(status) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_batch_status_${status.name.lowercase()}")
                    ) {
                        Text(text = status.displayName)
                    }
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
private fun BatchDeleteDialog(
    selectedCount: Int,
    canRemoveFromLibrary: Boolean,
    canDeletePermanently: Boolean,
    onRemoveFromLibrary: () -> Unit,
    onDeletePermanently: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("library_batch_delete_dialog"),
        title = { Text(text = "Remove $selectedCount selected title(s)?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose whether to only remove selected titles from your Library (preserving progress & offline downloads) or permanently delete all data and offline files.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (canRemoveFromLibrary) {
                    FilledTonalButton(
                        onClick = onRemoveFromLibrary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_batch_remove_only_button")
                    ) {
                        Text(text = "Remove from Library")
                    }
                }
                if (canDeletePermanently) {
                    Button(
                        onClick = onDeletePermanently,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_batch_delete_permanent_button")
                    ) {
                        Text(text = "Delete Permanently")
                    }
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
private fun LocalImportPickerDialog(
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onWatchFolder: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("local_import_dialog"),
        title = { Text(text = "Import Local Content") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Select legally obtained .cbz / .zip comic archives, .pdf manga/manhwa files, or a local manga folder via Android Storage Access Framework.",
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
                    Text(text = "Select CBZ / ZIP or PDF Files")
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
                if (onWatchFolder != null) {
                    OutlinedButton(
                        onClick = onWatchFolder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_watch_folder_button")
                    ) {
                        Icon(imageVector = Icons.Outlined.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Watch Folder (Auto-Sync)")
                    }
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
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .widthIn(max = 420.dp)
            .testTag("library_category_manager_dialog"),
        title = { Text(text = "Manage Categories") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text(text = "New category") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(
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
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_category_name_input")
                )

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
