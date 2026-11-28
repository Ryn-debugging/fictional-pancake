# MangaFlow — Architecture Documentation

## 1. Layered Architecture Overview

MangaFlow enforces a clean, unidirectional **MVVM + Repository** architecture divided into four package layers under `com.mangaflow.app`:

1. **`presentation/`** — Stateless Jetpack Compose screens, type-safe navigation (`MangaFlowNavHost`, `MangaFlowAppState`), and constructor-injected `ViewModel`s (`MainViewModel`, `HomeViewModel`, `LibraryViewModel`, `SearchViewModel`, `HistoryViewModel`, `MangaDetailViewModel`, `ReaderViewModel`, `SourceManagerViewModel`, `DownloadsViewModel`, `StatisticsViewModel`, `SettingsViewModel`) exposing immutable `StateFlow` state.
2. **`domain/`** — Pure Kotlin domain models (`MangaSource`, `MangaItem`, `ChapterItem`, `ReadingHistoryItem`, `Category`, `DownloadItem`, `ReadingProgressRecord`, `CollectionStats`, `ImportSummary`, `ReaderPageSource`, `LibrarySortOption`, `MangaSortComparator`, `ReadingStatisticsSummary`, `SourceLibraryCount`, `DailyReadingBucket`), backup contracts (`domain/backup/`: `MangaFlowBackupPayload`, `BackupMergeStrategy`, `BackupPreview`, `BackupSummary`, `RestoreSummary`, `BackupRestoreRepository`), source domain contracts (`domain/source/`), and repository interfaces (`MangaSourceRepository`, `MangaRepository`, `ChapterRepository`, `ReadingProgressRepository`, `CategoryRepository`, `DownloadRepository`, `OfflineDownloadManager`, `SearchHistoryRepository`, `LocalImportRepository`, `ThemePreferencesRepository`). Completely free of Room, wire DTOs, or Android UI annotations.
3. **`data/`** — Concrete offline-first Room `2.6.1` database (`MangaFlowDatabase`), 7 entities, SQL aggregate projections (`DatabaseProjections.kt`), 6 DAOs, explicit non-destructive `DatabaseMigrations`, pure Entity-to-Domain/UI mappers (`DatabaseMappers.kt`), Room-backed repository implementations, persistent `FileSearchHistoryRepository` and `PersistentUserPreferencesRepository` (atomic JSON under `filesDir`), `DefaultOfflineDownloadManager` (`data/download/`), `DefaultBackupRestoreRepository` (`data/backup/`), SAF local import pipeline (`SafLocalImportRepository`, `SafDocumentScanner`, `CbzArchiveInspector`, `ComicInfoMetadataParser`, `ThumbnailGenerator`), reader page streaming (`LocalChapterPageLoader`, `CbzPageFetcher`), and modular source engine (`data/source/`: `DefaultMangaSourceEngine`, `LocalMangaSourceConnector`, `AuthorizedJsonSourceConnector`, `SourceHttpTransport`, `UrlConnectionSourceHttpTransport`, `JsonCatalogDtos`, `SourceDtoMappers`).
4. **`core/`** — Cross-cutting infrastructure:
   - `core/common/`: `DispatcherProvider`, `AppResult`, `UiLoadState`.
   - `core/util/`: `NaturalOrderComparator`, `FileFormatValidator` (extension + binary magic-byte header validation), `StorageSizeFormatter`.
   - `core/di/`: Constructor-based `AppContainer`, `DefaultAppContainer`, and `AppViewModelProvider`.
   - `core/designsystem/`: Material 3 `MangaFlowTheme` and reusable components (`MangaCoverArt`, `MangaGridCard`, `MangaListRowCard`, `ContinueReadingHeroCard`, `ReadingProgressBar`, `LoadingStateView`, `EmptyStateView`, `ErrorStateView`).

---

## 2. Multi-Source Room Database Schema (`MangaFlowDatabase` v2)

Exported schema JSON files are version-controlled under `app/schemas/com.mangaflow.app.data.local.database.MangaFlowDatabase/`.

| Table | Entity | Primary Key | Key Constraints & Foreign Keys |
| :--- | :--- | :--- | :--- |
| `manga_sources` | `MangaSourceEntity` | `source_id` (`TEXT`) | Pre-seeded with `'LOCAL'` via `RoomDatabase.Callback`; supports future authorized remote sources (`is_enabled`, `kind`, `language_code`). |
| `manga` | `MangaEntity` | `id` (`INTEGER` auto) | **`UNIQUE(source_id, source_manga_key)`** ensures source-scoped uniqueness without cross-source collisions; FK `source_id -> manga_sources(source_id)` `ON DELETE RESTRICT`. |
| `chapters` | `ChapterEntity` | `id` (`INTEGER` auto) | **`UNIQUE(manga_id, source_chapter_key)`**; supports fractional `chapter_number` (`REAL`); FK `manga_id -> manga(id)` `ON DELETE CASCADE`. |
| `reading_progress` | `ReadingProgressEntity` | `id` (`INTEGER` auto) | **`UNIQUE(chapter_id)`**; tracks `current_page`, `total_pages`, `scroll_offset`, `is_completed`, `last_read_at`; FKs to `manga` and `chapters` `ON DELETE CASCADE`. |
| `categories` | `CategoryEntity` | `id` (`INTEGER` auto) | **`UNIQUE(name)`**; ordered by `sort_order`. |
| `manga_categories` | `MangaCategoryCrossRef` | `(manga_id, category_id)` | Many-to-many junction with FKs to `manga` and `categories` `ON DELETE CASCADE`. |
| `downloads` | `DownloadEntity` | `id` (`INTEGER` auto) | **`UNIQUE(chapter_id)`**; offline chapter download queue (`QUEUED`, `DOWNLOADING`, `PAUSED`, `COMPLETED`, `FAILED`, `CANCELED`) with FKs to `manga` and `chapters` `ON DELETE CASCADE`. |

### Safe Non-Destructive Upserts & Migrations
- DAOs perform transactional lookup-then-insert/update by composite source key (`upsertBySourceKey`) rather than `OnConflictStrategy.REPLACE` so existing surrogate IDs and child `reading_progress` / `chapters` rows are never accidentally wiped by `ON DELETE CASCADE`.
- `MangaFlowDatabase` registers explicit migrations (`DatabaseMigrations.MIGRATION_1_2`) and **never** enables `fallbackToDestructiveMigration()`.

---

## 3. Local SAF Import & Page Streaming Pipeline (Phase 4 & ZIP Support)

1. **SAF Selection & Persistable Permissions (`SafDocumentScanner`):**
   - Supports `ActivityResultContracts.OpenMultipleDocuments` (files: `.cbz`, `.zip`, `.jpg`/`.jpeg`, `.png`, `.webp`) and `ActivityResultContracts.OpenDocumentTree` (flat chapter folders or multi-chapter series directories), taking persistable read permissions (`takePersistableUriPermission`) where supported by the provider.
2. **Binary Validation & Natural Ordering (`FileFormatValidator`, `NaturalOrderComparator`):**
   - Verifies both file extension and binary magic-byte signatures (`PK\x03\x04` ZIP/CBZ, `FF D8 FF` JPEG, `89 50 4E 47` PNG, `RIFF....WEBP` WebP), filters OS junk entries (`__MACOSX`, `.DS_Store`, `Thumbs.db`), and sorts chapters/pages in natural alphanumeric order (`page_1`, `page_2`, `page_10`).
3. **Streaming Archive Inspection & Metadata (`CbzArchiveInspector`, `ComicInfoMetadataParser`):**
   - Streams `.cbz` and `.zip` archives via `ZipInputStream` without unpacking entire archives into memory, blocks zip-slip traversal paths, parses embedded `ComicInfo.xml` (`Series`, `Title`, `Number`, `Writer`, `Summary`, `Genre`) with hardened `DocumentBuilderFactory` XML parsing, and falls back gracefully to filename heuristics when XML is absent or malformed.
4. **Memory-Safe Thumbnail Generation (`ThumbnailGenerator`):**
   - Uses two-pass `BitmapFactory.Options` (`inJustDecodeBounds` + power-of-two `inSampleSize`) to write compact WebP cover thumbnails into `filesDir/thumbnails/` (excluded from cloud auto-backup).
5. **On-Demand Reader Page Streaming (`LocalChapterPageLoader`, `CbzPageFetcher`, `DirectPageUriMapper`):**
   - `LocalChapterPageLoader` prioritizes completed offline downloads from `DownloadRepository`, resolves `ChapterItem` sources (`CBZ`, `IMAGE_FOLDER`, `SINGLE_IMAGE`) into ordered `ReaderPageSource` descriptors (`ArchiveEntry`, `DirectUri`), and delegates non-downloaded `REMOTE` chapters to `MangaSourceEngine`, while `MangaFlowApplication` registers `DirectPageUriMapper` and `CbzPageFetcher.Factory` in its singleton Coil `ImageLoader`.

---

## 4. Reader Engine (Phase 5)

- **Reading Modes & Direction (`ReaderScreen`, `ReaderPreferences`):**
  - `ReaderMode.VERTICAL_SCROLL`: `LazyColumn` preserving `firstVisibleItemIndex` and `firstVisibleItemScrollOffset` in Room and restoring exact vertical scroll positions across restarts.
  - `ReaderMode.HORIZONTAL_PAGER` & `ReaderMode.DOUBLE_PAGE`: Jetpack Compose `HorizontalPager` with RTL `reverseLayout` / LTR navigation, bidirectional sync with the page slider and Next/Previous buttons, plus left/center/right tap zones.
- **Viewport Transforms & Controls (`ReaderScaleType`):**
  - Pinch-to-zoom (`1f..4f`), pan clamping while zoomed, double-tap zoom toggle (`1f` <-> `2.25f`) with a floating `reader_reset_zoom_button`, `Fit screen` / `Fit width` scaling (`ReaderScaleType`), and immersive fullscreen mode via `WindowCompat.getInsetsController`.
- **Chapter Switching & Resilience:**
  - `ReaderViewModel` checks completed offline downloads before remote network fetches, resolves sorted `previousChapterId` and `nextChapterId`, coalesces `recordPageProgress(mangaId, chapterId, currentPage, totalPages, scrollOffset)`, and promotes `ReadingStatus.PLAN_TO_READ` to `ReadingStatus.READING`.
  - `ReaderPageSheet` renders via Coil `SubcomposeAsyncImage` with bounded `(1080, 1600)` `Precision.INEXACT` adjacent-page preloading, per-page loading spinner, and inline error + retry button (`reader_page_error_$pageNumber`, `reader_page_retry_$pageNumber`).

---

## 5. Modular Source Engine & Authorized Connectors (Phase 6)

- **Domain/Data Isolation (`domain/source/` vs `data/source/`):**
  - Domain contracts (`MangaSourceConnector`, `MangaSourceEngine`) operate strictly over pure Kotlin models (`SourceMetadata`, `SourceMangaIdentity`, `SourceConfiguration`, `SourceAvailabilityStatus`, `SourceError`, `CatalogMangaSummary`, `CatalogMangaDetails`, `CatalogChapter`, `CatalogPage`, `CatalogSearchPage`).
  - Wire JSON DTOs (`JsonCatalogResponseDto`, `JsonMangaDto`, `JsonChapterDto`, `JsonPageListDto`, `JsonHealthDto`) stay confined to `data/source/dto/` and are strictly validated in `SourceDtoMappers`, rejecting missing required keys or malformed JSON with `SourceError.InvalidPayload`.
- **Connectors & Transport:**
  - `LocalMangaSourceConnector` exposes locally imported SAF manga, chapters, and pages through the identical `MangaSourceConnector` contract without hardcoding `LOCAL` logic in UI consumers.
  - `AuthorizedJsonSourceConnector` connects **only** to official, explicitly permitted third-party JSON catalog endpoints over an injectable `SourceHttpTransport` (`UrlConnectionSourceHttpTransport`), enforcing explicit timeouts (`withTimeout` + `connectTimeout`/`readTimeout`) and mapping network, timeout, HTTP `401/403`, `404`, `4xx/5xx`, and disabled-source states into typed `SourceError` outcomes.
  - MangaFlow strictly excludes HTML/web scraping, DRM circumvention, and authentication bypasses; third-party online catalogs require official/permitted JSON endpoints.
- **Multi-Source Engine & Isolation (`DefaultMangaSourceEngine`):**
  - Thread-safe registry (`ConcurrentHashMap` + `MutableStateFlow`) keeping built-in `LOCAL` permanently registered, synchronizing connectors into Room `manga_sources`, and caching fetched series + chapters non-destructively under `(sourceId, sourceMangaKey)` so identically keyed manga from distinct sources coexist independently.

---

## 6. Unified Search, Categories & Source Manager (Phase 7)

- **Persistent Search History (`SearchHistoryRepository`, `FileSearchHistoryRepository`):**
  - Stores recent search queries in an atomic JSON file under `context.filesDir` (`search_history.json`) with case-insensitive deduplication, most-recent-first ordering, single-query removal, and full clear.
- **Unified Search & Library Integration (`SearchViewModel`, `SearchScreen`, `LibraryScreen`, `MangaDetailScreen`):**
  - Combines instant Room filtering (title, author, description, categories, source, reading status, favorites) with debounced/submitted remote search across enabled `AUTHORIZED_REMOTE` connectors while surfacing non-fatal per-source warnings cleanly.
  - Supports deterministic sorting (`TITLE`, `LAST_READ`, `DATE_ADDED`, `UNREAD_COUNT`, `PROGRESS_DESC` via `MangaSortComparator`), custom category CRUD & assignment across Library and Detail screens, remote catalog inspection (`addToLibrary = false`), and explicit `"Add to Library"` / `"In Library"` controls on both Search cards and `MangaDetailScreen`.
- **Source Manager (`SourceManagerViewModel`, `SourceManagerScreen`):**
  - Accessible from both `SearchScreen` and `SettingsScreen` via `SourceManagerRoute`; displays source kind, language, base URL, live `SourceHealthState` badges, enable/disable switches (keeping built-in `LOCAL` always active), single/batch availability checks, and `"Add Authorized JSON Source"` registration.

---

## 7. Offline Downloads, Backup/Restore, Preferences & Statistics (Phase 8)

- **Offline Chapter Download Manager (`OfflineDownloadManager`, `DefaultOfflineDownloadManager`, `DownloadsScreen`):**
  - Extends `SourceHttpTransport` with `getBytes(...)`, persists chapter pages into `filesDir/downloads/manga_${mangaId}/chapter_${chapterId}/page_0001.<ext>`, prevents duplicate downloads across `QUEUED`/`DOWNLOADING`/`COMPLETED`, updates Room `DownloadRepository` page by page, and supports pause (preserving partial files), resume (skipping saved pages), cancel (removing partial files), retry, delete, thumbnail cache clearing, and delete-all confirmation.
- **Offline-First Reader Resolution (`LocalChapterPageLoader`, `ReaderViewModel`):**
  - Prioritizes completed offline downloads from `DownloadRepository` so downloaded remote chapters open and stream directly from `file://` URIs even when remote transports throw `IOException`.
- **Persistent User Preferences & Non-Destructive Backup (`PersistentUserPreferencesRepository`, `DefaultBackupRestoreRepository`):**
  - Atomically stores `ThemeMode` + `ReaderPreferences` in `filesDir/user_preferences.json`.
  - Exports full `MangaFlowBackupPayload` (`schemaVersion = 1`, `appName = "MangaFlow"`), validates schema compatibility and payload integrity before touching Room, previews contents to the user via confirmation dialog in `SettingsScreen`, and restores via transactional `NON_DESTRUCTIVE_MERGE` keyed by `(sourceId, sourceMangaKey)` and `(sourceId, sourceMangaKey, sourceChapterKey)`.
- **Reading & Collection Statistics (`StatisticsViewModel`, `StatisticsScreen`, `HomeScreen`):**
  - Aggregates library totals, chapters completed, pages read, completion %, `ReadingStatus` counts, source distribution, offline storage footprint, and 7-day reading activity across `HomeScreen` and `StatisticsScreen`.

---

## 8. Dependency Injection & Navigation

- `DefaultAppContainer` lazily initializes `MangaFlowDatabase`, `PersistentUserPreferencesRepository`, all 6 Room repositories, `FileSearchHistoryRepository`, `ThumbnailGenerator`, `SafLocalImportRepository`, `LocalChapterPageLoader`, `SourceHttpTransport`, `DefaultMangaSourceEngine` (pre-registered with `LocalMangaSourceConnector`), `DefaultOfflineDownloadManager`, and `DefaultBackupRestoreRepository` onto `DispatcherProvider.io`.
- `AppViewModelProvider.Factory` injects domain contracts into feature `ViewModel`s consumed by `MangaFlowNavHost` across `HomeRoute`, `LibraryRoute`, `SearchRoute`, `SettingsRoute`, `HistoryRoute`, `SourceManagerRoute`, `DownloadsRoute`, `StatisticsRoute`, `MangaDetailRoute(mangaId)`, and `ReaderRoute(mangaId, chapterId)`.

---

## 9. Release Pipeline, R8 Shrinking & Cloud Auto-Backup Rules (Phase 9)

- **R8 & Resource Shrinking (`app/build.gradle.kts`, `app/proguard-rules.pro`):** Release builds (`versionName = "1.0.0"`, `versionCode = 100`) enable `isMinifyEnabled = true` and `isShrinkResources = true` (~`2.0 MB` release APK vs `19 MB` debug APK), preserving Kotlinx Serialization `@Serializable` route/backup/catalog serializers, Room entities/projections/enums, and Coil custom image pipeline components.
- **Keystore Signing Support:** Automatically binds a `release` signing config when `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEY_ALIAS`, and `MANGAFLOW_KEY_PASSWORD` are supplied via environment variables or Gradle properties.
- **Android Cloud Backup Hygiene (`backup_rules.xml`, `data_extraction_rules.xml`):** Includes the Room SQLite database and lightweight JSON preference/history files while excluding `thumbnails/` and `downloads/` directories so regenerable image caches never bloat cloud backups or device transfers.
