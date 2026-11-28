# Phase 7 — Search, Filter & Source Manager Checklist

**Goal:** Deliver unified local + authorized remote catalog search (`SearchViewModel` + `SearchScreen`), persistent search history (`SearchHistoryRepository`), practical query suggestions, complete source/category/status/favorites filtering and deterministic sorting (`TITLE`, `LAST_READ`, `DATE_ADDED`, `UNREAD_COUNT`, `PROGRESS_DESC`), custom category creation/deletion/assignment across `LibraryScreen` & `MangaDetailScreen`, one-tap adding of remote catalog items into the unified Room library (`Add to Library` / `In Library`), and a full `SourceManagerScreen` + `SourceManagerViewModel` reachable from `SearchScreen` and `SettingsScreen`.

---

## 1. Persistent Search History & Domain Enhancements (`versionCode = 7`, `versionName = "0.7.0"`)
- [x] `SearchHistoryRepository.kt`: Domain interface defining `observeRecentQueries(limit)`, `recordQuery(query)`, `removeQuery(query)`, and `clearHistory()`.
- [x] `FileSearchHistoryRepository.kt`: Atomic JSON file-backed implementation under `filesDir` (supporting per-container override for isolated tests), preserving trimmed, case-insensitive deduplicated queries in most-recent-first order across full restarts.
- [x] `AppContainer.kt` & `AppViewModelProvider.kt`: Wired `searchHistoryRepository`, `sourceEngine`, `categoryRepository`, and `SourceManagerViewModel` into DI and `ViewModelProvider.Factory`.
- [x] `MangaUiModels.kt`, `DatabaseProjections.kt`, `MangaDao.kt`, `ReadingProgressDao.kt`, `DatabaseMappers.kt`: Propagated `sourceId`, `sourceName` (joined from `manga_sources`), `inLibrary`, `dateAddedMillis`, and `lastReadAtMillis` cleanly without breaking Phase 1–6 callers.
- [x] `LibraryModels.kt`: Added `LibrarySortOption` (`TITLE`, `LAST_READ`, `DATE_ADDED`, `UNREAD_COUNT`, `PROGRESS_DESC`) and shared deterministic `MangaSortComparator`.

## 2. Unified Search, Filters, Sorting, Categories & Library Addition
- [x] `SearchViewModel.kt`: Instant local Room filtering PLUS debounced/submitted remote catalog search across enabled `AUTHORIZED_REMOTE` sources (`sourceEngine.searchAllEnabledSources` / `searchSource`), per-source non-fatal warnings while local results remain visible, persistent search history recording/removal/clearing, practical title/author/category suggestions, source/category/status/favorites filters, deterministic sorting, and `addRemoteMangaToLibrary` / `openRemoteMangaDetail`.
- [x] `SearchScreen.kt`: Upgraded UI with `ImeAction.Search` submit, `Recent Searches` chips (`search_history_chip_$query`, delete button, `"Clear History"`), `Suggestions` chips, Source filter chips (`search_source_filter_all`, `search_source_filter_${sourceId}`), Category filter chips (`search_category_filter_${name}`), `StatusFilterChipRow`, Sort menu (`search_sort_button`), dedicated `"Catalog Results"` section with `"Add to Library"` (`search_add_to_library_${sourceId}_${key}`) and `"In Library"` controls, and TopAppBar action `search_open_source_manager_button` while preserving full Phase 2 standalone compatibility.
- [x] `LibraryViewModel.kt` & `LibraryScreen.kt`: Added custom category creation/deletion (`LibraryCategoryManagerDialog`), horizontal category filter chips, and `MangaSortComparator` sorting.
- [x] `MangaDetailViewModel.kt`, `MangaDetailScreen.kt`, `DefaultMangaSourceEngine.kt`: Preserved `inLibrary == false` when browsing remote details (`addToLibrary = false`), added `"Add to Library"` / `"In Library"` toggle (`detail_toggle_library_button`), source label display, and custom category assignment dialog (`AssignCategoriesDialog`).

## 3. Source Manager Screen & Navigation (`SourceManagerRoute`)
- [x] `MangaFlowRoute.kt` & `MangaFlowAppState.kt`: Added `@Serializable data object SourceManagerRoute` and `navigateToSourceManager()` (hiding bottom navigation bar cleanly).
- [x] `MangaFlowNavHost.kt` & `SettingsScreen.kt`: Wired `SourceManagerRoute` reachable from both `SearchScreen` (`search_open_source_manager_button`) and `SettingsScreen` (`settings_open_source_manager_button`).
- [x] `SourceManagerViewModel.kt` & `SourceManagerScreen.kt`: Lists registered sources (`sourceEngine.observeSourceCatalogEntries()`), shows kind/language/base URL/live `SourceHealthState` badges (`AVAILABLE`, `OFFLINE`, `TIMEOUT`, `DISABLED`, `UNAUTHORIZED`, `ERROR`), enables/disables external connectors (`source_toggle_${sourceId}`), triggers single-source and refresh-all health probes (`source_check_status_${sourceId}`, `source_refresh_all_button`), and provides `"Add Authorized JSON Source"` registration dialog (`source_add_custom_button`).

## 4. Verification, Documentation & Local Commit
- [x] Created `Phase7SearchAndSourceManagerTest.kt` (`Phase7SearchAndSourceManagerUnitTest` + `Phase7SearchAndSourceManagerUiTest`, `6/6` tests passing): Verified local search (title/author/category), remote catalog search + add to unified library -> `LibraryViewModel` -> `MangaDetailViewModel`, source & category filtering, custom category CRUD, all sort modes, persistent search history across restarts, disabled-source exclusion, and `SearchScreen -> SourceManagerScreen` UI flow.
- [x] Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain` (`54/54` tests passed, `0` lint issues, debug APK built).
- [x] Updated `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `DEVELOPMENT_LOG.md`, and created `phase7_checklist.md`.
- [x] Created local Git commit `feat: implement search and source manager` without pushing remotely.
