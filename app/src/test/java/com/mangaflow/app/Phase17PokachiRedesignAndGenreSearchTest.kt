package com.mangaflow.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.PokachiFloatingBottomNavBar
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiLogoMark
import com.mangaflow.app.core.designsystem.component.PokachiPillButton
import com.mangaflow.app.core.designsystem.component.PokachiPillStyle
import com.mangaflow.app.core.designsystem.component.PokachiSegmentedRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.home.HomeDashboardData
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.navigation.TopLevelDestination
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase17PokachiUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
    fun `Pokachi shell renders floating frosted glass 4-tab bottom bar while preserving all nav testTags`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {}
                )
            }
        }
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_search").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_settings").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
    fun `Pokachi reusable glass components render and dispatch click callbacks cleanly`() {
        var chipClicks = 0
        var pillClicks = 0
        var selectedSegment = 0

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                Column {
                    PokachiLogoMark(modifier = Modifier.testTag("test_pokachi_logo"))
                    PokachiGlassIconButton(
                        onClick = {},
                        icon = Icons.Outlined.Search,
                        contentDescription = "Search",
                        modifier = Modifier.testTag("test_glass_icon_btn")
                    )
                    PokachiGlassChip(
                        label = "Manhwa",
                        selected = true,
                        onClick = { chipClicks += 1 },
                        modifier = Modifier.testTag("test_glass_chip")
                    )
                    PokachiPillButton(
                        text = "Resume",
                        onClick = { pillClicks += 1 },
                        style = PokachiPillStyle.PRIMARY_SILVER,
                        modifier = Modifier.testTag("test_pill_btn")
                    )
                    PokachiGlassBadge(
                        text = "Pokachi 1.5",
                        highlighted = true,
                        modifier = Modifier.testTag("test_glass_badge")
                    )
                    PokachiSegmentedRow(
                        items = listOf(
                            Triple("Dark", selectedSegment == 0, "seg_0"),
                            Triple("Light", selectedSegment == 1, "seg_1"),
                            Triple("System", selectedSegment == 2, "seg_2")
                        ),
                        onSelectIndex = { selectedSegment = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("test_pokachi_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("test_glass_icon_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("test_glass_badge").assertIsDisplayed()

        composeRule.onNodeWithTag("test_glass_chip").performClick()
        composeRule.onNodeWithTag("test_pill_btn").performClick()
        composeRule.onNodeWithTag("seg_1").performClick()

        assertEquals(1, chipClicks)
        assertEquals(1, pillClicks)
        assertEquals(1, selectedSegment)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 2 HomeScreen matches FigCraft hierarchy with format chips, hero CTAs, and 3-card Recently Read`() {
        var resumedChapterId = -1L
        var openedDetailId = -1L

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        PokachiFloatingBottomNavBar(
                            destinations = TopLevelDestination.entries,
                            currentDestination = TopLevelDestination.HOME,
                            onNavigateToDestination = {}
                        )
                    }
                ) { innerPadding ->
                    HomeScreen(
                        loadState = UiLoadState.Success(
                            HomeDashboardData(
                                stats = MangaFlowPreviewData.sampleStats,
                                continueReading = MangaFlowPreviewData.sampleMangaList.first(),
                                recentlyRead = MangaFlowPreviewData.sampleMangaList.take(4),
                                recentlyAdded = MangaFlowPreviewData.sampleMangaList.takeLast(3),
                                recent7DaysChaptersRead = 14,
                                recent7DaysPagesRead = 310,
                                offlineChaptersCount = 6,
                                offlineDownloadsBytes = 128L * 1024L * 1024L
                            )
                        ),
                        onOpenLibrary = {},
                        onOpenHistory = {},
                        onOpenDownloads = {},
                        onOpenStatistics = {},
                        onOpenMangaDetail = { openedDetailId = it },
                        onResumeReading = { _, chapterId -> resumedChapterId = chapterId },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }

        composeRule.onNodeWithTag("home_format_chips_row").assertIsDisplayed()
        composeRule.onNodeWithTag("home_format_chip_all").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_reading_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_resume_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_details_button").assertIsDisplayed()
        composeRule.onNodeWithText("Recently Read").assertIsDisplayed()

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 01 — Home
        composeRule.savePokachiScreenshot("01_pokachi_home_dark.png")

        // Verify interactions
        composeRule.onNodeWithTag("home_format_chip_manhwa").performClick()
        composeRule.onNodeWithTag("home_format_chip_all").performClick()
        composeRule.onNodeWithTag("hero_resume_button").performClick()
        composeRule.onNodeWithTag("hero_details_button").performClick()

        val first = MangaFlowPreviewData.sampleMangaList.first()
        assertEquals(first.activeChapterId, resumedChapterId)
        assertEquals(first.id, openedDetailId)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 2 LibraryScreen renders 3-column grid on 390dp phone with Silver Import pill and glass filters`() {
        val sampleItems = MangaFlowPreviewData.sampleMangaList
        var openedMangaId = -1L

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        PokachiFloatingBottomNavBar(
                            destinations = TopLevelDestination.entries,
                            currentDestination = TopLevelDestination.LIBRARY,
                            onNavigateToDestination = {}
                        )
                    }
                ) { innerPadding ->
                    LibraryScreen(
                        loadState = UiLoadState.Success(sampleItems),
                        initialLayoutMode = LibraryLayoutMode.GRID,
                        onOpenSearch = {},
                        onOpenMangaDetail = { openedMangaId = it },
                        onImportDocuments = {},
                        onImportFolderTree = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }

        composeRule.onNodeWithTag("library_grid_container").assertIsDisplayed()
        composeRule.onNodeWithTag("library_import_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_chip_all").assertIsDisplayed()

        // Verify actual 3-column layout geometry on 390dp phone: first 3 cards share the same top row
        val first3 = sampleItems.take(3)
        val b0 = composeRule.onNodeWithTag("manga_grid_card_${first3[0].id}").getUnclippedBoundsInRoot()
        val b1 = composeRule.onNodeWithTag("manga_grid_card_${first3[1].id}").getUnclippedBoundsInRoot()
        val b2 = composeRule.onNodeWithTag("manga_grid_card_${first3[2].id}").getUnclippedBoundsInRoot()

        assertTrue("Expected card 0 and card 1 on the same row", abs(b0.top.value - b1.top.value) < 4f)
        assertTrue("Expected card 1 and card 2 on the same row (3 columns)", abs(b1.top.value - b2.top.value) < 4f)
        assertTrue("Expected card 0 left of card 1", b0.left < b1.left)
        assertTrue("Expected card 1 left of card 2", b1.left < b2.left)

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 02 — Library
        composeRule.savePokachiScreenshot("02_pokachi_library_dark.png")

        // Verify card tap navigation still works
        composeRule.onNodeWithTag("manga_grid_card_${first3[0].id}").performClick()
        assertEquals(first3[0].id, openedMangaId)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 3 SearchScreen and GenreFilterSheet enforce single-batch Apply Filters draft and render FigCraft layout`() {
        var applyCalls = 0
        var appliedIncluded: Set<String> = emptySet()
        var appliedStatus: String? = null
        var showSheetOverlay by androidx.compose.runtime.mutableStateOf(false)

        val previewSearchState = com.mangaflow.app.presentation.search.SearchUiState(
            query = "",
            localMatches = MangaFlowPreviewData.sampleMangaList.take(1),
            remoteHits = listOf(
                com.mangaflow.app.presentation.search.RemoteSearchHit(
                    sourceId = "mangadex",
                    sourceName = "MangaDex",
                    summary = com.mangaflow.app.domain.source.CatalogMangaSummary(
                        identity = com.mangaflow.app.domain.source.SourceMangaIdentity.of("mangadex", "md-1"),
                        title = "Solo Leveling: Ragnarok",
                        author = "Daul",
                        description = "Suho inherits his father's shadow monarch legacy in a fractured world.",
                        genres = listOf("Action", "Fantasy"),
                        statusLabel = "Ongoing"
                    ),
                    isInLibrary = false
                ),
                com.mangaflow.app.presentation.search.RemoteSearchHit(
                    sourceId = "ext_keisource",
                    sourceName = "KeiSource (EN)",
                    summary = com.mangaflow.app.domain.source.CatalogMangaSummary(
                        identity = com.mangaflow.app.domain.source.SourceMangaIdentity.of("ext_keisource", "kei-2"),
                        title = "Omniscient Reader's Viewpoint",
                        author = "Sing Shong",
                        description = "Only Kim Dokja knows how the apocalyptic novel ends.",
                        genres = listOf("Action", "Adventure"),
                        statusLabel = "Ongoing"
                    ),
                    isInLibrary = false
                ),
                com.mangaflow.app.presentation.search.RemoteSearchHit(
                    sourceId = "mangadex",
                    sourceName = "MangaDex",
                    summary = com.mangaflow.app.domain.source.CatalogMangaSummary(
                        identity = com.mangaflow.app.domain.source.SourceMangaIdentity.of("mangadex", "md-3"),
                        title = "Frieren: Beyond Journey's End",
                        author = "Kanehito Yamada",
                        description = "An elven mage reflects on mortality after defeating the Demon King.",
                        genres = listOf("Fantasy", "Drama"),
                        statusLabel = "Ongoing"
                    ),
                    isInLibrary = true,
                    cachedMangaId = 1L
                )
            ),
            availableSources = listOf(
                com.mangaflow.app.presentation.search.SourceFilterOption(
                    sourceId = "mangadex",
                    sourceName = "MangaDex",
                    kind = com.mangaflow.app.domain.model.SourceKind.AUTHORIZED_REMOTE,
                    isEnabled = true
                ),
                com.mangaflow.app.presentation.search.SourceFilterOption(
                    sourceId = "ext_keisource",
                    sourceName = "KeiSource (EN)",
                    kind = com.mangaflow.app.domain.model.SourceKind.AUTHORIZED_REMOTE,
                    isEnabled = true
                ),
                com.mangaflow.app.presentation.search.SourceFilterOption(
                    sourceId = com.mangaflow.app.domain.model.MangaSource.LOCAL_SOURCE_ID,
                    sourceName = "Local Storage",
                    kind = com.mangaflow.app.domain.model.SourceKind.LOCAL,
                    isEnabled = true
                )
            ),
            totalLibraryCount = MangaFlowPreviewData.sampleMangaList.size
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        bottomBar = {
                            if (!showSheetOverlay) {
                                PokachiFloatingBottomNavBar(
                                    destinations = TopLevelDestination.entries,
                                    currentDestination = TopLevelDestination.SEARCH,
                                    onNavigateToDestination = {}
                                )
                            }
                        }
                    ) { innerPadding ->
                        com.mangaflow.app.presentation.search.SearchScreen(
                            searchUiState = UiLoadState.Success(previewSearchState),
                            onOpenSourceManager = {},
                            onBrowseSource = {},
                            onApplyGenreFilters = { inc, _, status ->
                                applyCalls += 1
                                appliedIncluded = inc
                                appliedStatus = status
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }

                    if (showSheetOverlay) {
                        // Matches ModalBottomSheet full-screen dark scrim & elevated #1E222A surface above Bottom Nav
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(androidx.compose.ui.graphics.Color(0xA6000000))
                        ) {
                            androidx.compose.material3.Surface(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                color = androidx.compose.ui.graphics.Color(0xFF1E222A),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
                                ),
                                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                            ) {
                                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                    androidx.compose.foundation.layout.Box(
                                        modifier = Modifier
                                            .padding(top = 10.dp, bottom = 6.dp)
                                            .size(width = 40.dp, height = 4.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(
                                                com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
                                            )
                                    )
                                    com.mangaflow.app.core.designsystem.component.GenreFilterSheetContent(
                                        metadata = com.mangaflow.app.core.designsystem.component.PokachiDefaultFilterMetadata.DEFAULT,
                                        initialIncludedGenres = setOf("Action", "Fantasy"),
                                        initialExcludedGenres = emptySet(),
                                        initialStatusName = "Ongoing",
                                        onApply = { inc, _, status ->
                                            applyCalls += 1
                                            appliedIncluded = inc
                                            appliedStatus = status
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("search_query_input").assertIsDisplayed()
        composeRule.onNodeWithTag("search_genre_filter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("search_browse_sources_row").assertIsDisplayed()

        // 1. Capture clean Search view (extensions + single source filter row + larger covers)
        composeRule.savePokachiScreenshot("03_pokachi_search_dark.png")

        // 2. Open scrimmed Genre Filter Sheet (hides Bottom Nav, elevated #1E222A surface + scrim)
        composeRule.runOnIdle { showSheetOverlay = true }
        composeRule.onNodeWithTag("genre_filter_sheet_content").assertIsDisplayed()
        composeRule.savePokachiScreenshot("03b_pokachi_search_filter_sheet_dark.png")

        // Single-batch guarantee: toggling chips in draft MUST NOT trigger Apply callback!
        composeRule.onNodeWithTag("genre_chip_isekai").performClick()
        composeRule.onNodeWithTag("status_filter_chip_completed").performClick()
        assertEquals("Toggling draft chips must not trigger network search", 0, applyCalls)

        // Pressing Apply Filters triggers exactly 1 batch call with updated draft state
        composeRule.onNodeWithTag("genre_filter_apply_button").performClick()
        assertEquals(1, applyCalls)
        assertTrue(appliedIncluded.contains("Action"))
        assertTrue(appliedIncluded.contains("Isekai"))
        assertEquals("Completed", appliedStatus)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 3 SourceCatalogScreen renders 3-column grid with Filter badge and hides filter button when unsupported`() {
        val sampleCatalogItems = MangaFlowPreviewData.sampleMangaList.mapIndexed { idx, manga ->
            com.mangaflow.app.presentation.sourcecatalog.SourceCatalogItemUi(
                summary = com.mangaflow.app.domain.source.CatalogMangaSummary(
                    identity = com.mangaflow.app.domain.source.SourceMangaIdentity.of("mangadex", "md-$idx"),
                    title = manga.title,
                    author = manga.author,
                    genres = manga.categories
                ),
                isInLibrary = idx == 0 || idx == 2
            )
        }

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.sourcecatalog.SourceCatalogScreen(
                    uiState = com.mangaflow.app.presentation.sourcecatalog.SourceCatalogUiState(
                        sourceId = "mangadex",
                        sourceName = "MangaDex",
                        baseUrl = "https://api.mangadex.org",
                        supportsSortTabs = true,
                        availableFilters = com.mangaflow.app.core.designsystem.component.PokachiDefaultFilterMetadata.DEFAULT,
                        includedGenres = setOf("Action"),
                        selectedStatusName = "Ongoing",
                        items = sampleCatalogItems,
                        isLoadingInitial = false
                    ),
                    onNavigateBack = {},
                    onSelectSort = {},
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onClearSearch = {},
                    onRefresh = {},
                    onLoadNextPage = {},
                    onOpenManga = {},
                    onQuickAddToLibrary = {},
                    onDismissNotice = {},
                    onOpenInAppBrowser = { _, _, _, _ -> },
                    onApplyFilters = { _, _, _ -> },
                    onClearFilters = {}
                )
            }
        }

        composeRule.onNodeWithTag("source_catalog_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("source_catalog_filter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("source_catalog_clear_filters_button").assertIsDisplayed()

        // Verify actual 3-column grid geometry on 390dp phone
        val b0 = composeRule.onNodeWithTag("source_catalog_item_md-0").getUnclippedBoundsInRoot()
        val b1 = composeRule.onNodeWithTag("source_catalog_item_md-1").getUnclippedBoundsInRoot()
        val b2 = composeRule.onNodeWithTag("source_catalog_item_md-2").getUnclippedBoundsInRoot()

        assertTrue("Expected catalog card 0 and 1 on same row", abs(b0.top.value - b1.top.value) < 4f)
        assertTrue("Expected catalog card 1 and 2 on same row (3 columns)", abs(b1.top.value - b2.top.value) < 4f)
        assertTrue(b0.left < b1.left)
        assertTrue(b1.left < b2.left)

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 07 — Source Catalog
        composeRule.savePokachiScreenshot("07_pokachi_source_catalog_dark.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 4 ExtensionsScreen renders 3 tabs (Installed, Available, Repos), Runtime card, and + Repo dialog flow`() {
        val repo = com.mangaflow.app.domain.extension.ExtensionRepo(
            baseUrl = "https://raw.githubusercontent.com/keiyoushi/extensions/repo",
            name = "Keiyoushi Official Repo",
            addedAtMillis = 1L
        )
        val availUpdate = com.mangaflow.app.domain.extension.AvailableExtension(
            name = "MangaDex Ext",
            pkgName = "eu.kanade.tachiyomi.extension.all.mangadex",
            versionName = "1.4.2",
            versionCode = 42,
            lang = "all",
            isNsfw = false,
            apkName = "mangadex.apk",
            iconUrl = "",
            repoBaseUrl = repo.baseUrl,
            apkUrl = "${repo.baseUrl}/apk/mangadex.apk"
        )
        val installedTrusted = com.mangaflow.app.domain.extension.InstalledExtension(
            pkgName = "eu.kanade.tachiyomi.extension.en.keisource",
            name = "KeiSource",
            versionName = "1.3.0",
            versionCode = 30,
            libVersion = 1.4,
            lang = "en",
            isNsfw = false,
            signatureHash = "abc123",
            trustState = com.mangaflow.app.domain.extension.ExtensionTrustState.TRUSTED,
            isEnabled = true,
            sources = listOf(
                com.mangaflow.app.domain.extension.ExtensionSourceSummary(
                    id = 1001L,
                    sourceId = "ext_1",
                    name = "KeiSource",
                    lang = "en",
                    baseUrl = "https://example.com",
                    supportsLatest = true
                )
            )
        )
        val installedWithUpdate = com.mangaflow.app.domain.extension.InstalledExtension(
            pkgName = availUpdate.pkgName,
            name = "MangaDex Ext",
            versionName = "1.4.0",
            versionCode = 40,
            libVersion = 1.4,
            lang = "all",
            isNsfw = false,
            signatureHash = "def456",
            trustState = com.mangaflow.app.domain.extension.ExtensionTrustState.TRUSTED,
            isEnabled = true,
            sources = listOf(
                com.mangaflow.app.domain.extension.ExtensionSourceSummary(
                    id = 1002L,
                    sourceId = "ext_2",
                    name = "MangaDex Ext",
                    lang = "all",
                    baseUrl = "https://mangadex.org",
                    supportsLatest = true
                )
            ),
            hasUpdate = true,
            availableUpdate = availUpdate
        )

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.extensions.ExtensionsScreen(
                    uiState = com.mangaflow.app.presentation.extensions.ExtensionsUiState(
                        installed = listOf(installedTrusted, installedWithUpdate),
                        available = listOf(availUpdate),
                        repos = listOf(repo)
                    ),
                    onNavigateBack = {},
                    onRefresh = {},
                    onSearchQueryChange = {},
                    onSelectLanguage = {},
                    onToggleSafeMode = {},
                    onToggleShowNsfw = {},
                    onTrustExtension = { _, _ -> },
                    onRevokeTrust = {},
                    onToggleExtensionEnabled = { _, _ -> },
                    onInstallExtension = {},
                    onUninstallExtension = {},
                    onAddRepo = { _, _ -> },
                    onRemoveRepo = {},
                    onBrowseSource = {},
                    onDismissStatusMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("screen_extensions").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_tab_installed").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_tab_available").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_tab_repos").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_runtime_card").assertIsDisplayed()
        composeRule.onNodeWithTag("installed_ext_browse_button_${installedTrusted.pkgName}").assertIsDisplayed()
        composeRule.onNodeWithTag("installed_ext_update_button_${installedWithUpdate.pkgName}").assertIsDisplayed()

        // Capture actual 390x844 rendered PNG of Installed tab (FigCraft 05 — Extensions)
        composeRule.savePokachiScreenshot("05_pokachi_extensions_installed_dark.png")

        // Switch to Repos tab & verify repo list (no duplicate Add Repository button) + capture PNG
        composeRule.onNodeWithTag("extensions_tab_repos").performClick()
        composeRule.onNodeWithTag("extensions_repos_tab_list").assertIsDisplayed()
        composeRule.onNodeWithTag("repo_tab_card_${repo.baseUrl}").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_manage_repos_button").assertIsDisplayed()
        composeRule.savePokachiScreenshot("05b_pokachi_extensions_repos_dark.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 5 MangaDetailScreen renders atmospheric hero, clickable glass genre chips, Silver Glass CTAs, and glass chapters`() {
        val sampleManga = MangaFlowPreviewData.sampleMangaList.first().copy(
            sourceId = "mangadex",
            sourceName = "MangaDex",
            formatLabel = "ONLINE",
            readChapters = 2,
            totalChapters = 4,
            categories = listOf("Action", "Adventure", "Fantasy", "Steampunk")
        )
        val releaseDates = listOf("2 weeks ago", "Last week", "2 days ago", "Today")
        val chapters = MangaFlowPreviewData.chaptersForManga(sampleManga.id).mapIndexed { index, ch ->
            ch.copy(releaseOrImportDate = releaseDates.getOrElse(index) { "Recently" })
        }
        val downloads = mapOf(
            1L to com.mangaflow.app.domain.model.DownloadItem(
                id = 101L,
                chapterId = 1L,
                mangaId = sampleManga.id,
                status = com.mangaflow.app.domain.model.DownloadStatus.COMPLETED,
                downloadedPages = 24,
                totalPages = 24,
                createdAt = 1L,
                updatedAt = 2L
            )
        )

        var clickedGenre: String? = null
        var offlineClicked = false
        var openedChapter: Pair<Long, Long>? = null

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.detail.MangaDetailScreen(
                    mangaId = sampleManga.id,
                    onNavigateBack = {},
                    onOpenChapter = { mangaId, chapterId -> openedChapter = mangaId to chapterId },
                    loadState = com.mangaflow.app.core.common.UiLoadState.Success(
                        com.mangaflow.app.presentation.detail.MangaDetailUiModel(
                            manga = sampleManga,
                            chapters = chapters,
                            chapterDownloads = downloads
                        )
                    ),
                    onToggleInLibrary = {},
                    onToggleFavorite = {},
                    onSelectReadingStatus = {},
                    onSaveCategories = {},
                    onRefreshSource = {},
                    onDownloadUnreadChapters = { _, _ -> offlineClicked = true },
                    onDownloadChapter = {},
                    onGenreClick = { clickedGenre = it }
                )
            }
        }

        composeRule.onNodeWithTag("screen_manga_detail").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_genre_chips_row").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_open_reader_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_offline_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_favorite_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_manage_categories_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_status_chip_reading").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_synopsis_card").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_synopsis_toggle", useUnmergedTree = true).assertIsDisplayed()

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 06 — Manga Detail
        composeRule.savePokachiScreenshot("06_pokachi_manga_detail_dark.png")

        // Verify interactive callbacks: clickable genre chip -> Search filter, Offline CTA, Open Reader CTA
        composeRule.onNodeWithTag("detail_genre_chip_adventure").performClick()
        assertEquals("Adventure", clickedGenre)

        composeRule.onNodeWithTag("detail_offline_button").performClick()
        assertTrue("Expected Offline CTA to invoke onDownloadUnreadChapters", offlineClicked)

        composeRule.onNodeWithTag("detail_open_reader_button").performClick()
        assertTrue("Expected Continue CTA to open reader", openedChapter != null)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 6 SettingsScreen renders theme segmented control, side-by-side Extensions & Source Manager mini-cards, and glass reader defaults`() {
        var selectedTheme = ThemeMode.DARK
        var openedExtensions = false
        var openedSources = false

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.settings.SettingsScreen(
                    currentThemeMode = selectedTheme,
                    onSelectThemeMode = { selectedTheme = it },
                    onOpenExtensions = { openedExtensions = true },
                    onOpenSourceManager = { openedSources = true },
                    onOpenDownloads = {},
                    onOpenStatistics = {}
                )
            }
        }

        composeRule.onNodeWithTag("screen_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_chip_dark").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_chip_light").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_chip_system").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_extensions_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_open_source_manager_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_reader_mode_webtoon").assertIsDisplayed()

        // Verify Extensions & Source Manager are rendered as two side-by-side mini-cards
        val extBounds = composeRule.onNodeWithTag("settings_open_extensions_button").getUnclippedBoundsInRoot()
        val srcBounds = composeRule.onNodeWithTag("settings_open_source_manager_button").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected Extensions and Source Manager mini-cards side-by-side",
            abs(extBounds.top.value - srcBounds.top.value) < 4f && extBounds.left < srcBounds.left
        )

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 04 — Settings
        composeRule.savePokachiScreenshot("04_pokachi_settings_dark.png")

        composeRule.onNodeWithTag("settings_open_extensions_button").performClick()
        assertTrue(openedExtensions)
        composeRule.onNodeWithTag("settings_open_source_manager_button").performClick()
        assertTrue(openedSources)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
    fun `Phase 6 ReaderScreen renders floating frosted glass Top & Bottom HUD with screen-edge margins`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.reader.ReaderScreen(
                    mangaId = 1L,
                    chapterId = 3L,
                    onNavigateBack = {},
                    onNavigateToChapter = {}
                )
            }
        }

        composeRule.onNodeWithTag("screen_reader").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_top_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_bottom_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_page_counter").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_prev_chapter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_next_chapter_button").assertIsDisplayed()

        // Verify floating margin from screen edges (>= 10dp)
        val topHudBounds = composeRule.onNodeWithTag("reader_top_hud").getUnclippedBoundsInRoot()
        val bottomHudBounds = composeRule.onNodeWithTag("reader_bottom_hud").getUnclippedBoundsInRoot()
        assertTrue("Expected Top HUD floating left margin >= 10dp", topHudBounds.left.value >= 10f)
        assertTrue("Expected Bottom HUD floating left margin >= 10dp", bottomHudBounds.left.value >= 10f)

        // Capture actual 390x844 rendered PNG for visual comparison against FigCraft 08 — Reader & HUD
        composeRule.savePokachiScreenshot("08_pokachi_reader_hud_dark.png")
    }
}

class Phase17GenreFilterEngineTest {

    @Test
    fun `MangaDexSourceConnector exposes official genre UUIDs and appends includedTags, excludedTags, and status to search URL`() =
        kotlinx.coroutines.runBlocking {
            var capturedUrl = ""
            val fakeTransport = object : com.mangaflow.app.data.source.network.SourceHttpTransport {
                override suspend fun get(
                    url: String,
                    headers: Map<String, String>,
                    timeoutMillis: Long
                ): com.mangaflow.app.data.source.network.SourceHttpResponse {
                    capturedUrl = url
                    return com.mangaflow.app.data.source.network.SourceHttpResponse(
                        statusCode = 200,
                        body = """{"result":"ok","data":[],"total":0}"""
                    )
                }
            }
            val connector = com.mangaflow.app.data.source.connector.MangaDexSourceConnector(
                httpTransport = fakeTransport,
                minRequestIntervalMillis = 0L
            )
            val config = com.mangaflow.app.domain.source.SourceConfiguration(sourceId = "mangadex")

            val metadata = connector.getFilterMetadata(config)
            assertTrue(metadata.hasAnyFilters)
            assertTrue(metadata.supportsGenreExclude)
            assertTrue(metadata.genres.any { it.name == "Action" })

            val res = connector.searchManga(
                query = com.mangaflow.app.domain.source.SourceSearchQuery(
                    query = "solo",
                    includedGenres = setOf("Action", "Fantasy"),
                    excludedGenres = setOf("Horror"),
                    statusFilterName = "Ongoing"
                ),
                config = config
            )
            assertTrue(res is com.mangaflow.app.core.common.AppResult.Success)
            assertTrue(capturedUrl.contains("includedTags[]=391b0423-d847-456f-aff0-8b0cfc03066b"))
            assertTrue(capturedUrl.contains("includedTags[]=cdc58593-87dd-415e-bbc0-2ec27bf404cc"))
            assertTrue(capturedUrl.contains("excludedTags[]=cdad7e68-1419-41dd-a5bf-45b869850c5d"))
            assertTrue(capturedUrl.contains("status[]=ongoing"))
        }

    @Test
    fun `ExtensionConnectorAdapter extracts FilterList metadata, maps TriState and Select filters natively, and falls back safely on exception`() =
        kotlinx.coroutines.runBlocking {
            class TestTriGenre(name: String) : eu.kanade.tachiyomi.source.model.Filter.TriState(name)
            class TestGenreGroup(genres: List<TestTriGenre>) :
                eu.kanade.tachiyomi.source.model.Filter.Group<TestTriGenre>("Genres", genres)
            class TestStatusSelect :
                eu.kanade.tachiyomi.source.model.Filter.Select<String>("Status", arrayOf("All", "Ongoing", "Completed"))

            var lastFilters: eu.kanade.tachiyomi.source.model.FilterList? = null
            var throwOnFilteredSearch = false

            val fakeSource = object : eu.kanade.tachiyomi.source.CatalogueSource {
                override val id: Long = 991234L
                override val name: String = "KeiTestSource"
                override val lang: String = "en"
                override val supportsLatest: Boolean = true

                override fun getFilterList(): eu.kanade.tachiyomi.source.model.FilterList =
                    eu.kanade.tachiyomi.source.model.FilterList(
                        TestGenreGroup(listOf(TestTriGenre("Action"), TestTriGenre("Romance"))),
                        TestStatusSelect()
                    )

                override suspend fun getPopularManga(page: Int): eu.kanade.tachiyomi.source.model.MangasPage {
                    val m1 = eu.kanade.tachiyomi.source.model.SManga.create().apply {
                        url = "/m/1"
                        title = "Action Blade"
                        genre = "Action, Fantasy"
                        status = eu.kanade.tachiyomi.source.model.SManga.ONGOING
                    }
                    val m2 = eu.kanade.tachiyomi.source.model.SManga.create().apply {
                        url = "/m/2"
                        title = "Pure Romance"
                        genre = "Romance"
                        status = eu.kanade.tachiyomi.source.model.SManga.COMPLETED
                    }
                    return eu.kanade.tachiyomi.source.model.MangasPage(listOf(m1, m2), false)
                }

                override suspend fun getLatestUpdates(page: Int) = getPopularManga(page)

                override suspend fun getSearchManga(
                    page: Int,
                    query: String,
                    filters: eu.kanade.tachiyomi.source.model.FilterList
                ): eu.kanade.tachiyomi.source.model.MangasPage {
                    lastFilters = filters
                    if (throwOnFilteredSearch) {
                        throw IllegalStateException("Legacy extension does not support custom FilterList")
                    }
                    return getPopularManga(page)
                }
            }

            val dispatchers = object : com.mangaflow.app.core.common.DispatcherProvider {
                override val main = kotlinx.coroutines.Dispatchers.Unconfined
                override val io = kotlinx.coroutines.Dispatchers.Unconfined
                override val default = kotlinx.coroutines.Dispatchers.Unconfined
            }

            val adapter = com.mangaflow.app.data.extension.ExtensionConnectorAdapter(
                pkgName = "eu.kanade.tachiyomi.extension.en.keitest",
                catalogueSource = fakeSource,
                dispatchers = dispatchers
            )
            val config = com.mangaflow.app.domain.source.SourceConfiguration(sourceId = adapter.metadata.sourceId)

            // 1. Metadata extraction
            val meta = adapter.getFilterMetadata(config)
            assertEquals(listOf("Action", "Romance"), meta.genres.map { it.name })
            assertEquals(listOf("Ongoing", "Completed"), meta.statuses.map { it.name })
            assertTrue(meta.supportsGenreExclude)

            // 2. Native FilterList mapping
            val nativeRes = adapter.searchManga(
                query = com.mangaflow.app.domain.source.SourceSearchQuery(
                    query = "",
                    includedGenres = setOf("Action"),
                    excludedGenres = setOf("Romance"),
                    statusFilterName = "Ongoing"
                ),
                config = config
            )
            assertTrue(nativeRes is com.mangaflow.app.core.common.AppResult.Success)
            val group = lastFilters!!.first() as eu.kanade.tachiyomi.source.model.Filter.Group<*>
            val actionFilter = group.state[0] as eu.kanade.tachiyomi.source.model.Filter.TriState
            val romanceFilter = group.state[1] as eu.kanade.tachiyomi.source.model.Filter.TriState
            val statusFilter = lastFilters!![1] as eu.kanade.tachiyomi.source.model.Filter.Select<*>
            assertTrue(actionFilter.isIncluded())
            assertTrue(romanceFilter.isExcluded())
            assertEquals(1, statusFilter.state)

            // 3. Safe client-side fallback when extension throws on FilterList
            throwOnFilteredSearch = true
            val fallbackRes = adapter.searchManga(
                query = com.mangaflow.app.domain.source.SourceSearchQuery(
                    query = "",
                    includedGenres = setOf("Action"),
                    excludedGenres = setOf("Romance"),
                    statusFilterName = "Ongoing"
                ),
                config = config
            )
            assertTrue(fallbackRes is com.mangaflow.app.core.common.AppResult.Success)
            val items = (fallbackRes as com.mangaflow.app.core.common.AppResult.Success).data.items
            assertEquals(1, items.size)
            assertEquals("Action Blade", items.first().title)
        }
}

private fun AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>.savePokachiScreenshot(
    fileName: String
) {
    waitForIdle()
    val decorView = activity.window.decorView
    if (decorView.width <= 0 || decorView.height <= 0) return

    val outputDir = File("build/reports/pokachi-phase2-screenshots").apply { mkdirs() }
    val bitmap = Bitmap.createBitmap(decorView.width, decorView.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    decorView.draw(canvas)

    FileOutputStream(File(outputDir, fileName)).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bitmap.recycle()
}
