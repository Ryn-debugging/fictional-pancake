# MangaFlow — Development Log

## Phase 0 — Environment Inspection (2026-11-27)

### Summary
- Inspected specification files (`PRD.md`, `PLAN.md`, `MASTER_PROMPT.md`) and workspace repository `/home/antigravity/Ryn-debugging/fictional-pancake`.
- Verified OpenJDK `21.0.13.0.3`, Gradle `8.8`, Android SDK `34`/`35`/`36`, Build-Tools `35.0.0`, and established Robolectric `4.14.1` + Compose UI Test as the headless JVM verification harness.

---

## Phase 1 — Project Foundation (2026-11-27)

### Summary
- Initialized `:app` (`com.mangaflow.app`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) with Gradle `8.8`, AGP `8.5.2`, Kotlin `2.0.21`, constructor DI (`AppContainer`), `MangaFlowTheme`, and type-safe Navigation Compose (`7/7` tests passed, `0` lint issues, commit `38c15b3`).

---

## Phase 2 — UI Foundation (2026-11-27)

### Summary
- Implemented reusable Material 3 design system components and upgraded all 7 screens (`Home`, `Library`, `Search`, `History`, `MangaDetail`, `Reader`, `Settings`) with Loading, Empty, Populated, and Error states (`19/19` tests passed, 9 Skia rendered screenshots verified, `0` lint issues, commit `7a48b0a`).

---

## Phase 3 — Database (2026-11-27)

### Implementation Details
1. **Room `2.6.1` + KSP `2.0.21-1.0.28` & Schema Export:**
   - Added `com.google.devtools.ksp` (`2.0.21-1.0.28`) and `androidx.room` (`2.6.1`) plugins and libraries.
   - Configured `room { schemaDirectory("$projectDir/schemas") }`, exporting `app/schemas/com.mangaflow.app.data.local.database.MangaFlowDatabase/2.json`.
2. **All 7 Multi-Source Room Entities (`data/local/database/entity/`):**
   - `MangaSourceEntity` (`manga_sources`), pre-seeded synchronously with `'LOCAL'` via `MangaFlowDatabase.SeedLocalSourceCallback`.
   - `MangaEntity` (`manga`) with surrogate `id: Long`, `UNIQUE(source_id, source_manga_key)`, `ON DELETE RESTRICT` FK to `manga_sources`, and library filter/sort indexes.
   - `ChapterEntity` (`chapters`) with `UNIQUE(manga_id, source_chapter_key)`, fractional `chapter_number: Double`, and `ON DELETE CASCADE` FK to `manga`.
   - `ReadingProgressEntity` (`reading_progress`) with `UNIQUE(chapter_id)`, `current_page`, `total_pages`, `scroll_offset`, `is_completed`, `last_read_at`, and `ON DELETE CASCADE` FKs.
   - `CategoryEntity` (`categories`) and `MangaCategoryCrossRef` (`manga_categories` junction table).
   - `DownloadEntity` (`downloads`) with `UNIQUE(chapter_id)` and `DownloadStatus` transitions preparing for future offline downloads of authorized remote content.
3. **DAOs, Safe Non-Destructive Upserts & Explicit Migrations:**
   - Implemented `MangaSourceDao`, `MangaDao`, `ChapterDao`, `ReadingProgressDao`, `CategoryDao`, and `DownloadDao` using transactional lookup-and-update (`upsertBySourceKey`) so surrogate IDs and child progress/chapters are never cascade-deleted on metadata updates.
   - Implemented `DatabaseMigrations.MIGRATION_1_2` upgrading `v1` (6 core library tables) -> `v2` (adding `downloads` table and indexes) without `fallbackToDestructiveMigration()`.
4. **Repositories, `AppContainer` & ViewModel Integration:**
   - Implemented pure mappers (`DatabaseMappers.kt`) and all 6 `Room*Repository` classes wired lazily into `DefaultAppContainer`.
   - Implemented and wired `HomeViewModel`, `LibraryViewModel`, `SearchViewModel`, `HistoryViewModel`, `MangaDetailViewModel`, and `ReaderViewModel` in `AppViewModelProvider.Factory` and `MangaFlowNavHost.kt` without breaking Phase 1 or Phase 2 UI behaviors.

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, `17 MB`, `versionCode = 3`, `versionName = "0.3.0"`).
- **Unit, Room SQLite, Migration & Compose UI Tests (`:app:testDebugUnitTest`):** **28 / 28 passed** (`0` failures, `0` errors, `0` skipped):
  - `MangaFlowDatabaseTest` (`6 / 6` passed): Verified automatic `LOCAL` source seeding & `ON DELETE RESTRICT` protection, source-scoped `(source_id, source_manga_key)` uniqueness across distinct sources & non-destructive same-source upserts, fractional chapter CRUD & `ON DELETE CASCADE`, reading progress completion & chronological history ordering, category junction filtering & unlinking, and download queue state transitions.
  - `DatabasePersistenceAndMigrationTest` (`2 / 2` passed): Verified file-backed SQLite survival across full `close()` and reopen, plus genuine `v1 -> v2` SQLite upgrade via `DatabaseMigrations.MIGRATION_1_2` passing Room's strict `onValidateSchema` check with 100% data retention.
  - `Phase3ViewModelIntegrationTest` (`1 / 1` passed): Verified `DefaultAppContainer` + reactive ViewModel persistence flows (`Home`, `Library`, `Detail`, `Reader`, `History`).
  - Phase 1 & Phase 2 Regression Suites (`19 / 19` passed): `MainViewModelTest` (`3/3`), `MangaFlowActivityLaunchTest` (`4/4`), `MangaFlowSecondaryRoutesTest` (`1/1`), `Phase2UiFoundationTest` (`11/11`).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 4 — Local Import (2026-11-27)

### Implementation Details
1. **Android SAF & Image Dependencies (`versionName = "0.4.0"`, `versionCode = 4`):**
   - Added `androidx.documentfile:documentfile:1.0.1` and `io.coil-kt:coil-compose:2.7.0`.
   - Configured `MangaFlowApplication` as Coil `ImageLoaderFactory` with memory/disk budget limits and custom `CbzPageFetcher.Factory` for streaming individual `.cbz` zip entries directly into Compose without unpacking archives to disk.
2. **Binary Validation, Natural Sorting & Metadata Parsing:**
   - Implemented `NaturalOrderComparator` for alphanumeric ordering of chapters and pages (`page_1`, `page_2`, `page_10`).
   - Implemented `FileFormatValidator` verifying extensions (`.cbz`, `.jpg`, `.jpeg`, `.png`, `.webp`), filtering OS junk files (`__MACOSX`, `.DS_Store`, `Thumbs.db`), and inspecting binary magic-byte signatures (`PK\x03\x04`, `FF D8 FF`, `89 50 4E 47`, `RIFF....WEBP`).
   - Implemented `ComicInfoMetadataParser` (hardened XML parser for `ComicInfo.xml` + filename series/chapter inference) and `CbzArchiveInspector` (streaming `.cbz` entry inspector guarding against zip-slip, empty archives, and truncated/corrupted streams).
   - Implemented `ThumbnailGenerator` using two-pass `BitmapFactory.Options` (`inJustDecodeBounds` + `inSampleSize`) to write cached WebP cover thumbnails into `filesDir/thumbnails/`.
3. **SAF Import Repository & End-to-End UI Integration:**
   - Implemented `SafDocumentScanner` (handling persistable SAF read permissions via `takePersistableUriPermission` alongside `DocumentFile` and `file://` nodes) and `SafLocalImportRepository` persisting imported `.cbz` files, standalone/batch images, flat image folders, and multi-chapter series folders into Room (`Manga`, `Chapter`, `Category` under `LOCAL` source).
   - Implemented `LocalChapterPageLoader` and connected `LibraryViewModel`, `LibraryScreen` (Import FAB, SAF picker dialog for `OpenMultipleDocuments` & `OpenDocumentTree`, progress/summary/error banners), `MangaCoverArt`, `ReaderViewModel`, and `ReaderScreen` so imported manga display real cover thumbnails and render actual chapter pages with saved reading progress.

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, `18 MB`, `versionCode = 4`, `versionName = "0.4.0"`).
- **Unit, Integration, Room SQLite & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **36 / 36 passed** (`0` failures, `0` errors, `0` skipped):
  - `FileFormatAndMetadataUnitTest` (`3 / 3` passed): Natural alphanumeric sorting, binary magic-byte sniffing vs disguised/empty/unsupported headers, and `ComicInfo.xml` + malformed XML fallback + filename inference.
  - `LocalImportIntegrationTest` (`4 / 4` passed): Real `.cbz` import with `ComicInfo.xml` + WebP thumbnail + `CbzPageFetcher` streaming, multi-chapter `.jpg`/`.png`/`.webp` folder import, standalone `.jpg` import, and safe resilience against corrupted `.cbz`, empty `.cbz`, disguised `.png`, and unsupported `.pdf` files.
  - `Phase4EndToEndUiTest` (`1 / 1` passed): Full Robolectric + Compose UI flow importing a local `.cbz`, verifying display in `LibraryScreen` and import dialog controls, opening `MangaDetailScreen`, rendering pages in `ReaderScreen`, advancing to page 2, and confirming reading progress saved in Room.
  - Phase 1, Phase 2 & Phase 3 Regression Suites (`28 / 28` passed): `MangaFlowDatabaseTest` (`6/6`), `DatabasePersistenceAndMigrationTest` (`2/2`), `Phase3ViewModelIntegrationTest` (`1/1`), `Phase2UiFoundationTest` (`11/11`), `MangaFlowActivityLaunchTest` (`4/4`), `MangaFlowSecondaryRoutesTest` (`1/1`), `MainViewModelTest` (`3/3`).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 5 — Reader Engine & Phase 4 ZIP Completion (2026-11-27)

### Implementation Details
1. **`.zip` Archive Support & Restart Persistence Completion:**
   - Updated `FileFormatValidator` (`isArchiveName`, `classifyByExtension`, `mimeTypeForFilename`), `ComicInfoMetadataParser`, `CbzArchiveInspector`, `SafLocalImportRepository`, and `LibraryScreen` so `.zip` archives import identically to `.cbz` across document pickers and folder trees with `"ZIP"` `formatLabel`.
   - Extended `FileFormatAndMetadataUnitTest` and `LocalImportIntegrationTest` to verify `.zip` import + `CbzPageFetcher` streaming and full file-backed Room restart survival (`close()` -> fresh `MangaFlowDatabase` + `DefaultAppContainer`).
2. **Reader Session State, Chapter Navigation & Auto-Status Promotion (`versionName = "0.5.0"`, `versionCode = 5`):**
   - Added `ReaderScaleType` (`FIT_SCREEN`, `FIT_WIDTH`) to `ReaderPreferences` and extended `ReaderSessionModel` (`initialScrollOffset`, `previousChapterId`, `nextChapterId`, `chapterNumberLabel`).
   - Updated `ReaderViewModel` to resolve sorted adjacent chapter IDs, expose `toggleScaleType()`, persist `scrollOffset` with `recordPageProgress`, and auto-promote `ReadingStatus.PLAN_TO_READ` to `ReadingStatus.READING`.
   - Added `replaceCurrent: Boolean = false` on `MangaFlowAppState.navigateToReader` and wired `scrollOffset` + `onNavigateToChapter` inside `MangaFlowNavHost`.
3. **Reader Engine Viewport, Gestures, Scaling & Resilience (`ReaderScreen`, `CbzPageFetcher`, `MangaFlowApplication`):**
   - Enhanced `VERTICAL_SCROLL` `LazyColumn` to restore `initialFirstVisibleItemScrollOffset` and emit live `firstVisibleItemScrollOffset` updates back to Room.
   - Replaced static single/spread containers with `HorizontalPager` supporting RTL (`reverseLayout`) / LTR direction toggling, bidirectional slider & button sync, and left/center/right tap zones.
   - Implemented pinch-to-zoom (`1f..4f`), pan clamping, double-tap zoom (`1f` <-> `2.25f`) with a floating `reader_reset_zoom_button`, `Fit screen` / `Fit width` toggle (`reader_scale_toggle_button`), immersive fullscreen mode (`reader_fullscreen_button` via `WindowCompat.getInsetsController`), and `Prev Ch` / `Next Ch` controls.
   - Registered `DirectPageUriMapper` alongside `CbzPageFetcher.Factory`, added bounded `(1080, 1600)` `Precision.INEXACT` adjacent-page preloading, and updated `ReaderPageSheet` to use `SubcomposeAsyncImage` with loading indicator, error card (`reader_page_error_$pageNumber`), and retry button (`reader_page_retry_$pageNumber`).

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, `17.8 MB` / `18,625,265` bytes, `versionCode = 5`, `versionName = "0.5.0"`).
- **Unit, Integration, Room SQLite & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **42 / 42 passed** (`0` failures, `0` errors, `0` skipped):
  - `LocalImportIntegrationTest` (`6 / 6` passed): Added valid `.zip` archive import + `CbzPageFetcher` streaming test and file-backed Room restart persistence test alongside all Phase 4 import tests.
  - `Phase5ReaderEngineTest` (`3 / 3` passed): Verified vertical scroll & `HorizontalPager` navigation, RTL/LTR direction toggle, `Fit screen` / `Fit width` scale toggle, double-tap zoom + reset, fullscreen HUD toggle, exact `currentPage` & `scrollOffset` resume after simulated restart, and `Prev Ch` / `Next Ch` chapter switching.
  - `Phase5ReaderErrorStateTest` (`1 / 1` passed): Verified missing-image URI error card (`reader_page_error_1`) and retry button (`reader_page_retry_1`) render safely without crashing.
  - Phase 1–4 Regression Suites (`32 / 32` passed): `FileFormatAndMetadataUnitTest` (`3/3`), `Phase4EndToEndUiTest` (`1/1`), `MangaFlowDatabaseTest` (`6/6`), `DatabasePersistenceAndMigrationTest` (`2/2`), `Phase3ViewModelIntegrationTest` (`1/1`), `Phase2UiFoundationTest` (`11/11`), `MangaFlowActivityLaunchTest` (`4/4`), `MangaFlowSecondaryRoutesTest` (`1/1`), `MainViewModelTest` (`3/3`).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 6 — Source Engine & Connectors (2026-11-27)

### Implementation Details
1. **Domain Source Layer (`domain/source/`, `versionCode = 6`, `versionName = "0.6.0"`):**
   - Defined pure domain contracts (`SourceMetadata`, `SourceMangaIdentity`, `SourceConfiguration`, `SourceHealthState`, `SourceAvailabilityStatus`, `SourceError` + `SourceErrorException`, `SourceSearchQuery`, `CatalogMangaSummary`, `CatalogMangaDetails`, `CatalogChapter`, `CatalogPage`, `CatalogSearchPage`, `SourceCatalogEntry`, `CachedSourceManga`, `SourceSearchOutcome`), `MangaSourceConnector`, and `MangaSourceEngine`, completely isolated from Room entities and wire JSON DTOs.
   - Propagated `sourceId`, `sourceMangaKey`, and `sourceChapterKey` through `MangaItem` / `ChapterItem` and added source-scoped DAO/repository lookups (`getMangaBySource`, `getMangaBySourceKey`, `getChapterBySourceKey`).
2. **Data Source Layer (`data/source/`):**
   - Implemented `@Serializable` JSON DTOs (`JsonCatalogDtos.kt`) and strict payload validation (`SourceDtoMappers.kt`) returning `SourceError.InvalidPayload` on malformed or incomplete payloads.
   - Implemented `SourceHttpTransport` and `UrlConnectionSourceHttpTransport` (`HttpURLConnection`, explicit `connectTimeout`/`readTimeout`, `withTimeout`) mapping timeouts, network errors, `401/403`, `404`, and `4xx/5xx` statuses into typed `SourceError`s.
   - Implemented `LocalMangaSourceConnector` (wrapping local Room repositories + `LocalChapterPageLoader`) and `AuthorizedJsonSourceConnector` (strictly for explicitly permitted JSON catalog APIs, with zero web/HTML scraping or access-control circumvention).
   - Implemented `DefaultMangaSourceEngine` with thread-safe connector registration, permanent built-in `LOCAL` protection, per-source `SourceConfiguration` & availability tracking, Room `manga_sources` sync, disabled-source guard, and non-destructive multi-source Room caching.
3. **DI & Reader Integration (`AppContainer`, `AppViewModelProvider`, `LocalChapterPageLoader`, `ReaderViewModel`, `AndroidManifest.xml`):**
   - Added `android.permission.INTERNET` to `AndroidManifest.xml`, exposed `sourceHttpTransport` and `sourceEngine` on `AppContainer`, and updated `LocalChapterPageLoader` & `ReaderViewModel` to resolve `ChapterSourceFormat.REMOTE` pages into `ReaderPageSource.DirectUri` via `MangaSourceEngine`.

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, `versionCode = 6`, `versionName = "0.6.0"`).
- **Unit, Integration, Room SQLite & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **48 / 48 passed** (`0` failures, `0` errors, `0` skipped):
  - `Phase6SourceEngineTest` (`6 / 6` passed): Verified `LOCAL` + multi-connector registration/unregistration synced with Room, full authorized remote search/details/chapters/Room-cache/`ReaderViewModel` page flow, `LOCAL` connector search/streaming, timeout/network/`401`/`503`/disabled `SourceError` handling, malformed/incomplete JSON `InvalidPayload` resilience, and full multi-source isolation across `LOCAL`, `OPEN_COMICS_EN`, and `OPEN_COMICS_ID` sharing identical `sourceMangaKey = "manga-001"`.
  - Phase 1–5 Regression Suites (`42 / 42` passed): `LocalImportIntegrationTest` (`6/6`), `Phase5ReaderEngineTest` (`3/3`), `Phase5ReaderErrorStateTest` (`1/1`), `FileFormatAndMetadataUnitTest` (`3/3`), `Phase4EndToEndUiTest` (`1/1`), `MangaFlowDatabaseTest` (`6/6`), `DatabasePersistenceAndMigrationTest` (`2/2`), `Phase3ViewModelIntegrationTest` (`1/1`), `Phase2UiFoundationTest` (`11/11`), `MangaFlowActivityLaunchTest` (`4/4`), `MangaFlowSecondaryRoutesTest` (`1/1`), `MainViewModelTest` (`3/3`).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 7 — Search, Filter & Source Manager (2026-11-28)

### Implementation Details
1. **Persistent Search History & Domain Extensions (`versionCode = 7`, `versionName = "0.7.0"`):**
   - Defined `SearchHistoryRepository` and implemented `FileSearchHistoryRepository` (atomic JSON file storage under `filesDir` with case-insensitive deduplication and most-recent-first ordering), wired into `DefaultAppContainer`.
   - Extended `MangaItem` and Room projections (`DatabaseProjections.kt`, `MangaDao.kt`, `ReadingProgressDao.kt`, `DatabaseMappers.kt`) with `sourceName` (resolved from `manga_sources`), `inLibrary`, `dateAddedMillis`, and `lastReadAtMillis`.
   - Updated `LibrarySortOption` (`TITLE`, `LAST_READ`, `DATE_ADDED`, `UNREAD_COUNT`, `PROGRESS_DESC`) with shared deterministic `MangaSortComparator`.
2. **Unified Search, Suggestions, Categories & Library Addition (`SearchViewModel`, `SearchScreen`, `LibraryScreen`, `MangaDetailScreen`):**
   - Upgraded `SearchViewModel` and `SearchScreen` to run instant local Room filtering alongside debounced/submitted multi-source `AUTHORIZED_REMOTE` catalog search, non-fatal per-source warning banners, `Recent Searches` chips + `"Clear History"`, practical title/author/category suggestions, Source & Category & Status & Favorites filter chips, Sort menu, and `"Add to Library"` / `"In Library"` actions.
   - Updated `DefaultMangaSourceEngine.fetchAndCacheMangaDetails` to honor `addToLibrary = false` for non-library preview inspections and added `"Add to Library"` / `"In Library"` toggle + custom category assignment in `MangaDetailScreen` / `MangaDetailViewModel`, plus custom category management & filtering in `LibraryScreen` / `LibraryViewModel`.
3. **Source Manager & Navigation (`SourceManagerScreen`, `SourceManagerViewModel`, `SourceManagerRoute`):**
   - Added `@Serializable data object SourceManagerRoute` in `MangaFlowRoute`, `MangaFlowAppState.navigateToSourceManager()`, and entry points in `SearchScreen` (`search_open_source_manager_button`) and `SettingsScreen` (`settings_open_source_manager_button`).
   - Implemented `SourceManagerScreen` displaying registered sources, enable/disable switches, live health status badges (`AVAILABLE`, `OFFLINE`, `TIMEOUT`, `DISABLED`, `UNAUTHORIZED`, `ERROR`), `"Check Status"` / `"Refresh All"` actions, and an `"Add Authorized JSON Source"` registration dialog.

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`app/build/outputs/apk/debug/app-debug.apk`, `19 MB`, `versionCode = 7`, `versionName = "0.7.0"`).
- **Unit, Integration, Room SQLite & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **54 / 54 passed** (`0` failures, `0` errors, `0` skipped):
  - `Phase7SearchAndSourceManagerUnitTest` (`5 / 5` passed): Verified local search (title/author/category), remote catalog search & add to unified library (`LibraryViewModel` + `MangaDetailViewModel`), source & category filtering + category creation/assignment + deterministic sort options (`TITLE`, `DATE_ADDED`, `LAST_READ`, `UNREAD_COUNT`), persistent search history across restarts, and disabled-source exclusion.
  - `Phase7SearchAndSourceManagerUiTest` (`1 / 1` passed): Verified Robolectric Compose end-to-end flow searching remote catalog, adding to unified library, verifying persisted search history chip, navigating from `SearchScreen` to `SourceManagerScreen`, checking source availability (`AVAILABLE`), toggling source switch (`DISABLED`), and confirming added manga in `LibraryScreen`.
  - Phase 1–6 Regression Suites (`48 / 48` passed): `Phase6SourceEngineTest` (`6/6`), `LocalImportIntegrationTest` (`6/6`), `Phase5ReaderEngineTest` (`3/3`), `Phase5ReaderErrorStateTest` (`1/1`), `FileFormatAndMetadataUnitTest` (`3/3`), `Phase4EndToEndUiTest` (`1/1`), `MangaFlowDatabaseTest` (`6/6`), `DatabasePersistenceAndMigrationTest` (`2/2`), `Phase3ViewModelIntegrationTest` (`1/1`), `Phase2UiFoundationTest` (`11/11`), `MangaFlowActivityLaunchTest` (`4/4`), `MangaFlowSecondaryRoutesTest` (`1/1`), `MainViewModelTest` (`3/3`).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 8 — Download, Backup & Statistics (2026-11-28)

### Implementation Details
1. **Offline Chapter Downloads, Storage Management & Offline Reader (`versionCode = 8`, `versionName = "0.8.0"`):**
   - Extended `SourceHttpTransport` (`UrlConnectionSourceHttpTransport`) with `getBytes(url, headers, timeoutMillis)` supporting `http://`, `https://`, and local `file://` URIs.
   - Created `OfflineDownloadManager` contract and `DefaultOfflineDownloadManager` storing chapter pages under `filesDir/downloads/manga_${mangaId}/chapter_${chapterId}/page_0001.<ext>` with duplicate download prevention across `QUEUED`/`DOWNLOADING`/`COMPLETED`, Room progress updates (`QUEUED -> DOWNLOADING -> COMPLETED`/`FAILED`), page-preserving `pauseDownload`/`resumeDownload`, partial-directory `cancelDownload` cleanup, `retryDownload`, `deleteDownloadedChapter`, and `StorageUsageSummary` + `clearThumbnailCache()` / `deleteAllDownloads()`.
   - Updated `LocalChapterPageLoader` and `ReaderViewModel` to check `DownloadRepository.getDownloadForChapter(chapterId)` before remote `MangaSourceEngine` calls so downloaded chapters open and stream locally even when offline.
   - Added per-chapter download state/progress and action buttons (`detail_chapter_download_${chapter.id}`) in `MangaDetailScreen` / `MangaDetailViewModel`, plus `DownloadsScreen` (`DownloadsRoute`) and `DownloadsViewModel`.
2. **Persistent Preferences & Non-Destructive Backup/Restore (`data/backup/`, `domain/backup/`):**
   - Implemented `PersistentUserPreferencesRepository` (atomic `filesDir/user_preferences.json`) for `ThemeMode` and `ReaderPreferences` wired into `DefaultAppContainer` and `MainViewModel`, preserving `InMemoryThemePreferencesRepository` for unit tests.
   - Implemented `BackupRestoreRepository` (`DefaultBackupRestoreRepository`) serializing `MangaFlowBackupPayload` (`schemaVersion = 1`, `appName = "MangaFlow"`), rejecting malformed JSON or incompatible `schemaVersion` before mutating Room, and merging sources, categories, manga, chapters, `(sourceId, sourceMangaKey, sourceChapterKey)` reading progress, search history, and preferences via transactional `NON_DESTRUCTIVE_MERGE`.
   - Added Storage Management and Backup & Restore cards (SAF `CreateDocument`/`OpenDocument` + preview confirmation dialog) in `SettingsScreen` / `SettingsViewModel`.
3. **Reading & Collection Statistics (`StatisticsModels`, `StatisticsViewModel`, `StatisticsScreen`, `HomeScreen`):**
   - Added `StatisticsViewModel` computing real-time library totals, chapters completed, pages read, completion %, `ReadingStatus` breakdown, favorites count, source breakdown, 7-day reading activity (`recent7DaysChaptersRead`, `recent7DaysPagesRead`, daily buckets, recent history), and offline download metrics.
   - Enhanced `HomeScreen` / `HomeViewModel` with the Activity & Offline summary card (`home_open_statistics_button`) and created `StatisticsScreen` (`StatisticsRoute`).

### Build, Test & Lint Verification Results
Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain`:
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` (`versionCode = 8`, `versionName = "0.8.0"`).
- **Unit, Integration, Room SQLite & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **62 / 62 passed** (`0` failures, `0` errors, `0` skipped):
  - `Phase8DownloadsBackupStatsUnitTest` (`7 / 7` passed): Verified download persistence across DB/manager re-instantiation + pause/resume without re-downloading saved pages + cancel cleanup, failed download error tracking + retry recovery, duplicate download prevention, offline `ReaderViewModel` playback when network throws `IOException`, full `NON_DESTRUCTIVE_MERGE` backup export/import across DBs, malformed/incompatible `schemaVersion = 99` rejection without Room mutation, and `StatisticsViewModel` metric calculations.
  - `Phase8UiNavigationAndScreensTest` (`1 / 1` passed): Verified Robolectric Compose UI navigation across `HomeScreen -> StatisticsScreen`, `LibraryScreen -> MangaDetailScreen` offline chapter download (`detail_chapter_download_${chapterId}` -> `Saved offline`), and `SettingsScreen` Backup/Storage cards -> `DownloadsScreen`.
  - Phase 1–7 Regression Suites (`54 / 54` passed).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phase 9 — Final Testing & Release APK (2026-11-28)

### Implementation & Audit Details
1. **16-Point Full Application Audit & Hardening (`versionName = "1.0.0"`, `versionCode = 100`):**
   - Audited architecture layers, `MangaFlowDatabase` v2 + `MIGRATION_1_2`, repositories, all 11 ViewModels, type-safe navigation, SAF local import (`.cbz`/`.zip`/images/folders), Reader Engine, modular Source Engine, Unified Search & Source Manager, Offline Downloads, Non-Destructive Backup/Restore, memory bounds, permissions, and UI consistency.
   - Updated `PersistentUserPreferencesRepository` for immediate synchronous `StateFlow` updates followed by mutex-serialized disk persistence.
   - Excluded `downloads/` alongside `thumbnails/` in `backup_rules.xml` and `data_extraction_rules.xml`.
   - Configured `versionCode = 100`, `versionName = "1.0.0"`, optional `MANGAFLOW_KEYSTORE_*` release signing in `app/build.gradle.kts`, and hardened `app/proguard-rules.pro` for Room, Kotlinx Serialization, and Coil.
2. **Final QA & Scale Verification (`Phase9FinalQaAuditTest.kt`):**
   - Added `Phase9FinalQaAuditUnitTest` (`2/2` passed: 120-manga / 360-chapter scale + statistics + full backup/restore round-trip, and cold restart survival across Room + preferences + search history + `.zip` import + reading progress).
   - Added `Phase9ResponsiveViewportUiTest` (`2/2` passed: `360x640` compact phone and `840x600` landscape tablet viewports).
   - Prepared `FINAL_TEST_REPORT.md`, `RELEASE_NOTES.md`, and `phase9_checklist.md`.

### Final Clean Build, APK Badging, Test & Lint Verification
Executed sequentially from a clean workspace (`./gradlew clean && ./gradlew assembleDebug && ./gradlew testDebugUnitTest && ./gradlew lintDebug && ./gradlew assembleRelease`):
- **Clean (`:app:clean`):** `BUILD SUCCESSFUL`
- **Debug APK (`:app:assembleDebug`):** `BUILD SUCCESSFUL` — `app/build/outputs/apk/debug/app-debug.apk` (`19,091,766` bytes / `19 MB`), verified via `aapt2 dump badging`: `package: name='com.mangaflow.app' versionCode='100' versionName='1.0.0' minSdkVersion='26' targetSdkVersion='35' compileSdkVersion='35'`.
- **Release APK (`:app:assembleRelease` with R8 Minification & Resource Shrinking):** `BUILD SUCCESSFUL` — `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,036,445` bytes / `2.0 MB`), verified via `aapt2 dump badging`: `package: name='com.mangaflow.app' versionCode='100' versionName='1.0.0' minSdkVersion='26' targetSdkVersion='35' compileSdkVersion='35'`.
- **Unit, Room SQLite, Scale & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** **66 / 66 passed** (`0` failures, `0` errors, `0` skipped across 19 test suites).
- **Android Lint (`:app:lintDebug`):** `No issues found.` (`0` errors, `0` warnings).

---

## Phases 10–15 — Security Hardening, Background Sync, Reader Enhancements & Web Connectors

- **Database Schema Evolution (`MangaFlowDatabase` v3 → v5):** Added explicit migrations `MIGRATION_2_3`, `MIGRATION_3_4`, and `MIGRATION_4_5` (with exported `3.json`–`5.json` schemas) introducing `watched_folders`, `downloads.attempt_count`, and per-source connector/security/cookie columns on `manga_sources` (`connector_type`, `allow_local_cleartext_http`, `timeout_millis`, `max_page_size`, `is_archived`, `connector_config_json`, `use_webview_cookies`).
- **Security & Persistence Hardening (Phases 10–11):** Added `UrlSecurityPolicy` origin/HTTPS checks, AES-GCM `SourceCredentialStore`, `InAppBrowserScreen`, and durable Room persistence for source connectors and archive flags (`Phase10SecurityHardeningTest`, `Phase11SourcePersistenceTest`).
- **Background Downloads & Reader Enhancements (Phases 12–13):** Implemented `ChapterDownloadWorker` with notification permission gating, O(1) `CbzRandomAccess`, brightness dimmer, volume-key page turns, and cover spread offset (`Phase12BackgroundDownloadTest`, `Phase13ReaderEnhancementTest`).
- **Library Power Tools & Multi-Connector Sync (Phases 14–15):** Added multi-select library batch actions, chapter filtering/history cleanup, `LibraryUpdateWorker`, and connector implementations (`MangaDexSourceConnector`, `OpdsCatalogSourceConnector`, `CustomJsonMappingConnector`, `HtmlSelectorSourceConnector`).

---

## v1.2.0 — Post-Phase-15 Hardening, Bugfixes & Legal Compliance (2026-12-02)

Resolved all 16 audit items across Source Management (Part A), Webtoon & Reader Engine (Part B), and Sync/Browser/Release/Legal (Part C), and bumped APK version to `1.2.0` (`versionCode = 120`):

- **Part A (Items 1–5 — Source Manager & Local LAN HTTP):**
  - Reset connector preset JSON, `sourceId`, `baseUrl`, and `useWebViewCookies` cleanly when switching connector type chips in `SourceManagerScreen`.
  - Replaced silent `fromJsonOrDefault()` fallbacks with explicit JSON/selector validation errors before saving or testing connectors.
  - Prevented duplicate `sourceId` overwrites, awaited async persistence cleanly via `SaveSourceState`, wrapped credential read/write operations in `runCatching`, synchronized `connectorConfigJson`/`useWebViewCookies` across engine/catalog flows, and enabled opt-in LAN HTTP (`192.168.x.x`) with controlled same-origin auth/cookies (`network_security_config.xml`, `UrlSecurityPolicy`).
- **Part B (Items 6–11 — Webtoon Reader, Streaming Images & Parsing):**
  - Expanded webtoon aspect ratio bounds (`0.02f..10f`) and cached `pageAspectRatios` per session; bounded decode dimensions (`<= 4096 px`, `ORIGINAL` `2048x4096`) with `allowHardware(false)` for tall strips.
  - Streamed remote images incrementally (`RemoteSourceImageFetcher` + `SourceHttpTransport.downloadToStream`) and propagated `Referer` to related CDN subdomains (`isSameSiteOrRelatedHost`) without credential leaks.
  - Kept vertical scroll flowing across zoomed panels (`dispatchRawDelta`), throttled & deduplicated scroll progress persistence, avoided dummy-page flash via `UiLoadState.Loading`, added `data-lazy-src|data-original|data-url` HTML lazy-load attrs with strict CSS selector reporting, eliminated HTTP `200` anti-bot false positives, and mapped HTTP `429` + `Retry-After` to `SourceError.RateLimited`.
- **Part C (Items 12–16 — Worker, WebView, Release `1.2.0` & Legal):**
  - Attached honest `User-Agent: MangaFlow/1.2.0 (Android)` in `SourceHttpTransport`; updated `LibraryUpdateWorker` to skip archived/disabled/unregistered sources before its `30`-item cap, pause `500 ms` between remote items, apply a per-source circuit breaker on `Unauthorized`/`AccessBlocked`/`RateLimited`, surface `ACTION_REQUIRED_NOTIFICATION_ID` warnings, and emit structured output data.
  - Disabled third-party cookies in `InAppBrowserScreen` and hid the bottom navigation bar on `InAppBrowserRoute`.
  - Corrected release documentation (`assembleRelease` vs local-only `releaseLocal`, accurate `ProfileInstaller` scope), added `LICENSE` (Apache-2.0), `PRIVACY_POLICY.md`, and `DISCLAIMER.md`, updated `strings.xml` (`settings_about_body`), and updated docs (`README.md`, `RELEASE_NOTES.md`, `ARCHITECTURE.md`, `FINAL_TEST_REPORT.md`, `CHANGELOG.md`, `DEVELOPMENT_LOG.md`) to `1.2.0` (`versionCode = 120`).
